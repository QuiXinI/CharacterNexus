package ru.quasaris.characternexus.backend

import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import ru.quasaris.characternexus.backend.storage.CharacterStorage
import ru.quasaris.characternexus.model.*
import ru.quasaris.characternexus.ioDispatcher
import ru.quasaris.characternexus.runBlockingPlatform
import ru.quasaris.characternexus.util.generateUuid
import ru.quasaris.characternexus.util.log

class CharacterRepository(
    private val storage: CharacterStorage,
    private val appScope: CoroutineScope = CoroutineScope(SupervisorJob() + ioDispatcher)
) {
    private val _charactersSummaryState = MutableStateFlow<List<CharacterSummary>>(emptyList())
    val charactersSummaryState: StateFlow<List<CharacterSummary>> = _charactersSummaryState.asStateFlow()

    private val _foldersState = MutableStateFlow<List<CharacterFolder>>(emptyList())
    val foldersState: StateFlow<List<CharacterFolder>> = _foldersState.asStateFlow()

    private val _globalOrderState = MutableStateFlow<List<String>>(emptyList())
    val globalOrderState: StateFlow<List<String>> = _globalOrderState.asStateFlow()

    private val _isInitialized = MutableStateFlow(false)
    val isInitialized: StateFlow<Boolean> = _isInitialized.asStateFlow()

    private val fullCharactersCache = mutableMapOf<String, Character>()

    var onLocalCharacterChanged: ((Character) -> Unit)? = null
    var onLocalCharactersDeleted: ((Collection<String>) -> Unit)? = null
    var onCharactersImported: ((List<Character>) -> Unit)? = null

    private val _externalCharacterVersions = MutableStateFlow<Map<String, Long>>(emptyMap())
    val externalCharacterVersions: StateFlow<Map<String, Long>> = _externalCharacterVersions.asStateFlow()

    init {
        appScope.launch {
            loadSummaries()
            _isInitialized.value = true
        }
    }

    private suspend fun loadSummaries() {
        var state = storage.loadListState()
        val diskUuids = storage.listCharacterUuids().toSet()

        if (state.characters.isEmpty()) {
            if (diskUuids.isNotEmpty()) {
                val recovered = mutableListOf<CharacterSummary>()
                diskUuids.forEach { uuid ->
                    storage.loadCharacter(uuid)?.let { char ->
                        recovered.add(char.toSummary())
                    }
                }
                if (recovered.isNotEmpty()) {
                    state = state.copy(characters = recovered, globalOrder = recovered.map { it.uuid })
                    storage.saveListState(state)
                }
            }
        } else if (diskUuids.isNotEmpty()) {
            // Sanitize: filter out ghost characters whose directory on disk no longer exists
            val validCharacters = state.characters.filter { it.uuid in diskUuids }
            if (validCharacters.size != state.characters.size) {
                state = state.copy(
                    characters = validCharacters,
                    globalOrder = state.globalOrder.filter { it in diskUuids || state.folders.any { f -> f.uuid == it } }
                )
                storage.saveListState(state)
            }
        }

        if (state.globalOrder.isEmpty() && (state.characters.isNotEmpty() || state.folders.isNotEmpty())) {
            val newOrder = mutableListOf<String>()
            val foldersMap = state.folders.associateBy { it.uuid }

            state.folders.forEach { folder ->
                newOrder.add(folder.uuid)
                val folderChars = state.characters.filter { it.folderUuid == folder.uuid }
                newOrder.addAll(folderChars.map { it.uuid })
            }

            val rootChars = state.characters.filter { it.folderUuid == null || !foldersMap.containsKey(it.folderUuid) }
            newOrder.addAll(rootChars.map { it.uuid }.filter { it !in newOrder })

            state = state.copy(globalOrder = newOrder)
            storage.saveListState(state)
        }

        _charactersSummaryState.value = state.characters
        _foldersState.value = state.folders
        _globalOrderState.value = state.globalOrder

        cleanupDuplicateFolders()
        preloadCharacters()
    }

    fun cleanupDuplicateFolders() {
        val currentFolders = _foldersState.value
        val nameMap = mutableMapOf<String, CharacterFolder>()
        val uuidMapping = mutableMapOf<String, String>()

        val cleanedFolders = mutableListOf<CharacterFolder>()

        currentFolders.forEach { folder ->
            val key = folder.name.trim().lowercase()
            if (key.isBlank()) {
                cleanedFolders.add(folder)
            } else {
                val existing = nameMap[key]
                if (existing == null) {
                    nameMap[key] = folder
                    cleanedFolders.add(folder)
                } else {
                    uuidMapping[folder.uuid] = existing.uuid
                }
            }
        }

        if (uuidMapping.isNotEmpty()) {
            _charactersSummaryState.value = _charactersSummaryState.value.map { char ->
                val newFolderUuid = char.folderUuid?.let { uuidMapping[it] ?: it }
                if (newFolderUuid != char.folderUuid) char.copy(folderUuid = newFolderUuid) else char
            }

            _foldersState.value = cleanedFolders.map { f ->
                val newParentUuid = f.parentFolderUuid?.let { uuidMapping[it] ?: it }
                if (newParentUuid != f.parentFolderUuid) f.copy(parentFolderUuid = newParentUuid) else f
            }

            _globalOrderState.value = _globalOrderState.value.filter { it !in uuidMapping.keys }

            saveListState()
        }
    }

    private val saveListStateMutex = Mutex()

    private fun saveListState() {
        appScope.launch {
            saveListStateMutex.withLock {
                storage.saveListState(CharacterListState(
                    characters = _charactersSummaryState.value,
                    folders = _foldersState.value,
                    globalOrder = _globalOrderState.value
                ))
            }
        }
    }

    fun loadCharacters(): List<CharacterSummary> = _charactersSummaryState.value

    suspend fun getFullCharacter(uuid: String): Character? {
        val loaded = fullCharactersCache[uuid] ?: storage.loadCharacter(uuid)?.also {
            fullCharactersCache[uuid] = it
        }
        val currentFolderUuid = _charactersSummaryState.value.find { it.uuid == uuid }?.folderUuid
        return loaded?.copy(folderUuid = currentFolderUuid ?: loaded.folderUuid)
    }

    fun getFullCharacterSync(uuid: String): Character? {
        val loaded = fullCharactersCache[uuid] ?: return null
        val currentFolderUuid = _charactersSummaryState.value.find { it.uuid == uuid }?.folderUuid
        return loaded.copy(folderUuid = currentFolderUuid ?: loaded.folderUuid)
    }

    fun preloadCharacters() {
        appScope.launch(ioDispatcher) {
            val uuids = storage.listCharacterUuids()
            uuids.forEach { uuid ->
                if (!fullCharactersCache.containsKey(uuid)) {
                    storage.loadCharacter(uuid)?.let { char ->
                        fullCharactersCache[uuid] = char
                    }
                }
            }
        }
    }

    fun updateCharacter(character: Character) {
        val cachedLink = fullCharactersCache[character.uuid]?.driveLink
        val effectiveCharacter = if (character.driveLink == null && cachedLink != null) {
            character.copy(driveLink = cachedLink)
        } else {
            character
        }
        fullCharactersCache[effectiveCharacter.uuid] = effectiveCharacter

        val currentSummaries = _charactersSummaryState.value.toMutableList()
        val index = currentSummaries.indexOfFirst { it.uuid == effectiveCharacter.uuid }

        val existingFolderUuid = currentSummaries.find { it.uuid == effectiveCharacter.uuid }?.folderUuid
        val newSummary = effectiveCharacter.toSummary(existingFolderUuid)

        if (index != -1) {
            currentSummaries[index] = newSummary
            _charactersSummaryState.value = currentSummaries
        } else {
            currentSummaries.add(newSummary)
            _charactersSummaryState.value = currentSummaries
            if (_globalOrderState.value.none { it == effectiveCharacter.uuid }) {
                _globalOrderState.value = _globalOrderState.value + effectiveCharacter.uuid
            }
            if (newSummary.folderUuid != null) {
                updateGlobalOrderAfterMove(listOf(effectiveCharacter.uuid), newSummary.folderUuid)
            }
        }

        saveCharacterDebounced(effectiveCharacter)
        onLocalCharacterChanged?.invoke(effectiveCharacter)
    }

    suspend fun applyExternalCharacter(
        character: Character,
        folderPath: List<String>? = null,
        orderInFolder: Int = -1
    ) = withContext(ioDispatcher) {
        saveJobs.remove(character.uuid)?.cancel()
        val existingSummary = _charactersSummaryState.value.find { it.uuid == character.uuid }
        val targetFolderUuid = if (folderPath != null) {
            resolveOrCreateFolderPath(folderPath)
        } else {
            existingSummary?.folderUuid ?: character.folderUuid
        }
        val normalized = character.copy(folderUuid = targetFolderUuid)
        fullCharactersCache[normalized.uuid] = normalized
        ru.quasaris.characternexus.ui.CharacterDetailStateCache.remove(normalized.uuid)

        val currentSummaries = _charactersSummaryState.value.toMutableList()
        val index = currentSummaries.indexOfFirst { it.uuid == normalized.uuid }
        val newSummary = normalized.toSummary(targetFolderUuid)
        if (index != -1) currentSummaries[index] = newSummary else currentSummaries.add(newSummary)
        _charactersSummaryState.value = currentSummaries

        if (folderPath != null) {
            _globalOrderState.value = placeInSiblingOrder(_globalOrderState.value, normalized.uuid, targetFolderUuid, orderInFolder)
        } else if (_globalOrderState.value.none { it == normalized.uuid }) {
            _globalOrderState.value = _globalOrderState.value + normalized.uuid
        }

        storage.saveCharacter(normalized)
        saveListStateMutex.withLock {
            storage.saveListState(CharacterListState(
                characters = _charactersSummaryState.value,
                folders = _foldersState.value,
                globalOrder = _globalOrderState.value
            ))
        }
        _externalCharacterVersions.value = _externalCharacterVersions.value +
            (normalized.uuid to ((_externalCharacterVersions.value[normalized.uuid] ?: 0L) + 1L))
    }

    fun localFolderPath(uuid: String): List<String> {
        var folderUuid = _charactersSummaryState.value.find { it.uuid == uuid }?.folderUuid ?: return emptyList()
        val foldersById = _foldersState.value.associateBy { it.uuid }
        val segments = ArrayList<String>()
        var guard = 0
        while (guard++ < 32) {
            val folder = foldersById[folderUuid] ?: break
            segments.add(folder.name.trim())
            val parent = folder.parentFolderUuid ?: break
            folderUuid = parent
        }
        return segments.asReversed()
    }

    fun localOrderInFolder(uuid: String): Int {
        val summary = _charactersSummaryState.value.find { it.uuid == uuid } ?: return 0
        val folderUuid = summary.folderUuid
        val orderedSiblings = _globalOrderState.value.filter { id ->
            _charactersSummaryState.value.any { it.uuid == id && it.folderUuid == folderUuid }
        }
        val idx = orderedSiblings.indexOf(uuid)
        return if (idx >= 0) idx else orderedSiblings.size
    }

    private fun resolveOrCreateFolderPath(folderPath: List<String>): String? {
        val segments = folderPath.map { it.trim() }.filter { it.isNotEmpty() }
        if (segments.isEmpty()) return null

        val workingFolders = _foldersState.value.toMutableList()
        var parentUuid: String? = null
        for (segment in segments) {
            val existing = workingFolders.find { it.parentFolderUuid == parentUuid && it.name.trim().equals(segment, ignoreCase = true) }
            val folder = existing ?: CharacterFolder(name = segment, parentFolderUuid = parentUuid)
            if (existing == null) {
                workingFolders.add(folder)
                val currentOrder = _globalOrderState.value.toMutableList()
                if (folder.uuid !in currentOrder) {
                    val siblingIds = workingFolders.filter { it.parentFolderUuid == parentUuid && it.uuid != folder.uuid }.map { it.uuid } +
                        _charactersSummaryState.value.filter { it.folderUuid == parentUuid }.map { it.uuid }
                    val lastSiblingIdx = siblingIds.map { currentOrder.lastIndexOf(it) }.filter { it >= 0 }.maxOrNull()
                    val insertAt = when {
                        lastSiblingIdx != null -> lastSiblingIdx + 1
                        parentUuid != null && currentOrder.indexOf(parentUuid) >= 0 -> endOfFolderIndex(currentOrder, parentUuid)
                        else -> currentOrder.size
                    }
                    currentOrder.add(insertAt.coerceIn(0, currentOrder.size), folder.uuid)
                    _globalOrderState.value = currentOrder
                }
            }
            parentUuid = folder.uuid
        }
        _foldersState.value = workingFolders
        return parentUuid
    }

    private fun placeInSiblingOrder(
        currentOrder: List<String>,
        uuid: String,
        folderUuid: String?,
        orderInFolder: Int
    ): List<String> {
        val without = currentOrder.filter { it != uuid }.toMutableList()
        val siblings = without.filter { id ->
            _charactersSummaryState.value.any { it.uuid == id && it.folderUuid == folderUuid }
        }
        val targetIndex = if (orderInFolder < 0) siblings.size else orderInFolder.coerceAtMost(siblings.size)
        val insertIndex = when {
            siblings.isEmpty() -> without.size
            targetIndex >= siblings.size -> without.indexOf(siblings.last()) + 1
            else -> without.indexOf(siblings[targetIndex]).let { if (it >= 0) it else without.size }
        }
        without.add(insertIndex.coerceIn(0, without.size), uuid)
        return without
    }

    private val saveJobs = mutableMapOf<String, Job>()

    private fun saveCharacterDebounced(character: Character) {
        saveJobs[character.uuid]?.cancel()
        saveJobs[character.uuid] = appScope.launch {
            delay(500)
            storage.saveCharacter(character)
            saveListState()
        }
    }

    fun deleteCharacters(uuids: Collection<String>) {
        if (uuids.isEmpty()) return
        val uuidsSet = uuids.toSet()
        onLocalCharactersDeleted?.invoke(uuidsSet)

        _charactersSummaryState.value = _charactersSummaryState.value.filter { it.uuid !in uuidsSet }
        _globalOrderState.value = _globalOrderState.value.filter { it !in uuidsSet }

        uuidsSet.forEach { uuid ->
            fullCharactersCache.remove(uuid)
            ru.quasaris.characternexus.ui.CharacterDetailStateCache.remove(uuid)
        }

        appScope.launch {
            uuidsSet.forEach { storage.deleteCharacter(it) }
            saveListState()
        }
    }

    suspend fun deleteCharactersWithProgress(
        uuids: Collection<String>,
        onProgress: (current: Int, total: Int, charName: String, logMsg: String) -> Unit
    ) = withContext(ioDispatcher) {
        if (uuids.isEmpty()) return@withContext
        onLocalCharactersDeleted?.invoke(uuids)
        val uuidsList = uuids.toList()
        val total = uuidsList.size
        val uuidsSet = uuids.toSet()

        val summaries = _charactersSummaryState.value
        _charactersSummaryState.value = summaries.filter { it.uuid !in uuidsSet }
        _globalOrderState.value = _globalOrderState.value.filter { it !in uuidsSet }

        uuidsList.forEachIndexed { index, uuid ->
            val name = summaries.find { it.uuid == uuid }?.name?.ifBlank { "Персонаж" } ?: uuid
            fullCharactersCache.remove(uuid)
            ru.quasaris.characternexus.ui.CharacterDetailStateCache.remove(uuid)
            storage.deleteCharacter(uuid)
            ru.quasaris.characternexus.util.onUiThread { onProgress(index + 1, total, name, "Удален персонаж: $name ($uuid)") }
        }
        saveListState()
    }

    fun deleteCharacter(uuid: String) {
        deleteCharacters(listOf(uuid))
    }

    fun flush() {
        appScope.launch {
            fullCharactersCache.values.forEach {
                storage.saveCharacter(it)
            }
            saveListState()

            ImageManager.cleanupOrphanedCharacters(_charactersSummaryState.value.map { it.uuid })
        }
    }

    fun flushBlocking() {
        runBlockingPlatform {
            fullCharactersCache.values.forEach {
                storage.saveCharacter(it)
            }
            storage.saveListState(CharacterListState(
                characters = _charactersSummaryState.value,
                folders = _foldersState.value,
                globalOrder = _globalOrderState.value
            ))

            ImageManager.cleanupOrphanedCharacters(_charactersSummaryState.value.map { it.uuid })
        }
    }

    fun updateCharacters(characters: List<Character>) {
        characters.forEach { updateCharacter(it) }
    }

    fun updateSummariesOrder(uuids: List<String>) {
        val fullOrder = mutableListOf<String>()
        val handled = mutableSetOf<String>()

        uuids.forEach { uuid ->
            if (uuid in handled) return@forEach
            fullOrder.add(uuid)
            handled.add(uuid)

            val folder = _foldersState.value.find { it.uuid == uuid }
            if (folder != null) {
                addDescendantsRecursive(uuid, fullOrder, handled, visibleUuids = uuids.toSet())
            }
        }

        _globalOrderState.value.forEach { if (it !in handled) fullOrder.add(it) }

        _globalOrderState.value = fullOrder
        saveListState()
    }

    private fun addDescendantsRecursive(parentUuid: String, result: MutableList<String>, handled: MutableSet<String>, visibleUuids: Set<String>) {
        val childChars = _charactersSummaryState.value.filter { it.folderUuid == parentUuid }
        childChars.forEach {
            if (it.uuid !in visibleUuids && it.uuid !in handled) {
                result.add(it.uuid)
                handled.add(it.uuid)
            }
        }

        val childFolders = _foldersState.value.filter { it.parentFolderUuid == parentUuid }
        childFolders.forEach { folder ->
            if (folder.uuid !in visibleUuids && folder.uuid !in handled) {
                result.add(folder.uuid)
                handled.add(folder.uuid)
                addDescendantsRecursive(folder.uuid, result, handled, visibleUuids)
            }
        }
    }

    fun createFolder(name: String, colorArgb: Int? = null): CharacterFolder {
        val newFolder = CharacterFolder(name = name, colorArgb = colorArgb)
        _foldersState.value = _foldersState.value + newFolder
        _globalOrderState.value = listOf(newFolder.uuid) + _globalOrderState.value
        saveListState()
        return newFolder
    }

    fun addFolder(folder: CharacterFolder) {
        if (_foldersState.value.none { it.uuid == folder.uuid }) {
            _foldersState.value = _foldersState.value + folder
            _globalOrderState.value = listOf(folder.uuid) + _globalOrderState.value
            saveListState()
        }
    }

    fun updateFolder(folder: CharacterFolder) {
        _foldersState.value = _foldersState.value.map { if (it.uuid == folder.uuid) folder else it }
        saveListState()
    }

    fun deleteFolder(folderUuid: String, deleteCharacters: Boolean) {
        val allFolderUuids = getAllSubfolderUuids(folderUuid)

        if (deleteCharacters) {
            val charsToDelete = _charactersSummaryState.value.filter { it.folderUuid in allFolderUuids }
            val charUuidsToDelete = charsToDelete.map { it.uuid }.toSet()

            _foldersState.value = _foldersState.value.filter { it.uuid !in allFolderUuids }
            _charactersSummaryState.value = _charactersSummaryState.value.filter { it.uuid !in charUuidsToDelete }
            _globalOrderState.value = _globalOrderState.value.filter { it !in allFolderUuids && it !in charUuidsToDelete }

            charUuidsToDelete.forEach { uuid ->
                fullCharactersCache.remove(uuid)
                ru.quasaris.characternexus.ui.CharacterDetailStateCache.remove(uuid)
            }

            appScope.launch {
                charUuidsToDelete.forEach { storage.deleteCharacter(it) }
                saveListState()
            }
        } else {
            val parentUuidOfDeleted = _foldersState.value.find { it.uuid == folderUuid }?.parentFolderUuid

            _foldersState.value = _foldersState.value
                .filter { it.uuid != folderUuid }
                .map { if (it.parentFolderUuid == folderUuid) it.copy(parentFolderUuid = parentUuidOfDeleted) else it }

            _charactersSummaryState.value = _charactersSummaryState.value.map {
                if (it.folderUuid == folderUuid) it.copy(folderUuid = parentUuidOfDeleted) else it
            }

            _globalOrderState.value = _globalOrderState.value.filter { it != folderUuid }

            saveListState()
        }
    }

    private fun getAllSubfolderUuids(folderUuid: String): Set<String> {
        val result = mutableSetOf(folderUuid)
        val children = _foldersState.value.filter { it.parentFolderUuid == folderUuid }
        children.forEach { child ->
            result.addAll(getAllSubfolderUuids(child.uuid))
        }
        return result
    }

    fun moveCharactersToFolder(uuids: List<String>, folderUuid: String?, beforeUuid: String? = null) {
        _charactersSummaryState.value = _charactersSummaryState.value.map {
            if (it.uuid in uuids) it.copy(folderUuid = folderUuid) else it
        }

        updateGlobalOrderAfterMove(uuids, folderUuid, beforeUuid)
        saveListState()

        uuids.distinct().forEach { uuid ->
            fullCharactersCache[uuid]?.let { cached ->
                val updated = cached.copy(folderUuid = folderUuid)
                fullCharactersCache[uuid] = updated
                onLocalCharacterChanged?.invoke(updated)
            }
        }
    }

    fun moveFolderToFolder(folderUuid: String, newParentUuid: String?, beforeUuid: String? = null) {
        if (folderUuid == newParentUuid) return // Can't move to self

        if (newParentUuid != null) {
            var curr: String? = newParentUuid
            while (curr != null) {
                if (curr == folderUuid) return // Prevent cycle
                curr = _foldersState.value.find { it.uuid == curr }?.parentFolderUuid
            }
        }

        _foldersState.value = _foldersState.value.map {
            if (it.uuid == folderUuid) it.copy(parentFolderUuid = newParentUuid) else it
        }

        updateGlobalOrderAfterMove(listOf(folderUuid), newParentUuid, beforeUuid)
        saveListState()
    }
    private fun updateGlobalOrderAfterMove(uuids: List<String>, targetFolderUuid: String?, beforeUuid: String? = null) {
        val currentOrder = _globalOrderState.value.toMutableList()

        val allMovedUuids = mutableListOf<String>()
        val queue = uuids.toMutableList()
        while (queue.isNotEmpty()) {
            val current = queue.removeAt(0)
            if (current !in allMovedUuids) {
                allMovedUuids.add(current)
                val childChars = _charactersSummaryState.value.filter { it.folderUuid == current }.map { it.uuid }
                val childFolders = _foldersState.value.filter { it.parentFolderUuid == current }.map { it.uuid }
                queue.addAll(childChars)
                queue.addAll(childFolders)
            }
        }

        currentOrder.removeAll { it in allMovedUuids }

        // beforeUuid == null означает «в конец родителя». Раньше для папки здесь вставлялось
        // сразу после самой папки, т.е. в её НАЧАЛО — отсюда «прыжок наверх».
        val endIndex = if (targetFolderUuid != null) endOfFolderIndex(currentOrder, targetFolderUuid) else currentOrder.size
        val insertIndex = if (beforeUuid != null) {
            currentOrder.indexOf(beforeUuid).takeIf { it != -1 } ?: endIndex
        } else {
            endIndex
        }

        currentOrder.addAll(insertIndex, allMovedUuids)
        _globalOrderState.value = currentOrder
    }

    private fun parentOfId(id: String): String? =
        _charactersSummaryState.value.firstOrNull { it.uuid == id }?.folderUuid
            ?: _foldersState.value.firstOrNull { it.uuid == id }?.parentFolderUuid

    private fun isInsideFolder(id: String, folderUuid: String): Boolean {
        var cur = parentOfId(id)
        var guard = 0
        while (cur != null && guard++ < 128) {
            if (cur == folderUuid) return true
            cur = parentOfId(cur)
        }
        return false
    }

    /** Индекс сразу после последнего потомка папки (или после самой папки, если она пуста). */
    private fun endOfFolderIndex(order: List<String>, folderUuid: String): Int {
        var last = order.indexOf(folderUuid)
        if (last == -1) return order.size
        order.forEachIndexed { i, id ->
            if (i > last && isInsideFolder(id, folderUuid)) last = i
        }
        return last + 1
    }

    fun toggleFolderExpansion(folderUuid: String) {
        _foldersState.value = _foldersState.value.map {
            if (it.uuid == folderUuid) it.copy(isExpanded = !it.isExpanded) else it
        }
        saveListState()
    }

    suspend fun importBundleResult(
        bundleResult: ImportBundleResult,
        fileBaseName: String,
        selectedResults: List<ImportResult>?,
        onProgress: (Int, Int, String, String) -> Unit
    ) {
        val resultsToImport = selectedResults ?: bundleResult.characters
        if (resultsToImport.isEmpty()) return

        val total = resultsToImport.size
        var current = 0
        onProgress(current, total, "", "Инициализация папок и структуры...")

        val uuidMap = mutableMapOf<String, String>() // old folder uuid -> new or existing folder uuid
        val oldToNewCharUuid = mutableMapOf<String, String>() // old char uuid -> new char uuid
        val newlyCreatedFolderUuids = mutableSetOf<String>()

        val existingFolders = _foldersState.value
        val importedFolders = bundleResult.folders

        if (importedFolders.isNotEmpty()) {
            val pendingFolders = importedFolders.toMutableList()
            val newlyCreatedFolders = mutableListOf<CharacterFolder>()
            var iterations = 0
            while (pendingFolders.isNotEmpty() && iterations < 100) {
                iterations++
                val iterator = pendingFolders.iterator()
                while (iterator.hasNext()) {
                    val f = iterator.next()
                    val parentUuid = f.parentFolderUuid
                    val effectiveParentUuid = if (parentUuid != null) uuidMap[parentUuid] else null
                    if (parentUuid == null || effectiveParentUuid != null) {
                        val existing = (_foldersState.value + newlyCreatedFolders).find { existingFolder ->
                            existingFolder.parentFolderUuid == effectiveParentUuid &&
                            existingFolder.name.trim().equals(f.name.trim(), ignoreCase = true)
                        }

                        if (existing != null) {
                            uuidMap[f.uuid] = existing.uuid
                        } else {
                            val newFolder = CharacterFolder(
                                uuid = generateUuid(),
                                name = f.name,
                                parentFolderUuid = effectiveParentUuid,
                                colorArgb = f.colorArgb,
                                isExpanded = f.isExpanded
                            )
                            newlyCreatedFolders.add(newFolder)
                            newlyCreatedFolderUuids.add(newFolder.uuid)
                            addFolder(newFolder)
                            uuidMap[f.uuid] = newFolder.uuid
                        }
                        iterator.remove()
                    }
                }
            }
        } else {
            val existingRoot = existingFolders.find { it.parentFolderUuid == null && it.name.trim().equals(fileBaseName.trim(), ignoreCase = true) }
            existingRoot?.uuid ?: createFolder(fileBaseName, null).uuid
        }

        val finalResults = mutableListOf<ImportResult>()
        resultsToImport.forEach { res ->
            val newFolderUuid = res.character.folderUuid?.let { uuidMap[it] }
                ?: if (importedFolders.isNotEmpty()) {
                    existingFolders.find { it.parentFolderUuid == null && it.name.trim().equals(fileBaseName.trim(), ignoreCase = true) }?.uuid
                        ?: _foldersState.value.firstOrNull { it.name.trim().equals(fileBaseName.trim(), ignoreCase = true) }?.uuid
                } else null

            val charWithFolder = res.character.copy(folderUuid = newFolderUuid ?: res.character.folderUuid)
            oldToNewCharUuid[res.originalUuid] = charWithFolder.uuid
            finalResults.add(res.copy(character = charWithFolder))
        }

        finalResults.forEachIndexed { index, next ->
            current = index + 1
            val charName = next.character.name.ifBlank { "Безымянный" }
            onProgress(current, total, charName, "Прочитаны данные персонажа $charName (${next.character.uuid})")

            val portraitBytes = next.portraitBytes ?: next.originalBytes
            try {
                if (portraitBytes != null) {
                    val imgId = next.character.imageData ?: generateUuid()
                    val charWithImg = next.character.copy(imageData = imgId)
                    ImageManager.saveCharacterImages(
                        characterUuid = charWithImg.uuid,
                        originalBytes = next.originalBytes ?: portraitBytes,
                        portraitBytes = portraitBytes,
                        croppedBytes = portraitBytes
                    )
                    updateCharacter(charWithImg)
                    onProgress(current, total, charName, "Записан портрет и данные персонажа $charName (${next.character.uuid})")
                } else if (next.character.avatarUrl != null) {
                    onProgress(current, total, charName, "Загрузка аватара по URL для $charName...")
                    val avatarBytes = LssAvatarService.downloadAvatar(next.character)
                    if (avatarBytes != null) {
                        val imgId = next.character.imageData ?: generateUuid()
                        val charWithImg = next.character.copy(imageData = imgId)
                        ImageManager.saveCharacterImages(
                            characterUuid = charWithImg.uuid,
                            originalBytes = avatarBytes,
                            portraitBytes = avatarBytes,
                            croppedBytes = avatarBytes
                        )
                        updateCharacter(charWithImg)
                        onProgress(current, total, charName, "Записан аватар и данные персонажа $charName (${next.character.uuid})")
                    } else {
                        updateCharacter(next.character)
                        onProgress(current, total, charName, "Записаны данные персонажа $charName (${next.character.uuid}) (без аватара)")
                    }
                } else {
                    updateCharacter(next.character)
                    onProgress(current, total, charName, "Записаны данные персонажа $charName (${next.character.uuid})")
                }
            } catch (e: Exception) {
                e.log()
                onProgress(current, total, charName, "Ошибка записи персонажа $charName: ${e.message}")
                updateCharacter(next.character)
            }
        }

        if (bundleResult.globalOrder.isNotEmpty()) {
            val mappedOrder = bundleResult.globalOrder.mapNotNull { oldUuid ->
                val newFolderUuid = uuidMap[oldUuid]
                if (newFolderUuid != null && newFolderUuid in newlyCreatedFolderUuids) {
                    newFolderUuid
                } else {
                    oldToNewCharUuid[oldUuid]
                }
            }
            if (mappedOrder.isNotEmpty()) {
                val currentOrder = _globalOrderState.value.toMutableList()
                currentOrder.removeAll(mappedOrder.toSet())

                val folderContentMap = mutableMapOf<String?, MutableList<String>>()
                mappedOrder.forEach { uuid ->
                    val parentUuid = _charactersSummaryState.value.find { it.uuid == uuid }?.folderUuid
                        ?: _foldersState.value.find { it.uuid == uuid }?.parentFolderUuid
                    folderContentMap.getOrPut(parentUuid) { mutableListOf() }.add(uuid)
                }

                folderContentMap.forEach { (parentUuid, uuids) ->
                    if (parentUuid != null) {
                        updateGlobalOrderAfterMove(uuids, parentUuid)
                    } else {
                        currentOrder.addAll(currentOrder.size, uuids)
                        _globalOrderState.value = currentOrder
                    }
                }
                saveListState()
            }
        }

        onProgress(total, total, "", "Импорт успешно завершен!")
        onCharactersImported?.invoke(
            finalResults.map { res -> getFullCharacterSync(res.character.uuid) ?: res.character }
        )
    }
}
