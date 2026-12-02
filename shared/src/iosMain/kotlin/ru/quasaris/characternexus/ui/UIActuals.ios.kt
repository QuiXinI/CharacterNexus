package ru.quasaris.characternexus.ui

import androidx.compose.runtime.Composable
import androidx.compose.foundation.border
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.addOutline
import androidx.compose.ui.graphics.asSkiaPath
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.skiaCanvas
import androidx.compose.ui.graphics.toArgb

@Composable
actual fun BackHandler(enabled: Boolean, onBack: () -> Unit) {
}

@Composable
actual fun PredictiveBackHandler(
    enabled: Boolean,
    onBack: suspend (progress: kotlinx.coroutines.flow.Flow<BackEventData>) -> Unit
) {
}

@Composable
actual fun CommonFilePicker(
    show: Boolean,
    fileExtensions: List<String>,
    onFileSelected: (CommonPlatformFile?) -> Unit
) {
}

@Composable
actual fun Modifier.outerShadow(
    shape: Shape,
    color: Color,
    blur: Dp,
    offsetY: Dp,
    offsetX: Dp
): Modifier {
    val isPotato = LocalPotatoMode.current
    if (isPotato || blur <= 0.dp) {
        val effectiveColor = if (color != Color.Unspecified) color else Color.Black.copy(alpha = 0.4f)
        return this.border(width = 1.dp, color = effectiveColor.copy(alpha = 0.5f), shape = shape)
    }

    return this.drawWithCache {
        val outline = shape.createOutline(size, layoutDirection, this)
        val path = Path().apply { addOutline(outline) }
        val skiaPath = path.asSkiaPath()

        val blurPx = blur.toPx().coerceAtLeast(0.01f)
        val offsetXPx = offsetX.toPx()
        val offsetYPx = offsetY.toPx()
        val argbColor = color.toArgb()

        val skiaPaint = org.jetbrains.skia.Paint().apply {
            maskFilter = org.jetbrains.skia.MaskFilter.makeBlur(org.jetbrains.skia.FilterBlurMode.NORMAL, blurPx)
            this.color = argbColor
        }

        onDrawBehind {
            drawIntoCanvas { canvas ->
                canvas.save()
                try {
                    canvas.clipPath(path, clipOp = ClipOp.Difference)
                    val skiaCanvas = canvas.skiaCanvas
                    skiaCanvas.save()
                    skiaCanvas.translate(offsetXPx, offsetYPx)
                    skiaCanvas.drawPath(skiaPath, skiaPaint)
                    skiaCanvas.restore()
                } finally {
                    canvas.restore()
                }
            }
        }
    }
}
