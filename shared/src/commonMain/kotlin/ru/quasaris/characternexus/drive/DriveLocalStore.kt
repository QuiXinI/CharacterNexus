package ru.quasaris.characternexus.drive

import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import ru.quasaris.characternexus.getAppDataDir
import ru.quasaris.characternexus.platformFileSystem
import ru.quasaris.characternexus.util.generateUuid

@Serializable
data class PersistedDriveStore(
    val links: Map<String, DriveCharacterLink> = emptyMap(),
    val preferredVisibility: Map<String, CharacterDriveVisibility> = emptyMap(),
    val folderIdsByAccount: Map<String, String> = emptyMap(),
    val dismissedFileIdsByAccount: Map<String, Set<String>> = emptyMap(),
    val keptEmbeddedLinkKeys: Set<String> = emptySet(),
    val pendingOwnSyncPromptUuids: Set<String> = emptySet(),
    val autoDownloadMissing: Boolean = false,
    val deviceId: String = ""
)

@Serializable
data class CloudIndexEntry(
    val fileId: String,
    val resourceKey: String? = null,
    val canonicalUuid: String = "",
    val name: String = ""
)

@Serializable
data class CloudTombstone(
    val fileId: String = "",
    val canonicalUuid: String = "",
    val name: String = "",
    val deletedAt: Long = 0L,
    val writer: String = ""
)

@Serializable
data class CloudIndexDocument(
    val version: Int = 1,
    val entries: List<CloudIndexEntry> = emptyList(),
    val tombstones: List<CloudTombstone> = emptyList()
)

class DriveLocalStore {
    private val file = getAppDataDir().div("drive_sync_store.json")
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true; prettyPrint = false }

    fun load(): PersistedDriveStore {
        return try {
            if (!platformFileSystem.exists(file)) PersistedDriveStore(deviceId = generateUuid())
            else json.decodeFromString<PersistedDriveStore>(platformFileSystem.read(file) { readUtf8() })
                .let { if (it.deviceId.isBlank()) it.copy(deviceId = generateUuid()) else it }
        } catch (_: Throwable) {
            PersistedDriveStore(deviceId = generateUuid())
        }
    }

    fun save(state: PersistedDriveStore) {
        try {
            platformFileSystem.write(file) { writeUtf8(json.encodeToString(state)) }
        } catch (_: Throwable) {}
    }

    fun parseCloudIndex(bytes: ByteArray): CloudIndexDocument = try {
        json.decodeFromString<CloudIndexDocument>(bytes.decodeToString())
    } catch (_: Throwable) {
        CloudIndexDocument()
    }

    fun serializeCloudIndex(document: CloudIndexDocument): ByteArray =
        json.encodeToString(document).encodeToByteArray()
}
