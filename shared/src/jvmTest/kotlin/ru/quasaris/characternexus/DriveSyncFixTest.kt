package ru.quasaris.characternexus

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import ru.quasaris.characternexus.backend.CharacterRepository
import ru.quasaris.characternexus.backend.ImageManager
import ru.quasaris.characternexus.backend.storage.CharacterStorage
import ru.quasaris.characternexus.drive.DriveAccountInfo
import ru.quasaris.characternexus.drive.DriveAuthProvider
import ru.quasaris.characternexus.drive.DriveAuthUiState
import ru.quasaris.characternexus.drive.DriveCharacterCodec
import ru.quasaris.characternexus.drive.DriveConflictChoice
import ru.quasaris.characternexus.drive.DrivePlacement
import ru.quasaris.characternexus.drive.DriveSyncManager
import ru.quasaris.characternexus.model.Character
import ru.quasaris.characternexus.model.CharacterFolder
import ru.quasaris.characternexus.model.CharacterListState
import ru.quasaris.characternexus.model.CharacterSummary
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class DriveSyncFixTest {
    private val tempDir = Files.createTempDirectory("cn-sync-test-").toFile()

    @AfterTest
    fun cleanup() {
        System.clearProperty("characternexus.data.dir")
        tempDir.deleteRecursively()
    }

    @Test
    fun encodeBundleIncludesAvatarsEvenWhenCanonicalUuidDiffers() = runBlocking {
        System.setProperty("characternexus.data.dir", tempDir.absolutePath)
        val pBytes = byteArrayOf(1, 2, 3, 4)
        val oBytes = byteArrayOf(5, 6, 7, 8, 9)

        for (mode in listOf("both", "portraitOnly", "originalOnly", "legacyPortraitOnly")) {
            val uuid = "local-$mode"
            val imageId = "img-$mode"
            val charDir = tempDir.resolve("Characters/$uuid").apply { mkdirs() }
            if (mode != "originalOnly") charDir.resolve("portrait.webp").writeBytes(pBytes)
            if (mode == "both" || mode == "originalOnly") charDir.resolve("original.webp").writeBytes(oBytes)
            if (mode == "legacyPortraitOnly") {
                tempDir.resolve("portraits").mkdirs()
                tempDir.resolve("portraits/$imageId.webp").writeBytes(pBytes)
            }

            val localChar = Character(uuid = uuid, id = 42, name = "Герой $mode", imageData = imageId)
            val (lp, _) = DriveCharacterCodec.localPortraitBytes(localChar)
            val expectedLocalHash = DriveCharacterCodec.contentHash(localChar, lp, listOf("Пати"))

            val (bundleBytes, encodedHash) = DriveCharacterCodec.encodeBundle(
                localChar, "canonical-$mode", folderPath = listOf("Пати"), orderInFolder = 1
            )
            val decoded = assertNotNull(DriveCharacterCodec.decodeBundle(bundleBytes, "canonical-$mode"))

            assertTrue(decoded.portraitBytes != null || decoded.originalBytes != null, "Bundle lost images for $mode")
            assertEquals(expectedLocalHash, encodedHash, "local/encoded hash mismatch for $mode")
            assertEquals(encodedHash, decoded.computedHash, "encode/decode hash mismatch for $mode")
            assertEquals(DrivePlacement(listOf("Пати"), 1), decoded.placement)

            val savedUuid = "saved-$mode"
            val savedChar = DriveCharacterCodec.saveDecodedImages(savedUuid, decoded)
            assertNotNull(savedChar.imageData, "imageData null after saveDecodedImages for $mode")
            assertTrue(platformFileSystem.exists(ImageManager.getPortraitFile(savedChar.imageData, savedUuid)))

            val (sp, _) = DriveCharacterCodec.localPortraitBytes(savedChar)
            assertEquals(
                encodedHash,
                DriveCharacterCodec.contentHash(savedChar, sp, listOf("Пати")),
                "Post-save hash drifted from encodedHash for $mode"
            )
        }
    }

    @Test
    fun saveDecodedImagesProtectsLocalAvatarFromBrokenBundleAndAllowsExplicitDelete() = runBlocking {
        System.setProperty("characternexus.data.dir", tempDir.absolutePath)
        val localUuid = "char-keep"
        ImageManager.saveSyncImageBytes(localUuid, byteArrayOf(9, 9), byteArrayOf(9, 9))
        val existingImageId = "existing-img"

        val brokenRemoteChar = Character(uuid = "remote", imageData = "remote-img-id", name = "Тест")
        val brokenDecoded = ru.quasaris.characternexus.drive.DecodedDriveCharacter(
            character = brokenRemoteChar,
            canonicalUuid = "remote",
            portraitBytes = null,
            originalBytes = null,
            computedHash = ""
        )
        val preserved = DriveCharacterCodec.saveDecodedImages(localUuid, brokenDecoded, existingImageId)
        assertEquals(existingImageId, preserved.imageData)
        assertTrue(platformFileSystem.exists(ImageManager.getPortraitFile(existingImageId, localUuid)))

        val explicitDeleteDecoded = brokenDecoded.copy(character = brokenRemoteChar.copy(imageData = null))
        val deleted = DriveCharacterCodec.saveDecodedImages(localUuid, explicitDeleteDecoded, existingImageId)
        assertNull(deleted.imageData)
        assertTrue(!platformFileSystem.exists(ImageManager.getPortraitFile(existingImageId, localUuid)))
    }

    @Test
    fun repositoryAppliesPlacementByExistingFolderNameAndKeepsHashStable() = runBlocking {
        System.setProperty("characternexus.data.dir", tempDir.absolutePath)
        val folder = CharacterFolder(uuid = "folder-local", name = "пати а")
        val otherChar = Character(uuid = "other-local", name = "Сосед")
        val initialState = CharacterListState(
            characters = listOf(otherChar.toSummary()),
            folders = listOf(folder),
            globalOrder = listOf(folder.uuid, otherChar.uuid)
        )
        val storage = InMemoryStorage(initialState, mutableMapOf(otherChar.uuid to otherChar))
        val repository = CharacterRepository(storage, CoroutineScope(SupervisorJob() + Dispatchers.Unconfined))
        repository.isInitialized.first { it }

        val remoteChar = Character(uuid = "canonical-x", imageData = "remote-img", name = "Новый")
        val (bytes, remoteHash) = DriveCharacterCodec.encodeBundle(remoteChar, remoteChar.uuid, listOf("Пати А"), 0)
        val decoded = assertNotNull(DriveCharacterCodec.decodeBundle(bytes, remoteChar.uuid))
        val saved = DriveCharacterCodec.saveDecodedImages("local-new", decoded)
        repository.applyExternalCharacter(saved, folderPath = decoded.placement?.folderPath, orderInFolder = 0)

        val summary = repository.charactersSummaryState.value.first { it.uuid == "local-new" }
        assertEquals("folder-local", summary.folderUuid)
        assertEquals(1, repository.foldersState.value.count { it.name.equals("пати а", ignoreCase = true) })
        assertEquals(listOf("пати а"), repository.localFolderPath("local-new"))
        assertEquals(0, repository.localOrderInFolder("local-new"))

        val (p, _) = DriveCharacterCodec.localPortraitBytes(repository.getFullCharacter("local-new")!!)
        assertEquals(remoteHash, DriveCharacterCodec.contentHash(saved, p, repository.localFolderPath("local-new")))
    }

    @Test
    fun resolveConflictReportsProgressAndReturnsFailureResultWhenSignInFails() = runBlocking {
        System.setProperty("characternexus.data.dir", tempDir.absolutePath)
        val repository = CharacterRepository(
            InMemoryStorage(CharacterListState(), mutableMapOf()),
            CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        )
        repository.isInitialized.first { it }
        val manager = DriveSyncManager(repository, FailingDriveAuthProvider())
        val stages = mutableListOf<String>()

        val result = manager.resolveConflict("missing-local", DriveConflictChoice.KEEP_LOCAL) { stages.add(it) }

        assertTrue(result.isFailure)
        assertEquals("Вход в Google Диск не подтверждён", result.exceptionOrNull()?.message)
        assertTrue(stages.isNotEmpty(), "resolveConflict did not report progress stages")
    }

    @Test
    fun resolveConflictsBatchDeduplicatesTargetsAndStopsCleanlyWhenSignInFails() = runBlocking {
        System.setProperty("characternexus.data.dir", tempDir.absolutePath)
        val repository = CharacterRepository(
            InMemoryStorage(CharacterListState(), mutableMapOf()),
            CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        )
        repository.isInitialized.first { it }
        val manager = DriveSyncManager(repository, FailingDriveAuthProvider())

        withTimeout(5_000) {
            var lastCompleted = -1
            val summary = manager.resolveConflictsBatch(
                listOf("a", "b", "a"),
                DriveConflictChoice.KEEP_LOCAL
            ) { done, _, _ -> lastCompleted = done }

            assertEquals(2, summary.total)
            assertEquals(0, summary.resolved)
            assertEquals(2, summary.errors.size)
            assertEquals(0, lastCompleted)
        }
    }

    @Test
    fun externalUpdateWithoutFolderPathKeepsLocalFoldersOrderAndFolderSettings() = runBlocking {
        System.setProperty("characternexus.data.dir", tempDir.absolutePath)
        val folderA = CharacterFolder(uuid = "folder-a", name = "Пати", colorArgb = 0xFF112233.toInt(), isExpanded = false)
        val folderB = CharacterFolder(uuid = "folder-b", name = "Важное", colorArgb = 0xFF445566.toInt(), isExpanded = false)
        val c1 = Character(uuid = "c1", name = "Первый")
        val c2 = Character(uuid = "c2", name = "Второй")
        val c3 = Character(uuid = "c3", name = "Третий")
        val initialOrder = listOf(folderB.uuid, c3.uuid, folderA.uuid, c2.uuid, c1.uuid)
        val initialState = CharacterListState(
            characters = listOf(
                c1.toSummary(folderA.uuid),
                c2.toSummary(folderA.uuid),
                c3.toSummary(folderB.uuid)
            ),
            folders = listOf(folderA, folderB),
            globalOrder = initialOrder
        )
        val storage = InMemoryStorage(initialState, mutableMapOf(c1.uuid to c1, c2.uuid to c2, c3.uuid to c3))
        val repository = CharacterRepository(storage, CoroutineScope(SupervisorJob() + Dispatchers.Unconfined))
        repository.isInitialized.first { it }

        val remoteChar = c1.copy(uuid = "canonical-1", name = "Первый (обновлён)")
        val (bytes, _) = DriveCharacterCodec.encodeBundle(remoteChar, "canonical-1", folderPath = listOf("Другая папка"), orderInFolder = 0)
        val decoded = assertNotNull(DriveCharacterCodec.decodeBundle(bytes, "canonical-1"))
        val saved = decoded.character.copy(uuid = "c1", folderUuid = folderA.uuid)
        repository.applyExternalCharacter(saved, folderPath = null)

        assertEquals(initialOrder, repository.globalOrderState.value)
        assertEquals(listOf("Пати"), repository.localFolderPath("c1"))
        assertEquals(0xFF112233.toInt(), repository.foldersState.value.first { it.uuid == "folder-a" }.colorArgb)
        assertEquals(false, repository.foldersState.value.first { it.uuid == "folder-a" }.isExpanded)
        assertEquals(1, repository.localOrderInFolder("c1"))

        repository.applyExternalCharacter(saved.copy(name = "Новое имя"), folderPath = decoded.placement?.folderPath, orderInFolder = 0)
        assertEquals(listOf("Другая папка"), repository.localFolderPath("c1"))
        val orderAfterCreate = repository.globalOrderState.value
        val folderAIdx = orderAfterCreate.indexOf(folderA.uuid)
        val newFolderUuid = repository.foldersState.value.first { it.name == "Другая папка" }.uuid
        val newFolderIdx = orderAfterCreate.indexOf(newFolderUuid)
        assertTrue(newFolderIdx in (folderAIdx + 1) until orderAfterCreate.size, "New folder should be placed near existing root folders, not detached from sibling group")
    }

    private class FailingDriveAuthProvider : DriveAuthProvider {
        private val _state = MutableStateFlow(DriveAuthUiState())
        override val state: StateFlow<DriveAuthUiState> = _state.asStateFlow()
        override suspend fun restoreSession(): DriveAccountInfo? = null
        override suspend fun signInInteractive(): Result<DriveAccountInfo> =
            Result.failure(IllegalStateException("Вход отменён"))
        override suspend fun getAccessToken(forceRefresh: Boolean, interactive: Boolean): String? = null
        override suspend fun acquireFileAccessToken(fileId: String): String? = null
        override suspend fun signOut() {}
    }

    private class InMemoryStorage(
        private var state: CharacterListState,
        private val chars: MutableMap<String, Character>
    ) : CharacterStorage {
        override suspend fun saveCharacter(character: Character) {
            chars[character.uuid] = character
        }

        override suspend fun loadCharacter(uuid: String): Character? = chars[uuid]
        override suspend fun deleteCharacter(uuid: String) {
            chars.remove(uuid)
        }

        override suspend fun loadAllSummaries(): List<CharacterSummary> = state.characters
        override suspend fun saveSummaries(summaries: List<CharacterSummary>) {
            state = state.copy(characters = summaries)
        }

        override suspend fun loadListState(): CharacterListState = state
        override suspend fun saveListState(state: CharacterListState) {
            this.state = state
        }

        override suspend fun listCharacterUuids(): List<String> = chars.keys.toList()
        override suspend fun saveImage(uuid: String, fileName: String, bytes: ByteArray): String = ""
        override suspend fun getImagePath(uuid: String, fileName: String): String? = null
        override suspend fun deleteImage(uuid: String, fileName: String) {}
    }
}
