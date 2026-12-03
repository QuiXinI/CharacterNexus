package ru.quasaris.characternexus.backend.cropper

import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput

fun Modifier.cropperInteractions(
    state: ImageCropState,
    enabled: Boolean = true
): Modifier = if (!enabled) this else this
    .pointerInput(state) {
        detectTransformGestures { centroid, pan, zoom, _ ->
            state.onTransform(pan, zoom, centroid)
        }
    }
    .pointerInput(state) {
        detectDragGestures { change, dragAmount ->
            change.consume()
            state.onTransform(dragAmount, 1f, change.position)
        }
    }
    .pointerInput(state) {
        awaitPointerEventScope {
            while (true) {
                val event = awaitPointerEvent()
                if (event.type == PointerEventType.Scroll) {
                    val change = event.changes.firstOrNull()
                    if (change != null) {
                        val scrollDelta = change.scrollDelta
                        val delta = if (scrollDelta.y != 0f) scrollDelta.y else scrollDelta.x
                        if (delta != 0f) {
                            val zoomFactor = if (delta < 0f) 1.15f else 0.85f
                            state.zoomBy(zoomFactor, change.position)
                            change.consume()
                        }
                    }
                }
            }
        }
    }

