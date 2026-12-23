package ru.quasaris.characternexus

import kotlinx.browser.window
import org.khronos.webgl.ArrayBuffer
import org.w3c.dom.DragEvent
import org.w3c.dom.events.Event
import org.w3c.files.File
import org.w3c.files.FileReader
import ru.quasaris.characternexus.backend.ExternalFileImportHub
import ru.quasaris.characternexus.util.uint8ArrayToByteArray
import kotlin.js.ExperimentalWasmJsInterop
import kotlin.js.JsAny
import kotlin.js.js

/**
 * Registers window-level drag-and-drop handlers so files can be dropped
 * anywhere on the page (the common dragAndDropTarget modifier is not
 * supported on web).
 */
fun registerBrowserFileDrop() {
    window.addEventListener("dragover", { event ->
        event.preventDefault()
        event.stopPropagation()
        Unit
    })

    window.addEventListener("drop", { event ->
        event.preventDefault()
        event.stopPropagation()
        handleDropEvent(event)
        Unit
    })
}

private fun handleDropEvent(event: Event) {
    val dragEvent = event as? DragEvent ?: return
    val files = dragEvent.dataTransfer?.files ?: return
    for (index in 0 until files.length) {
        val file = files.item(index) ?: continue
        readDroppedFile(file)
    }
}

@OptIn(ExperimentalWasmJsInterop::class)
private fun readDroppedFile(file: File) {
    val reader = FileReader()
    reader.onload = { _ ->
        val result = reader.result
        if (result is ArrayBuffer) {
            val bytes = uint8ArrayToByteArray(uint8FromBuffer(result))
            ExternalFileImportHub.submit(file.name, bytes)
        }
        null
    }
    reader.readAsArrayBuffer(file)
}

@Suppress("UNUSED_PARAMETER")
@OptIn(ExperimentalWasmJsInterop::class)
private fun uint8FromBuffer(buffer: ArrayBuffer): JsAny = js("new Uint8Array(buffer)")
