package ru.quasaris.characternexus.util

import okio.Path
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asSkiaBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Image
import org.jetbrains.skia.Matrix33
import org.jetbrains.skia.Rect
import org.jetbrains.skia.Surface
import ru.quasaris.characternexus.backend.cropper.ImageCropState
import ru.quasaris.characternexus.platformFileSystem

actual object PlatformUtils {
    actual val isAndroid: Boolean = false
    actual val isWeb: Boolean = true
    actual val isLowEndDevice: Boolean = false

    actual fun logError(tag: String, message: String, throwable: Throwable?) {
    }

    actual fun setClipboardText(label: String, text: String) {
        copyTextToClipboardJs(text)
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
        try {
            val bytes = platformFileSystem.read(sourcePath) { readByteArray() }
            val image = Image.makeFromEncoded(bytes)

            val targetSize = 200
            val surface = Surface.makeRasterN32Premul(targetSize, targetSize)
            val canvas = surface.canvas
            canvas.drawImageRect(image, Rect.makeWH(targetSize.toFloat(), targetSize.toFloat()))

            val scaledImage = surface.makeImageSnapshot()
            val data = scaledImage.encodeToData(EncodedImageFormat.WEBP, 80)
                ?: scaledImage.encodeToData(EncodedImageFormat.PNG, 100)
            data?.let {
                val parent = targetPath.parent
                if (parent != null && !platformFileSystem.exists(parent)) {
                    platformFileSystem.createDirectories(parent)
                }
                platformFileSystem.write(targetPath) { write(it.bytes) }
            }
        } catch (e: Exception) {
            println("ImageProcessor.wasmJs generateThumbnail error: ${e.message}")
            e.printStackTrace()
        }
    }

    actual fun saveCompressedImage(bytes: ByteArray, targetPath: Path, width: Int?, height: Int?) {
        try {
            if (bytes.isEmpty()) return
            val image = Image.makeFromEncoded(bytes)
            val data = if (width == null && height == null) {
                image.encodeToData(EncodedImageFormat.WEBP, 90)
                    ?: image.encodeToData(EncodedImageFormat.PNG, 100)
            } else {
                val w = width ?: image.width
                val h = height ?: image.height
                val surface = Surface.makeRasterN32Premul(w, h)
                val canvas = surface.canvas
                canvas.drawImageRect(image, Rect.makeWH(w.toFloat(), h.toFloat()))
                val scaledImage = surface.makeImageSnapshot()
                scaledImage.encodeToData(EncodedImageFormat.WEBP, 80)
                    ?: scaledImage.encodeToData(EncodedImageFormat.PNG, 100)
            }

            data?.let {
                val parent = targetPath.parent
                if (parent != null && !platformFileSystem.exists(parent)) {
                    platformFileSystem.createDirectories(parent)
                }
                platformFileSystem.write(targetPath) { write(it.bytes) }
            }
        } catch (e: Exception) {
            println("ImageProcessor.wasmJs saveCompressedImage error: ${e.message}")
            e.printStackTrace()
        }
    }

    actual suspend fun encodeToByteArray(bitmap: ImageBitmap): ByteArray {
        return try {
            println("ImageProcessor.wasmJs encodeToByteArray: starting encoding bitmap (${bitmap.width}x${bitmap.height})")
            val skiaBitmap = bitmap.asSkiaBitmap()
            val skiaImage = Image.makeFromBitmap(skiaBitmap)
            val data = skiaImage.encodeToData(EncodedImageFormat.WEBP, 90)
                ?: skiaImage.encodeToData(EncodedImageFormat.PNG, 100)
            val bytes = data?.bytes ?: byteArrayOf()
            println("ImageProcessor.wasmJs encodeToByteArray: success, encoded ${bytes.size} bytes")
            bytes
        } catch (e: Exception) {
            println("ImageProcessor.wasmJs encodeToByteArray error: ${e.message}")
            e.printStackTrace()
            byteArrayOf()
        }
    }

    actual fun crop(bitmap: ImageBitmap, state: ImageCropState): ImageBitmap {
        return try {
            println("ImageProcessor.wasmJs crop: starting crop bitmap (${bitmap.width}x${bitmap.height})")
            val skiaBitmap = bitmap.asSkiaBitmap()
            val targetSize = 1024

            val surface = Surface.makeRasterN32Premul(targetSize, targetSize)
            val canvas = surface.canvas

            val viewport = state.viewportRect

            val v = FloatArray(9)
            state.matrix.getValues(v)

            val skiaMatrix = Matrix33(
                v[0], v[1], v[2],
                v[3], v[4], v[5],
                v[6], v[7], v[8]
            )

            val finalScale = targetSize.toFloat() / viewport.width

            canvas.scale(finalScale, finalScale)
            canvas.translate(-viewport.left, -viewport.top)
            canvas.concat(skiaMatrix)

            canvas.drawImage(Image.makeFromBitmap(skiaBitmap), 0f, 0f)

            val cropped = surface.makeImageSnapshot().toComposeImageBitmap()
            println("ImageProcessor.wasmJs crop: success, cropped bitmap (${cropped.width}x${cropped.height})")
            cropped
        } catch (e: Exception) {
            println("ImageProcessor.wasmJs crop error: ${e.message}")
            e.printStackTrace()
            bitmap
        }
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
@Suppress("UNUSED_PARAMETER")
actual fun setBrowserTitle(title: String) {
    js("document.title = title")
}

@OptIn(kotlin.js.ExperimentalWasmJsInterop::class)
actual fun decodeBytesSmart(bytes: ByteArray): String {
    try {
        val utf8 = bytes.decodeToString()
        if (utf8.count { it == '\uFFFD' } <= 3) return utf8
    } catch (_: Exception) {}
    
    try {
        val u8 = byteArrayToUint8Array(bytes)
        val decoded = decodeWindows1251Js(u8)
        if (decoded != null) return decoded
    } catch (_: Exception) {}
    
    return bytes.decodeToString()
}

@OptIn(kotlin.js.ExperimentalWasmJsInterop::class)
@Suppress("UNUSED_PARAMETER")
private fun decodeWindows1251Js(u8: JsAny): String? =
    js("(() => { try { const decoder = new TextDecoder('windows-1251'); return decoder.decode(u8); } catch (e) { return null; } })()")

@OptIn(kotlin.js.ExperimentalWasmJsInterop::class)
@Suppress("UNUSED_PARAMETER")
private fun copyTextToClipboardJs(text: String): Unit = js("navigator.clipboard.writeText(text)")
