package ru.quasaris.characternexus.drive

private object NoOpDriveBackgroundSyncBridge : DriveBackgroundSyncBridge {
    override fun update(snapshot: DriveSyncProgressSnapshot) = Unit
}

actual fun createDriveBackgroundSyncBridge(): DriveBackgroundSyncBridge = NoOpDriveBackgroundSyncBridge
