package ru.quasaris.characternexus.drive

import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.datetime.Clock
import kotlinx.serialization.json.*
import okio.Path.Companion.toPath
import ru.quasaris.characternexus.backend.ArchiveManager
import ru.quasaris.characternexus.backend.CharacterRepository
import ru.quasaris.characternexus.drive.DriveCharacterCodec
import ru.quasaris.characternexus.getAppDataDir
import ru.quasaris.characternexus.ioDispatcher
import ru.quasaris.characternexus.platformFileSystem
import ru.quasaris.characternexus.util.generateUuid
import ru.quasaris.characternexus.util.log

private class SyncItemStatus(
    val isSyncing: Boolean = false,
    val statusOverride: String? = null,
    val lastError: String? = null,
    val webViewLink: String? = null
)

class DriveSyncManager(
    private val repository: CharacterRepository,
    private val auth: DriveAuthProvider = createDriveAuthProvider()
) {
    private val scope = CoroutineScope(SupervisorJob() + ioDispatcher)
    private val localStore = DriveLocalStore()
    private val initialStore = localStore.load()
    private val api = DriveApi(tokenProvider = { force -> auth.getAccessToken(force, interactive = false) })

    private val operationMutex = Mutex()
    private val storeMutex = Mutex()
    private var storeData: PersistedDriveStore = initialStore
    private var activeAccountKey: String? = null
    private val linkStatuses = mutableMapOf<String, SyncItemStatus>()
    private val uploadJobs = mutableMapOf<String, Job>()
    private val conflictMeta = mutableMapOf<String, DriveRemoteFile>()
    private var indexFileIdByAccount = mutableMapOf<String, String>()
    private var lastForegroundSyncAt: Long = 0L
    private var lastCatalogRefreshAt: Long = 0L
    private val lastCharacterOpenSyncAt = mutableMapOf<String, Long>()

    val authState: StateFlow<DriveAuthUiState> = auth.state

    private val _syncItems = MutableStateFlow<Map<String, DriveSyncUiItem>>(emptyMap())
    val syncItems: StateFlow<Map<String, DriveSyncUiItem>> = _syncItems.asStateFlow()

    private val _remoteCatalog = MutableStateFlow<List<DriveCloudCharacterEntry>>(emptyList())
    val remoteCatalog: StateFlow<List<DriveCloudCharacterEntry>> = _remoteCatalog.asStateFlow()

    private val _isCatalogLoading = MutableStateFlow(false)
    val isCatalogLoading: StateFlow<Boolean> = _isCatalogLoading.asStateFlow()

    private val _conflicts = MutableStateFlow<List<DriveConflictPrompt>>(emptyList())
    val conflicts: StateFlow<List<DriveConflictPrompt>> = _conflicts.asStateFlow()

    private val _remoteImportPrompt = MutableStateFlow<DriveRemoteImportPrompt?>(null)
    val remoteImportPrompt: StateFlow<DriveRemoteImportPrompt?> = _remoteImportPrompt.asStateFlow()

    private val _incomingLinkPrompt = MutableStateFlow<DriveIncomingLinkPrompt?>(null)
    val incomingLinkPrompt: StateFlow<DriveIncomingLinkPrompt?> = _incomingLinkPrompt.asStateFlow()

    val messages = MutableSharedFlow<String>(extraBufferCapacity = 16)
    val navigateToCharacter = MutableSharedFlow<String>(extraBufferCapacity = 4)

    init {
        repository.onLocalCharacterChanged = { char -> onLocalCharacterEdited(char) }
        repository.onLocalCharactersDeleted = { uuids -> onLocalCharactersDeleted(uuids) }

        scope.launch {
            val restored = auth.restoreSession()
            if (restored != null) {
                activeAccountKey = restored.key
                refreshAfterSignIn(autoPrompt = true)
            }
            recomputeItems()
        }

        scope.launch {
            DriveLinkHub.pendingLinks.collect { raw ->
                if (raw != null) {
                    DriveLinkHub.consume(raw)
                    val target = DriveLinks.parse(raw)
                    if (target != null) {
                        _incomingLinkPrompt.value = DriveIncomingLinkPrompt(
                            target = target,
                            message = target.characterName?.let { "Персонаж: $it" }
                        )
                    } else {
                        messages.tryEmit("Ссылка на персонажа не распознана")
                    }
                }
            }
        }

        scope.launch {
            while (isActive) {
                delay(PERIODIC_SYNC_INTERVAL_MS)
                if (auth.state.value.isSignedIn) {
                    runCatching { syncAllNow(force = false, interactive = false) }
                }
            }
        }

        scope.launch {
            repository.charactersSummaryState.collect { recomputeItems() }
        }
        scope.launch {
            auth.state.collect { recomputeItems() }
        }
    }

    fun getPreferredVisibility(localUuid: String): CharacterDriveVisibility {
        val link = currentLinks()[localUuid]
        return link?.visibility ?: storeData.preferredVisibility[localUuid] ?: CharacterDriveVisibility.PRIVATE
    }

    fun getShareUrl(localUuid: String): String? {
        val link = currentLinks()[localUuid] ?: return null
        val name = repository.getFullCharacterSync(localUuid)?.name
            ?: repository.charactersSummaryState.value.find { it.uuid == localUuid }?.name
        return DriveLinks.webShareUrl(DriveShareTarget(link.fileId, link.resourceKey, name))
    }

    suspend fun signIn() {
        val result = auth.signInInteractive()
        result.onSuccess { info ->
            api.getAccountInfo()
            activeAccountKey = info.key
            messages.tryEmit("Вошли как ${info.email}")
            refreshAfterSignIn(autoPrompt = true)
        }.onFailure {
            messages.tryEmit(it.message ?: "Не удалось войти в Google")
        }
    }

    suspend fun signOut() {
        operationMutex.withLock {
            auth.signOut()
            activeAccountKey = null
            _remoteCatalog.value = emptyList()
            _conflicts.value = emptyList()
            conflictMeta.clear()
            linkStatuses.clear()
            _remoteImportPrompt.value = null
            recomputeItems()
            messages.tryEmit("Вы вышли из аккаунта Google Drive. Локальные персонажи сохранены.")
        }
    }

    suspend fun refreshCatalog() {
        operationMutex.withLock {
            if (!ensureInteractiveAccountLocked()) return
            refreshCatalogLocked(forceRefresh = true)
        }
    }

    suspend fun refreshCatalogAndPrompt() {
        operationMutex.withLock {
            if (!ensureInteractiveAccountLocked()) return
            refreshCatalogLocked(promptForMissing = true)
        }
    }

    suspend fun saveToDrive(localUuid: String): Result<String?> = runCatching {
        operationMutex.withLock {
            if (!ensureInteractiveAccountLocked()) throw DriveAuthRequiredException("Войдите в Google Drive")
            saveToDriveLocked(localUuid, getPreferredVisibility(localUuid))
        }
    }.onFailure {
        it.log()
        setError(localUuid, it.message ?: "Не удалось сохранить на Диске")
        messages.tryEmit(it.message ?: "Не удалось сохранить на Диске")
    }

    suspend fun setVisibility(localUuid: String, visibility: CharacterDriveVisibility): Result<String?> = runCatching {
        operationMutex.withLock {
            storeMutex.withLock {
                storeData = storeData.copy(
                    preferredVisibility = storeData.preferredVisibility + (localUuid to visibility)
                )
                localStore.save(storeData)
            }
            val existing = currentLinks()[localUuid]
            if (existing == null) {
                recomputeItems()
                return@runCatching null
            }
            if (!ensureInteractiveAccountLocked()) throw DriveAuthRequiredException("Войдите в Google Drive")
            if (visibility == CharacterDriveVisibility.PRIVATE && existing.visibility == CharacterDriveVisibility.PRIVATE) {
                recomputeItems()
                return@runCatching null
            }
            setLinkVisibilityLocked(existing, visibility)
        }
    }.onFailure {
        setError(localUuid, it.message ?: "Не удалось изменить доступ")
        messages.tryEmit(it.message ?: "Не удалось изменить доступ")
    }

    private suspend fun setLinkVisibilityLocked(link: DriveCharacterLink, visibility: CharacterDriveVisibility): String? {
        val freshMeta = try {
            api.getFile(link.fileId, link.resourceKey)
        } catch (_: Exception) {
            null
        }
        val canShare = freshMeta?.canShare ?: link.canShare
        if (!canShare) throw IllegalStateException("Владелец файла запретил изменение доступа (canShare=false)")

        val permissionId = api.setAnyoneLinkWriter(
            fileId = link.fileId,
            resourceKey = link.resourceKey,
            enabled = visibility == CharacterDriveVisibility.LINK_PUBLIC
        )
        val afterMeta = try { api.getFile(link.fileId, link.resourceKey) } catch (_: Throwable) { null }
        val updated = link.copy(
            visibility = visibility,
            resourceKey = afterMeta?.resourceKey ?: link.resourceKey,
            publicPermissionId = permissionId,
            canShare = afterMeta?.canShare ?: canShare
        )
        updateLink(updated)
        messages.tryEmit(
            if (visibility == CharacterDriveVisibility.LINK_PUBLIC) "Ссылка на персонажа активна - любой с ней сможет редактировать"
            else "Публичный доступ снят. Синхронизация между вашими устройствами продолжается."
        )
        recomputeItems()
        return if (visibility == CharacterDriveVisibility.LINK_PUBLIC) {
            getShareUrl(link.localUuid)
        } else null
    }

    suspend fun unlinkLocal(localUuid: String) {
        operationMutex.withLock {
            storeMutex.withLock {
                val link = currentLinks()[localUuid]
                val accountKey = activeAccountKey.orEmpty()
                val dismissed = if (link != null) storeData.dismissedFileIdsByAccount[accountKey].orEmpty() + link.fileId else storeData.dismissedFileIdsByAccount[accountKey].orEmpty()
                storeData = storeData.copy(
                    links = storeData.links - localUuid,
                    dismissedFileIdsByAccount = storeData.dismissedFileIdsByAccount + (accountKey to dismissed)
                )
                localStore.save(storeData)
            }
            linkStatuses.remove(localUuid)
            _conflicts.value = _conflicts.value.filterNot { it.localUuid == localUuid }
            conflictMeta.remove(localUuid)
            recomputeItems()
            messages.tryEmit("Синхронизация этого персонажа отключена. Файл на Google Диске оставлен.")
        }
    }

    suspend fun reuploadAsNewFile(localUuid: String) {
        operationMutex.withLock {
            val oldLink = currentLinks()[localUuid] ?: return
            if (!ensureInteractiveAccountLocked()) return
            createNewDriveFileLocked(
                localUuid = localUuid,
                visibility = oldLink.visibility,
                canonicalUuid = generateUuid()
            )
            messages.tryEmit("Персонаж сохранён на Диск как новый файл")
        }
    }

    private suspend fun unlinkLocalInternalOnly(oldLink: DriveCharacterLink) {
        storeMutex.withLock {
            storeData = storeData.copy(links = storeData.links - oldLink.localUuid)
            localStore.save(storeData)
        }
    }

    fun onAppForegrounded() {
        scope.launch {
            val now = Clock.System.now().toEpochMilliseconds()
            if (now - lastForegroundSyncAt < 30_000L) return@launch
            lastForegroundSyncAt = now
            operationMutex.withLock {
                if (auth.state.value.isSignedIn) {
                    runCatching { syncAllLocked(force = false, interactive = false) }
                }
            }
        }
    }

    fun onCharacterOpened(localUuid: String) {
        scope.launch {
            val now = Clock.System.now().toEpochMilliseconds()
            if (now - (lastCharacterOpenSyncAt[localUuid] ?: 0L) < 30_000L) return@launch
            lastCharacterOpenSyncAt[localUuid] = now
            operationMutex.withLock {
                if (auth.state.value.isSignedIn && _conflicts.value.none { it.localUuid == localUuid }) {
                    syncOneLocked(localUuid, force = false, interactive = false, ignoreConflictPrompt = false)
                    recomputeItems()
                }
            }
        }
    }

    suspend fun syncNow() {
        operationMutex.withLock {
            if (!auth.state.value.isSignedIn) {
                if (!ensureInteractiveAccountLocked()) return@withLock
            }
            syncAllLocked(force = true, interactive = true)
        }
    }

    suspend fun syncCharacterNow(localUuid: String) {
        operationMutex.withLock {
            syncOneLocked(localUuid, force = true, interactive = true, ignoreConflictPrompt = true)
            refreshCatalogLockedQuietly()
            recomputeItems()
        }
    }

    fun dismissRemoteImportPrompt() {
        _remoteImportPrompt.value = null
    }

    suspend fun downloadSelectedFromCloud(entries: List<DriveCloudCharacterEntry>) {
        operationMutex.withLock {
            if (!ensureInteractiveAccountLocked()) return
            var downloaded = 0
            for (entry in entries) {
                try {
                    val localUuid = downloadEntryLocked(entry)
                    downloaded++
                    messages.tryEmit("Загружен персонаж \"${entry.name}\"")
                } catch (t: Throwable) {
                    t.log()
                    messages.tryEmit("Не удалось загрузить \"${entry.name}\": ${t.message}")
                }
            }
            _remoteImportPrompt.value = null
            recomputeItems()
        }
    }

    suspend fun downloadCatalogEntry(entry: DriveCloudCharacterEntry) {
        operationMutex.withLock {
            if (!ensureInteractiveAccountLocked()) return@withLock
            try {
                downloadEntryLocked(entry)
                refreshCatalogLockedQuietly()
                recomputeItems()
                messages.tryEmit("Персонаж \"${entry.name}\" загружен")
            } catch (t: Throwable) {
                messages.tryEmit("Ошибка загрузки: ${t.message}")
            }
        }
    }

    fun requestOpenShare(target: DriveShareTarget) {
        _incomingLinkPrompt.value = DriveIncomingLinkPrompt(
            target = target,
            message = target.characterName?.let { "Персонаж: $it" }
        )
    }

    fun dismissIncomingLink() {
        _incomingLinkPrompt.value = null
    }

    suspend fun acceptIncomingLink() {
        val prompt = _incomingLinkPrompt.value ?: return
        _incomingLinkPrompt.value = null
        operationMutex.withLock {
            try {
                if (!ensureInteractiveAccountLocked()) return@withLock
                val localUuid = openShareLocked(prompt.target)
                recomputeItems()
                navigateToCharacter.emit(localUuid)
            } catch (t: Throwable) {
                t.log()
                messages.tryEmit("Не удалось открыть персонаж по ссылке: ${t.message}")
            }
        }
    }

    suspend fun resolveConflict(localUuid: String, choice: DriveConflictChoice) {
        operationMutex.withLock {
            try {
                if (!ensureInteractiveAccountLocked()) return@withLock
                val link = currentLinks()[localUuid] ?: return@withLock
                val localBefore = repository.getFullCharacter(localUuid) ?: return@withLock
                saveBackupLocked(localBefore)

                when (choice) {
                    DriveConflictChoice.KEEP_LOCAL -> {
                        val meta = api.getFile(link.fileId, link.resourceKey)
                        val (bytes, hash) = DriveCharacterCodec.encodeBundle(localBefore, link.canonicalCharacterUuid)
                        val now = Clock.System.now().toEpochMilliseconds()
                        val updatedMeta = api.updateFileContent(
                            fileId = link.fileId,
                            resourceKey = link.resourceKey,
                            name = remoteFileName(localBefore.name),
                            bytes = bytes,
                            properties = DriveCharacterCodec.baseProperties(
                                hash, link.canonicalCharacterUuid, now, auth.state.value.email ?: "Character Nexus"
                            ),
                            expectedVersion = meta.version
                        )
                        updateLink(link.copy(
                            lastSyncedContentHash = hash,
                            lastSyncedVersion = updatedMeta.version,
                            lastSyncedModifiedTime = updatedMeta.modifiedTime,
                            lastUploadedAt = now,
                            lastSyncedAt = now,
                            localUpdatedAt = now,
                            isDirty = false,
                            resourceKey = updatedMeta.resourceKey ?: link.resourceKey
                        ))
                    }
                    DriveConflictChoice.KEEP_REMOTE -> {
                        applyRemoteFileToLocalLocked(link, api.getFile(link.fileId, link.resourceKey))
                    }
                    DriveConflictChoice.SAVE_BOTH -> {
                        val newUuid = generateUuid()
                        val copyImageId = generateUuid()
                        val (portrait, original) = DriveCharacterCodec.localPortraitBytes(localBefore)
                        val copyChar = localBefore.copy(
                            uuid = newUuid,
                            id = kotlin.random.Random.nextInt(1, Int.MAX_VALUE),
                            name = "${localBefore.name.ifBlank { "Персонаж" }} (моя версия)",
                            imageData = if (portrait != null || original != null) copyImageId else null,
                            folderUuid = localBefore.folderUuid
                        )
                        ru.quasaris.characternexus.backend.ImageManager.saveSyncImageBytes(
                            newUuid,
                            portraitBytes = portrait,
                            originalBytes = original
                        )
                        repository.applyExternalCharacter(copyChar)
                        createNewDriveFileLocked(
                            localUuid = newUuid,
                            visibility = CharacterDriveVisibility.PRIVATE,
                            canonicalUuid = newUuid,
                            explicitCharacter = copyChar
                        )
                        applyRemoteFileToLocalLocked(link, api.getFile(link.fileId, link.resourceKey))
                    }
                }
                conflictMeta.remove(localUuid)
                _conflicts.value = _conflicts.value.filterNot { it.localUuid == localUuid }
                linkStatuses.remove(localUuid)
                recomputeItems()
                messages.tryEmit(
                    when (choice) {
                        DriveConflictChoice.KEEP_LOCAL -> "Ваша версия загружена на Диск"
                        DriveConflictChoice.KEEP_REMOTE -> "Загружена версия с Диска (прежняя сохранена в локальных резервах)"
                        DriveConflictChoice.SAVE_BOTH -> "Ваша версия сохранена отдельным персонажем (и в приватном файле на Диске)"
                    }
                )
            } catch (t: Throwable) {
                t.log()
                messages.tryEmit("Не удалось разрешить конфликт: ${t.message}")
            }
        }
    }

    private suspend fun saveToDriveLocked(localUuid: String, visibility: CharacterDriveVisibility): String? {
        val char = repository.getFullCharacter(localUuid) ?: throw IllegalStateException("Персонаж не найден")
        setStatus(localUuid, SyncItemStatus(isSyncing = true, statusOverride = "Сохранение на Диск…"))
        val link = createNewDriveFileLocked(localUuid, visibility)
            ?: throw IllegalStateException("Не удалось создать файл на Диске")
        messages.tryEmit("Персонаж сохранён на Google Диск")
        recomputeItems()
        return if (visibility == CharacterDriveVisibility.LINK_PUBLIC) getShareUrl(localUuid) else null
    }

    private suspend fun createNewDriveFileLocked(
        localUuid: String,
        visibility: CharacterDriveVisibility,
        canonicalUuid: String? = null,
        explicitCharacter: ru.quasaris.characternexus.model.Character? = null
    ): DriveCharacterLink? {
        val char = explicitCharacter ?: repository.getFullCharacter(localUuid) ?: return null
        val effectiveCanonical = canonicalUuid ?: char.uuid
        val folderId = findOrCreateFolderLocked(activeAccountKey ?: throw DriveAuthRequiredException())
        val (bytes, hash) = DriveCharacterCodec.encodeBundle(char, effectiveCanonical)
        val now = Clock.System.now().toEpochMilliseconds()
        val writer = auth.state.value.email ?: "Character Nexus"
        val createdMeta = api.createFile(
            folderId = folderId,
            name = remoteFileName(char.name),
            bytes = bytes,
            mimeType = DRIVE_FILE_MIME,
            properties = DriveCharacterCodec.baseProperties(hash, effectiveCanonical, now, writer)
        )
        val resourceKey = createdMeta.resourceKey
        var permissionId: String? = null
        if (visibility == CharacterDriveVisibility.LINK_PUBLIC) {
            permissionId = api.setAnyoneLinkWriter(createdMeta.id, resourceKey, true)
        }
        val accountKey = activeAccountKey.orEmpty()
        val link = DriveCharacterLink(
            localUuid = localUuid,
            accountKey = accountKey,
            fileId = createdMeta.id,
            resourceKey = resourceKey,
            canonicalCharacterUuid = effectiveCanonical,
            visibility = visibility,
            publicPermissionId = permissionId,
            lastSyncedContentHash = hash,
            lastSyncedVersion = createdMeta.version,
            lastSyncedModifiedTime = createdMeta.modifiedTime,
            lastUploadedAt = now,
            lastSyncedAt = now,
            localUpdatedAt = now,
            isDirty = false,
            canShare = true,
            isOwner = true
        )
        storeMutex.withLock {
            storeData = storeData.copy(links = storeData.links + (localUuid to link))
            localStore.save(storeData)
        }
        linkStatuses[localUuid] = SyncItemStatus(webViewLink = createdMeta.webViewLink)
        val latestLocal = repository.getFullCharacter(localUuid)
        if (latestLocal != null) {
            val (p, o) = DriveCharacterCodec.localPortraitBytes(latestLocal)
            if (DriveCharacterCodec.contentHash(latestLocal, p, o) != hash) {
                val dirtyLink = link.copy(isDirty = true, localUpdatedAt = now)
                storeMutex.withLock {
                    storeData = storeData.copy(links = storeData.links + (localUuid to dirtyLink))
                    localStore.save(storeData)
                }
                scheduleUpload(localUuid)
            }
        }
        mergeCloudIndexEntryLocked(CloudIndexEntry(createdMeta.id, resourceKey, effectiveCanonical, char.name))
        recomputeItems()
        return link
    }

    private suspend fun findOrCreateFolderLocked(accountKey: String): String {
        val cached = storeData.folderIdsByAccount[accountKey]
        if (cached != null) {
            val exists = try { api.getFile(cached).id.isNotBlank() } catch (_: Throwable) { false }
            if (exists) return cached
        }
        val folderId = api.findOrCreateSyncFolder()
        storeMutex.withLock {
            storeData = storeData.copy(folderIdsByAccount = storeData.folderIdsByAccount + (accountKey to folderId))
            localStore.save(storeData)
        }
        return folderId
    }

    private suspend fun refreshAfterSignIn(autoPrompt: Boolean) {
        withTimeoutOrNull(10_000) { repository.isInitialized.first { it } }
        operationMutex.withLock {
            runCatching { api.getAccountInfo() }
            try {
                refreshCatalogLocked(promptForMissing = autoPrompt)
            } catch (t: Throwable) {
                t.log()
                messages.tryEmit("Не удалось проверить Google Диск: ${t.message}")
            }
            syncAllLocked(force = false, interactive = false)
        }
    }

    private suspend fun refreshCatalogLocked(promptForMissing: Boolean = false, forceRefresh: Boolean = false) {
        refreshCatalogLockedQuietly(promptForMissing, forceRefresh)
    }

    private suspend fun refreshCatalogLockedQuietly(promptForMissing: Boolean = false, forceRefresh: Boolean = false) {
        val now = Clock.System.now().toEpochMilliseconds()
        if (!forceRefresh && !promptForMissing && lastCatalogRefreshAt > 0L && now - lastCatalogRefreshAt < CATALOG_REFRESH_INTERVAL_MS && _remoteCatalog.value.isNotEmpty()) {
            return
        }
        lastCatalogRefreshAt = now
        _isCatalogLoading.value = true
        try {
            val accountKey = activeAccountKey ?: return
            val folderId = findOrCreateFolderLocked(accountKey)
            val fromFolder = api.listSyncCharacterFiles(folderId)
            val indexDoc = readCloudIndexLocked(folderId)
            val combined = LinkedHashMap<String, DriveRemoteFile>()
            fromFolder.forEach { combined[it.id] = it }

            val extraEntries = indexDoc.entries.filter { it.fileId !in combined }.take(100)
            for (entry in extraEntries) {
                try {
                    combined[entry.fileId] = api.getFile(entry.fileId, entry.resourceKey)
                } catch (_: Throwable) {
                }
            }

            val currentLinks = currentLinks()
            val summaries = repository.charactersSummaryState.value
            val localIds = summaries.map { it.uuid }.toSet()
            val catalog = combined.values.map { meta ->
                val linkedLocal = currentLinks.entries.firstOrNull { it.value.fileId == meta.id }?.key
                val canonical = meta.canonicalUuid.orEmpty()
                val onDevice = (linkedLocal != null && linkedLocal in localIds) ||
                    (canonical.isNotBlank() && canonical in localIds)
                DriveCloudCharacterEntry(
                    fileId = meta.id,
                    resourceKey = meta.resourceKey,
                    name = meta.name.substringBeforeLast('.'),
                    canonicalUuid = canonical,
                    modifiedTime = meta.modifiedTime,
                    updatedAt = meta.properties[PROP_UPDATED_AT]?.toLongOrNull() ?: 0L,
                    writerLabel = meta.properties[PROP_WRITER].orEmpty(),
                    isOwner = meta.isOwner,
                    alreadyOnDevice = onDevice
                )
            }.sortedByDescending { it.updatedAt }

            _remoteCatalog.value = catalog
            if (promptForMissing) {
                val dismissed = storeData.dismissedFileIdsByAccount[accountKey].orEmpty()
                val missing = catalog.filterNot { it.alreadyOnDevice || it.fileId in dismissed }
                if (missing.isNotEmpty()) {
                    val email = auth.state.value.email.orEmpty()
                    _remoteImportPrompt.value = DriveRemoteImportPrompt(email, missing)
                }
            }
        } finally {
            _isCatalogLoading.value = false
        }
    }

    private suspend fun readCloudIndexLocked(folderId: String): CloudIndexDocument {
        val indexMeta = api.findIndexFile(folderId)
        if (indexMeta != null) {
            indexFileIdByAccount[activeAccountKey.orEmpty()] = indexMeta.id
            val bytes = try { api.downloadFile(indexMeta.id, indexMeta.resourceKey) } catch (_: Throwable) { null }
            if (bytes != null) return localStore.parseCloudIndex(bytes)
        }
        return CloudIndexDocument()
    }

    private suspend fun mergeCloudIndexEntryLocked(entry: CloudIndexEntry) {
        val accountKey = activeAccountKey ?: return
        try {
            val folderId = findOrCreateFolderLocked(accountKey)
            val existingDoc = readCloudIndexLocked(folderId)
            val merged = existingDoc.entries.filterNot { it.fileId == entry.fileId } + entry
            val doc = CloudIndexDocument(entries = merged.takeLast(500))
            val indexMeta = api.findIndexFile(folderId)
            if (indexMeta != null) {
                api.updateFileContent(
                    fileId = indexMeta.id,
                    resourceKey = indexMeta.resourceKey,
                    name = SYNC_INDEX_FILE_NAME,
                    bytes = localStore.serializeCloudIndex(doc),
                    properties = mapOf(PROP_KIND to KIND_INDEX),
                    expectedVersion = indexMeta.version,
                    mediaMimeType = "application/json"
                )
            } else {
                val created = api.createFile(
                    folderId = folderId,
                    name = SYNC_INDEX_FILE_NAME,
                    bytes = localStore.serializeCloudIndex(doc),
                    mimeType = "application/json",
                    properties = mapOf(PROP_KIND to KIND_INDEX)
                )
                indexFileIdByAccount[accountKey] = created.id
            }
        } catch (t: Throwable) {
            t.log()
        }
    }

    private suspend fun downloadEntryLocked(entry: DriveCloudCharacterEntry): String {
        val meta = api.getFile(entry.fileId, entry.resourceKey)
        val resourceKey = meta.resourceKey ?: entry.resourceKey
        val bytes = api.downloadFile(entry.fileId, resourceKey)
        val decoded = DriveCharacterCodec.decodeBundle(bytes, entry.canonicalUuid.ifBlank { null })
            ?: throw IllegalStateException("Файл не содержит персонажа Character Nexus")

        val existingLink = currentLinks().entries.firstOrNull { it.value.fileId == entry.fileId }?.key
        val existingByCanonical = repository.charactersSummaryState.value
            .firstOrNull { it.uuid == decoded.canonicalUuid && decoded.canonicalUuid.isNotBlank() }?.uuid
        val localUuid = existingLink ?: decoded.character.uuid

        val savedChar = DriveCharacterCodec.saveDecodedImages(localUuid, decoded).copy(folderUuid = null)
        repository.applyExternalCharacter(savedChar)
        val now = Clock.System.now().toEpochMilliseconds()
        val link = DriveCharacterLink(
            localUuid = localUuid,
            accountKey = activeAccountKey.orEmpty(),
            fileId = entry.fileId,
            resourceKey = resourceKey,
            canonicalCharacterUuid = decoded.canonicalUuid,
            visibility = if (meta.isPublicLink) CharacterDriveVisibility.LINK_PUBLIC else CharacterDriveVisibility.PRIVATE,
            lastSyncedContentHash = meta.contentHash ?: decoded.computedHash,
            lastSyncedVersion = meta.version,
            lastSyncedModifiedTime = meta.modifiedTime,
            lastUploadedAt = now,
            lastSyncedAt = now,
            localUpdatedAt = now,
            isDirty = false,
            canShare = meta.canShare,
            isOwner = meta.isOwner
        )
        storeMutex.withLock {
            val key = activeAccountKey.orEmpty()
            val dismissed = storeData.dismissedFileIdsByAccount[key].orEmpty() - entry.fileId
            storeData = storeData.copy(
                links = storeData.links + (localUuid to link),
                dismissedFileIdsByAccount = storeData.dismissedFileIdsByAccount + (key to dismissed)
            )
            localStore.save(storeData)
        }
        linkStatuses[localUuid] = SyncItemStatus(webViewLink = meta.webViewLink)
        mergeCloudIndexEntryLocked(CloudIndexEntry(entry.fileId, resourceKey, decoded.canonicalUuid, savedChar.name))
        return localUuid
    }

    private suspend fun openShareLocked(target: DriveShareTarget): String {
        val alreadyLinked = currentLinks().entries.firstOrNull { it.value.fileId == target.fileId }?.key
        if (alreadyLinked != null && repository.getFullCharacterSync(alreadyLinked) != null) {
            messages.tryEmit("Этот персонаж уже привязан к устройству - открываю")
            return alreadyLinked
        }

        var meta: DriveRemoteFile? = try {
            api.getFile(target.fileId, target.resourceKey)
        } catch (t: Throwable) {
            null
        }
        if (meta == null) {
            val pickedToken = auth.acquireFileAccessToken(target.fileId)
            if (pickedToken == null) throw IllegalStateException("Доступ к файлу через Google Picker не подтверждён")
            api.getAccountInfo()
            meta = try {
                api.getFile(target.fileId, target.resourceKey)
            } catch (t: Throwable) {
                null
            }
            if (meta == null) throw IllegalStateException("Файл всё ещё недоступен для приложения после выбора")
        }
        val resolvedMeta = meta
        if (!resolvedMeta.canEdit) throw IllegalStateException("У вас только право на чтение этого файла")

        val effectiveResourceKey = resolvedMeta.resourceKey ?: target.resourceKey
        val bytes = api.downloadFile(resolvedMeta.id, effectiveResourceKey)
        val decoded = DriveCharacterCodec.decodeBundle(bytes, null)
            ?: throw IllegalStateException("Файл не является персонажем Character Nexus")
        val localUuid = decoded.character.uuid
        val saved = DriveCharacterCodec.saveDecodedImages(localUuid, decoded).copy(folderUuid = null)
        repository.applyExternalCharacter(saved)

        val now = Clock.System.now().toEpochMilliseconds()
        val link = DriveCharacterLink(
            localUuid = localUuid,
            accountKey = activeAccountKey.orEmpty(),
            fileId = resolvedMeta.id,
            resourceKey = effectiveResourceKey,
            canonicalCharacterUuid = resolvedMeta.canonicalUuid ?: decoded.canonicalUuid,
            visibility = if (resolvedMeta.isPublicLink) CharacterDriveVisibility.LINK_PUBLIC else CharacterDriveVisibility.PRIVATE,
            lastSyncedContentHash = resolvedMeta.contentHash ?: decoded.computedHash,
            lastSyncedVersion = resolvedMeta.version,
            lastSyncedModifiedTime = resolvedMeta.modifiedTime,
            lastUploadedAt = now,
            lastSyncedAt = now,
            localUpdatedAt = now,
            isDirty = false,
            canShare = resolvedMeta.canShare,
            isOwner = resolvedMeta.isOwner
        )
        storeMutex.withLock {
            storeData = storeData.copy(links = storeData.links + (localUuid to link))
            localStore.save(storeData)
        }
        linkStatuses[localUuid] = SyncItemStatus(webViewLink = resolvedMeta.webViewLink)
        mergeCloudIndexEntryLocked(CloudIndexEntry(resolvedMeta.id, effectiveResourceKey, link.canonicalCharacterUuid, saved.name))
        return localUuid
    }

    private fun onLocalCharacterEdited(character: ru.quasaris.characternexus.model.Character) {
        val activeLinks = currentLinks()
        val existing = activeLinks[character.uuid] ?: return
        val now = Clock.System.now().toEpochMilliseconds()
        val updated = existing.copy(isDirty = true, localUpdatedAt = now)
        scope.launch {
            storeMutex.withLock {
                storeData = storeData.copy(links = storeData.links + (updated.localUuid to updated))
                localStore.save(storeData)
            }
            recomputeItems()
            scheduleUpload(updated.localUuid)
        }
    }

    private fun scheduleUpload(localUuid: String) {
        scope.launch {
            val link = currentLinks()[localUuid] ?: return@launch
            val now = Clock.System.now().toEpochMilliseconds()
            val delayMs = maxOf(2_000L, link.lastUploadedAt + MIN_UPLOAD_INTERVAL_MS - now)
            val previous = uploadJobs[localUuid]
            previous?.cancel()
            uploadJobs[localUuid] = launch {
                delay(delayMs)
                operationMutex.withLock {
                    if (!auth.state.value.isSignedIn) {
                        linkStatuses[localUuid] = SyncItemStatus(statusOverride = "Ожидает входа в Google")
                        recomputeItems()
                        return@withLock
                    }
                    if (_conflicts.value.none { it.localUuid == localUuid }) {
                        runCatching { syncOneLocked(localUuid, force = false, interactive = false, ignoreConflictPrompt = false) }
                    }
                }
            }
        }
    }

    private fun onLocalCharactersDeleted(uuids: Collection<String>) {
        scope.launch {
            storeMutex.withLock {
                val deletedFileIds = storeData.links.filterKeys { it in uuids }.values.map { it.fileId }.toSet()
                val filtered = storeData.links.filterKeys { it !in uuids }
                if (filtered.size != storeData.links.size) {
                    val accountKey = activeAccountKey.orEmpty()
                    val dismissed = storeData.dismissedFileIdsByAccount[accountKey].orEmpty() + deletedFileIds
                    storeData = storeData.copy(
                        links = filtered,
                        dismissedFileIdsByAccount = storeData.dismissedFileIdsByAccount + (accountKey to dismissed)
                    )
                    localStore.save(storeData)
                }
            }
            uuids.forEach {
                uploadJobs[it]?.cancel()
                uploadJobs.remove(it)
                linkStatuses.remove(it)
                conflictMeta.remove(it)
            }
            _conflicts.value = _conflicts.value.filterNot { it.localUuid in uuids }
            recomputeItems()
        }
    }

    private suspend fun syncAllNow(force: Boolean, interactive: Boolean) {
        operationMutex.withLock { syncAllLocked(force, interactive) }
    }

    private suspend fun syncAllLocked(force: Boolean, interactive: Boolean) {
        val ids = currentLinks().keys.toList()
        for (id in ids) {
            try {
                syncOneLocked(id, force = force, interactive = interactive, ignoreConflictPrompt = false)
            } catch (t: Throwable) {
                if (t is CancellationException) throw t
                t.log()
                linkStatuses[id] = SyncItemStatus(lastError = t.message)
            }
        }
        refreshCatalogLockedQuietly()
        recomputeItems()
    }

    private suspend fun syncOneLocked(
        localUuid: String,
        force: Boolean,
        interactive: Boolean,
        ignoreConflictPrompt: Boolean
    ) {
        if (!ignoreConflictPrompt && _conflicts.value.any { it.localUuid == localUuid }) return
        val link = currentLinks()[localUuid] ?: return
        val localBefore = repository.getFullCharacter(localUuid) ?: return
        val captureLocalUpdatedAt = link.localUpdatedAt

        setStatus(localUuid, SyncItemStatus(isSyncing = true))
        try {
            var meta = try {
                api.getFile(link.fileId, link.resourceKey)
            } catch (t: Throwable) {
                if (interactive && (t is DriveApiException && (t.statusCode == 403 || t.statusCode == 404))) {
                    auth.acquireFileAccessToken(link.fileId)
                    api.getFile(link.fileId, link.resourceKey)
                } else throw t
            }

            val (localPortrait, localOriginal) = DriveCharacterCodec.localPortraitBytes(localBefore)
            val localHash = DriveCharacterCodec.contentHash(localBefore, localPortrait, localOriginal)
            var remoteHash = meta.contentHash
            if (remoteHash == null) {
                val remoteBytes = api.downloadFile(link.fileId, link.resourceKey)
                remoteHash = DriveCharacterCodec.decodeBundle(remoteBytes, link.canonicalCharacterUuid)?.computedHash
            }

            val action = decideDriveSyncAction(
                localContentHash = localHash,
                lastSyncedContentHash = link.lastSyncedContentHash,
                remoteContentHash = remoteHash,
                isDirty = link.isDirty || link.lastSyncedContentHash == null
            )

            when (action) {
                DriveSyncAction.NONE -> {
                    val currentAfter = currentLinks()[localUuid] ?: link
                    val stillSameEdits = currentAfter.localUpdatedAt == captureLocalUpdatedAt
                    updateLink(link.copy(
                        lastSyncedVersion = meta.version,
                        lastSyncedModifiedTime = meta.modifiedTime,
                        lastSyncedContentHash = link.lastSyncedContentHash ?: localHash,
                        lastSyncedAt = Clock.System.now().toEpochMilliseconds(),
                        isDirty = if (stillSameEdits) false else currentAfter.isDirty,
                        canShare = meta.canShare,
                        isOwner = meta.isOwner,
                        visibility = if (meta.isPublicLink) CharacterDriveVisibility.LINK_PUBLIC else CharacterDriveVisibility.PRIVATE,
                        resourceKey = meta.resourceKey ?: link.resourceKey
                    ))
                    linkStatuses[localUuid] = SyncItemStatus(webViewLink = meta.webViewLink)
                }
                DriveSyncAction.UPLOAD_LOCAL -> {
                    val (bytes, hash) = DriveCharacterCodec.encodeBundle(localBefore, link.canonicalCharacterUuid)
                    val now = Clock.System.now().toEpochMilliseconds()
                    try {
                        val updatedMeta = api.updateFileContent(
                            fileId = link.fileId,
                            resourceKey = link.resourceKey,
                            name = remoteFileName(localBefore.name),
                            bytes = bytes,
                            properties = DriveCharacterCodec.baseProperties(
                                hash, link.canonicalCharacterUuid, now, auth.state.value.email ?: "Character Nexus"
                            ),
                            expectedVersion = if (force) null else meta.version
                        )
                        val currentAfter = currentLinks()[localUuid] ?: link
                        val stillSameEdits = currentAfter.localUpdatedAt == captureLocalUpdatedAt
                        updateLink(link.copy(
                            lastSyncedContentHash = hash,
                            lastSyncedVersion = updatedMeta.version,
                            lastSyncedModifiedTime = updatedMeta.modifiedTime,
                            lastUploadedAt = now,
                            lastSyncedAt = now,
                            isDirty = !stillSameEdits || currentAfter.localUpdatedAt != captureLocalUpdatedAt,
                            resourceKey = updatedMeta.resourceKey ?: link.resourceKey,
                            canShare = meta.canShare,
                            isOwner = meta.isOwner,
                            visibility = if (meta.isPublicLink) CharacterDriveVisibility.LINK_PUBLIC else CharacterDriveVisibility.PRIVATE
                        ))
                        linkStatuses[localUuid] = SyncItemStatus(webViewLink = updatedMeta.webViewLink)
                    } catch (race: DriveConflictRaceException) {
                        addConflictLocked(localUuid, localBefore, meta)
                    }
                }
                DriveSyncAction.DOWNLOAD_REMOTE -> {
                    applyRemoteFileToLocalLocked(link, meta)
                }
                DriveSyncAction.CONFLICT -> {
                    addConflictLocked(localUuid, localBefore, meta)
                }
            }
        } catch (t: Throwable) {
            if (t is CancellationException) throw t
            t.log()
            val msg = t.message ?: "Ошибка синхронизации"
            linkStatuses[localUuid] = SyncItemStatus(
                lastError = msg,
                statusOverride = when (t) {
                    is DriveAuthRequiredException -> "Нужно войти в аккаунт"
                    is DriveApiException -> if (t.statusCode == 404 || t.statusCode == 403) "Файл недоступен на Диске" else "Ошибка Диска"
                    else -> "Нет связи с Диском"
                }
            )
        }
    }

    private suspend fun applyRemoteFileToLocalLocked(link: DriveCharacterLink, meta: DriveRemoteFile) {
        val localBefore = repository.getFullCharacter(link.localUuid)
        if (localBefore != null) saveBackupLocked(localBefore)
        val bytes = api.downloadFile(link.fileId, link.resourceKey)
        val decoded = DriveCharacterCodec.decodeBundle(bytes, link.canonicalCharacterUuid)
            ?: throw IllegalStateException("Не удалось прочитать версию с Диска")
        val localUuid = link.localUuid
        val saved = DriveCharacterCodec.saveDecodedImages(localUuid, decoded).copy(
            uuid = localUuid,
            id = localBefore?.id ?: decoded.character.id,
            folderUuid = localBefore?.folderUuid
        )
        repository.applyExternalCharacter(saved)
        val now = Clock.System.now().toEpochMilliseconds()
        updateLink(link.copy(
            lastSyncedContentHash = decoded.computedHash,
            lastSyncedVersion = meta.version,
            lastSyncedModifiedTime = meta.modifiedTime,
            lastSyncedAt = now,
            isDirty = false,
            canShare = meta.canShare,
            isOwner = meta.isOwner,
            visibility = if (meta.isPublicLink) CharacterDriveVisibility.LINK_PUBLIC else CharacterDriveVisibility.PRIVATE,
            resourceKey = meta.resourceKey ?: link.resourceKey
        ))
        linkStatuses[localUuid] = SyncItemStatus(webViewLink = meta.webViewLink)
    }

    private fun addConflictLocked(localUuid: String, localBefore: ru.quasaris.characternexus.model.Character, meta: DriveRemoteFile) {
        conflictMeta[localUuid] = meta
        val updatedAt = meta.properties[PROP_UPDATED_AT]?.toLongOrNull() ?: 0L
        val writer = meta.properties[PROP_WRITER] ?: "Другой пользователь"
        val prompt = DriveConflictPrompt(
            localUuid = localUuid,
            characterName = localBefore.name.ifBlank { "Персонаж" },
            localModifiedAt = currentLinks()[localUuid]?.localUpdatedAt?.takeIf { it > 0L } ?: Clock.System.now().toEpochMilliseconds(),
            remoteModifiedTime = meta.modifiedTime,
            remoteUpdatedAt = updatedAt,
            remoteWriter = writer
        )
        _conflicts.value = _conflicts.value.filterNot { it.localUuid == localUuid } + prompt
        linkStatuses[localUuid] = SyncItemStatus(statusOverride = "Конфликт версий")
        recomputeItems()
    }

    private suspend fun saveBackupLocked(character: ru.quasaris.characternexus.model.Character) {
        try {
            val dir = getAppDataDir().div("drive_sync_backups")
            platformFileSystem.createDirectories(dir)
            val safeName = character.name.filter { it.isLetterOrDigit() || it == '_' || it == '-' }.take(24)
            val target = dir.div("${safeName}_${Clock.System.now().toEpochMilliseconds()}.cb")
            platformFileSystem.write(target) {
                write(ArchiveManager.getExportBundleBytes(listOf(character)))
            }
        } catch (t: Throwable) {
            t.log()
        }
    }

    private suspend fun ensureInteractiveAccountLocked(): Boolean {
        if (auth.state.value.isSignedIn && auth.getAccessToken(false, false) != null) {
            runCatching { api.getAccountInfo() }
            return true
        }
        val result = auth.signInInteractive()
        result.onFailure {
            messages.tryEmit(it.message ?: "Вход в Google не выполнен")
            return false
        }
        val info = result.getOrThrow()
        activeAccountKey = info.key
        runCatching { api.getAccountInfo() }
        return true
    }

    private suspend fun currentLinksSnapshot(): Map<String, DriveCharacterLink> = storeMutex.withLock {
        storeData.links.filterValues { activeAccountKey != null && it.accountKey == activeAccountKey }
    }

    private fun currentLinks(): Map<String, DriveCharacterLink> {
        val key = activeAccountKey ?: return emptyMap()
        return storeData.links.filterValues { it.accountKey == key }
    }

    private suspend fun updateLink(link: DriveCharacterLink) {
        storeMutex.withLock {
            storeData = storeData.copy(links = storeData.links + (link.localUuid to link))
            localStore.save(storeData)
        }
        recomputeItems()
    }

    private fun setStatus(localUuid: String, status: SyncItemStatus) {
        linkStatuses[localUuid] = status
        recomputeItems()
    }

    private fun setError(localUuid: String, message: String) {
        linkStatuses[localUuid] = SyncItemStatus(lastError = message, statusOverride = "Ошибка")
        recomputeItems()
    }

    private fun recomputeItems() {
        val links = currentLinks()
        val summaries = repository.charactersSummaryState.value
        val result = LinkedHashMap<String, DriveSyncUiItem>()
        for (summary in summaries) {
            val link = links[summary.uuid]
            val status = linkStatuses[summary.uuid]
            val preferred = getPreferredVisibility(summary.uuid)
            val effectiveVisibility = link?.visibility ?: preferred
            val signedIn = auth.state.value.isSignedIn
            val statusText = when {
                status?.isSyncing == true -> "Синхронизация…"
                status?.statusOverride != null -> status.statusOverride!!
                status?.lastError != null -> status.lastError!!
                link == null -> if (signedIn) "На Диске не сохранён" else "Для сохранения войдите в Google Диск"
                !signedIn -> "Ожидает входа в Google"
                link.isDirty -> "Есть изменения, ожидают отправки"
                link.lastSyncedAt > 0L -> "Синхронизировано"
                else -> "Привязан к Диску"
            }
            result[summary.uuid] = DriveSyncUiItem(
                localUuid = summary.uuid,
                characterName = summary.name,
                isLinked = link != null,
                isSyncing = status?.isSyncing == true,
                visibility = effectiveVisibility,
                lastSyncedAt = link?.lastSyncedAt ?: 0L,
                isDirty = link?.isDirty ?: false,
                statusText = statusText,
                shareUrl = if (link != null && effectiveVisibility == CharacterDriveVisibility.LINK_PUBLIC) getShareUrl(summary.uuid) else null,
                webViewLink = status?.webViewLink,
                canShare = link?.canShare ?: true,
                isOwner = link?.isOwner ?: true,
                lastError = status?.lastError
            )
        }
        _syncItems.value = result
    }

    private fun remoteFileName(name: String): String {
        val clean = name.trim().ifBlank { "Персонаж" }.replace(Regex("[\\\\/:*?\"<>|]"), "_").take(80)
        return "$clean.cb"
    }

    companion object {
        const val MIN_UPLOAD_INTERVAL_MS = 60_000L
        const val PERIODIC_SYNC_INTERVAL_MS = 60_000L
        const val CATALOG_REFRESH_INTERVAL_MS = 10L * 60_000L
    }
}
