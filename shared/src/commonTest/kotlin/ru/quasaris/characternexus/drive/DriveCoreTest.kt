package ru.quasaris.characternexus.drive

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class DriveCoreTest {
    @Test
    fun syncActionDetectsLocalRemoteAndConflict() {
        assertEquals(DriveSyncAction.NONE, decideDriveSyncAction("a", "a", "a", false))
        assertEquals(DriveSyncAction.UPLOAD_LOCAL, decideDriveSyncAction("b", "a", "a", true))
        assertEquals(DriveSyncAction.UPLOAD_LOCAL, decideDriveSyncAction("b", "a", "a", false))
        assertEquals(DriveSyncAction.DOWNLOAD_REMOTE, decideDriveSyncAction("a", "a", "b", false))
        assertEquals(DriveSyncAction.CONFLICT, decideDriveSyncAction("b", "a", "c", true))
        assertEquals(DriveSyncAction.CONFLICT, decideDriveSyncAction("b", "a", "c", false))
    }

    @Test
    fun syncActionTreatsRemoteMetadataOnlyVersionChangeAsUnchangedWhenHashMatches() {
        assertEquals(DriveSyncAction.UPLOAD_LOCAL, decideDriveSyncAction("local-new", "base", "base", false))
        assertEquals(DriveSyncAction.NONE, decideDriveSyncAction("base", "base", "base", false))
    }

    @Test
    fun shareLinkRoundTripAndFallbackFormats() {
        val target = DriveShareTarget("1AbCdEfGhIjKlMnOpQr", "rk+/=-_~value", "Гэндальф & Компания")
        val url = DriveLinks.webShareUrl(target)
        assertEquals(target, DriveLinks.parse(url))
        assertEquals(target.fileId, DriveLinks.parse(DriveLinks.nativeDeepLink(target))?.fileId)
        assertEquals(target.resourceKey, DriveLinks.parse(DriveLinks.nativeDeepLink(target))?.resourceKey)
        assertEquals(target, DriveLinks.parse(DriveLinks.webAppUrl(target)))
        assertEquals(
            "1AbCdEfGhIjKlMnOpQr",
            DriveLinks.parse("https://drive.google.com/file/d/1AbCdEfGhIjKlMnOpQr/view?usp=sharing")?.fileId
        )
        assertNotNull(DriveLinks.parse("characternexus://drive?f=1AbCdEfGhIjKlMnOpQr"))
        assertNull(DriveLinks.parse("https://example.com/?f=short"))
        assertNull(DriveLinks.parse(""))
    }

    @Test
    fun embeddedLinkDispositionHandlesOwnForeignNoAccountAndKept() {
        val fileId = "1AbCdEfGhIjKlMnOpQr"
        assertEquals(
            EmbeddedDriveLinkAction.NONE,
            decideEmbeddedDriveLinkAction(null, null, true, "accA", "accA", false)
        )
        assertEquals(
            EmbeddedDriveLinkAction.NONE,
            decideEmbeddedDriveLinkAction(fileId, fileId, true, "accB", "accA", false)
        )
        assertEquals(
            EmbeddedDriveLinkAction.NONE,
            decideEmbeddedDriveLinkAction(fileId, "otherFile", true, "accB", "accA", false)
        )
        assertEquals(
            EmbeddedDriveLinkAction.AUTO_ATTACH,
            decideEmbeddedDriveLinkAction(fileId, null, true, "accA", "accA", false)
        )
        assertEquals(
            EmbeddedDriveLinkAction.PROMPT_FOREIGN,
            decideEmbeddedDriveLinkAction(fileId, null, true, "accB", "accA", false)
        )
        assertEquals(
            EmbeddedDriveLinkAction.PROMPT_FOREIGN,
            decideEmbeddedDriveLinkAction(fileId, null, false, null, "accA", false)
        )
        assertEquals(
            EmbeddedDriveLinkAction.NONE,
            decideEmbeddedDriveLinkAction(fileId, null, false, null, "accA", true)
        )
        assertEquals(
            EmbeddedDriveLinkAction.AUTO_ATTACH,
            decideEmbeddedDriveLinkAction(fileId, null, true, "accB", "accA", true)
        )
    }

    @Test
    fun persistedStoreDecodesLegacyJsonWithoutEmbeddedLinkFields() {
        val json = kotlinx.serialization.json.Json { ignoreUnknownKeys = true }
        val legacy = """{"links":{},"preferredVisibility":{},"folderIdsByAccount":{},"dismissedFileIdsByAccount":{},"deviceId":"dev1"}"""
        val decoded = json.decodeFromString(PersistedDriveStore.serializer(), legacy)
        assertEquals("dev1", decoded.deviceId)
        assertEquals(emptySet(), decoded.keptEmbeddedLinkKeys)
        assertEquals(emptySet(), decoded.pendingOwnSyncPromptUuids)
    }

    @Test
    fun tombstonesMatchByFileIdAndDoNotTouchSiblingLinksWithSameCanonicalUuid() {
        val tombstones = listOf(CloudTombstone(fileId = "file-A", canonicalUuid = "canon-1", name = "Гэндальф", deletedAt = 10L))
        val links = mapOf(
            "local-1" to DriveCharacterLink(localUuid = "local-1", fileId = "file-A", canonicalCharacterUuid = "canon-1"),
            "local-copy" to DriveCharacterLink(localUuid = "local-copy", fileId = "file-B", canonicalCharacterUuid = "canon-1"),
            "local-other" to DriveCharacterLink(localUuid = "local-other", fileId = "file-C", canonicalCharacterUuid = "canon-2")
        )
        assertEquals(setOf("local-1"), findRemoteDeletedLocalUuids(tombstones, links))
        assertEquals(emptySet(), findRemoteDeletedLocalUuids(emptyList(), links))
    }

    @Test
    fun cloudIndexDocumentTombstonesSurviveRoundTripAndLegacyJsonDecodes() {
        val store = DriveLocalStore()
        val legacy = store.parseCloudIndex("""{"version":1,"entries":[{"fileId":"f1","name":"Тест"}]}""".encodeToByteArray())
        assertEquals(1, legacy.entries.size)
        assertEquals(emptyList(), legacy.tombstones)

        val withTombstone = legacy.copy(
            tombstones = listOf(CloudTombstone(fileId = "f1", canonicalUuid = "c1", name = "Тест", deletedAt = 123L))
        )
        val parsed = store.parseCloudIndex(store.serializeCloudIndex(withTombstone))
        assertEquals(withTombstone, parsed)
    }

    @Test
    fun pkceMatchesRfc7636Vector() {
        val verifier = "dBjftJeZ4CVP-mB92K27uhbUJU1p1r_wW1gFWFOEjXk"
        assertEquals("E9Melhoa2OwvFrEMTJguCHaoeK1t8URWbuGJSstw-cM", DrivePkce.challenge(verifier))
    }

    @Test
    fun queryParserDecodesUnicodeAndSpecialChars() {
        val map = DriveLinks.parseQuery("a=%D0%9F%D1%80%D0%B8%D0%B2%D0%B5%D1%82&b=x+y%26z")
        assertEquals("Привет", map["a"])
        assertEquals("x y&z", map["b"])
    }
}
