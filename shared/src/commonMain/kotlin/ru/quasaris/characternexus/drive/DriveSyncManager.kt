package ru.quasaris.characternexus.drive

import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.datetime.Clock
import kotlinx.datetime.toLocalDateTime
import kotlinx.serialization.json.*
import okio.Path.Companion.toPath
import ru.quasaris.characternexus.backend.ArchiveManager
import ru.quasaris.characternexus.backend.CharacterRepository
import ru.quasaris.characternexus.drive.DriveCharacterCodec
import ru.quasaris.characternexus.getAppDataDir
import ru.quasaris.characternexus.model.Character
import ru.quasaris.characternexus.model.EmbeddedDriveLink
import ru.quasaris.characternexus.ioDispatcher
import ru.quasaris.characternexus.platformFileSystem
import ru.quasaris.characternexus.util.generateUuid
import ru.quasaris.characternexus.util.log
import ru.quasaris.characternexus.util.Logger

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
    private val backgroundSyncBridge = createDriveBackgroundSyncBridge()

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

    private val _syncRunState = MutableStateFlow(DriveSyncRunState())
    val syncRunState: StateFlow<DriveSyncRunState> = _syncRunState.asStateFlow()

    private val _autoDownloadMissing = MutableStateFlow(initialStore.autoDownloadMissing)
    val autoDownloadMissing: StateFlow<Boolean> = _autoDownloadMissing.asStateFlow()

    private val _lastAutoSyncAt = MutableStateFlow(0L)
    val lastAutoSyncAt: StateFlow<Long> = _lastAutoSyncAt.asStateFlow()

    private val _remoteImportState = MutableStateFlow(RemoteImportProgressState())
    val remoteImportState: StateFlow<RemoteImportProgressState> = _remoteImportState.asStateFlow()

    private val _duplicatePrompt = MutableStateFlow<DuplicateDownloadPrompt?>(null)
    val duplicatePrompt: StateFlow<DuplicateDownloadPrompt?> = _duplicatePrompt.asStateFlow()

    private val _foreignLinkQueue = MutableStateFlow<List<DriveForeignLinkPrompt>>(emptyList())
    val foreignLinkPrompt: StateFlow<DriveForeignLinkPrompt?> = _foreignLinkQueue
        .map { it.firstOrNull() }
        .stateIn(scope, SharingStarted.Eagerly, null)

    private val _ownSyncPrompt = MutableStateFlow<DriveOwnSyncPrompt?>(null)
    val ownSyncPrompt: StateFlow<DriveOwnSyncPrompt?> = _ownSyncPrompt.asStateFlow()

    private val _actionNotice = MutableStateFlow<String?>(null)
    val actionNotice: StateFlow<String?> = _actionNotice.asStateFlow()
    private var noticeSeq = 0L

    val messages = MutableSharedFlow<String>(extraBufferCapacity = 16)
    val navigateToCharacter = MutableSharedFlow<String>(extraBufferCapacity = 4)

    init {
        scope.launch {
            messages.collect { msg ->
                val seq = ++noticeSeq
                _actionNotice.value = msg
                delay(20_000)
                if (noticeSeq == seq) _actionNotice.value = null
            }
        }

        repository.onLocalCharacterChanged = { char -> onLocalCharacterEdited(char) }
        repository.onLocalCharactersDeleted = { uuids -> onLocalCharactersDeleted(uuids) }
        repository.onCharactersImported = { chars -> onCharactersImported(chars) }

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
        scope.launch {
            _syncRunState.collect { state ->
                runCatching {
                    backgroundSyncBridge.update(
                        DriveSyncProgressSnapshot(
                            isRunning = state.isRunning,
                            label = state.label,
                            progressCurrent = state.progressCurrent,
                            progressTotal = state.progressTotal
                        )
                    )
                }.onFailure { Logger.e("DriveSync", "Ошибка фоновой службы синхронизации: ${it.message}", it) }
            }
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

    suspend fun deleteEverywhere(
        localUuids: List<String>,
        onProgress: (Int, Int, String, String) -> Unit = { _, _, _, _ -> }
    ): Result<Int> = runCatching {
        operationMutex.withLock {
            if (!ensureInteractiveAccountLocked()) throw DriveAuthRequiredException("Войдите в Google Drive")
            if (activeAccountKey == null) activeAccountKey = api.getAccountInfo().key
            val targets = localUuids.distinct()
            var deletedCount = 0
            var errorCount = 0
            targets.forEachIndexed { index, localUuid ->
                val localChar = repository.getFullCharacter(localUuid)
                val link = currentLinks()[localUuid]
                val fileId = link?.fileId ?: localChar?.driveLink?.fileId.orEmpty()
                val canonicalUuid = link?.canonicalCharacterUuid?.takeIf { it.isNotBlank() }
                    ?: localChar?.driveLink?.canonicalUuid?.takeIf { it.isNotBlank() }
                    ?: localChar?.uuid.orEmpty()
                val name = localChar?.name?.ifBlank { "Персонаж" } ?: "Персонаж"
                if (localChar != null) saveBackupLocked(localChar)

                try {
                    recordCloudTombstoneLocked(
                        CloudTombstone(
                            fileId = fileId,
                            canonicalUuid = canonicalUuid,
                            name = name,
                            deletedAt = Clock.System.now().toEpochMilliseconds(),
                            writer = auth.state.value.email ?: "Character Nexus"
                        )
                    )
                } catch (t: Throwable) {
                    if (t is CancellationException) throw t
                    t.log()
                    errorCount++
                    ru.quasaris.characternexus.util.onUiThread {
                        onProgress(index + 1, targets.size, name, "Ошибка записи сигнала удаления для $name: ${t.message}")
                    }
                    return@forEachIndexed
                }

                if (fileId.isNotBlank()) {
                    val rk = link?.resourceKey ?: localChar?.driveLink?.resourceKey
                    try {
                        api.deleteFile(fileId, rk)
                    } catch (t: Throwable) {
                        if (t is CancellationException) throw t
                        if (t !is DriveApiException || t.statusCode != 404) {
                            try {
                                api.trashFile(fileId, rk)
                            } catch (tr: Throwable) {
                                if (tr !is DriveApiException || tr.statusCode != 404) tr.log()
                            }
                        }
                    }
                }

                unlinkLocalStoreOnlyLocked(localUuid, fileId)
                repository.deleteCharacters(listOf(localUuid))
                deletedCount++
                ru.quasaris.characternexus.util.onUiThread {
                    onProgress(index + 1, targets.size, name, "Удалён отовсюду: $name (резервная копия сохранена)")
                }
            }
            runCatching { refreshCatalogLocked(forceRefresh = true) }
            recomputeItems()
            if (errorCount > 0) {
                messages.tryEmit("Удалено отовсюду: $deletedCount из ${targets.size}. Для $errorCount сигнал удаления на Диск не записался.")
            } else {
                messages.tryEmit("Удалено отовсюду персонажей: $deletedCount. На других устройствах они будут удалены при синхронизации.")
            }
            deletedCount
        }
    }.onFailure { t ->
        if (t is CancellationException) throw t
        t.log()
        messages.tryEmit("Не удалось удалить отовсюду: ${t.message ?: "ошибка Диска"}")
    }

    private suspend fun unlinkLocalStoreOnlyLocked(localUuid: String, fileId: String) {
        uploadJobs.remove(localUuid)?.cancel()
        storeMutex.withLock {
            val accountKey = activeAccountKey.orEmpty()
            val dismissed = storeData.dismissedFileIdsByAccount[accountKey].orEmpty() + listOf(fileId).filter { it.isNotBlank() }
            storeData = storeData.copy(
                links = storeData.links - localUuid,
                dismissedFileIdsByAccount = storeData.dismissedFileIdsByAccount + (accountKey to dismissed)
            )
            localStore.save(storeData)
        }
        linkStatuses.remove(localUuid)
        conflictMeta.remove(localUuid)
        _conflicts.value = _conflicts.value.filterNot { it.localUuid == localUuid }
    }

    private suspend fun removeLocalAfterRemoteDeletionLocked(link: DriveCharacterLink, localChar: Character?) {
        val name = localChar?.name?.ifBlank { "Персонаж" } ?: "Персонаж"
        if (localChar != null) saveBackupLocked(localChar)
        unlinkLocalStoreOnlyLocked(link.localUuid, link.fileId)
        repository.deleteCharacters(listOf(link.localUuid))
        recomputeItems()
        messages.tryEmit("Персонаж \"$name\" получил сигнал удаления с Диска и был удалён (копия в drive_sync_backups)")
    }

    private suspend fun applyRemoteDeletionsFromIndexLocked(indexDoc: CloudIndexDocument) {
        val matched = findRemoteDeletedLocalUuids(indexDoc.tombstones, currentLinks())
        if (matched.isEmpty()) return
        for (localUuid in matched) {
            val link = currentLinks()[localUuid] ?: continue
            val localChar = repository.getFullCharacter(localUuid)
            removeLocalAfterRemoteDeletionLocked(link, localChar)
        }
    }

    private suspend fun recordCloudTombstoneLocked(tombstone: CloudTombstone) {
        val accountKey = activeAccountKey ?: throw DriveAuthRequiredException()
        val folderId = findOrCreateFolderLocked(accountKey)
        val existingDoc = readCloudIndexLocked(folderId)
        val cutoff = Clock.System.now().toEpochMilliseconds() - TOMBSTONE_RETENTION_MS
        val kept = existingDoc.tombstones.filter { existing ->
            val sameFile = tombstone.fileId.isNotBlank() && existing.fileId == tombstone.fileId
            val sameFallback = tombstone.fileId.isBlank() && tombstone.canonicalUuid.isNotBlank() && existing.canonicalUuid == tombstone.canonicalUuid
            !sameFile && !sameFallback && existing.deletedAt >= cutoff
        }
        val doc = existingDoc.copy(
            entries = existingDoc.entries.filterNot { tombstone.fileId.isNotBlank() && it.fileId == tombstone.fileId },
            tombstones = (kept + tombstone).sortedBy { it.deletedAt }.takeLast(MAX_TOMBSTONES)
        )
        writeCloudIndexLocked(folderId, doc)
    }

    suspend fun unlinkLocal(localUuid: String) {
        operationMutex.withLock {
            storeMutex.withLock {
                val link = currentLinks()[localUuid]
                val accountKey = activeAccountKey.orEmpty()
                val dismissed = if (link != null) storeData.dismissedFileIdsByAccount[accountKey].orEmpty() + link.fileId else storeData.dismissedFileIdsByAccount[accountKey].orEmpty()
                storeData = storeData.copy(
                    links = storeData.links - localUuid,
                    dismissedFileIdsByAccount = storeData.dismissedFileIdsByAccount + (accountKey to dismissed),
                    keptEmbeddedLinkKeys = storeData.keptEmbeddedLinkKeys.filterNot { it.startsWith("$localUuid|") }.toSet()
                )
                localStore.save(storeData)
            }
            val localChar = repository.getFullCharacter(localUuid)
            if (localChar?.driveLink != null) {
                repository.applyExternalCharacter(localChar.copy(driveLink = null))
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
            val char = repository.getFullCharacter(localUuid)
            if (char != null) {
                considerEmbeddedLink(char)
                checkPendingOwnSyncPrompt(char)
            }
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
            try {
                _syncRunState.value = DriveSyncRunState(isRunning = true, label = "Проверка входа и подключения к Google Диску…")
                if (!ensureInteractiveAccountLocked()) {
                    val text = "Синхронизация не выполнена: вход в Google Drive не подтверждён"
                    _syncRunState.value = DriveSyncRunState(lastFinishedAt = Clock.System.now().toEpochMilliseconds(), lastSummary = text)
                    messages.tryEmit(text)
                    return@withLock
                }
                if (activeAccountKey == null) activeAccountKey = api.getAccountInfo().key
                val summary = syncAllLocked(force = true, interactive = true, trackProgress = true)
                runCatching { refreshCatalogLocked(forceRefresh = true) }
                val text = buildSummaryText(summary)
                _syncRunState.value = DriveSyncRunState(
                    isRunning = false,
                    lastFinishedAt = Clock.System.now().toEpochMilliseconds(),
                    lastSummary = text
                )
                messages.tryEmit(text)
            } catch (ce: CancellationException) {
                _syncRunState.value = DriveSyncRunState(
                    isRunning = false,
                    lastFinishedAt = Clock.System.now().toEpochMilliseconds(),
                    lastSummary = "Синхронизация была прервана"
                )
                Logger.e("DriveSync", "Ручная синхронизация отменена", ce)
                throw ce
            } catch (t: Throwable) {
                t.log("DriveSync", "Сбой ручной синхронизации")
                val text = "Ошибка синхронизации: ${t.message ?: t::class.simpleName}"
                _syncRunState.value = DriveSyncRunState(
                    isRunning = false,
                    lastFinishedAt = Clock.System.now().toEpochMilliseconds(),
                    lastSummary = text
                )
                messages.tryEmit(text)
            } finally {
                if (_syncRunState.value.isRunning) _syncRunState.value = _syncRunState.value.copy(isRunning = false)
            }
        }
    }

    private fun buildSummaryText(summary: SyncBatchSummary): String {
        Logger.i("DriveSync", "Итог синхронизации: total=${summary.total}, up=${summary.uploaded}, down=${summary.downloaded}, conflicts=${summary.conflicts}, errors=${summary.errors} ${summary.errorDetails}")
        if (summary.total == 0) {
            return "Синхронизация выполнена: к этому аккаунту на этом устройстве пока не привязан ни один персонаж. Откройте меню аватара -> \"Поделиться по ссылке\" или вкладку \"Диск\"."
        }
        val base = "Синхронизация завершена. Проверено: ${summary.total}; отправлено на Диск: ${summary.uploaded}; получено с Диска: ${summary.downloaded}; конфликтов: ${summary.conflicts}; ошибок: ${summary.errors}."
        if (summary.errorDetails.isEmpty()) return base
        val shown = summary.errorDetails.take(3).joinToString("; ")
        val more = if (summary.errorDetails.size > 3) " (и ещё ${summary.errorDetails.size - 3})" else ""
        return "$base Причины: $shown$more. Подробности в логе отладки."
    }

    suspend fun syncCharacterNow(localUuid: String) {
        operationMutex.withLock {
            val name = repository.getFullCharacter(localUuid)?.name ?: "Персонаж"
            _syncRunState.value = DriveSyncRunState(isRunning = true, label = "Синхронизация персонажа: $name")
            try {
                val outcome = syncOneLocked(localUuid, force = true, interactive = true, ignoreConflictPrompt = true)
                recomputeItems()
                val text = when (outcome.type) {
                    SyncOneOutcomeType.UPLOADED -> "Персонаж \"$name\" загружен на Диск"
                    SyncOneOutcomeType.DOWNLOADED -> "Персонаж \"$name\" обновлён с Диска"
                    SyncOneOutcomeType.UNCHANGED, SyncOneOutcomeType.SKIPPED -> "Персонаж \"$name\" уже синхронизирован - изменений нет"
                    SyncOneOutcomeType.CONFLICT -> "\"$name\": обнаружен конфликт версий - выберите действие в окне конфликта"
                    SyncOneOutcomeType.ERROR -> "\"$name\": ошибка синхронизации (${outcome.error})"
                }
                _syncRunState.value = DriveSyncRunState(
                    isRunning = false,
                    lastFinishedAt = Clock.System.now().toEpochMilliseconds(),
                    lastSummary = text
                )
                messages.tryEmit(text)
            } catch (ce: CancellationException) {
                _syncRunState.value = DriveSyncRunState(
                    isRunning = false,
                    lastFinishedAt = Clock.System.now().toEpochMilliseconds(),
                    lastSummary = "Синхронизация \"$name\" была прервана"
                )
                Logger.e("DriveSync", "Синхронизация персонажа \"$name\" отменена", ce)
                throw ce
            } catch (t: Throwable) {
                t.log("DriveSync", "Сбой синхронизации персонажа \"$name\"")
                val text = "Ошибка синхронизации \"$name\": ${t.message ?: "неизвестная ошибка"}"
                messages.tryEmit(text)
                _syncRunState.value = DriveSyncRunState(
                    isRunning = false,
                    lastFinishedAt = Clock.System.now().toEpochMilliseconds(),
                    lastSummary = text
                )
            } finally {
                if (_syncRunState.value.isRunning) _syncRunState.value = _syncRunState.value.copy(isRunning = false)
            }
        }
    }

    fun setAutoDownloadMissing(enabled: Boolean) {
        _autoDownloadMissing.value = enabled
        scope.launch {
            storeMutex.withLock {
                storeData = storeData.copy(autoDownloadMissing = enabled)
                localStore.save(storeData)
            }
        }
    }

    suspend fun downloadMissingFromDrive(): Int {
        return operationMutex.withLock {
            var downloaded = 0
            try {
                _syncRunState.value = DriveSyncRunState(isRunning = true, label = "Поиск персонажей на Google Диске...")
                if (!ensureInteractiveAccountLocked()) {
                    val text = "Загрузка не выполнена: вход в Google Drive не подтверждён"
                    _syncRunState.value = DriveSyncRunState(
                        isRunning = false,
                        lastFinishedAt = Clock.System.now().toEpochMilliseconds(),
                        lastSummary = text
                    )
                    messages.tryEmit(text)
                    return@withLock 0
                }
                if (activeAccountKey == null) activeAccountKey = api.getAccountInfo().key
                refreshCatalogLocked(forceRefresh = true)
                val missing = _remoteCatalog.value.filterNot { it.alreadyOnDevice }
                var errors = 0
                val downloadErrors = mutableListOf<String>()
                missing.forEachIndexed { index, entry ->
                    _syncRunState.value = DriveSyncRunState(
                        isRunning = true,
                        label = "Загрузка недостающих ${index + 1} из ${missing.size}: ${entry.name}",
                        progressCurrent = index + 1,
                        progressTotal = missing.size
                    )
                    try {
                        downloadOrLinkSafelyLocked(entry)
                        downloaded++
                    } catch (ce: CancellationException) {
                        throw ce
                    } catch (t: Throwable) {
                        t.log("DriveSync", "Ошибка загрузки с Диска персонажа ${entry.name}")
                        errors++
                        downloadErrors.add("${entry.name}: ${t.message ?: "ошибка"}")
                    }
                }
                runCatching { refreshCatalogLocked(forceRefresh = true) }
                recomputeItems()
                val text = if (missing.isEmpty()) {
                    "Все персонажи с Диска уже есть на этом устройстве"
                } else buildString {
                    append("Загрузка недостающих завершена. Обработано: ${missing.size}, ошибок: $errors")
                    if (downloadErrors.isNotEmpty()) append(". Причины: ${downloadErrors.take(3).joinToString("; ")}")
                }
                _syncRunState.value = DriveSyncRunState(
                    isRunning = false,
                    lastFinishedAt = Clock.System.now().toEpochMilliseconds(),
                    lastSummary = text
                )
                Logger.i("DriveSync", text)
                messages.tryEmit(text)
                downloaded
            } catch (ce: CancellationException) {
                _syncRunState.value = DriveSyncRunState(
                    isRunning = false,
                    lastFinishedAt = Clock.System.now().toEpochMilliseconds(),
                    lastSummary = "Загрузка с Диска была прервана"
                )
                throw ce
            } catch (t: Throwable) {
                t.log("DriveSync", "Сбой загрузки с Диска")
                val text = "Ошибка загрузки с Диска: ${t.message ?: "неизвестная ошибка"}"
                _syncRunState.value = DriveSyncRunState(
                    isRunning = false,
                    lastFinishedAt = Clock.System.now().toEpochMilliseconds(),
                    lastSummary = text
                )
                messages.tryEmit(text)
                downloaded
            } finally {
                if (_syncRunState.value.isRunning) _syncRunState.value = _syncRunState.value.copy(isRunning = false)
            }
        }
    }

    private fun launchUserSync(initialLabel: String, block: suspend () -> Unit) {
        synchronized(this) {
            if (_syncRunState.value.isRunning) return
            _syncRunState.value = DriveSyncRunState(isRunning = true, label = initialLabel)
        }
        scope.launch {
            try {
                block()
            } catch (ce: CancellationException) {
                _syncRunState.value = _syncRunState.value.copy(isRunning = false, lastSummary = "Синхронизация была прервана")
            } catch (t: Throwable) {
                Logger.e("DriveSync", "Необработанная ошибка синхронизации: ${t.message}", t)
                _syncRunState.value = DriveSyncRunState(
                    isRunning = false,
                    lastFinishedAt = Clock.System.now().toEpochMilliseconds(),
                    lastSummary = "Ошибка синхронизации: ${t.message ?: t::class.simpleName}"
                )
            } finally {
                if (_syncRunState.value.isRunning) {
                    _syncRunState.value = _syncRunState.value.copy(isRunning = false)
                }
            }
        }
    }

    fun launchSyncNow() = launchUserSync("Ожидание очереди синхронизации...") { syncNow() }

    fun launchDownloadMissingFromDrive() =
        launchUserSync("Ожидание очереди: загрузка недостающих с Диска...") { downloadMissingFromDrive() }

    fun launchBindAllUnlinkedToDrive() =
        launchUserSync("Ожидание очереди: привязка персонажей к Диску...") { bindAllUnlinkedToDrive() }

    fun launchSyncCharacterNow(localUuid: String) {
        scope.launch {
            runCatching { syncCharacterNow(localUuid) }
                .onFailure { t -> Logger.e("DriveSync", "Ошибка запуска синхронизации персонажа: ${t.message}", t) }
        }
    }

    fun launchRefreshCatalog() {
        scope.launch {
            runCatching { refreshCatalog() }
                .onFailure { t -> Logger.e("DriveSync", "Ошибка обновления каталога Диска: ${t.message}", t) }
        }
    }

    fun launchSignIn() {
        scope.launch {
            runCatching { signIn() }
                .onFailure { t -> Logger.e("DriveSync", "Ошибка входа в Google Drive: ${t.message}", t) }
        }
    }

    fun dismissNotice() {
        noticeSeq++
        _actionNotice.value = null
    }

    fun openLocalCharacter(localUuid: String) {
        scope.launch { navigateToCharacter.emit(localUuid) }
    }

    fun dismissRemoteImportPrompt() {
        if (!_remoteImportState.value.isRunning) _remoteImportPrompt.value = null
    }

    suspend fun downloadSelectedFromCloud(entries: List<DriveCloudCharacterEntry>) {
        operationMutex.withLock {
            if (entries.isEmpty()) return@withLock
            if (!ensureInteractiveAccountLocked()) {
                messages.tryEmit("Загрузка остановлена: не удалось подтвердить вход в Google Drive")
                return@withLock
            }
            _remoteImportState.value = RemoteImportProgressState(true, "Подготовка загрузки…")
            val errors = linkedMapOf<String, String>()
            var succeeded = 0
            try {
                entries.forEachIndexed { index, entry ->
                    _remoteImportState.value = _remoteImportState.value.copy(
                        progressText = "Загрузка ${index + 1} из ${entries.size}: ${entry.name}"
                    )
                    try {
                        downloadOrLinkSafelyLocked(entry)
                        succeeded++
                    } catch (t: CancellationException) {
                        throw t
                    } catch (t: Throwable) {
                        t.log()
                        errors[entry.fileId] = t.message ?: "Неизвестная ошибка"
                    }
                }
                runCatching { refreshCatalogLocked(forceRefresh = true) }
                recomputeItems()
                if (errors.isEmpty()) {
                    _remoteImportPrompt.value = null
                    messages.tryEmit("Загрузка с Диска завершена. Добавлено или привязано персонажей: $succeeded")
                } else {
                    val failedEntries = entries.filter { errors.containsKey(it.fileId) }
                    _remoteImportPrompt.value = _remoteImportPrompt.value?.copy(candidates = failedEntries)
                    _remoteImportState.value = _remoteImportState.value.copy(
                        errors = errors.toMap()
                    )
                    messages.tryEmit("Загружено без ошибок: $succeeded. Ошибок: ${errors.size} (подробности в окне загрузки).")
                }
            } finally {
                _remoteImportState.value = _remoteImportState.value.copy(isRunning = false)
            }
        }
    }

    suspend fun downloadCatalogEntry(entry: DriveCloudCharacterEntry) {
        requestDownloadFromCatalog(entry)
    }

    suspend fun downloadExplicitCopy(entry: DriveCloudCharacterEntry) {
        operationMutex.withLock {
            if (!ensureInteractiveAccountLocked()) {
                messages.tryEmit("Сначала войдите в Google Drive")
                return@withLock
            }
            try {
                downloadFreshEntryLocked(entry)
                runCatching { refreshCatalogLocked(forceRefresh = true) }
                recomputeItems()
                messages.tryEmit("Загружена отдельная копия \"${entry.name}\"")
            } catch (t: Throwable) {
                t.log()
                messages.tryEmit("Ошибка загрузки копии: ${t.message}")
            }
        }
    }

    suspend fun requestDownloadFromCatalog(entry: DriveCloudCharacterEntry) {
        operationMutex.withLock {
            if (!ensureInteractiveAccountLocked()) {
                messages.tryEmit("Сначала войдите в Google Drive")
                return@withLock
            }
            try {
                val alreadyLinkedLocal = currentLinks().entries.firstOrNull { it.value.fileId == entry.fileId }?.key
                    ?.takeIf { repository.getFullCharacterSync(it) != null }
                if (alreadyLinkedLocal != null) {
                    messages.tryEmit("Этот персонаж уже привязан на устройстве - открываю его")
                    navigateToCharacter.emit(alreadyLinkedLocal)
                    return@withLock
                }
                val matches = findMatchingLocalOptions(entry)
                if (matches.isEmpty()) {
                    downloadFreshEntryLocked(entry)
                    runCatching { refreshCatalogLocked(forceRefresh = true) }
                    recomputeItems()
                    messages.tryEmit("Персонаж \"${entry.name}\" загружен с Диска")
                } else {
                    _duplicatePrompt.value = DuplicateDownloadPrompt(entry, matches)
                }
            } catch (t: Throwable) {
                t.log()
                messages.tryEmit("Ошибка загрузки \"${entry.name}\": ${t.message ?: "неизвестная ошибка"}")
            }
        }
    }

    fun dismissDuplicatePrompt() {
        _duplicatePrompt.value = null
    }

    fun onCharactersImported(characters: List<Character>) {
        scope.launch {
            characters.forEach { considerEmbeddedLink(it) }
        }
    }

    fun dismissForeignLinkPrompt() {
        if (_foreignLinkQueue.value.isNotEmpty()) {
            _foreignLinkQueue.value = _foreignLinkQueue.value.drop(1)
        }
    }

    suspend fun keepForeignDriveLink() {
        val prompt = _foreignLinkQueue.value.firstOrNull() ?: return
        _foreignLinkQueue.value = _foreignLinkQueue.value.drop(1)
        val key = embeddedLinkDecisionKey(prompt.localUuid, prompt.link.fileId)
        storeMutex.withLock {
            storeData = storeData.copy(keptEmbeddedLinkKeys = storeData.keptEmbeddedLinkKeys + key)
            localStore.save(storeData)
        }
        operationMutex.withLock {
            try {
                if (auth.state.value.isSignedIn && currentLinks()[prompt.localUuid]?.fileId != prompt.link.fileId) {
                    val fresh = repository.getFullCharacter(prompt.localUuid)
                    if (fresh != null) {
                        attachLocalToEmbeddedFileLocked(fresh, prompt.link, allowInteractivePicker = true)
                        messages.tryEmit("Персонаж \"${prompt.characterName}\" привязан к указанному файлу Google Диска")
                        syncOneLocked(prompt.localUuid, force = false, interactive = true, ignoreConflictPrompt = false)
                    }
                } else if (!auth.state.value.isSignedIn) {
                    messages.tryEmit("Ссылка сохранена. Войдите в Google Диск, чтобы синхронизировать персонажа с этим файлом")
                }
            } catch (t: Throwable) {
                if (t is CancellationException) throw t
                t.log()
                messages.tryEmit("Ссылка сохранена, но подключиться к файлу не удалось: ${t.message}. Повторите синхронизацию позже.")
            }
            recomputeItems()
        }
    }

    suspend fun stripForeignDriveLink() {
        val prompt = _foreignLinkQueue.value.firstOrNull() ?: return
        _foreignLinkQueue.value = _foreignLinkQueue.value.drop(1)
        operationMutex.withLock {
            val key = embeddedLinkDecisionKey(prompt.localUuid, prompt.link.fileId)
            storeMutex.withLock {
                val activeKey = activeAccountKey.orEmpty()
                val existingLink = storeData.links[prompt.localUuid]
                val updatedLinks = if (existingLink != null && existingLink.fileId == prompt.link.fileId && existingLink.accountKey == activeKey) {
                    storeData.links - prompt.localUuid
                } else {
                    storeData.links
                }
                val dismissed = storeData.dismissedFileIdsByAccount[activeKey].orEmpty() + prompt.link.fileId
                storeData = storeData.copy(
                    links = updatedLinks,
                    dismissedFileIdsByAccount = storeData.dismissedFileIdsByAccount + (activeKey to dismissed),
                    keptEmbeddedLinkKeys = storeData.keptEmbeddedLinkKeys - key,
                    pendingOwnSyncPromptUuids = storeData.pendingOwnSyncPromptUuids + prompt.localUuid
                )
                localStore.save(storeData)
            }
            val fresh = repository.getFullCharacter(prompt.localUuid)
            val embedded = fresh?.driveLink
            if (fresh != null && embedded != null && embedded.fileId == prompt.link.fileId) {
                repository.applyExternalCharacter(fresh.copy(driveLink = null))
            }
            linkStatuses.remove(prompt.localUuid)
            _conflicts.value = _conflicts.value.filterNot { it.localUuid == prompt.localUuid }
            conflictMeta.remove(prompt.localUuid)
            recomputeItems()
            messages.tryEmit("Ссылка на чужой Диск удалена. При следующем открытии предложим сохранить персонажа на ваш Диск.")
        }
    }

    fun dismissOwnSyncPrompt() {
        _ownSyncPrompt.value = null
    }

    suspend fun confirmOwnDriveSync(localUuid: String) {
        if (_ownSyncPrompt.value?.localUuid == localUuid) _ownSyncPrompt.value = null
        storeMutex.withLock {
            if (localUuid in storeData.pendingOwnSyncPromptUuids) {
                storeData = storeData.copy(pendingOwnSyncPromptUuids = storeData.pendingOwnSyncPromptUuids - localUuid)
                localStore.save(storeData)
            }
        }
        saveToDrive(localUuid)
    }

    suspend fun bindAllUnlinkedToDrive() {
        operationMutex.withLock {
            try {
                if (!ensureInteractiveAccountLocked()) return@withLock
                val targets = repository.charactersSummaryState.value.filter { summary ->
                    currentLinks()[summary.uuid] == null
                }
                if (targets.isEmpty()) {
                    val text = "Все персонажи уже привязаны к вашему Google Диску"
                    _syncRunState.value = DriveSyncRunState(
                        isRunning = false,
                        lastFinishedAt = Clock.System.now().toEpochMilliseconds(),
                        lastSummary = text
                    )
                    messages.tryEmit(text)
                    return@withLock
                }
                var linked = 0
                var errors = 0
                _syncRunState.value = DriveSyncRunState(isRunning = true, label = "Привязка к Диску 0 из ${targets.size}…")
                targets.forEachIndexed { index, summary ->
                    _syncRunState.value = DriveSyncRunState(
                        isRunning = true,
                        label = "Привязка ${index + 1} из ${targets.size}: ${summary.name}",
                        progressCurrent = index + 1,
                        progressTotal = targets.size
                    )
                    val created = runCatching {
                        createNewDriveFileLocked(
                            localUuid = summary.uuid,
                            visibility = getPreferredVisibility(summary.uuid),
                            canonicalUuid = summary.uuid
                        )
                    }.getOrElse { t ->
                        if (t is CancellationException) throw t
                        t.log()
                        null
                    }
                    if (created != null) linked++ else errors++
                }
                runCatching { refreshCatalogLocked(forceRefresh = true) }
                recomputeItems()
                val text = buildString {
                    append("Привязка к вашему Диску завершена. Привязано: $linked из ${targets.size}")
                    if (errors > 0) append(", ошибок: $errors")
                }
                _syncRunState.value = DriveSyncRunState(
                    isRunning = false,
                    lastFinishedAt = Clock.System.now().toEpochMilliseconds(),
                    lastSummary = text
                )
                messages.tryEmit(text)
            } catch (t: Throwable) {
                if (t is CancellationException) throw t
                t.log()
                messages.tryEmit("Ошибка привязки к Диску: ${t.message}")
            } finally {
                if (_syncRunState.value.isRunning) _syncRunState.value = _syncRunState.value.copy(isRunning = false)
            }
        }
    }

    suspend fun resolveDuplicateDownload(action: DuplicateDownloadAction, selectedLocalUuid: String?) {
        val prompt = _duplicatePrompt.value ?: return
        _duplicatePrompt.value = null
        operationMutex.withLock {
            if (!ensureInteractiveAccountLocked()) {
                messages.tryEmit("Действие отменено: вход в Google Drive не выполнен")
                return@withLock
            }
            try {
                val localUuid = selectedLocalUuid ?: prompt.matches.firstOrNull()?.uuid
                when (action) {
                    DuplicateDownloadAction.DOWNLOAD_COPY -> {
                        downloadFreshEntryLocked(prompt.entry)
                        messages.tryEmit("Загружена отдельная копия \"${prompt.entry.name}\"")
                    }
                    DuplicateDownloadAction.LINK_EXISTING -> {
                        if (localUuid == null) throw IllegalStateException("Не выбран локальный персонаж")
                        linkExistingToCloudLocked(localUuid, prompt.entry)
                    }
                    DuplicateDownloadAction.REPLACE_LOCAL -> {
                        if (localUuid == null) throw IllegalStateException("Не выбран локальный персонаж")
                        replaceLocalWithRemoteLocked(localUuid, prompt.entry)
                        messages.tryEmit("Локальный персонаж заменён версией с Диска (резервная копия прежней версии сохранена)")
                    }
                }
                runCatching { refreshCatalogLocked(forceRefresh = true) }
                recomputeItems()
            } catch (t: Throwable) {
                t.log()
                messages.tryEmit("Не удалось выполнить выбранное действие: ${t.message}")
            }
        }
    }

    suspend fun createOrEnableShareLink(localUuid: String): Result<String> = runCatching {
        operationMutex.withLock {
            if (!ensureInteractiveAccountLocked()) throw DriveAuthRequiredException("Не удалось подтвердить вход в Google Drive")
            val existing = currentLinks()[localUuid]
            val link = if (existing == null) {
                createNewDriveFileLocked(localUuid, CharacterDriveVisibility.LINK_PUBLIC)
                    ?: throw IllegalStateException("Не удалось создать файл на Диске")
            } else {
                if (existing.visibility != CharacterDriveVisibility.LINK_PUBLIC) {
                    setLinkVisibilityLocked(existing, CharacterDriveVisibility.LINK_PUBLIC)
                }
                currentLinks()[localUuid] ?: throw IllegalStateException("Привязка к Диску потеряна")
            }
            val freshMeta = api.getFile(link.fileId, link.resourceKey)
            val resourceKey = freshMeta.resourceKey ?: link.resourceKey
            if (resourceKey != link.resourceKey) {
                updateLink(link.copy(resourceKey = resourceKey))
            }
            val name = repository.getFullCharacter(localUuid)?.name
            val url = DriveLinks.webShareUrl(DriveShareTarget(link.fileId, resourceKey, name))
            messages.tryEmit("Ссылка на персонажа скопирована в буфер обмена")
            url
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

    suspend fun resolveConflict(
        localUuid: String,
        choice: DriveConflictChoice,
        onProgress: (String) -> Unit = {}
    ): Result<Unit> {
        onProgress("Ожидание очереди синхронизации...")
        val result = operationMutex.withLock {
            resolveConflictLocked(localUuid, choice, onProgress = onProgress)
        }
        result.onSuccess {
            messages.tryEmit(conflictSuccessMessage(choice))
        }.onFailure {
            it.log()
            messages.tryEmit("Не удалось разрешить конфликт: ${it.message ?: "ошибка Диска"}")
        }
        return result
    }

    suspend fun resolveConflictsBatch(
        localUuids: List<String>,
        choice: DriveConflictChoice,
        onProgress: (completed: Int, total: Int, stage: String) -> Unit = { _, _, _ -> }
    ): DriveConflictBatchSummary {
        val targets = localUuids.distinct()
        if (targets.isEmpty()) return DriveConflictBatchSummary(0, 0)
        onProgress(0, targets.size, "Ожидание очереди синхронизации...")
        return operationMutex.withLock {
            val ready = try {
                onProgress(0, targets.size, "Проверка подключения к Google Диску...")
                ensureInteractiveAccountLocked()
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                t.log()
                false
            }
            if (!ready) {
                val message = "Вход в Google Диск не подтверждён"
                messages.tryEmit("Не удалось применить ко всем конфликтам: $message")
                val errors = targets.map { uuid ->
                    val itemName = _conflicts.value.firstOrNull { it.localUuid == uuid }?.characterName ?: "Персонаж"
                    "$itemName: $message"
                }
                return@withLock DriveConflictBatchSummary(targets.size, 0, errors)
            }

            var resolved = 0
            val errors = mutableListOf<String>()
            targets.forEachIndexed { index, uuid ->
                val itemName = _conflicts.value.firstOrNull { it.localUuid == uuid }?.characterName
                    ?: repository.getFullCharacter(uuid)?.name?.ifBlank { null }
                    ?: "Персонаж"
                val result = resolveConflictLocked(uuid, choice, accountChecked = true) { stage ->
                    onProgress(index, targets.size, "Конфликт ${index + 1} из ${targets.size} ($itemName): $stage")
                }
                result.onSuccess {
                    resolved++
                    onProgress(index + 1, targets.size, "Готово ${index + 1} из ${targets.size}: $itemName")
                }.onFailure { error ->
                    error.log()
                    errors.add("$itemName: ${error.message ?: "ошибка"}")
                    onProgress(index + 1, targets.size, "Ошибка на ${index + 1} из ${targets.size}: $itemName")
                }
            }
            messages.tryEmit(
                if (errors.isEmpty()) "Вариант применён ко всем конфликтам ($resolved из ${targets.size})"
                else "Конфликты: применено $resolved из ${targets.size}, ошибок: ${errors.size}"
            )
            DriveConflictBatchSummary(targets.size, resolved, errors)
        }
    }

    private fun conflictSuccessMessage(choice: DriveConflictChoice): String = when (choice) {
        DriveConflictChoice.KEEP_LOCAL -> "Ваша версия загружена на Диск"
        DriveConflictChoice.KEEP_REMOTE -> "Загружена версия с Диска (прежняя сохранена в локальных резервах)"
        DriveConflictChoice.SAVE_BOTH -> "Ваша версия сохранена отдельным персонажем (и в приватном файле на Диске)"
    }

    private suspend fun resolveConflictLocked(
        localUuid: String,
        choice: DriveConflictChoice,
        accountChecked: Boolean = false,
        onProgress: (String) -> Unit
    ): Result<Unit> {
        return try {
            if (!accountChecked) {
                onProgress("Проверка подключения к Google Диску...")
                if (!ensureInteractiveAccountLocked()) {
                    throw DriveAuthRequiredException("Вход в Google Диск не подтверждён")
                }
            }
            val link = currentLinks()[localUuid]
                ?: throw IllegalStateException("Привязка персонажа к файлу на Диске не найдена")
            val localBefore = repository.getFullCharacter(localUuid)
                ?: throw IllegalStateException("Локальный персонаж не найден")

            onProgress("Сохранение локальной резервной копии (.cb)...")
            saveBackupLocked(localBefore)

            when (choice) {
                DriveConflictChoice.KEEP_LOCAL -> {
                    onProgress("Отправка вашей версии на Диск...")
                    val meta = api.getFile(link.fileId, link.resourceKey)
                    val (bytes, hash) = DriveCharacterCodec.encodeBundle(
                        localBefore,
                        link.canonicalCharacterUuid,
                        repository.localFolderPath(localUuid),
                        repository.localOrderInFolder(localUuid)
                    )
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
                    onProgress("Загрузка версии с Диска и обновление персонажа...")
                    applyRemoteFileToLocalLocked(link, api.getFile(link.fileId, link.resourceKey))
                }
                DriveConflictChoice.SAVE_BOTH -> {
                    onProgress("Сохранение вашей версии отдельным персонажем...")
                    val newUuid = generateUuid()
                    val copyImageId = generateUuid()
                    val (portrait, original) = DriveCharacterCodec.localPortraitBytes(localBefore)
                    val copyChar = localBefore.copy(
                        uuid = newUuid,
                        id = kotlin.random.Random.nextInt(1, Int.MAX_VALUE),
                        name = "${localBefore.name.ifBlank { "Персонаж" }} (моя версия)",
                        imageData = if (portrait != null || original != null) copyImageId else null,
                        folderUuid = localBefore.folderUuid,
                        driveLink = null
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
                    onProgress("Загрузка версии с Диска в исходного персонажа...")
                    applyRemoteFileToLocalLocked(link, api.getFile(link.fileId, link.resourceKey))
                }
            }
            onProgress("Обновление статуса синхронизации...")
            conflictMeta.remove(localUuid)
            _conflicts.value = _conflicts.value.filterNot { it.localUuid == localUuid }
            linkStatuses.remove(localUuid)
            recomputeItems()
            Result.success(Unit)
        } catch (t: Throwable) {
            if (t is CancellationException) throw t
            Result.failure(t)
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
        val (bytes, hash) = DriveCharacterCodec.encodeBundle(
            char.copy(driveLink = null),
            effectiveCanonical,
            repository.localFolderPath(localUuid),
            repository.localOrderInFolder(localUuid)
        )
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
            storeData = storeData.copy(
                links = storeData.links + (localUuid to link),
                keptEmbeddedLinkKeys = storeData.keptEmbeddedLinkKeys.filterNot { it.startsWith("$localUuid|") }.toSet(),
                pendingOwnSyncPromptUuids = storeData.pendingOwnSyncPromptUuids - localUuid
            )
            localStore.save(storeData)
        }
        if (_ownSyncPrompt.value?.localUuid == localUuid) _ownSyncPrompt.value = null
        linkStatuses[localUuid] = SyncItemStatus(webViewLink = createdMeta.webViewLink)
        syncEmbeddedLinkToCharacter(link)
        val latestLocal = repository.getFullCharacter(localUuid)
        if (latestLocal != null) {
            val (p, o) = DriveCharacterCodec.localPortraitBytes(latestLocal)
            if (DriveCharacterCodec.contentHash(latestLocal, p, repository.localFolderPath(localUuid)) != hash) {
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
            val info = runCatching { api.getAccountInfo() }.getOrNull()
            if (activeAccountKey == null && info != null) activeAccountKey = info.key
            runCatching { restoreEmbeddedLinksAfterSignInLocked() }
                .onFailure { if (it is CancellationException) throw it else it.log() }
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
            fromFolder.filterNot { it.trashed }.forEach { combined[it.id] = it }
            runCatching { applyRemoteDeletionsFromIndexLocked(indexDoc) }.onFailure {
                if (it is CancellationException) throw it
                it.log()
            }
            indexDoc.tombstones.mapNotNull { it.fileId.takeIf(String::isNotBlank) }.forEach { combined.remove(it) }

            val extraEntries = indexDoc.entries.filter { it.fileId !in combined }.take(100)
            for (entry in extraEntries) {
                try {
                    combined[entry.fileId] = api.getFile(entry.fileId, entry.resourceKey)
                } catch (_: Throwable) {
                }
            }

            if (promptForMissing) {
                autoLinkIdenticalLocalsLocked(combined.values.toList())
            }
            val currentLinks = currentLinks()
            val summaries = repository.charactersSummaryState.value
            val localIds = summaries.map { it.uuid }.toSet()
            val catalog = combined.values.map { meta ->
                val linkedLocal = currentLinks.entries.firstOrNull { it.value.fileId == meta.id }?.key
                val canonical = meta.canonicalUuid.orEmpty()
                val onDevice = (linkedLocal != null && linkedLocal in localIds) ||
                    (canonical.isNotBlank() && canonical in localIds)
                val cleanName = meta.name.substringBeforeLast('.')
                val nameMatchCount = if (!onDevice) findMatchingLocalUuidsForName(cleanName, canonical, currentLinks.keys).size else 0
                DriveCloudCharacterEntry(
                    fileId = meta.id,
                    resourceKey = meta.resourceKey,
                    name = cleanName,
                    canonicalUuid = canonical,
                    modifiedTime = meta.modifiedTime,
                    updatedAt = meta.properties[PROP_UPDATED_AT]?.toLongOrNull() ?: 0L,
                    writerLabel = meta.properties[PROP_WRITER].orEmpty(),
                    isOwner = meta.isOwner,
                    alreadyOnDevice = onDevice,
                    matchingLocalCount = nameMatchCount,
                    localUuidOnDevice = linkedLocal ?: canonical.takeIf { it.isNotBlank() && it in localIds }
                )
            }.sortedByDescending { it.updatedAt }

            _remoteCatalog.value = catalog
            var updatedCatalog = catalog
            if (storeData.autoDownloadMissing) {
                val dismissed = storeData.dismissedFileIdsByAccount[accountKey].orEmpty()
                val autoMissing = catalog.filter { !it.alreadyOnDevice && it.fileId !in dismissed }
                if (autoMissing.isNotEmpty()) {
                    val loadedByFileId = mutableMapOf<String, String>()
                    autoMissing.forEach { entry ->
                        try {
                            val localId = downloadOrLinkSafelyLocked(entry)
                            if (localId != null) loadedByFileId[entry.fileId] = localId
                        } catch (t: Throwable) {
                            if (t is CancellationException) throw t
                            t.log()
                        }
                    }
                    updatedCatalog = catalog.map { e ->
                        loadedByFileId[e.fileId]?.let { localId ->
                            e.copy(alreadyOnDevice = true, localUuidOnDevice = localId)
                        } ?: e
                    }
                    _remoteCatalog.value = updatedCatalog
                }
            }
            if (promptForMissing) {
                val dismissed = storeData.dismissedFileIdsByAccount[accountKey].orEmpty()
                val missing = updatedCatalog.filterNot { it.alreadyOnDevice || it.fileId in dismissed }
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
            val doc = existingDoc.copy(entries = merged.takeLast(500))
            writeCloudIndexLocked(folderId, doc)
        } catch (t: Throwable) {
            t.log()
        }
    }

    private suspend fun writeCloudIndexLocked(folderId: String, doc: CloudIndexDocument) {
        val accountKey = activeAccountKey.orEmpty()
        val indexMeta = api.findIndexFile(folderId)
        if (indexMeta != null) {
            indexFileIdByAccount[accountKey] = indexMeta.id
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
    }

    private fun findMatchingLocalUuids(entry: DriveCloudCharacterEntry): List<String> =
        findMatchingLocalUuidsForName(entry.name, entry.canonicalUuid, currentLinks().keys)

    private fun findMatchingLocalUuidsForName(
        name: String,
        canonicalUuid: String,
        linkedLocalUuids: Set<String>
    ): List<String> {
        val cleanTarget = name.trim()
        if (cleanTarget.isEmpty()) return emptyList()
        val summaries = repository.charactersSummaryState.value
        val byCanonical = summaries.filter { canonicalUuid.isNotBlank() && it.uuid == canonicalUuid && it.uuid !in linkedLocalUuids }.map { it.uuid }
        val byName = summaries.filter { it.uuid !in linkedLocalUuids && it.name.trim().equals(cleanTarget, ignoreCase = true) }.map { it.uuid }
        return (byCanonical + byName).distinct()
    }

    private fun findMatchingLocalOptions(entry: DriveCloudCharacterEntry): List<LocalCharacterMatchOption> {
        val ids = findMatchingLocalUuids(entry)
        return ids.mapNotNull { id ->
            repository.charactersSummaryState.value.find { it.uuid == id }?.let { s ->
                LocalCharacterMatchOption(
                    uuid = s.uuid,
                    title = s.name.ifBlank { "Безымянный" },
                    subtitle = listOf(s.characterClass, "Ур. ${s.level}").filter { it.isNotBlank() }.joinToString(" • ")
                )
            }
        }
    }

    private suspend fun writeLinkLocked(link: DriveCharacterLink, clearDismissed: Boolean = true) {
        storeMutex.withLock {
            val key = activeAccountKey.orEmpty()
            val dismissed = if (clearDismissed) storeData.dismissedFileIdsByAccount[key].orEmpty() - link.fileId else storeData.dismissedFileIdsByAccount[key].orEmpty()
            storeData = storeData.copy(
                links = storeData.links + (link.localUuid to link),
                dismissedFileIdsByAccount = storeData.dismissedFileIdsByAccount + (key to dismissed)
            )
            localStore.save(storeData)
        }
        linkStatuses[link.localUuid] = SyncItemStatus()
        syncEmbeddedLinkToCharacter(link)
        recomputeItems()
    }

    private fun importedLink(
        localUuid: String,
        meta: DriveRemoteFile,
        resourceKey: String?,
        canonicalUuid: String,
        hash: String,
        isDirty: Boolean = false
    ): DriveCharacterLink {
        val now = Clock.System.now().toEpochMilliseconds()
        return DriveCharacterLink(
            localUuid = localUuid,
            accountKey = activeAccountKey.orEmpty(),
            fileId = meta.id,
            resourceKey = resourceKey,
            canonicalCharacterUuid = canonicalUuid,
            visibility = if (meta.isPublicLink) CharacterDriveVisibility.LINK_PUBLIC else CharacterDriveVisibility.PRIVATE,
            lastSyncedContentHash = hash,
            lastSyncedVersion = meta.version,
            lastSyncedModifiedTime = meta.modifiedTime,
            lastUploadedAt = now,
            lastSyncedAt = now,
            localUpdatedAt = now,
            isDirty = isDirty,
            canShare = meta.canShare,
            isOwner = meta.isOwner
        )
    }

    private suspend fun downloadFreshEntryLocked(entry: DriveCloudCharacterEntry): String {
        val meta = api.getFile(entry.fileId, entry.resourceKey)
        val resourceKey = meta.resourceKey ?: entry.resourceKey
        val bytes = api.downloadFile(entry.fileId, resourceKey)
        val decoded = DriveCharacterCodec.decodeBundle(bytes, entry.canonicalUuid.ifBlank { null })
            ?: throw IllegalStateException("Файл на Диске не содержит персонажа Character Nexus")
        val localUuid = decoded.character.uuid
        val savedChar = DriveCharacterCodec.saveDecodedImages(localUuid, decoded).copy(folderUuid = null)
        repository.applyExternalCharacter(
            savedChar,
            folderPath = decoded.placement?.folderPath,
            orderInFolder = decoded.placement?.orderInFolder ?: -1
        )
        val link = importedLink(
            localUuid, meta, resourceKey, decoded.canonicalUuid,
            meta.contentHash ?: decoded.computedHash
        )
        writeLinkLocked(link)
        linkStatuses[localUuid] = SyncItemStatus(webViewLink = meta.webViewLink)
        mergeCloudIndexEntryLocked(CloudIndexEntry(entry.fileId, resourceKey, link.canonicalCharacterUuid, savedChar.name))
        return localUuid
    }

    private suspend fun replaceLocalWithRemoteLocked(localUuid: String, entry: DriveCloudCharacterEntry) {
        val localBefore = repository.getFullCharacter(localUuid) ?: throw IllegalStateException("Локальный персонаж не найден")
        saveBackupLocked(localBefore)
        val meta = api.getFile(entry.fileId, entry.resourceKey)
        val resourceKey = meta.resourceKey ?: entry.resourceKey
        val bytes = api.downloadFile(entry.fileId, resourceKey)
        val decoded = DriveCharacterCodec.decodeBundle(bytes, entry.canonicalUuid.ifBlank { null })
            ?: throw IllegalStateException("Файл на Диске не содержит персонажа Character Nexus")
        val withImages = DriveCharacterCodec.saveDecodedImages(localUuid, decoded, localBefore.imageData)
        val saved = withImages.copy(
            uuid = localUuid,
            id = localBefore.id,
            folderUuid = localBefore.folderUuid
        )
        repository.applyExternalCharacter(saved)
        val link = importedLink(localUuid, meta, resourceKey, decoded.canonicalUuid, meta.contentHash ?: decoded.computedHash)
        writeLinkLocked(link)
        linkStatuses[localUuid] = SyncItemStatus(webViewLink = meta.webViewLink)
        mergeCloudIndexEntryLocked(CloudIndexEntry(entry.fileId, resourceKey, link.canonicalCharacterUuid, saved.name))
    }

    private suspend fun linkExistingToCloudLocked(localUuid: String, entry: DriveCloudCharacterEntry) {
        val localBefore = repository.getFullCharacter(localUuid) ?: throw IllegalStateException("Локальный персонаж не найден")
        val meta = api.getFile(entry.fileId, entry.resourceKey)
        val resourceKey = meta.resourceKey ?: entry.resourceKey
        val bytes = api.downloadFile(entry.fileId, resourceKey)
        val decoded = DriveCharacterCodec.decodeBundle(bytes, entry.canonicalUuid.ifBlank { null })
            ?: throw IllegalStateException("Файл на Диске не содержит персонажа Character Nexus")
        val (p, o) = DriveCharacterCodec.localPortraitBytes(localBefore)
        val localHash = DriveCharacterCodec.contentHash(localBefore, p, repository.localFolderPath(localUuid))
        val remoteHash = meta.contentHash ?: decoded.computedHash
        val sameContent = localHash == remoteHash
        val link = importedLink(
            localUuid, meta, resourceKey, decoded.canonicalUuid, remoteHash,
            isDirty = !sameContent
        )
        writeLinkLocked(link)
        linkStatuses[localUuid] = SyncItemStatus(webViewLink = meta.webViewLink)
        mergeCloudIndexEntryLocked(CloudIndexEntry(entry.fileId, resourceKey, link.canonicalCharacterUuid, localBefore.name))
        if (sameContent) {
            messages.tryEmit("Существующий локальный персонаж \"${localBefore.name}\" совпадает с версией на Диске и привязан без создания дубликата")
        } else {
            addConflictLocked(localUuid, localBefore, meta)
            messages.tryEmit("\"${localBefore.name}\" уже есть на устройстве, но версии различаются - выберите вариант в окне конфликта (без создания дубликата)")
        }
    }

    private suspend fun downloadOrLinkSafelyLocked(entry: DriveCloudCharacterEntry): String? {
        val alreadyLinkedLocal = currentLinks().entries.firstOrNull { it.value.fileId == entry.fileId }?.key
            ?.takeIf { repository.getFullCharacterSync(it) != null }
        if (alreadyLinkedLocal != null) {
            syncOneLocked(alreadyLinkedLocal, force = false, interactive = false, ignoreConflictPrompt = false)
            return alreadyLinkedLocal
        }
        val matching = findMatchingLocalUuids(entry).firstOrNull()
        return if (matching != null) {
            linkExistingToCloudLocked(matching, entry)
            matching
        } else {
            downloadFreshEntryLocked(entry)
        }
    }

    private suspend fun autoLinkIdenticalLocalsLocked(metas: List<DriveRemoteFile>) {
        val linkedFileIds = currentLinks().values.map { it.fileId }.toMutableSet()
        val linkedLocalUuids = currentLinks().keys.toMutableSet()
        val hashCache = mutableMapOf<String, String>()
        for (meta in metas) {
            val metaHash = meta.contentHash
            if (meta.id in linkedFileIds || metaHash == null) continue
            val cleanName = meta.name.substringBeforeLast('.')
            val candidates = findMatchingLocalUuidsForName(cleanName, meta.canonicalUuid.orEmpty(), linkedLocalUuids)
            for (candidate in candidates.take(3)) {
                val localChar = repository.getFullCharacter(candidate) ?: continue
                val localHash = hashCache[candidate] ?: run {
                    val (p, o) = DriveCharacterCodec.localPortraitBytes(localChar)
                    DriveCharacterCodec.contentHash(localChar, p, repository.localFolderPath(candidate)).also { hashCache[candidate] = it }
                }
                if (localHash == metaHash) {
                    val canonical = meta.canonicalUuid ?: candidate
                    writeLinkLocked(importedLink(candidate, meta, meta.resourceKey, canonical, metaHash))
                    linkedFileIds += meta.id
                    linkedLocalUuids += candidate
                    break
                }
            }
        }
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
        repository.applyExternalCharacter(
            saved,
            folderPath = decoded.placement?.folderPath,
            orderInFolder = decoded.placement?.orderInFolder ?: -1
        )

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
        writeLinkLocked(link)
        linkStatuses[localUuid] = SyncItemStatus(webViewLink = resolvedMeta.webViewLink)
        mergeCloudIndexEntryLocked(CloudIndexEntry(resolvedMeta.id, effectiveResourceKey, link.canonicalCharacterUuid, saved.name))
        return localUuid
    }

    private suspend fun considerEmbeddedLink(char: Character) {
        val embedded = char.driveLink
        val key = if (embedded != null) embeddedLinkDecisionKey(char.uuid, embedded.fileId) else ""
        val signedIn = auth.state.value.isSignedIn && activeAccountKey != null
        val action = decideEmbeddedDriveLinkAction(
            embeddedFileId = embedded?.fileId,
            localLinkedFileId = currentLinks()[char.uuid]?.fileId,
            isSignedIn = signedIn,
            activeAccountKey = activeAccountKey,
            embeddedAccountKey = embedded?.accountKey.orEmpty(),
            isKeptDecision = key in storeData.keptEmbeddedLinkKeys
        )
        when (action) {
            EmbeddedDriveLinkAction.NONE -> Unit
            EmbeddedDriveLinkAction.AUTO_ATTACH -> {
                if (embedded == null) return
                operationMutex.withLock {
                    if (currentLinks()[char.uuid] == null && auth.state.value.isSignedIn) {
                        runCatching { attachLocalToEmbeddedFileLocked(char, embedded, allowInteractivePicker = false) }
                            .onFailure { t ->
                                if (t is CancellationException) throw t
                                t.log()
                            }
                    }
                }
            }
            EmbeddedDriveLinkAction.PROMPT_FOREIGN -> {
                if (embedded == null) return
                if (_foreignLinkQueue.value.none { it.localUuid == char.uuid && it.link.fileId == embedded.fileId }) {
                    _foreignLinkQueue.value = _foreignLinkQueue.value + DriveForeignLinkPrompt(
                        localUuid = char.uuid,
                        characterName = char.name.ifBlank { "Персонаж" },
                        link = embedded,
                        currentEmail = auth.state.value.email
                    )
                }
            }
        }
    }

    private suspend fun checkPendingOwnSyncPrompt(char: Character) {
        if (char.driveLink != null) return
        if (currentLinks()[char.uuid] != null) return
        if (char.uuid !in storeData.pendingOwnSyncPromptUuids) return
        if (_ownSyncPrompt.value?.localUuid == char.uuid) return
        storeMutex.withLock {
            storeData = storeData.copy(
                pendingOwnSyncPromptUuids = storeData.pendingOwnSyncPromptUuids - char.uuid
            )
            localStore.save(storeData)
        }
        _ownSyncPrompt.value = DriveOwnSyncPrompt(
            localUuid = char.uuid,
            characterName = char.name.ifBlank { "Персонаж" }
        )
    }

    private suspend fun restoreEmbeddedLinksAfterSignInLocked() {
        if (activeAccountKey == null || !auth.state.value.isSignedIn) return
        val summaries = repository.charactersSummaryState.value
        for (summary in summaries) {
            if (currentLinks()[summary.uuid] != null) continue
            val char = repository.getFullCharacter(summary.uuid) ?: continue
            val embedded = char.driveLink ?: continue
            val action = decideEmbeddedDriveLinkAction(
                embeddedFileId = embedded.fileId,
                localLinkedFileId = null,
                isSignedIn = true,
                activeAccountKey = activeAccountKey,
                embeddedAccountKey = embedded.accountKey,
                isKeptDecision = embeddedLinkDecisionKey(char.uuid, embedded.fileId) in storeData.keptEmbeddedLinkKeys
            )
            if (action == EmbeddedDriveLinkAction.AUTO_ATTACH) {
                runCatching { attachLocalToEmbeddedFileLocked(char, embedded, allowInteractivePicker = false) }
                    .onFailure {
                        if (it is CancellationException) throw it
                        it.log()
                    }
            }
        }
    }

    private suspend fun attachLocalToEmbeddedFileLocked(
        char: Character,
        embedded: EmbeddedDriveLink,
        allowInteractivePicker: Boolean
    ) {
        val localUuid = char.uuid
        var meta: DriveRemoteFile? = try {
            api.getFile(embedded.fileId, embedded.resourceKey)
        } catch (t: Throwable) {
            if (t is DriveApiException && (t.statusCode == 403 || t.statusCode == 404)) null else throw t
        }
        if (meta == null) {
            if (!allowInteractivePicker) throw DriveAuthRequiredException("Файл недоступен текущему аккаунту без подтверждения доступа")
            val picked = auth.acquireFileAccessToken(embedded.fileId)
            if (picked == null) throw IllegalStateException("Доступ к файлу через Google Picker не подтверждён")
            meta = api.getFile(embedded.fileId, embedded.resourceKey)
        }
        val resolvedMeta = meta
        if (!resolvedMeta.canEdit) throw IllegalStateException("У вас только право на чтение этого файла")
        val resourceKey = resolvedMeta.resourceKey ?: embedded.resourceKey
        val remoteHash = resolvedMeta.contentHash ?: run {
            val remoteBytes = api.downloadFile(resolvedMeta.id, resourceKey)
            DriveCharacterCodec.decodeBundle(remoteBytes, embedded.canonicalUuid.ifBlank { null })?.computedHash
        }
        val (p, o) = DriveCharacterCodec.localPortraitBytes(char)
        val localHash = DriveCharacterCodec.contentHash(char, p, repository.localFolderPath(char.uuid))
        val now = Clock.System.now().toEpochMilliseconds()
        val canonical = resolvedMeta.canonicalUuid?.takeIf { it.isNotBlank() }
            ?: embedded.canonicalUuid.takeIf { it.isNotBlank() }
            ?: localUuid
        val differs = remoteHash != null && localHash != remoteHash
        val link = DriveCharacterLink(
            localUuid = localUuid,
            accountKey = activeAccountKey.orEmpty(),
            fileId = resolvedMeta.id,
            resourceKey = resourceKey,
            canonicalCharacterUuid = canonical,
            visibility = if (resolvedMeta.isPublicLink) CharacterDriveVisibility.LINK_PUBLIC else CharacterDriveVisibility.PRIVATE,
            lastSyncedContentHash = remoteHash ?: localHash,
            lastSyncedVersion = resolvedMeta.version,
            lastSyncedModifiedTime = resolvedMeta.modifiedTime,
            lastUploadedAt = 0L,
            lastSyncedAt = now,
            localUpdatedAt = now,
            isDirty = differs,
            canShare = resolvedMeta.canShare,
            isOwner = resolvedMeta.isOwner
        )
        writeLinkLocked(link)
        linkStatuses[localUuid] = SyncItemStatus(
            webViewLink = resolvedMeta.webViewLink,
            statusOverride = if (differs) "Конфликт версий" else null
        )
        mergeCloudIndexEntryLocked(CloudIndexEntry(resolvedMeta.id, resourceKey, canonical, char.name))
        if (differs) addConflictLocked(localUuid, char, resolvedMeta)
    }

    private suspend fun syncEmbeddedLinkToCharacter(link: DriveCharacterLink) {
        val current = repository.getFullCharacter(link.localUuid) ?: return
        val existing = current.driveLink?.takeIf { it.fileId == link.fileId }
        val embedded = EmbeddedDriveLink(
            fileId = link.fileId,
            resourceKey = link.resourceKey ?: existing?.resourceKey,
            canonicalUuid = link.canonicalCharacterUuid.ifBlank { existing?.canonicalUuid.orEmpty() },
            accountKey = existing?.accountKey?.takeIf { it.isNotBlank() } ?: link.accountKey,
            accountEmail = existing?.accountEmail ?: if (link.isOwner) auth.state.value.email else null
        )
        if (current.driveLink != embedded) {
            repository.applyExternalCharacter(current.copy(driveLink = embedded))
        }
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
        operationMutex.withLock { syncAllLocked(force, interactive, trackProgress = false) }
    }

    private suspend fun syncAllLocked(
        force: Boolean,
        interactive: Boolean,
        trackProgress: Boolean = false
    ): SyncBatchSummary {
        runCatching {
            if (auth.state.value.isSignedIn && activeAccountKey != null) {
                val folderId = findOrCreateFolderLocked(activeAccountKey ?: return@runCatching)
                applyRemoteDeletionsFromIndexLocked(readCloudIndexLocked(folderId))
            }
        }.onFailure {
            if (it is CancellationException) throw it
            it.log()
        }
        val ids = currentLinks().keys.toList()
        var uploaded = 0
        var downloaded = 0
        var conflicts = 0
        var errors = 0
        val errorDetails = mutableListOf<String>()
        try {
            ids.forEachIndexed { index, id ->
                val charName = repository.charactersSummaryState.value.find { it.uuid == id }?.name ?: "Персонаж"
                if (trackProgress) {
                    _syncRunState.value = DriveSyncRunState(
                        isRunning = true,
                        label = "Проверка ${index + 1} из ${ids.size}: $charName",
                        progressCurrent = index + 1,
                        progressTotal = ids.size
                    )
                }
                val outcome = try {
                    syncOneLocked(id, force = force, interactive = interactive, ignoreConflictPrompt = false)
                } catch (t: CancellationException) {
                    throw t
                } catch (t: Throwable) {
                    t.log("DriveSync", "Сбой синхронизации персонажа \"$charName\"")
                    linkStatuses[id] = SyncItemStatus(lastError = t.message)
                    SyncOneOutcome(SyncOneOutcomeType.ERROR, t.message)
                }
                when (outcome.type) {
                    SyncOneOutcomeType.UPLOADED -> uploaded++
                    SyncOneOutcomeType.DOWNLOADED -> downloaded++
                    SyncOneOutcomeType.CONFLICT -> conflicts++
                    SyncOneOutcomeType.ERROR -> {
                        errors++
                        errorDetails.add("$charName: ${outcome.error ?: "неизвестная ошибка"}")
                    }
                    else -> Unit
                }
            }
            refreshCatalogLockedQuietly()
            recomputeItems()
            val now = Clock.System.now().toEpochMilliseconds()
            _lastAutoSyncAt.value = now
            return SyncBatchSummary(ids.size, uploaded, downloaded, conflicts, errors, errorDetails)
        } finally {
            if (trackProgress && _syncRunState.value.isRunning) {
                _syncRunState.value = _syncRunState.value.copy(isRunning = false)
            }
        }
    }

    private suspend fun syncOneLocked(
        localUuid: String,
        force: Boolean,
        interactive: Boolean,
        ignoreConflictPrompt: Boolean
    ): SyncOneOutcome {
        if (!ignoreConflictPrompt && _conflicts.value.any { it.localUuid == localUuid }) return SyncOneOutcome(SyncOneOutcomeType.SKIPPED)
        val link = currentLinks()[localUuid] ?: return SyncOneOutcome(SyncOneOutcomeType.SKIPPED)
        val localBefore = repository.getFullCharacter(localUuid) ?: return SyncOneOutcome(SyncOneOutcomeType.SKIPPED)
        val captureLocalUpdatedAt = link.localUpdatedAt
        var outcome = SyncOneOutcome(SyncOneOutcomeType.UNCHANGED)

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

            if (meta.trashed) {
                removeLocalAfterRemoteDeletionLocked(link, localBefore)
                return SyncOneOutcome(SyncOneOutcomeType.SKIPPED)
            }

            val (localPortrait, localOriginal) = DriveCharacterCodec.localPortraitBytes(localBefore)
            val localHash = DriveCharacterCodec.contentHash(localBefore, localPortrait, repository.localFolderPath(localUuid))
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
                    val (bytes, hash) = DriveCharacterCodec.encodeBundle(
                        localBefore,
                        link.canonicalCharacterUuid,
                        repository.localFolderPath(localUuid),
                        repository.localOrderInFolder(localUuid)
                    )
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
                            expectedVersion = meta.version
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
                        outcome = SyncOneOutcome(SyncOneOutcomeType.UPLOADED)
                    } catch (race: DriveConflictRaceException) {
                        addConflictLocked(localUuid, localBefore, meta)
                        outcome = SyncOneOutcome(SyncOneOutcomeType.CONFLICT)
                    }
                }
                DriveSyncAction.DOWNLOAD_REMOTE -> {
                    applyRemoteFileToLocalLocked(link, meta)
                    outcome = SyncOneOutcome(SyncOneOutcomeType.DOWNLOADED)
                }
                DriveSyncAction.CONFLICT -> {
                    addConflictLocked(localUuid, localBefore, meta)
                    outcome = SyncOneOutcome(SyncOneOutcomeType.CONFLICT)
                }
            }
        } catch (t: Throwable) {
            if (t is CancellationException) throw t
            val msg = t.message ?: "Ошибка синхронизации"
            Logger.e("DriveSync", "Персонаж \"${localBefore.name}\" ($localUuid): $msg", t)
            linkStatuses[localUuid] = SyncItemStatus(
                lastError = msg,
                statusOverride = when (t) {
                    is DriveAuthRequiredException -> "Нужно войти в аккаунт"
                    is DriveApiException -> if (t.statusCode == 404 || t.statusCode == 403) "Файл недоступен на Диске" else "Ошибка Диска"
                    else -> "Нет связи с Диском"
                }
            )
            outcome = SyncOneOutcome(SyncOneOutcomeType.ERROR, msg)
        }
        return outcome
    }

    private suspend fun applyRemoteFileToLocalLocked(link: DriveCharacterLink, meta: DriveRemoteFile) {
        val localBefore = repository.getFullCharacter(link.localUuid)
        if (localBefore != null) saveBackupLocked(localBefore)
        val bytes = api.downloadFile(link.fileId, link.resourceKey)
        val decoded = DriveCharacterCodec.decodeBundle(bytes, link.canonicalCharacterUuid)
            ?: throw IllegalStateException("Не удалось прочитать версию с Диска")
        val localUuid = link.localUuid
        val savedImages = DriveCharacterCodec.saveDecodedImages(localUuid, decoded, localBefore?.imageData)
        val saved = savedImages.copy(
            uuid = localUuid,
            id = localBefore?.id ?: decoded.character.id,
            folderUuid = localBefore?.folderUuid
        )
        repository.applyExternalCharacter(saved)
        val now = Clock.System.now().toEpochMilliseconds()
        updateLink(link.copy(
            lastSyncedContentHash = meta.contentHash ?: decoded.computedHash,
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
        syncEmbeddedLinkToCharacter(link)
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
                link.isDirty -> {
                    val nextUpload = link.lastUploadedAt + MIN_UPLOAD_INTERVAL_MS
                    val now = Clock.System.now().toEpochMilliseconds()
                    if (nextUpload > now + 3000) {
                        "Изменения в очереди (не чаще 1 раза в минуту), отправка в " + formatClockTime(nextUpload)
                    } else "Есть изменения - готовятся к отправке"
                }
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

    private fun formatClockTime(epochMs: Long): String {
        return try {
            val dt = kotlinx.datetime.Instant.fromEpochMilliseconds(epochMs)
                .toLocalDateTime(kotlinx.datetime.TimeZone.currentSystemDefault())
            "${dt.hour.toString().padStart(2, '0')}:${dt.minute.toString().padStart(2, '0')}:${dt.second.toString().padStart(2, '0')}"
        } catch (_: Throwable) {
            ""
        }
    }

    private fun remoteFileName(name: String): String {
        val clean = name.trim().ifBlank { "Персонаж" }.replace(Regex("[\\\\/:*?\"<>|]"), "_").take(80)
        return "$clean.cb"
    }

    companion object {
        const val MIN_UPLOAD_INTERVAL_MS = 60_000L
        const val PERIODIC_SYNC_INTERVAL_MS = 60_000L
        const val CATALOG_REFRESH_INTERVAL_MS = 10L * 60_000L
        const val MAX_TOMBSTONES = 300
        const val TOMBSTONE_RETENTION_MS = 180L * 24L * 60L * 60L * 1000L
    }
}
