package ru.quasaris.characternexus.drive

import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import okio.Buffer
import ru.quasaris.characternexus.backend.ArchiveManager
import ru.quasaris.characternexus.backend.BundleImages
import ru.quasaris.characternexus.backend.ImageManager
import ru.quasaris.characternexus.model.Character
import ru.quasaris.characternexus.platformFileSystem
import ru.quasaris.characternexus.util.generateUuid

data class DecodedDriveCharacter(
    val character: Character,
    val canonicalUuid: String,
    val portraitBytes: ByteArray?,
    val originalBytes: ByteArray?,
    val computedHash: String,
    val placement: DrivePlacement? = null
)

object DriveCharacterCodec {
    private val hashJson = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        prettyPrint = false
    }

    fun contentHash(character: Character, portraitBytes: ByteArray?, folderPath: List<String>? = null): String {
        val normalized = character.copy(
            uuid = "canonical",
            id = 0,
            folderUuid = null,
            imageData = null,
            driveLink = null
        )
        val buffer = Buffer()
        buffer.writeUtf8(hashJson.encodeToString<Character>(normalized))
        buffer.writeByte(0)
        if (portraitBytes != null) buffer.write(portraitBytes)
        buffer.writeByte(0)
        if (folderPath != null) {
            buffer.writeUtf8(hashJson.encodeToString(folderPath.map { it.trim().lowercase() }))
        }
        return buffer.sha256().hex()
    }

    fun localPortraitBytes(character: Character): Pair<ByteArray?, ByteArray?> {
        val imageData = character.imageData ?: return null to null
        val portraitPath = ImageManager.getPortraitFile(imageData, character.uuid)
        val originalPath = ImageManager.getOriginalFile(imageData, character.uuid)
        val portrait = if (platformFileSystem.exists(portraitPath)) platformFileSystem.read(portraitPath) { readByteArray() } else null
        val original = if (platformFileSystem.exists(originalPath)) platformFileSystem.read(originalPath) { readByteArray() } else null
        return (portrait ?: original) to original
    }

    suspend fun encodeBundle(
        character: Character,
        canonicalUuid: String,
        folderPath: List<String>? = emptyList(),
        orderInFolder: Int = -1
    ): Pair<ByteArray, String> {
        val (portrait, original) = localPortraitBytes(character)
        val remoteChar = character.copy(uuid = canonicalUuid, folderUuid = null)
        val hash = contentHash(remoteChar, portrait, folderPath)
        val bytes = ArchiveManager.getExportBundleBytes(
            listOf(remoteChar),
            emptyList(),
            emptyList(),
            imagesOverride = BundleImages(portrait, original),
            folderPath = folderPath,
            orderInFolder = orderInFolder
        )
        return bytes to hash
    }

    suspend fun decodeBundle(bytes: ByteArray, fallbackCanonicalUuid: String? = null): DecodedDriveCharacter? {
        val bundle = ArchiveManager.importBundle(bytes)
        val first = bundle.characters.firstOrNull() ?: return null
        val canonical = fallbackCanonicalUuid ?: first.originalUuid
        val hash = contentHash(first.character, first.portraitBytes ?: first.originalBytes, first.folderPath)
        return DecodedDriveCharacter(
            character = first.character,
            canonicalUuid = canonical,
            portraitBytes = first.portraitBytes,
            originalBytes = first.originalBytes,
            computedHash = hash,
            placement = first.folderPath?.let { DrivePlacement(it, first.orderInFolder) }
        )
    }

    suspend fun saveDecodedImages(
        characterUuid: String,
        decoded: DecodedDriveCharacter,
        existingLocalImageData: String? = null
    ): Character {
        val portrait = decoded.portraitBytes
        val original = decoded.originalBytes
        if (portrait != null || original != null) {
            val imageId = generateUuid()
            val charWithImage = decoded.character.copy(uuid = characterUuid, imageData = imageId)
            ImageManager.saveSyncImageBytes(
                characterUuid = characterUuid,
                portraitBytes = portrait ?: original,
                originalBytes = original ?: portrait
            )
            return charWithImage
        }

        val hasLocalAvatar = existingLocalImageData != null &&
            platformFileSystem.exists(ImageManager.getPortraitFile(existingLocalImageData, characterUuid))
        if (hasLocalAvatar && !decoded.character.imageData.isNullOrBlank()) {
            return decoded.character.copy(uuid = characterUuid, imageData = existingLocalImageData)
        }

        if (existingLocalImageData != null || hasLocalAvatar) {
            ImageManager.saveSyncImageBytes(characterUuid, portraitBytes = null, originalBytes = null)
        }
        return decoded.character.copy(uuid = characterUuid, imageData = null)
    }

    fun baseProperties(hash: String, canonicalUuid: String, updatedAt: Long, writerLabel: String): Map<String, String> = mapOf(
        PROP_KIND to KIND_CHARACTER,
        PROP_HASH to hash,
        PROP_CANONICAL_UUID to canonicalUuid,
        PROP_UPDATED_AT to updatedAt.toString(),
        PROP_WRITER to writerLabel.take(100)
    )
}
