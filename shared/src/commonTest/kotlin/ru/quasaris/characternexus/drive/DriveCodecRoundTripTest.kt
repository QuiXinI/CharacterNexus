package ru.quasaris.characternexus.drive

import kotlinx.coroutines.runBlocking
import ru.quasaris.characternexus.model.Character
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull

class DriveCodecRoundTripTest {
    @Test
    fun fingerprintIgnoresLocalOnlyIdsAndChangesWithContent() {
        val base = Character(uuid = "local-one", id = 5, name = "Тест", currentHp = "24", folderUuid = "folderA")
        val sameOtherDevice = base.copy(uuid = "local-two", id = 99, folderUuid = "folderB", imageData = "avatar-id")
        assertEquals(
            DriveCharacterCodec.contentHash(base, null),
            DriveCharacterCodec.contentHash(sameOtherDevice, null)
        )
        val hpChanged = base.copy(currentHp = "19")
        assertNotEquals(
            DriveCharacterCodec.contentHash(base, null),
            DriveCharacterCodec.contentHash(hpChanged, null)
        )
        assertNotEquals(
            DriveCharacterCodec.contentHash(base, byteArrayOf(1, 2)),
            DriveCharacterCodec.contentHash(base, byteArrayOf(2, 3))
        )
    }

    @Test
    fun bundleRoundTripPreservesCharacterAndComputedHash() = runBlocking {
        val original = Character(uuid = "canonical-uuid-123", name = "Кирлиана", characterClass = "Чародей", level = "7", currentHp = "51")
        val (bytes, encodedHash) = DriveCharacterCodec.encodeBundle(original, original.uuid)
        assert(bytes.isNotEmpty())
        val decoded = DriveCharacterCodec.decodeBundle(bytes, original.uuid)
        assertNotNull(decoded)
        assertEquals("Кирлиана", decoded.character.name)
        assertEquals("7", decoded.character.level)
        assertEquals(original.uuid, decoded.canonicalUuid)
        assertEquals(encodedHash, decoded.computedHash)
    }
}
