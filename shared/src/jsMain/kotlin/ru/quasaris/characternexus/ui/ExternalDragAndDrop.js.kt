package ru.quasaris.characternexus.ui

import androidx.compose.ui.draganddrop.DragAndDropEvent
import ru.quasaris.characternexus.backend.ExternalFile

actual fun extractDroppedFiles(event: DragAndDropEvent): List<ExternalFile> = emptyList()
