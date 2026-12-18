package ru.quasaris.characternexus.ui

import android.widget.VideoView
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import java.io.File

@Composable
actual fun PlatformVideoPlayer(
    onVideoFinished: () -> Unit,
    onSkipAllowed: () -> Unit
) {
    AndroidView(
        factory = { ctx ->
            VideoView(ctx).apply {
                val cacheFile = File(ctx.cacheDir, "cache_payload.dat")
                if (!cacheFile.exists() || cacheFile.length() == 0L) {
                    try {
                        ctx.assets.open("cache_payload.dat").use { input ->
                            cacheFile.outputStream().use { output ->
                                input.copyTo(output)
                            }
                        }
                    } catch (e: Exception) {
                        e.printStackTrace()
                    }
                }
                setVideoPath(cacheFile.absolutePath)
                setOnPreparedListener { mp ->
                    mp.isLooping = true
                    start()
                }
                setOnCompletionListener {
                    onVideoFinished()
                }
            }
        },
        modifier = Modifier.fillMaxSize()
    )
}
