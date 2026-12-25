package ru.quasaris.characternexus.drive

data class DriveSyncProgressSnapshot(
    val isRunning: Boolean,
    val label: String?,
    val progressCurrent: Int = 0,
    val progressTotal: Int = 0
)

interface DriveBackgroundSyncBridge {
    fun update(snapshot: DriveSyncProgressSnapshot)
}

expect fun createDriveBackgroundSyncBridge(): DriveBackgroundSyncBridge
