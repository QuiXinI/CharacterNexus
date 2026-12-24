@file:OptIn(ExperimentalWasmJsInterop::class)

package ru.quasaris.characternexus.drive

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.browser.window
import kotlinx.datetime.Clock
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.js.ExperimentalWasmJsInterop

actual fun createDriveAuthProvider(): DriveAuthProvider = WasmDriveAuthProvider()

private class WasmDriveAuthProvider : DriveAuthProvider {
    private val _state = MutableStateFlow(DriveAuthUiState())
    override val state = _state.asStateFlow()

    private val persistence = DriveAuthPersistence()
    private var cachedToken: String? = null
    private var tokenExpiresAt: Long = 0L

    override suspend fun restoreSession(): DriveAccountInfo? {
        val saved = persistence.load()
        if (!saved.accessToken.isNullOrBlank() && saved.expiresAt > Clock.System.now().toEpochMilliseconds() + 60_000) {
            val info = runCatching { fetchDriveAccountInfo(saved.accessToken) }.getOrNull()
            if (info != null) {
                cachedToken = saved.accessToken
                tokenExpiresAt = saved.expiresAt
                _state.value = DriveAuthUiState(isSignedIn = true, email = info.email, displayName = info.displayName)
                return info
            }
        }
        if (saved.accountEmail != null) {
            _state.value = DriveAuthUiState(
                email = saved.accountEmail,
                needsInteractiveAuth = true,
                statusMessage = "Токен истёк - нажмите \"Войти\" для продолжения синхронизации"
            )
        }
        return null
    }

    override suspend fun signInInteractive(): Result<DriveAccountInfo> = runCatching {
        _state.value = _state.value.copy(isBusy = true, errorMessage = null, statusMessage = "Вход в Google…")
        try {
            val result = openTokenPopup(onePickFileId = null)
            val info = fetchDriveAccountInfo(result.accessToken)
            cachedToken = result.accessToken
            tokenExpiresAt = result.expiresAt
            persistence.save(
                DriveAuthPersisted(
                    accessToken = result.accessToken,
                    expiresAt = result.expiresAt,
                    accountEmail = info.email,
                    accountDisplayName = info.displayName
                )
            )
            _state.value = DriveAuthUiState(isSignedIn = true, email = info.email, displayName = info.displayName)
            info
        } catch (t: Throwable) {
            _state.value = _state.value.copy(isBusy = false, errorMessage = t.message ?: "Ошибка входа")
            throw t
        }
    }

    override suspend fun getAccessToken(forceRefresh: Boolean, interactive: Boolean): String? {
        if (!forceRefresh && !cachedToken.isNullOrBlank() && tokenExpiresAt > Clock.System.now().toEpochMilliseconds() + 60_000) {
            return cachedToken
        }
        if (interactive) {
            val info = signInInteractive().getOrNull() ?: return null
            return cachedToken
        }
        _state.value = _state.value.copy(isSignedIn = false, needsInteractiveAuth = true)
        return null
    }

    override suspend fun acquireFileAccessToken(fileId: String): String? {
        _state.value = _state.value.copy(isBusy = true, statusMessage = "Подтвердите доступ к файлу Google…")
        return try {
            val result = openTokenPopup(onePickFileId = fileId)
            val info = fetchDriveAccountInfo(result.accessToken)
            cachedToken = result.accessToken
            tokenExpiresAt = result.expiresAt
            persistence.save(
                DriveAuthPersisted(
                    accessToken = result.accessToken,
                    expiresAt = result.expiresAt,
                    accountEmail = info.email,
                    accountDisplayName = info.displayName
                )
            )
            _state.value = DriveAuthUiState(isSignedIn = true, email = info.email, displayName = info.displayName)
            result.accessToken
        } catch (t: Throwable) {
            _state.value = _state.value.copy(isBusy = false, errorMessage = t.message ?: "Доступ к файлу не предоставлен")
            null
        }
    }

    override suspend fun signOut() {
        val token = cachedToken
        cachedToken = null
        tokenExpiresAt = 0L
        persistence.clear()
        _state.value = DriveAuthUiState()
        if (token != null) {
            runCatching { revokeTokenJs(token) }
        }
    }

    private data class WebTokenResult(val accessToken: String, val expiresAt: Long)

    private suspend fun openTokenPopup(onePickFileId: String?): WebTokenResult {
        val state = DrivePkce.newState()
        val redirectUri = currentRedirectUriJs()
        val params = mutableListOf(
            "client_id" to DriveClientConfig.WEB_CLIENT_ID,
            "redirect_uri" to redirectUri,
            "response_type" to "token",
            "scope" to DRIVE_FILE_SCOPE,
            "state" to state,
            "include_granted_scopes" to "true"
        )
        if (onePickFileId != null) {
            params += "prompt" to "consent"
            params += "trigger_onepick" to "true"
            params += "file_ids" to onePickFileId
        } else {
            params += "prompt" to ""
        }
        val url = "https://accounts.google.com/o/oauth2/v2/auth?" +
            params.joinToString("&") { "${urlEncode(it.first)}=${urlEncode(it.second)}" }

        return coroutineScope {
            val deferred = CompletableDeferred<WebTokenResult>()
            installMessageListenerJs(
                state,
                { token, expiresIn, _ ->
                    val seconds = expiresIn.toLongOrNull() ?: 3600L
                    deferred.complete(WebTokenResult(token, Clock.System.now().toEpochMilliseconds() + seconds * 1000L))
                },
                { error ->
                    deferred.completeExceptionally(IllegalStateException(error))
                }
            )
            openPopupJs(url)
            if (!hasOpenPopupJs()) {
                deferred.completeExceptionally(IllegalStateException("Браузер заблокировал всплывающее окно входа"))
            }
            try {
                withTimeout(5 * 60_000L) { deferred.await() }
            } finally {
                closePopupJs()
            }
        }
    }
}

private fun currentRedirectUriJs(): String = js(
    "(() => { const u = new URL(window.location.href); u.hash=''; u.search=''; let p=u.pathname; if (!p.endsWith('/')) p = p.substring(0, p.lastIndexOf('/')+1); u.pathname=p; return u.toString(); })()"
)

private fun installMessageListenerJs(
    state: String,
    onToken: (String, String, String) -> Unit,
    onError: (String) -> Unit
): Unit = js(
    """
    (() => {
        if (window.__cnOAuthListener) {
            window.removeEventListener('message', window.__cnOAuthListener);
        }
        window.__cnOAuthCleanup = function() {
            if (window.__cnOAuthPopupTimer) { clearInterval(window.__cnOAuthPopupTimer); window.__cnOAuthPopupTimer = null; }
            if (window.__cnOAuthPopupCloseTimer) { clearInterval(window.__cnOAuthPopupCloseTimer); window.__cnOAuthPopupCloseTimer = null; }
        };
        const handler = (event) => {
            if (event.origin !== window.location.origin) return;
            const d = event.data;
            if (!d || d.source !== 'cn-oauth-callback' || d.state !== state) return;
            window.removeEventListener('message', handler);
            window.__cnOAuthListener = null;
            if (window.__cnOAuthCleanup) window.__cnOAuthCleanup();
            if (d.error) { onError(d.error_description || d.error); return; }
            if (!d.access_token) { onError('Google не вернул токен'); return; }
            onToken(d.access_token, d.expires_in || '3600', d.picked_file_ids || '');
        };
        window.__cnOAuthListener = handler;
        window.addEventListener('message', handler);
        window.__cnOAuthPopupTimer = setInterval(() => {
            try {
                if (window.__cnOAuthPopup && window.__cnOAuthPopup.closed) {
                    window.removeEventListener('message', handler);
                    window.__cnOAuthListener = null;
                    if (window.__cnOAuthCleanup) window.__cnOAuthCleanup();
                    onError('Окно входа Google было закрыто');
                }
            } catch (e) {}
        }, 600);
    })()
    """
)

private fun openPopupJs(url: String): Unit = js(
    "window.__cnOAuthPopup = window.open(url, 'cn_oauth_popup', 'width=520,height=680,resizable=yes,scrollbars=yes'); if (!window.__cnOAuthPopup) { /* blocked */ }"
)

private fun hasOpenPopupJs(): Boolean = js("!!window.__cnOAuthPopup")

private fun closePopupJs(): Unit = js(
    "try { if (window.__cnOAuthPopup && !window.__cnOAuthPopup.closed) window.__cnOAuthPopup.close(); } catch(e) {} window.__cnOAuthPopup = null;"
)

private fun revokeTokenJs(token: String): Unit = js(
    "fetch('https://oauth2.googleapis.com/revoke?token=' + encodeURIComponent(token), { method: 'POST' }).catch(() => {})"
)
