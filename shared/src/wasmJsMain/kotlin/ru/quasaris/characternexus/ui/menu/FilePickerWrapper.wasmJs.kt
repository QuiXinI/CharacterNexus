package ru.quasaris.characternexus.ui.menu

import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import ru.quasaris.characternexus.ui.CommonFilePicker

@Composable
actual fun FilePickerWrapper(
    show: Boolean,
    fileExtensions: List<String>,
    onFileSelected: (ByteArray?) -> Unit
) {
    val scope = rememberCoroutineScope()
    CommonFilePicker(
        show = show,
        fileExtensions = fileExtensions
    ) { platformFile ->
        if (platformFile == null) {
            onFileSelected(null)
        } else {
            scope.launch {
                val bytes = platformFile.readBytes()
                onFileSelected(bytes)
            }
        }
    }
}
