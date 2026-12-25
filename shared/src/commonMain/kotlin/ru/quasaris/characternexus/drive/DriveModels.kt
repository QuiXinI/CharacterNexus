package ru.quasaris.characternexus.drive

import kotlinx.serialization.Serializable
import ru.quasaris.characternexus.model.EmbeddedDriveLink

const val DRIVE_FILE_SCOPE = "https://www.googleapis.com/auth/drive.file"
const val DRIVE_FOLDER_MIME = "application/vnd.google-apps.folder"
const val DRIVE_FILE_MIME = "application/zip"
const val SYNC_FOLDER_NAME = "Character Nexus Sync"
const val SYNC_INDEX_FILE_NAME = "character-nexus-index.json"
const val PROP_KIND = "cnKind"
const val KIND_CHARACTER = "character-v1"
const val KIND_INDEX = "index-v1"
const val KIND_FOLDER = "folder-v1"
const val PROP_HASH = "cnHash"
const val PROP_UPDATED_AT = "cnUpdatedAt"
const val PROP_WRITER = "cnWriter"
const val PROP_CANONICAL_UUID = "cnUuid"

@Serializable
enum class CharacterDriveVisibility {
    PRIVATE,
    LINK_PUBLIC
}

enum class DriveSyncAction {
    NONE,
    UPLOAD_LOCAL,
    DOWNLOAD_REMOTE,
    CONFLICT
}

fun decideDriveSyncAction(
    localContentHash: String,
    lastSyncedContentHash: String?,
    remoteContentHash: String?,
    isDirty: Boolean
): DriveSyncAction {
    val localChanged = isDirty || lastSyncedContentHash == null || localContentHash != lastSyncedContentHash
    val remoteChanged = remoteContentHash != null &&
        lastSyncedContentHash != null &&
        remoteContentHash != lastSyncedContentHash

    return when {
        localChanged && remoteChanged -> DriveSyncAction.CONFLICT
        localChanged -> DriveSyncAction.UPLOAD_LOCAL
        remoteChanged -> DriveSyncAction.DOWNLOAD_REMOTE
        else -> DriveSyncAction.NONE
    }
}

@Serializable
data class DriveCharacterLink(
    val localUuid: String,
    val accountKey: String = "",
    val fileId: String,
    val resourceKey: String? = null,
    val canonicalCharacterUuid: String,
    val visibility: CharacterDriveVisibility = CharacterDriveVisibility.PRIVATE,
    val publicPermissionId: String? = null,
    val lastSyncedContentHash: String? = null,
    val lastSyncedVersion: String? = null,
    val lastSyncedModifiedTime: String? = null,
    val lastUploadedAt: Long = 0L,
    val lastSyncedAt: Long = 0L,
    val localUpdatedAt: Long = 0L,
    val isDirty: Boolean = false,
    val canShare: Boolean = true,
    val isOwner: Boolean = true
)

@Serializable
data class DriveLinkPreferences(
    val preferredVisibility: Map<String, CharacterDriveVisibility> = emptyMap(),
    val lastKnownEmail: String? = null,
    val deviceId: String = ""
)

@Serializable
data class DriveAuthPersisted(
    val refreshToken: String? = null,
    val accessToken: String? = null,
    val expiresAt: Long = 0L,
    val accountEmail: String? = null,
    val accountDisplayName: String? = null
)

data class DriveAccountInfo(
    val key: String,
    val email: String,
    val displayName: String
)

data class DriveRemoteFile(
    val id: String,
    val name: String,
    val mimeType: String = "",
    val trashed: Boolean = false,
    val version: String? = null,
    val modifiedTime: String? = null,
    val headRevisionId: String? = null,
    val resourceKey: String? = null,
    val properties: Map<String, String> = emptyMap(),
    val webViewLink: String? = null,
    val canEdit: Boolean = true,
    val canShare: Boolean = true,
    val isOwner: Boolean = false,
    val isPublicLink: Boolean = false
) {
    val contentHash: String? get() = properties[PROP_HASH]
    val canonicalUuid: String? get() = properties[PROP_CANONICAL_UUID]
}

data class DriveCloudCharacterEntry(
    val fileId: String,
    val resourceKey: String? = null,
    val name: String,
    val canonicalUuid: String,
    val modifiedTime: String? = null,
    val updatedAt: Long = 0L,
    val writerLabel: String = "",
    val isOwner: Boolean = false,
    val alreadyOnDevice: Boolean = false,
    val matchingLocalCount: Int = 0,
    val localUuidOnDevice: String? = null
)

data class DriveShareTarget(
    val fileId: String,
    val resourceKey: String? = null,
    val characterName: String? = null
)

sealed class DriveLinkEvent {
    data class OpenShare(val target: DriveShareTarget) : DriveLinkEvent()
}

enum class DriveConflictChoice {
    KEEP_LOCAL,
    KEEP_REMOTE,
    SAVE_BOTH
}

data class DriveConflictBatchSummary(
    val total: Int,
    val resolved: Int,
    val errors: List<String> = emptyList()
)

data class DriveConflictPrompt(
    val localUuid: String,
    val characterName: String,
    val localModifiedAt: Long,
    val remoteModifiedTime: String?,
    val remoteUpdatedAt: Long,
    val remoteWriter: String
)

data class DriveAuthUiState(
    val isSignedIn: Boolean = false,
    val isBusy: Boolean = false,
    val email: String? = null,
    val displayName: String? = null,
    val needsInteractiveAuth: Boolean = false,
    val statusMessage: String? = null,
    val errorMessage: String? = null
)

data class DriveSyncUiItem(
    val localUuid: String,
    val characterName: String,
    val isLinked: Boolean = false,
    val isSyncing: Boolean = false,
    val visibility: CharacterDriveVisibility = CharacterDriveVisibility.PRIVATE,
    val lastSyncedAt: Long = 0L,
    val isDirty: Boolean = false,
    val statusText: String = "Не сохранён на Диске",
    val shareUrl: String? = null,
    val webViewLink: String? = null,
    val canShare: Boolean = true,
    val isOwner: Boolean = true,
    val lastError: String? = null
)

data class DriveRemoteImportPrompt(
    val accountEmail: String,
    val candidates: List<DriveCloudCharacterEntry>
)

data class DriveIncomingLinkPrompt(
    val target: DriveShareTarget,
    val message: String? = null
)

data class DriveSyncRunState(
    val isRunning: Boolean = false,
    val label: String? = null,
    val lastFinishedAt: Long = 0L,
    val lastSummary: String? = null,
    val progressCurrent: Int = 0,
    val progressTotal: Int = 0
)

data class RemoteImportProgressState(
    val isRunning: Boolean = false,
    val progressText: String? = null,
    val errors: Map<String, String> = emptyMap()
)

data class LocalCharacterMatchOption(
    val uuid: String,
    val title: String,
    val subtitle: String
)

enum class DuplicateDownloadAction {
    LINK_EXISTING,
    REPLACE_LOCAL,
    DOWNLOAD_COPY
}

data class DuplicateDownloadPrompt(
    val entry: DriveCloudCharacterEntry,
    val matches: List<LocalCharacterMatchOption>
)

data class DriveForeignLinkPrompt(
    val localUuid: String,
    val characterName: String,
    val link: EmbeddedDriveLink,
    val currentEmail: String? = null
)

data class DriveOwnSyncPrompt(
    val localUuid: String,
    val characterName: String
)

enum class EmbeddedDriveLinkAction {
    NONE,
    AUTO_ATTACH,
    PROMPT_FOREIGN
}

fun embeddedLinkDecisionKey(localUuid: String, fileId: String): String = "$localUuid|$fileId"

fun decideEmbeddedDriveLinkAction(
    embeddedFileId: String?,
    localLinkedFileId: String?,
    isSignedIn: Boolean,
    activeAccountKey: String?,
    embeddedAccountKey: String,
    isKeptDecision: Boolean
): EmbeddedDriveLinkAction {
    if (embeddedFileId.isNullOrBlank()) return EmbeddedDriveLinkAction.NONE
    if (localLinkedFileId == embeddedFileId) return EmbeddedDriveLinkAction.NONE
    if (localLinkedFileId != null) return EmbeddedDriveLinkAction.NONE
    if (isKeptDecision) {
        return if (isSignedIn && activeAccountKey != null) EmbeddedDriveLinkAction.AUTO_ATTACH else EmbeddedDriveLinkAction.NONE
    }
    if (isSignedIn && activeAccountKey != null && embeddedAccountKey.isNotBlank() && embeddedAccountKey == activeAccountKey) {
        return EmbeddedDriveLinkAction.AUTO_ATTACH
    }
    return EmbeddedDriveLinkAction.PROMPT_FOREIGN
}

data class DrivePlacement(
    val folderPath: List<String> = emptyList(),
    val orderInFolder: Int = -1
)

fun findRemoteDeletedLocalUuids(
    tombstones: List<CloudTombstone>,
    links: Map<String, DriveCharacterLink>
): Set<String> {
    if (tombstones.isEmpty() || links.isEmpty()) return emptySet()
    val fileIds = tombstones.mapNotNull { it.fileId.takeIf(String::isNotBlank) }.toSet()
    val fallbackCanonical = tombstones.filter { it.fileId.isBlank() }.map { it.canonicalUuid }.filter { it.isNotBlank() }.toSet()
    return links.values.filter { link ->
        link.fileId in fileIds || (link.canonicalCharacterUuid.isNotBlank() && link.canonicalCharacterUuid in fallbackCanonical)
    }.map { it.localUuid }.toSet()
}

internal enum class SyncOneOutcomeType { SKIPPED, UNCHANGED, UPLOADED, DOWNLOADED, CONFLICT, ERROR }
internal data class SyncOneOutcome(val type: SyncOneOutcomeType, val error: String? = null)
internal data class SyncBatchSummary(
    val total: Int = 0,
    val uploaded: Int = 0,
    val downloaded: Int = 0,
    val conflicts: Int = 0,
    val errors: Int = 0,
    val errorDetails: List<String> = emptyList()
)
