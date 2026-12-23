package ru.quasaris.characternexus.ui

import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.draganddrop.DragAndDropEvent
import androidx.compose.ui.draganddrop.awtTransferable
import ru.quasaris.characternexus.backend.ExternalFile
import java.awt.datatransfer.DataFlavor
import java.io.File
import java.io.InputStream

@OptIn(ExperimentalComposeUiApi::class)
actual fun extractDroppedFiles(event: DragAndDropEvent): List<ExternalFile> {
    val transferable = try {
        event.awtTransferable
    } catch (e: Exception) {
        return emptyList()
    }
    val result = mutableListOf<ExternalFile>()

    try {
        if (transferable.isDataFlavorSupported(DataFlavor.javaFileListFlavor)) {
            @Suppress("UNCHECKED_CAST")
            val files = transferable.getTransferData(DataFlavor.javaFileListFlavor) as? List<File>
            files?.forEach { file ->
                if (file.isFile) {
                    result.add(ExternalFile(file.name, file.readBytes()))
                }
            }
        }
    } catch (e: Exception) {
        e.printStackTrace()
    }

    if (result.isEmpty()) {
        // Fallback: some sources (browsers, mail clients) expose a dragged file
        // only as an InputStream.
        try {
            val streamFlavor = transferable.transferDataFlavors.firstOrNull { flavor: DataFlavor ->
                flavor.representationClass == InputStream::class.java
            }
            val inputStream = streamFlavor?.let { transferable.getTransferData(it) as? InputStream }
            inputStream?.use { stream ->
                result.add(ExternalFile("dropped_file", stream.readBytes()))
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    return result
}
