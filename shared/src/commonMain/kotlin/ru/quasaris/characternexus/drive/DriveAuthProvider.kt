package ru.quasaris.characternexus.drive

import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.json.Json
import kotlinx.serialization.encodeToString
import okio.Buffer
import okio.Path.Companion.toPath
import ru.quasaris.characternexus.getAppDataDir
import ru.quasaris.characternexus.platformFileSystem
import ru.quasaris.characternexus.util.generateUuid

object DriveClientConfig {
    const val DESKTOP_CLIENT_ID = "458207348266-k736igmt7vde6gkjh2g0m9qii20nsg5n.apps.googleusercontent.com"
    const val WEB_CLIENT_ID = "458207348266-369dueimnk5idrcqihhok7c9j9ihm4qb.apps.googleusercontent.com"
    const val ANDROID_CLIENT_ID = "458207348266-sbkvoud742rl39iin5mavmnav550iu2s.apps.googleusercontent.com"
}

interface DriveAuthProvider {
    val state: StateFlow<DriveAuthUiState>
    suspend fun restoreSession(): DriveAccountInfo?
    suspend fun signInInteractive(): Result<DriveAccountInfo>
    suspend fun getAccessToken(forceRefresh: Boolean = false, interactive: Boolean = false): String?
    suspend fun acquireFileAccessToken(fileId: String): String?
    suspend fun signOut()
}

expect fun createDriveAuthProvider(): DriveAuthProvider

object DriveLinkHub {
    private val _pendingLinks = MutableStateFlow<String?>(null)
    val pendingLinks: StateFlow<String?> = _pendingLinks.asStateFlow()

    fun submit(url: String) {
        _pendingLinks.value = url
    }

    fun consume(value: String) {
        if (_pendingLinks.value == value) _pendingLinks.value = null
    }
}

internal object DrivePkce {
    fun newVerifier(): String = (generateUuid() + generateUuid()).replace("-", "")
    fun newState(): String = generateUuid().replace("-", "")

    fun challenge(verifier: String): String {
        val encoded = Buffer().writeUtf8(verifier).sha256().base64()
        return encoded.trimEnd('=').replace('+', '-').replace('/', '_')
    }

    fun randomUrlToken(bytesCount: Int = 32): String {
        val alphabet = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-_"
        val builder = StringBuilder()
        repeat(bytesCount) { builder.append(alphabet[kotlin.random.Random.nextInt(alphabet.length)]) }
        return builder.toString()
    }
}

internal class DriveAuthPersistence {
    private val file = getAppDataDir().div("drive_auth.json")
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    fun load(): DriveAuthPersisted = try {
        if (platformFileSystem.exists(file)) {
            json.decodeFromString<DriveAuthPersisted>(platformFileSystem.read(file) { readUtf8() })
        } else DriveAuthPersisted()
    } catch (_: Throwable) {
        DriveAuthPersisted()
    }

    fun save(value: DriveAuthPersisted) {
        try {
            platformFileSystem.write(file) { writeUtf8(json.encodeToString(value)) }
        } catch (_: Throwable) {}
    }

    fun clear() {
        try {
            if (platformFileSystem.exists(file)) platformFileSystem.delete(file)
        } catch (_: Throwable) {}
    }
}
