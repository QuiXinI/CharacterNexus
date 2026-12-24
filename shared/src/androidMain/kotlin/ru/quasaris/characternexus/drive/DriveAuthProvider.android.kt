package ru.quasaris.characternexus.drive

import android.accounts.Account
import android.content.Context
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.AuthorizationResult
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.auth.api.identity.RevokeAccessRequest
import com.google.android.gms.auth.api.identity.ClearTokenRequest
import com.google.android.gms.common.api.Scope
import com.google.android.gms.tasks.Task
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import ru.quasaris.characternexus.platformContext
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

actual fun createDriveAuthProvider(): DriveAuthProvider = AndroidDriveAuthProvider()

private class AndroidDriveAuthProvider : DriveAuthProvider {
    private val _state = MutableStateFlow(DriveAuthUiState())
    override val state = _state.asStateFlow()

    private val persistence = DriveAuthPersistence()
    private var selectedEmail: String? = persistence.load().accountEmail
    private var cachedToken: String? = null
    private var tokenExpiresAt: Long = 0L

    private val context: Context get() = platformContext.androidContext

    override suspend fun restoreSession(): DriveAccountInfo? {
        val email = selectedEmail ?: return null
        return try {
            val token = requestToken(interactive = false, accountEmail = email, onePickFileId = null)
            val info = fetchDriveAccountInfo(token)
            selectedEmail = info.email
            cacheToken(token)
            persistAccount(info)
            _state.value = DriveAuthUiState(isSignedIn = true, email = info.email, displayName = info.displayName)
            info
        } catch (_: Throwable) {
            _state.value = DriveAuthUiState(
                email = selectedEmail,
                needsInteractiveAuth = true,
                statusMessage = "Нажмите \"Войти с Google\", чтобы подтвердить доступ к Диску"
            )
            null
        }
    }

    override suspend fun signInInteractive(): Result<DriveAccountInfo> = runCatching {
        _state.value = _state.value.copy(isBusy = true, statusMessage = "Открываем окно входа в Google…", errorMessage = null)
        try {
            val token = requestToken(
                interactive = true,
                accountEmail = null,
                onePickFileId = null
            )
            val info = fetchDriveAccountInfo(token)
            selectedEmail = info.email
            cacheToken(token)
            persistAccount(info)
            _state.value = DriveAuthUiState(isSignedIn = true, email = info.email, displayName = info.displayName)
            info
        } catch (t: Throwable) {
            val readable = t.message?.takeIf { it.isNotBlank() } ?: describeAndroidAuthError(t)
            _state.value = _state.value.copy(isBusy = false, isSignedIn = false, errorMessage = readable)
            throw IllegalStateException(readable, t)
        }
    }

    override suspend fun getAccessToken(forceRefresh: Boolean, interactive: Boolean): String? {
        if (!forceRefresh && !cachedToken.isNullOrBlank() && tokenExpiresAt > System.currentTimeMillis() + 60_000) {
            return cachedToken
        }
        return try {
            val token = requestToken(interactive = interactive, accountEmail = selectedEmail, onePickFileId = null)
            cacheToken(token)
            _state.value = _state.value.copy(needsInteractiveAuth = false)
            token
        } catch (_: Throwable) {
            _state.value = _state.value.copy(isSignedIn = false, needsInteractiveAuth = true, statusMessage = "Требуется подтверждение доступа к Диску")
            null
        }
    }

    override suspend fun acquireFileAccessToken(fileId: String): String? {
        _state.value = _state.value.copy(isBusy = true, statusMessage = "Подтвердите файл в окне Google…")
        return try {
            val token = requestToken(interactive = true, accountEmail = selectedEmail, onePickFileId = fileId)
            cacheToken(token)
            val info = fetchDriveAccountInfo(token)
            selectedEmail = info.email
            persistAccount(info)
            _state.value = DriveAuthUiState(isSignedIn = true, email = info.email, displayName = info.displayName)
            token
        } catch (t: Throwable) {
            val readable = t.message?.takeIf { it.isNotBlank() } ?: describeAndroidAuthError(t)
            _state.value = _state.value.copy(isBusy = false, errorMessage = readable)
            null
        }
    }

    override suspend fun signOut() {
        val token = cachedToken
        cachedToken = null
        tokenExpiresAt = 0L
        selectedEmail = null
        persistence.clear()
        _state.value = DriveAuthUiState()
        try {
            if (token != null) {
                Identity.getAuthorizationClient(context).clearToken(
                    ClearTokenRequest.builder().setToken(token).build()
                ).awaitTask()
            }
            Identity.getAuthorizationClient(context).revokeAccess(
                RevokeAccessRequest.builder().setScopes(listOf(Scope(DRIVE_FILE_SCOPE))).build()
            ).awaitTask()
        } catch (_: Throwable) {}
    }

    private suspend fun requestToken(
        interactive: Boolean,
        accountEmail: String?,
        onePickFileId: String?,
        promptMode: Int? = null
    ): String {
        val builder = AuthorizationRequest.builder().setRequestedScopes(listOf(Scope(DRIVE_FILE_SCOPE)))
        if (accountEmail != null) {
            builder.setAccount(Account(accountEmail, "com.google"))
        }
        if (onePickFileId != null) {
            builder.setOptOutIncludingGrantedScopes(true)
            builder.setPrompt(AuthorizationRequest.Prompt.CONSENT)
            builder.addResourceParameter(AuthorizationRequest.ResourceParameter.PICKER_OAUTH_TRIGGER, "true")
            builder.addResourceParameter(AuthorizationRequest.ResourceParameter.PICKER_FILE_IDS, onePickFileId)
        } else if (promptMode != null) {
            builder.setPrompt(promptMode)
        }

        val client = Identity.getAuthorizationClient(AndroidDriveAuthBridge.currentActivity() ?: context)
        var result: AuthorizationResult = try {
            client.authorize(builder.build()).awaitTask()
        } catch (t: Throwable) {
            throw IllegalStateException(describeAndroidAuthError(t), t)
        }

        var rounds = 0
        while (result.hasResolution() && rounds < 3) {
            if (!interactive) throw DriveAuthRequiredException("Требуется подтверждение доступа в окне Google")
            val pendingIntent = result.pendingIntent ?: throw DriveAuthRequiredException("Google не вернул окно подтверждения")
            try {
                result = AndroidDriveAuthBridge.launchResolution(pendingIntent)
            } catch (t: Throwable) {
                throw IllegalStateException(t.message ?: describeAndroidAuthError(t), t)
            }
            rounds++
        }

        if (result.hasResolution()) {
            throw DriveAuthRequiredException("Google запросил слишком много шагов подтверждения подряд - попробуйте ещё раз")
        }
        val token = result.accessToken ?: throw DriveAuthRequiredException("Google не вернул токен доступа (проверьте SHA-1 Android-клиента и тестовый аккаунт)")
        if (!result.grantedScopes.contains(DRIVE_FILE_SCOPE)) {
            throw DriveAuthRequiredException("Разрешение drive.file не выдано - нажмите \"Войти\" и разрешите доступ к Google Диску")
        }
        return token
    }

    private fun cacheToken(token: String) {
        cachedToken = token
        tokenExpiresAt = System.currentTimeMillis() + 50L * 60_000L
    }

    private fun persistAccount(info: DriveAccountInfo) {
        persistence.save(
            DriveAuthPersisted(
                accountEmail = info.email,
                accountDisplayName = info.displayName
            )
        )
    }

    private suspend fun <T> Task<T>.awaitTask(): T = suspendCancellableCoroutine { continuation ->
        addOnCompleteListener { task ->
            if (task.isSuccessful) {
                continuation.resume(task.result)
            } else {
                continuation.resumeWithException(task.exception ?: IllegalStateException("Google Play services task failed"))
            }
        }
    }
}
