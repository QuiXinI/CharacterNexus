package ru.quasaris.characternexus.drive

import io.ktor.client.*
import io.ktor.client.plugins.*
import io.ktor.client.request.*
import io.ktor.client.request.forms.*
import io.ktor.client.statement.*
import io.ktor.http.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.CancellableContinuation
import kotlinx.serialization.json.*
import ru.quasaris.characternexus.getPlatform
import java.awt.Desktop
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.URI
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.time.Duration.Companion.minutes

actual fun createDriveAuthProvider(): DriveAuthProvider = JvmDriveAuthProvider()

private class JvmDriveAuthProvider : DriveAuthProvider {
    private val _state = kotlinx.coroutines.flow.MutableStateFlow(DriveAuthUiState())
    override val state = _state.asStateFlow()

    private val persistence = DriveAuthPersistence()
    private val persistedInitial = persistence.load()
    private val http = HttpClient {
        install(HttpTimeout) { requestTimeoutMillis = 30_000; connectTimeoutMillis = 15_000 }
    }
    private val json = Json { ignoreUnknownKeys = true }
    private val clientSecret: String? =
        System.getProperty("characternexus.drive.desktopSecret")?.takeIf { it.isNotBlank() }

    private var refreshToken: String? = persistedInitial.refreshToken
    private var cachedToken: String? = persistedInitial.accessToken
    private var tokenExpiresAt: Long = persistedInitial.expiresAt

    override suspend fun restoreSession(): DriveAccountInfo? {
        val now = System.currentTimeMillis()
        if (!cachedToken.isNullOrBlank() && tokenExpiresAt > now + 60_000) {
            val info = runCatching { fetchDriveAccountInfo(cachedToken!!) }.getOrNull()
            if (info != null) {
                publishSignedIn(info)
                return info
            }
        }
        if (!refreshToken.isNullOrBlank()) {
            val token = runCatching { refreshAccessToken() }.getOrNull()
            if (token != null) {
                val info = runCatching { fetchDriveAccountInfo(token) }.getOrNull()
                if (info != null) {
                    publishSignedIn(info)
                    return info
                }
            }
        }
        if (_state.value.email == null) {
            persistedInitial.accountEmail?.let { email ->
                _state.value = DriveAuthUiState(email = email, needsInteractiveAuth = true, statusMessage = "Сессия истекла - войдите снова")
            }
        }
        return null
    }

    override suspend fun signInInteractive(): Result<DriveAccountInfo> = runCatching {
        setBusy("Откройте браузер и подтвердите доступ…")
        try {
            val tokenData = runBrowserCodeFlow(onePickFileId = null)
            if (!tokenData.refreshToken.isNullOrBlank()) refreshToken = tokenData.refreshToken
            cachedToken = tokenData.accessToken
            tokenExpiresAt = tokenData.expiresAt
            val info = fetchDriveAccountInfo(tokenData.accessToken)
            publishSignedIn(info)
            persist()
            info
        } catch (t: Throwable) {
            _state.value = _state.value.copy(isBusy = false, errorMessage = t.message ?: "Ошибка входа")
            throw t
        }
    }

    override suspend fun getAccessToken(forceRefresh: Boolean, interactive: Boolean): String? {
        if (!forceRefresh && !cachedToken.isNullOrBlank() && tokenExpiresAt > System.currentTimeMillis() + 60_000) {
            return cachedToken
        }
        if (!refreshToken.isNullOrBlank()) {
            val refreshed = refreshAccessToken()
            if (refreshed != null) return refreshed
        }
        if (interactive) {
            return signInInteractive().getOrNull()?.let { getAccessToken(forceRefresh = true, interactive = false) }
        }
        _state.value = _state.value.copy(needsInteractiveAuth = true, statusMessage = "Требуется повторный вход в Google")
        return null
    }

    override suspend fun acquireFileAccessToken(fileId: String): String? {
        getAccessToken(forceRefresh = false, interactive = true)?.let { existingToken ->
            val accessible = runCatching {
                val r = http.get("https://www.googleapis.com/drive/v3/files/$fileId") {
                    header(HttpHeaders.Authorization, "Bearer $existingToken")
                    parameter("fields", "id")
                }
                r.status.value in 200..299
            }.getOrDefault(false)
            if (accessible) return existingToken
        }

        setBusy("Подтвердите доступ к выбранному файлу в браузере…")
        return try {
            val tokenData = runBrowserCodeFlow(onePickFileId = fileId)
            if (!tokenData.refreshToken.isNullOrBlank()) refreshToken = tokenData.refreshToken
            cachedToken = tokenData.accessToken
            tokenExpiresAt = tokenData.expiresAt
            val info = fetchDriveAccountInfo(tokenData.accessToken)
            publishSignedIn(info)
            persist()
            tokenData.accessToken
        } catch (t: Throwable) {
            _state.value = _state.value.copy(isBusy = false, errorMessage = t.message ?: "Доступ к файлу не предоставлен")
            null
        }
    }

    override suspend fun signOut() {
        val tokenToRevoke = cachedToken ?: refreshToken
        refreshToken = null
        cachedToken = null
        tokenExpiresAt = 0L
        persistence.clear()
        _state.value = DriveAuthUiState()
        if (tokenToRevoke != null) {
            runCatching {
                http.post("https://oauth2.googleapis.com/revoke") {
                    contentType(ContentType.Application.FormUrlEncoded)
                    setBody("token=${urlEncode(tokenToRevoke)}")
                }
            }
        }
    }

    private data class TokenBundle(
        val accessToken: String,
        val refreshToken: String?,
        val expiresAt: Long
    )

    private suspend fun refreshAccessToken(): String? = withContext(Dispatchers.IO) {
        val currentRefresh = refreshToken ?: return@withContext null
        val params = mutableMapOf(
            "client_id" to DriveClientConfig.DESKTOP_CLIENT_ID,
            "refresh_token" to currentRefresh,
            "grant_type" to "refresh_token"
        )
        clientSecret?.let { params["client_secret"] = it }
        val response = http.post("https://oauth2.googleapis.com/token") {
            contentType(ContentType.Application.FormUrlEncoded)
            setBody(params.entries.joinToString("&") { "${urlEncode(it.key)}=${urlEncode(it.value)}" })
        }
        if (response.status.value !in 200..299) {
            val body = response.bodyAsText()
            if (body.contains("invalid_grant")) {
                refreshToken = null
                cachedToken = null
                persistence.save(DriveAuthPersisted(accountEmail = _state.value.email))
                _state.value = _state.value.copy(isSignedIn = false, needsInteractiveAuth = true)
            }
            return@withContext null
        }
        val obj = json.parseToJsonElement(response.bodyAsText()).jsonObject
        val access = obj["access_token"]?.jsonPrimitive?.contentOrNull ?: return@withContext null
        cachedToken = access
        tokenExpiresAt = System.currentTimeMillis() + (obj["expires_in"]?.jsonPrimitive?.contentOrNull?.toLongOrNull() ?: 3600L) * 1000L
        persist()
        access
    }

    private suspend fun runBrowserCodeFlow(onePickFileId: String?): TokenBundle = withContext(Dispatchers.IO) {
        val serverSocket = ServerSocket(0, 4, InetAddress.getByName("127.0.0.1"))
        val redirectUri = "http://127.0.0.1:${serverSocket.localPort}/oauth2callback"
        val stateParam = DrivePkce.newState()
        val verifier = DrivePkce.newVerifier()
        val challenge = DrivePkce.challenge(verifier)
        val params = mutableListOf(
            "client_id" to DriveClientConfig.DESKTOP_CLIENT_ID,
            "redirect_uri" to redirectUri,
            "response_type" to "code",
            "scope" to DRIVE_FILE_SCOPE,
            "access_type" to "offline",
            "code_challenge" to challenge,
            "code_challenge_method" to "S256",
            "state" to stateParam
        )
        if (onePickFileId != null) {
            params += "prompt" to "consent"
            params += "trigger_onepick" to "true"
            params += "file_ids" to onePickFileId
        } else {
            params += "prompt" to "consent"
        }
        val authUrl = "https://accounts.google.com/o/oauth2/v2/auth?" +
            params.joinToString("&") { "${urlEncode(it.first)}=${urlEncode(it.second)}" }

        try {
            openSystemBrowser(authUrl)
            val callbackParams = withTimeout(5.minutes.inWholeMilliseconds) {
                suspendCancellableCoroutine<Map<String, String>> { continuation ->
                    continuation.invokeOnCancellation { runCatching { serverSocket.close() } }
                    val thread = Thread {
                        try {
                            acceptLoopbackCallback(serverSocket, stateParam, continuation)
                        } catch (t: Throwable) {
                            if (!continuation.isCompleted) continuation.resumeWithException(t)
                        } finally {
                            runCatching { serverSocket.close() }
                        }
                    }
                    thread.isDaemon = true
                    thread.name = "DriveOAuthLoopback"
                    thread.start()
                }
            }
            callbackParams["error"]?.let { throw IllegalStateException("Авторизация отклонена: $it") }
            val code = callbackParams["code"] ?: throw IllegalStateException("Google не вернул код авторизации")
            val exchanged = exchangeCode(code, redirectUri, verifier)
            exchanged
        } finally {
            runCatching { serverSocket.close() }
        }
    }

    private suspend fun exchangeCode(code: String, redirectUri: String, verifier: String): TokenBundle {
        suspend fun attempt(includeSecret: Boolean): io.ktor.client.statement.HttpResponse {
            val params = mutableMapOf(
                "code" to code,
                "client_id" to DriveClientConfig.DESKTOP_CLIENT_ID,
                "redirect_uri" to redirectUri,
                "code_verifier" to verifier,
                "grant_type" to "authorization_code"
            )
            if (includeSecret && clientSecret != null) params["client_secret"] = clientSecret
            return http.post("https://oauth2.googleapis.com/token") {
                contentType(ContentType.Application.FormUrlEncoded)
                setBody(params.entries.joinToString("&") { "${urlEncode(it.key)}=${urlEncode(it.value)}" })
            }
        }
        var response = attempt(includeSecret = false)
        if (response.status.value !in 200..299 && clientSecret != null) {
            response = attempt(includeSecret = true)
        }
        val text = response.bodyAsText()
        if (response.status.value !in 200..299) {
            throw IllegalStateException("Не удалось обменять код на токен (${response.status.value}): $text")
        }
        val obj = json.parseToJsonElement(text).jsonObject
        val access = obj["access_token"]?.jsonPrimitive?.contentOrNull
            ?: throw IllegalStateException("Google не вернул access token")
        return TokenBundle(
            accessToken = access,
            refreshToken = obj["refresh_token"]?.jsonPrimitive?.contentOrNull,
            expiresAt = System.currentTimeMillis() + (obj["expires_in"]?.jsonPrimitive?.contentOrNull?.toLongOrNull() ?: 3600L) * 1000L
        )
    }

    private fun acceptLoopbackCallback(
        server: ServerSocket,
        expectedState: String,
        continuation: CancellableContinuation<Map<String, String>>
    ) {
        while (!server.isClosed) {
            val socket = try {
                server.accept()
            } catch (t: Throwable) {
                if (!continuation.isCompleted) continuation.resumeWithException(t)
                return
            }
            val params = handleLoopbackSocket(socket) ?: continue
            if (params["state"] != expectedState) continue
            if (params.containsKey("code") || params.containsKey("error")) {
                if (!continuation.isCompleted) continuation.resume(params)
                return
            }
        }
    }

    private fun handleLoopbackSocket(socket: Socket): Map<String, String>? {
        return try {
            socket.soTimeout = 10_000
            val reader = BufferedReader(InputStreamReader(socket.getInputStream(), Charsets.UTF_8))
            val firstLine = reader.readLine()
            if (firstLine.isNullOrBlank()) return null
            val pathAndQuery = firstLine.split(" ").getOrNull(1) ?: ""
            val params = if ('?' in pathAndQuery) DriveLinks.parseQuery(pathAndQuery.substringAfter('?')) else emptyMap()
            val isCallback = pathAndQuery.startsWith("/oauth2callback")
            val html = if (isCallback && params["state"] != null) {
                "<html><body style='font-family:sans-serif;text-align:center;padding:48px;background:#141218;color:#eee'>" +
                    "<h2>Авторизация Google Drive завершена</h2><p>Можно закрыть эту вкладку и вернуться в Character Nexus.</p></body></html>"
            } else {
                "<html><body><h3>Запрос проигнорирован</h3></body></html>"
            }
            val bytes = html.toByteArray(Charsets.UTF_8)
            val headers = ("HTTP/1.1 " + (if (isCallback) "200 OK" else "404 Not Found") + "\r\n" +
                "Content-Type: text/html; charset=utf-8\r\nContent-Length: ${bytes.size}\r\nConnection: close\r\n\r\n").encodeToByteArray()
            socket.getOutputStream().apply {
                write(headers)
                write(bytes)
                flush()
            }
            if (isCallback) params else null
        } catch (_: Throwable) {
            null
        } finally {
            runCatching { socket.close() }
        }
    }

    private fun openSystemBrowser(url: String) {
        try {
            if (Desktop.isDesktopSupported() && Desktop.getDesktop().isSupported(Desktop.Action.BROWSE)) {
                Desktop.getDesktop().browse(URI(url))
                return
            }
        } catch (_: Throwable) {}
        val os = getPlatform().name.lowercase() + " " + System.getProperty("os.name").lowercase()
        try {
            when {
                os.contains("win") -> Runtime.getRuntime().exec(arrayOf("rundll32", "url.dll,FileProtocolHandler", url))
                os.contains("mac") -> Runtime.getRuntime().exec(arrayOf("open", url))
                else -> Runtime.getRuntime().exec(arrayOf("xdg-open", url))
            }
        } catch (t: Throwable) {
            throw IllegalStateException("Не удалось открыть браузер: ${t.message}")
        }
    }

    private fun persist() {
        persistence.save(
            DriveAuthPersisted(
                refreshToken = refreshToken,
                accessToken = cachedToken,
                expiresAt = tokenExpiresAt,
                accountEmail = _state.value.email ?: persistedInitial.accountEmail,
                accountDisplayName = _state.value.displayName
            )
        )
    }

    private fun publishSignedIn(info: DriveAccountInfo) {
        _state.value = DriveAuthUiState(
            isSignedIn = true,
            isBusy = false,
            email = info.email,
            displayName = info.displayName
        )
    }

    private fun setBusy(message: String) {
        _state.value = _state.value.copy(isBusy = true, statusMessage = message, errorMessage = null)
    }
}
