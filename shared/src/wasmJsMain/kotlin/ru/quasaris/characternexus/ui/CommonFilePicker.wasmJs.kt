package ru.quasaris.characternexus.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import kotlinx.browser.document
import org.w3c.dom.HTMLInputElement
import org.w3c.files.File
import kotlin.coroutines.resume
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.js.ExperimentalWasmJsInterop
import ru.quasaris.characternexus.util.byteArrayToUint8Array
import ru.quasaris.characternexus.util.uint8ArrayToByteArray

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

    @OptIn(kotlin.js.ExperimentalWasmJsInterop::class)
    override suspend fun readBytes(): ByteArray = suspendCancellableCoroutine { continuation ->
        readFileJs(file, { u8 ->
            val bytes = uint8ArrayToByteArray(u8)
            continuation.resume(bytes)
        }, {
            continuation.resume(ByteArray(0))
        })
    }
}

class WasmPlatformSaver(private val defaultName: String, private val extension: String) : CommonPlatformSaver {
    @OptIn(ExperimentalWasmJsInterop::class)
    override suspend fun save(bytes: ByteArray): Boolean {
        return try {
            val u8 = byteArrayToUint8Array(bytes)
            val fileName = if (defaultName.endsWith(".$extension")) defaultName else "$defaultName.$extension"
            triggerFileDownload(u8, fileName)
            true
        } catch (e: Exception) {
            println("WasmPlatformSaver error: ${e.message}")
            false
        }
    }
}

@OptIn(kotlin.js.ExperimentalWasmJsInterop::class)
@Suppress("UNUSED_PARAMETER")
private fun readFileJs(file: File, onSuccess: (JsAny) -> Unit, onError: () -> Unit) {
    js("""
        file.arrayBuffer().then(buffer => {
            const u8 = new Uint8Array(buffer);
            onSuccess(u8);
        }).catch(err => {
            onError();
        });
    """)
}

@OptIn(kotlin.js.ExperimentalWasmJsInterop::class)
@Suppress("UNUSED_PARAMETER")
private fun triggerFileDownload(uint8Array: JsAny, fileName: String) {
    js("(() => { const blob = new Blob([uint8Array], { type: 'application/octet-stream' }); const url = URL.createObjectURL(blob); const anchor = document.createElement('a'); anchor.href = url; anchor.download = fileName; document.body.appendChild(anchor); anchor.click(); document.body.removeChild(anchor); URL.revokeObjectURL(url); })()")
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
