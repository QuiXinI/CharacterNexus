package ru.quasaris.characternexus.backend

import io.ktor.client.*
import io.ktor.client.request.*
import io.ktor.client.statement.bodyAsBytes
import io.ktor.http.*
import ru.quasaris.characternexus.model.Character
import ru.quasaris.characternexus.util.Logger

object LssAvatarService {
    private val client = HttpClient()

    suspend fun downloadAvatar(character: Character): ByteArray? {
        val url = character.avatarUrl ?: return null
        Logger.d("LssAvatarService", "Attempting to download avatar from URL: $url")
        if (!url.startsWith("http://") && !url.startsWith("https://")) {
            Logger.d("LssAvatarService", "URL does not start with http/https, skipping download: $url")
            return null
        }
        return tryDownload(url)
    }

    private suspend fun tryDownload(url: String): ByteArray? {
        return try {
            val response = client.get(url)
            if (response.status == HttpStatusCode.OK) {
                val bytes = response.bodyAsBytes()
                Logger.d("LssAvatarService", "Successfully downloaded avatar: ${bytes.size} bytes")
                bytes
            } else {
                Logger.d("LssAvatarService", "Failed to download avatar, status: ${response.status}")
                null
            }
        } catch (e: Throwable) {
            Logger.e("LssAvatarService", "Direct avatar download failed from $url: ${e.message}", e)
            // On Web/WASM targets, direct fetch can fail due to CORS. Try fallback via CORS proxy.
            if (url.startsWith("https://") || url.startsWith("http://")) {
                val proxyUrl = "https://api.allorigins.win/raw?url=" + url.encodeURLQueryComponent()
                try {
                    Logger.d("LssAvatarService", "Attempting CORS proxy download: $proxyUrl")
                    val proxyResponse = client.get(proxyUrl)
                    if (proxyResponse.status == HttpStatusCode.OK) {
                        val proxyBytes = proxyResponse.bodyAsBytes()
                        Logger.d("LssAvatarService", "Successfully downloaded avatar via CORS proxy: ${proxyBytes.size} bytes")
                        return proxyBytes
                    }
                } catch (proxyError: Throwable) {
                    Logger.e("LssAvatarService", "CORS proxy download also failed: ${proxyError.message}", proxyError)
                }
            }
            null
        }
    }
}
