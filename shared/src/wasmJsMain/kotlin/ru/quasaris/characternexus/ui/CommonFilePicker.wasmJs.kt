package ru.quasaris.characternexus.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import kotlinx.browser.document
import org.w3c.dom.HTMLInputElement
import org.w3c.files.File
import org.w3c.files.FileReader
import kotlin.coroutines.resume
import kotlinx.coroutines.suspendCancellableCoroutine

@Composable
actual fun CommonFilePicker(
    show: Boolean,
    fileExtensions: List<String>,
    onFileSelected: (CommonPlatformFile?) -> Unit
) {
    LaunchedEffect(show) {
        if (show) {
            pickFile(fileExtensions) { file ->
                onFileSelected(file)
            }
        }
    }
}

@Composable
actual fun CommonFileSaver(
    show: Boolean,
    fileName: String,
    fileExtension: String,
    onSaveSelected: (CommonPlatformSaver?) -> Unit
) {
    LaunchedEffect(show) {
        if (show) {
            onSaveSelected(WasmPlatformSaver(fileName, fileExtension))
        }
    }
}

class WasmPlatformFile(private val file: File) : CommonPlatformFile {
    override val path: String get() = file.name

    override suspend fun readBytes(): ByteArray = suspendCancellableCoroutine { continuation ->
        val reader = FileReader()
        reader.onload = { _ ->
            val dataUrl = reader.result as? String
            if (dataUrl != null && dataUrl.contains("base64,")) {
                val base64 = dataUrl.substringAfter("base64,")
                val bytes = decodeBase64(base64)
                continuation.resume(bytes)
            } else {
                continuation.resume(ByteArray(0))
            }
        }
        reader.onerror = {
            continuation.resume(ByteArray(0))
        }
        reader.readAsDataURL(file)
    }
}

class WasmPlatformSaver(private val defaultName: String, private val extension: String) : CommonPlatformSaver {
    override suspend fun save(bytes: ByteArray): Boolean {
        return try {
            val base64 = encodeBase64(bytes)
            val dataUrl = "data:application/octet-stream;base64,$base64"
            val anchor = document.createElement("a") as org.w3c.dom.HTMLAnchorElement
            anchor.href = dataUrl
            anchor.download = if (defaultName.endsWith(".$extension")) defaultName else "$defaultName.$extension"
            document.body?.appendChild(anchor)
            anchor.click()
            document.body?.removeChild(anchor)
            true
        } catch (_: Exception) {
            false
        }
    }
}

private fun pickFile(extensions: List<String>, onSelected: (WasmPlatformFile?) -> Unit) {
    val input = document.createElement("input") as HTMLInputElement
    input.type = "file"
    if (extensions.isNotEmpty()) {
        input.accept = extensions.joinToString(",") { if (it.startsWith(".")) it else ".$it" }
    }
    input.onchange = { _ ->
        val files = input.files
        if (files != null && files.length > 0) {
            val file = files.item(0)
            if (file != null) {
                onSelected(WasmPlatformFile(file))
            } else {
                onSelected(null)
            }
        } else {
            onSelected(null)
        }
    }
    input.click()
}

private fun encodeBase64(bytes: ByteArray): String {
    val chars = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/"
    val sb = StringBuilder()
    val padding = (3 - bytes.size % 3) % 3
    val paddedBytes = bytes + ByteArray(padding)
    var i = 0
    while (i < paddedBytes.size) {
        val b0 = paddedBytes[i].toInt() and 0xFF
        val b1 = paddedBytes[i + 1].toInt() and 0xFF
        val b2 = paddedBytes[i + 2].toInt() and 0xFF
        val n = (b0 shl 16) or (b1 shl 8) or b2
        sb.append(chars[(n shr 18) and 0x3F])
        sb.append(chars[(n shr 12) and 0x3F])
        sb.append(chars[(n shr 6) and 0x3F])
        sb.append(chars[n and 0x3F])
        i += 3
    }
    val result = sb.toString()
    return when (padding) {
        1 -> result.substring(0, result.length - 1) + "="
        2 -> result.substring(0, result.length - 2) + "=="
        else -> result
    }
}

private fun decodeBase64(base64: String): ByteArray {
    val clean = base64.replace(Regex("\\s"), "")
    val chars = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/"
    val padding = clean.count { it == '=' }
    val len = (clean.length * 3) / 4 - padding
    val bytes = ByteArray(len)
    var byteIdx = 0
    var i = 0
    while (i < clean.length) {
        val c0 = if (clean[i] == '=') 0 else chars.indexOf(clean[i])
        val c1 = if (clean[i + 1] == '=') 0 else chars.indexOf(clean[i + 1])
        val c2 = if (clean[i + 2] == '=') 0 else chars.indexOf(clean[i + 2])
        val c3 = if (clean[i + 3] == '=') 0 else chars.indexOf(clean[i + 3])
        val n = (c0 shl 18) or (c1 shl 12) or (c2 shl 6) or c3
        if (byteIdx < len) bytes[byteIdx++] = ((n shr 16) and 0xFF).toByte()
        if (byteIdx < len) bytes[byteIdx++] = ((n shr 8) and 0xFF).toByte()
        if (byteIdx < len) bytes[byteIdx++] = (n and 0xFF).toByte()
        i += 4
    }
    return bytes
}
