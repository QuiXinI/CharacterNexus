package ru.quasaris.characternexus.util

import okio.Path
import ru.quasaris.characternexus.platformFileSystem
import java.awt.Toolkit
import java.awt.datatransfer.StringSelection
import java.io.File
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asSkiaBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import ru.quasaris.characternexus.backend.cropper.ImageCropState
import org.jetbrains.skia.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

actual object PlatformUtils {
    actual val isAndroid: Boolean = false
    actual val isWeb: Boolean = false
    actual val isLowEndDevice: Boolean = false
    actual fun logError(tag: String, message: String, throwable: Throwable?) {
        System.err.println("[$tag] $message")
        throwable?.printStackTrace()
    }

    actual fun setClipboardText(label: String, text: String) {
        val selection = StringSelection(text)
        Toolkit.getDefaultToolkit().systemClipboard.setContents(selection, selection)
    }

    actual fun getClipboardContent(): ClipboardContent? {
        return try {
            val clipboard = Toolkit.getDefaultToolkit().systemClipboard
            val contents = clipboard.getContents(null) ?: return null
            
            var html: String? = null
            var text = ""

            if (contents.isDataFlavorSupported(java.awt.datatransfer.DataFlavor.stringFlavor)) {
                text = contents.getTransferData(java.awt.datatransfer.DataFlavor.stringFlavor) as? String ?: ""
            }

            for (flavor in contents.transferDataFlavors) {
                if (flavor.isMimeTypeEqual("text/html") || flavor.mimeType.startsWith("text/html")) {
                    try {
                        val data = contents.getTransferData(flavor)
                        html = when (data) {
                            is String -> data
                            is java.io.InputStream -> data.bufferedReader(Charsets.UTF_8).readText()
                            is java.io.Reader -> data.readText()
                            is ByteArray -> data.toString(Charsets.UTF_8)
                            else -> data?.toString()
                        }
                        if (!html.isNullOrBlank()) {
                            println("DEBUG: Successfully extracted HTML from clipboard: ${html.take(100)}...")
                            break
                        }
                    } catch (e: Exception) {
                        e.printStackTrace()
                    }
                }
            }

            ClipboardContent(plainText = text, htmlText = html)
        } catch (e: Exception) {
            e.printStackTrace()
            null
        }
    }

    actual fun performHapticFeedback(type: HapticType) {
        // No haptic feedback on Desktop usually
    }

    actual fun showMessage(message: String) {
        println("MESSAGE: $message")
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
            data?.let {
                platformFileSystem.write(targetPath) { write(it.bytes) }
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    actual fun saveCompressedImage(bytes: ByteArray, targetPath: Path, width: Int?, height: Int?) {
        try {
            val image = Image.makeFromEncoded(bytes)
            val data = if (width == null && height == null) {
                image.encodeToData(EncodedImageFormat.WEBP, 90)
            } else {
                val surface = Surface.makeRasterN32Premul(width!!, height!!)
                val canvas = surface.canvas
                canvas.drawImageRect(image, Rect.makeWH(width.toFloat(), height.toFloat()))
                val scaledImage = surface.makeImageSnapshot()
                scaledImage.encodeToData(EncodedImageFormat.WEBP, 80)
            }
            
            data?.let {
                val targetFile = File(targetPath.toString())
                targetFile.parentFile?.mkdirs()
                platformFileSystem.write(targetPath) { write(it.bytes) }
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    actual suspend fun encodeToByteArray(bitmap: ImageBitmap): ByteArray = withContext(Dispatchers.IO) {
        val skiaImage = Image.makeFromBitmap(bitmap.asSkiaBitmap())
        skiaImage.encodeToData(EncodedImageFormat.WEBP, 90)?.bytes ?: byteArrayOf()
    }

    actual fun crop(bitmap: ImageBitmap, state: ImageCropState): ImageBitmap {
        val skiaBitmap = bitmap.asSkiaBitmap()
        val targetSize = 1024
        
        val surface = Surface.makeRasterN32Premul(targetSize, targetSize)
        val canvas = surface.canvas
        
        val viewport = state.viewportRect
        
        val v = FloatArray(9)
        state.matrix.getValues(v)
        
        // Skia matrix is row-major: [scaleX, skewX, transX, skewY, scaleY, transY, persp0, persp1, persp2]
        // state.matrix (Compose) is also usually row-major in getValues? 
        // Actually Compose Matrix is 4x4. ImageCropState.matrix is likely a Compose Matrix.
        // Let's check how state.matrix values mapping works.
        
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
        
        return surface.makeImageSnapshot().toComposeImageBitmap()
    }
}

actual fun generateUuid(): String = java.util.UUID.randomUUID().toString()

interface Kernel32Power : com.sun.jna.Library {
    class SystemPowerStatus : com.sun.jna.Structure() {
        @JvmField var ACLineStatus: Byte = 0
        @JvmField var BatteryFlag: Byte = 0
        @JvmField var BatteryLifePercent: Byte = 0
        @JvmField var SystemStatusFlag: Byte = 0
        @JvmField var BatteryLifeTime: Int = 0
        @JvmField var BatteryFullLifeTime: Int = 0

        override fun getFieldOrder(): List<String> = listOf(
            "ACLineStatus", "BatteryFlag", "BatteryLifePercent",
            "SystemStatusFlag", "BatteryLifeTime", "BatteryFullLifeTime"
        )
    }

    fun GetSystemPowerStatus(status: SystemPowerStatus): Boolean

    companion object {
        val INSTANCE: Kernel32Power by lazy { com.sun.jna.Native.load("kernel32", Kernel32Power::class.java) }
    }
}

interface PowrProf : com.sun.jna.Library {
    class OverlayGuid : com.sun.jna.Structure() {
        @JvmField var data: ByteArray = ByteArray(16)
        override fun getFieldOrder(): List<String> = listOf("data")
    }

    fun PowerGetEffectiveOverlayScheme(guid: OverlayGuid): Int

    companion object {
        val INSTANCE: PowrProf by lazy { com.sun.jna.Native.load("powrprof", PowrProf::class.java) }
    }
}

// GUID 961CC777-2547-4F9D-8174-7D86181B8A7A: «Лучшая энергоэффективность» (в little-endian)
private val EFFICIENCY_OVERLAY = byteArrayOf(
    0x77, 0xC7.toByte(), 0x1C, 0x96.toByte(),
    0x47, 0x25,
    0x9D.toByte(), 0x4F,
    0x81.toByte(), 0x74, 0x7D, 0x86.toByte(), 0x18, 0x1B, 0x8A.toByte(), 0x7A
)

@Volatile private var power_jnaWarned = false

private fun isWindowsBatterySaverActive(): Boolean {
    var saver = false
    try {
        val status = Kernel32Power.SystemPowerStatus()
        saver = Kernel32Power.INSTANCE.GetSystemPowerStatus(status) && status.SystemStatusFlag.toInt() == 1
    } catch (t: Throwable) {
        if (!power_jnaWarned) {
            power_jnaWarned = true
            PlatformUtils.logError("PowerSaving", "GetSystemPowerStatus failed", t)
        }
    }

    var efficiency = false
    var overlayHex = "n/a"
    try {
        val overlay = PowrProf.OverlayGuid()
        val rc = PowrProf.INSTANCE.PowerGetEffectiveOverlayScheme(overlay)
        overlayHex = "rc=$rc " + overlay.data.joinToString("") { "%02x".format(it) }
        efficiency = rc == 0 && overlay.data.contentEquals(EFFICIENCY_OVERLAY)
    } catch (_: Throwable) { /* старая Windows без overlay-схем */ }

    // println("[PowerSaving] win saver=$saver overlay=$overlayHex efficiency=$efficiency")
    return saver || efficiency
}

private fun runCommandForOutput(vararg cmd: String, timeoutMs: Long = 1500L): String? {
    return try {
        val p = ProcessBuilder(*cmd).redirectErrorStream(true).start()
        if (!p.waitFor(timeoutMs, java.util.concurrent.TimeUnit.MILLISECONDS)) {
            p.destroyForcibly()
            null
        } else {
            p.inputStream.bufferedReader().readText()
        }
    } catch (_: Throwable) {
        null
    }
}

private fun isLinuxPowerSaverActive(): Boolean {
    // 1) xdg-desktop-portal (GNOME/KDE и др., если запущен power-profiles-daemon)
    runCommandForOutput(
        "dbus-send", "--session", "--print-reply",
        "--dest=org.freedesktop.portal.Desktop",
        "/org/freedesktop/portal/desktop",
        "org.freedesktop.DBus.Properties.Get",
        "string:org.freedesktop.portal.PowerProfileMonitor",
        "string:power-saver-enabled"
    )?.let { out ->
        if (out.contains("boolean true", ignoreCase = true)) return true
        if (out.contains("boolean false", ignoreCase = true)) return false
    }
    // 2) power-profiles-daemon напрямую
    runCommandForOutput("powerprofilesctl", "get")?.trim()?.let { profile ->
        if (profile.isNotEmpty()) return profile == "power-saver"
    }
    return false
}

actual fun isSystemPowerSavingModeEnabled(): Boolean {
    return try {
        val os = System.getProperty("os.name").lowercase()
        if (os.contains("win")) {
            isWindowsBatterySaverActive()
        } else if (os.contains("nix") || os.contains("nux")) {
            isLinuxPowerSaverActive()
        } else {
            false
        }
    } catch (_: Throwable) {
        false
    }
}

actual fun setBrowserTitle(title: String) {}

actual fun decodeBytesSmart(bytes: ByteArray): String {
    try {
        val utf8 = bytes.decodeToString()
        if (utf8.count { it == '\uFFFD' } <= 3) return utf8
    } catch (_: Exception) {}
    
    try {
        return String(bytes, java.nio.charset.Charset.forName("CP1251"))
    } catch (_: Exception) {}
    
    try {
        return String(bytes, java.nio.charset.Charset.forName("IBM866"))
    } catch (_: Exception) {}
    
    return bytes.decodeToString()
}
