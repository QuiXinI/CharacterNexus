package ru.quasaris.characternexus.tabs.statblocks

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.HazeStyle
import dev.chrisbanes.haze.HazeTint
import dev.chrisbanes.haze.hazeEffect
import ru.quasaris.characternexus.backend.SettingsViewModel
import ru.quasaris.characternexus.ui.DialogDimStyle
import ru.quasaris.characternexus.ui.LocalPotatoMode
import ru.quasaris.characternexus.ui.theme.rememberEffectiveBlurRadius

@Immutable
data class StatblockGlassSpec(
    val active: Boolean,
    val blurRadius: Dp,
    val hazeState: HazeState?,
    val containerColor: Color,
    val topBarColor: Color,
    val cardColor: Color,
    val innerCardColor: Color,
    val inputSurfaceColor: Color
)

@Composable
fun rememberStatblockGlassSpec(
    hazeState: HazeState?,
    settingsViewModel: SettingsViewModel?,
    forceEnabled: Boolean = true
): StatblockGlassSpec {
    val masterBlurEnabled by settingsViewModel?.masterBlurEnabled?.collectAsState() ?: remember { mutableStateOf(true) }
    val blurRadius = rememberEffectiveBlurRadius(settingsViewModel)
    val isPotato = LocalPotatoMode.current
    val colorScheme = MaterialTheme.colorScheme
    val active = forceEnabled && hazeState != null && masterBlurEnabled && !isPotato

    return remember(active, blurRadius, colorScheme, hazeState) {
        StatblockGlassSpec(
            active = active,
            blurRadius = blurRadius,
            hazeState = hazeState,
            containerColor = if (active) Color.Transparent else colorScheme.background,
            topBarColor = if (active) Color.Transparent else colorScheme.surface,
            cardColor = if (active) colorScheme.surfaceContainerLow.copy(alpha = 0.52f) else colorScheme.surfaceContainerLow,
            innerCardColor = if (active) colorScheme.surfaceContainer.copy(alpha = 0.48f) else colorScheme.surfaceContainer,
            inputSurfaceColor = if (active) colorScheme.surfaceContainerHigh.copy(alpha = 0.5f) else colorScheme.surfaceContainerHigh
        )
    }
}

fun Modifier.statblockGlassBlur(
    spec: StatblockGlassSpec,
    shape: Shape? = null,
    tintAlpha: Float = 0.62f,
    fallbackTint: Color
): Modifier {
    if (!spec.active || spec.hazeState == null) return this
    val base = if (shape != null) this.clip(shape) else this
    return base.hazeEffect(
        state = spec.hazeState,
        style = HazeStyle(
            blurRadius = spec.blurRadius,
            tints = listOf(HazeTint(fallbackTint.copy(alpha = tintAlpha)))
        )
    )
}

@Composable
fun StatblockGlassDialog(
    onDismiss: () -> Unit,
    spec: StatblockGlassSpec,
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(28.dp),
    content: @Composable () -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        DialogDimStyle(0f)
        Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.Center
        ) {
            Surface(
                modifier = modifier.statblockGlassBlur(
                    spec = spec,
                    shape = shape,
                    tintAlpha = 0.66f,
                    fallbackTint = colorScheme.surfaceContainer
                ),
                shape = shape,
                color = if (spec.active) Color.Transparent else colorScheme.surfaceContainer,
                border = BorderStroke(1.dp, colorScheme.outlineVariant.copy(alpha = 0.4f)),
                tonalElevation = 0.dp,
                shadowElevation = if (spec.active) 0.dp else 6.dp,
                content = content
            )
        }
    }
}

@Composable
fun StatblockGlassAlertDialog(
    title: String,
    text: String? = null,
    confirmText: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    spec: StatblockGlassSpec,
    dismissText: String = "Отмена",
    isDestructive: Boolean = false,
    confirmEnabled: Boolean = true,
    customContent: (@Composable ColumnScope.() -> Unit)? = null
) {
    val colorScheme = MaterialTheme.colorScheme
    StatblockGlassDialog(
        onDismiss = onDismiss,
        spec = spec,
        modifier = Modifier.fillMaxWidth(0.92f).widthIn(max = 460.dp)
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                title,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                color = colorScheme.onSurface
            )
            if (!text.isNullOrBlank()) {
                Text(
                    text,
                    style = MaterialTheme.typography.bodyMedium,
                    color = colorScheme.onSurfaceVariant
                )
            }
            if (customContent != null) {
                customContent()
            }
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                verticalAlignment = Alignment.CenterVertically
            ) {
                TextButton(onClick = onDismiss) {
                    Text(dismissText, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                if (isDestructive) {
                    Button(
                        onClick = onConfirm,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = colorScheme.errorContainer,
                            contentColor = colorScheme.onErrorContainer
                        )
                    ) {
                        Text(confirmText, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                } else {
                    Button(onClick = onConfirm, enabled = confirmEnabled) {
                        Text(confirmText, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }
}
