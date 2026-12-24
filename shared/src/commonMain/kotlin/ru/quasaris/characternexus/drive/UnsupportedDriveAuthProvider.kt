package ru.quasaris.characternexus.drive

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

class UnsupportedDriveAuthProvider : DriveAuthProvider {
    private val _state = MutableStateFlow(DriveAuthUiState(statusMessage = "Google Drive недоступен на этой платформе"))
    override val state = _state.asStateFlow()

    override suspend fun restoreSession(): DriveAccountInfo? = null
    override suspend fun signInInteractive(): Result<DriveAccountInfo> =
        Result.failure(IllegalStateException("Google Drive недоступен на этой платформе"))
    override suspend fun getAccessToken(forceRefresh: Boolean, interactive: Boolean): String? = null
    override suspend fun acquireFileAccessToken(fileId: String): String? = null
    override suspend fun signOut() { _state.value = DriveAuthUiState() }
}
