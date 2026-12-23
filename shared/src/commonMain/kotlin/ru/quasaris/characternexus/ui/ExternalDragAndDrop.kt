package ru.quasaris.characternexus.ui

import androidx.compose.foundation.draganddrop.dragAndDropTarget
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draganddrop.DragAndDropEvent
import androidx.compose.ui.draganddrop.DragAndDropTarget
import ru.quasaris.characternexus.backend.ExternalFile
import ru.quasaris.characternexus.backend.ExternalFileImportHub

/**
 * Platform-specific extraction of files from a drag-and-drop event.
 */
expect fun extractDroppedFiles(event: DragAndDropEvent): List<ExternalFile>

private class ExternalFileDropTarget : DragAndDropTarget {
    override fun onDrop(event: DragAndDropEvent): Boolean {
        val files = try {
            extractDroppedFiles(event)
        } catch (e: Exception) {
            emptyList()
        }
        if (files.isEmpty()) return false
        ExternalFileImportHub.submitAll(files)
        return true
    }
}

/**
 * Adds window-wide drag-and-drop import of character books, spellbooks,
 * modules and JSON files. Disabled on web (handled via JS events instead).
 */
@Composable
fun Modifier.externalFileDropTarget(enabled: Boolean = true): Modifier {
    if (!enabled) return this
    val target = remember { ExternalFileDropTarget() }
    return this.dragAndDropTarget(
        shouldStartDragAndDrop = { true },
        target = target
    )
}
