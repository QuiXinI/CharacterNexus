package ru.quasaris.characternexus.util

import okio.Path
import androidx.compose.ui.graphics.ImageBitmap
import ru.quasaris.characternexus.backend.cropper.ImageCropState

actual object PlatformUtils {
    actual val isAndroid: Boolean = false
    actual val isLowEndDevice: Boolean = false

    actual fun logError(tag: String, message: String, throwable: Throwable?) {
    }

    actual fun setClipboardText(label: String, text: String) {
    }

    actual fun performHapticFeedback(type: HapticType) {
    }

    actual fun showMessage(message: String) {
    }

    actual fun getClipboardContent(): ClipboardContent? {
        return null
    }
}

actual object ImageProcessor {
    actual fun generateThumbnail(sourcePath: Path, targetPath: Path) {
    }

    actual fun saveCompressedImage(bytes: ByteArray, targetPath: Path, width: Int?, height: Int?) {
    }

    actual suspend fun encodeToByteArray(bitmap: ImageBitmap): ByteArray {
        return ByteArray(0)
    }

    actual fun crop(bitmap: ImageBitmap, state: ImageCropState): ImageBitmap {
        return bitmap
    }
}

actual fun generateUuid(): String {
    val chars = "0123456789abcdef"
    val sb = StringBuilder()
    for (i in 0 until 36) {
        when (i) {
            8, 13, 18, 23 -> sb.append('-')
            14 -> sb.append('4')
            19 -> sb.append(chars[(kotlin.random.Random.nextInt(4) + 8)])
            else -> sb.append(chars[kotlin.random.Random.nextInt(16)])
        }
    }
    return sb.toString()
}

actual fun isSystemPowerSavingModeEnabled(): Boolean = false

@OptIn(kotlin.js.ExperimentalWasmJsInterop::class)
actual fun setBrowserTitle(title: String) {
    js("document.title = title")
}
