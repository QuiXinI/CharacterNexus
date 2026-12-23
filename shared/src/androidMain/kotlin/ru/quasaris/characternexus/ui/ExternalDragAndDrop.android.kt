package ru.quasaris.characternexus.ui

import androidx.compose.ui.draganddrop.DragAndDropEvent
import androidx.compose.ui.draganddrop.toAndroidDragEvent
import ru.quasaris.characternexus.backend.ExternalFile
import ru.quasaris.characternexus.util.PlatformUtils

actual fun extractDroppedFiles(event: DragAndDropEvent): List<ExternalFile> {
    val dragEvent = event.toAndroidDragEvent()
    val clipData = dragEvent.clipData ?: return emptyList()
    val resolver = PlatformUtils.androidContext.contentResolver
    val result = mutableListOf<ExternalFile>()

    for (i in 0 until clipData.itemCount) {
        val item = clipData.getItemAt(i)
        val uri = item.uri ?: continue
        try {
            var name: String? = null
            resolver.query(uri, null, null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val nameIndex = cursor.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME)
                    if (nameIndex >= 0) name = cursor.getString(nameIndex)
                }
            }
            val bytes = resolver.openInputStream(uri)?.use { it.readBytes() } ?: continue
            result.add(ExternalFile(name ?: uri.lastPathSegment ?: "dropped_file", bytes))
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }
    return result
}
