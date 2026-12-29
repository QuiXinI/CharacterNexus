package ru.quasaris.characternexus.tabs.statblocks

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.HazeStyle
import dev.chrisbanes.haze.hazeEffect
import dev.chrisbanes.haze.hazeSource
import ru.quasaris.characternexus.backend.SettingsViewModel
import ru.quasaris.characternexus.ui.DialogDimStyle
import ru.quasaris.characternexus.ui.LocalPotatoMode
import ru.quasaris.characternexus.ui.PredictiveBackBox
import ru.quasaris.characternexus.ui.outerShadow
import ru.quasaris.characternexus.ui.theme.rememberEffectiveBlurRadius
import ru.quasaris.characternexus.ui.theme.rememberEffectiveHazeStyle

val LocalStatblockInnerHaze = staticCompositionLocalOf<HazeState?> { null }

class StatblockDesktopOverlayHost {
    var content by mutableStateOf<(@Composable BoxScope.() -> Unit)?>(null)
    var owner: Any? = null
}

val LocalStatblockDesktopOverlayHost = staticCompositionLocalOf<StatblockDesktopOverlayHost?> { null }

private class StatblockModalEntry(
    val owner: Any,
    val content: MutableState<@Composable BoxScope.() -> Unit>
)

private class StatblockModalHostState {
    val entries = mutableStateListOf<StatblockModalEntry>()

    fun upsert(owner: Any, content: @Composable BoxScope.() -> Unit) {
        val existing = entries.firstOrNull { it.owner === owner }
        if (existing != null) existing.content.value = content else entries.add(StatblockModalEntry(owner, mutableStateOf(content)))
    }

    fun remove(owner: Any) {
        entries.removeAll { it.owner === owner }
    }
}

private val LocalStatblockModalHost = staticCompositionLocalOf<StatblockModalHostState?> { null }
private val LocalStatblockModalDepth = staticCompositionLocalOf { 0 }

@Composable
fun StatblockModalStackHost(content: @Composable () -> Unit) {
    val host = remember { StatblockModalHostState() }
    Box(modifier = Modifier.fillMaxSize()) {
        CompositionLocalProvider(
            LocalStatblockModalHost provides host,
            LocalStatblockModalDepth provides 0
        ) {
            content()
        }
        host.entries.toList().forEach { entry ->
            key(entry.owner) {
                Box(modifier = Modifier.fillMaxSize()) {
                    val slotContent = entry.content.value
                    slotContent()
                }
            }
        }
    }
}

@Immutable
data class StatblockGlassSpec(
    val active: Boolean,
    val blurRadius: Dp,
    val hazeStyle: HazeStyle?,
    val hazeState: HazeState?,
    val containerColor: Color,
    val scrimColor: Color,
    val topBarColor: Color,
    val cardColor: Color,
    val innerCardColor: Color
)

@Composable
fun rememberStatblockGlassSpec(
    hazeState: HazeState?,
    settingsViewModel: SettingsViewModel?,
    forceEnabled: Boolean = true
): StatblockGlassSpec {
    val masterBlurEnabled by settingsViewModel?.masterBlurEnabled?.collectAsState() ?: remember { mutableStateOf(true) }
    val blurRadius = rememberEffectiveBlurRadius(settingsViewModel)
    val hazeStyle = rememberEffectiveHazeStyle(blurRadius = blurRadius, tintAlpha = 0.25f)
    val isPotato = LocalPotatoMode.current
    val colorScheme = MaterialTheme.colorScheme
    val isOled = colorScheme.background == Color.Black
    val active = forceEnabled && hazeState != null && masterBlurEnabled && !isPotato && !isOled && blurRadius > 0.dp

    return StatblockGlassSpec(
        active = active,
        blurRadius = blurRadius,
        hazeStyle = hazeStyle,
        hazeState = hazeState,
        containerColor = Color.Transparent,
        scrimColor = if (active) colorScheme.background.copy(alpha = 0.55f) else colorScheme.background,
        topBarColor = if (active) colorScheme.surface.copy(alpha = 0.35f) else colorScheme.surface,
        cardColor = if (active) colorScheme.surfaceVariant.copy(alpha = 0.7f) else colorScheme.surfaceContainerLow,
        innerCardColor = if (active) colorScheme.surfaceVariant.copy(alpha = 0.75f) else colorScheme.surfaceContainerHigh
    )
}

fun Modifier.statblockGlassBlur(
    spec: StatblockGlassSpec,
    shape: Shape? = null
): Modifier {
    if (!spec.active || spec.hazeState == null || spec.hazeStyle == null) return this
    val base = if (shape != null) this.clip(shape) else this
    return base.hazeEffect(state = spec.hazeState, style = spec.hazeStyle)
}

@Composable
fun Modifier.statblockCardShadow(shape: Shape = RoundedCornerShape(16.dp)): Modifier =
    this.outerShadow(shape = shape, blur = 6.dp, offsetY = 2.dp)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StatblockGlassWindow(
    onDismiss: () -> Unit,
    title: String,
    hazeState: HazeState?,
    settingsViewModel: SettingsViewModel?,
    wrapInDialog: Boolean = true,
    tabs: (@Composable () -> Unit)? = null,
    actions: @Composable RowScope.() -> Unit = {},
    bottomBar: @Composable (() -> Unit)? = null,
    content: @Composable BoxScope.() -> Unit
) {
    val effectiveSpec = rememberStatblockGlassSpec(hazeState = hazeState, settingsViewModel = settingsViewModel)
    val localHazeState = remember { HazeState() }
    val modalHost = LocalStatblockModalHost.current
    val modalDepth = LocalStatblockModalDepth.current

    val windowNode: @Composable () -> Unit = {
        Box(modifier = Modifier.fillMaxSize()) {
            if (effectiveSpec.active && effectiveSpec.hazeState != null) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .statblockGlassBlur(effectiveSpec)
                )
            }
            Scaffold(
                modifier = Modifier
                    .fillMaxSize()
                    .hazeSource(state = localHazeState),
                containerColor = effectiveSpec.scrimColor,
                topBar = {
                    Column(modifier = Modifier.fillMaxWidth().background(effectiveSpec.topBarColor)) {
                        CenterAlignedTopAppBar(
                            title = {
                                Text(
                                    title,
                                    style = MaterialTheme.typography.titleLarge,
                                    fontWeight = FontWeight.Black,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            },
                            navigationIcon = {
                                IconButton(onClick = onDismiss) {
                                    Icon(Icons.Default.Close, contentDescription = "Закрыть")
                                }
                            },
                            actions = actions,
                            colors = TopAppBarDefaults.centerAlignedTopAppBarColors(containerColor = Color.Transparent)
                        )
                        tabs?.invoke()
                    }
                },
                bottomBar = {
                    if (bottomBar != null) {
                        Box(modifier = Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 16.dp, vertical = 12.dp)) {
                            bottomBar()
                        }
                    }
                }
            ) { paddingValues ->
                CompositionLocalProvider(
                    LocalStatblockInnerHaze provides localHazeState,
                    LocalStatblockModalDepth provides (modalDepth + 1)
                ) {
                    Box(modifier = Modifier.fillMaxSize().padding(paddingValues)) {
                        content()
                    }
                }
            }
        }
    }

    if (wrapInDialog) {
        Dialog(
            onDismissRequest = onDismiss,
            properties = DialogProperties(usePlatformDefaultWidth = false)
        ) {
            DialogDimStyle(0f)
            PredictiveBackBox(onBack = onDismiss, modifier = Modifier.fillMaxSize()) { _ ->
                windowNode()
            }
        }
    } else if (modalHost != null && modalDepth > 0) {
        val owner = remember { Any() }
        val currentHost = modalHost
        SideEffect {
            currentHost.upsert(owner) { windowNode() }
        }
        DisposableEffect(currentHost, owner) {
            onDispose { currentHost.remove(owner) }
        }
    } else {
        Box(modifier = Modifier.fillMaxSize()) {
            PredictiveBackBox(onBack = onDismiss, modifier = Modifier.fillMaxSize()) { _ ->
                windowNode()
            }
        }
    }
}

@Composable
fun StatblockGlassBottomButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colorScheme = MaterialTheme.colorScheme
    Button(
        onClick = onClick,
        modifier = modifier.fillMaxWidth().height(56.dp),
        shape = RoundedCornerShape(12.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = colorScheme.surfaceVariant.compositeOver(colorScheme.background),
            contentColor = colorScheme.onSurfaceVariant
        ),
        elevation = ButtonDefaults.buttonElevation(
            defaultElevation = 0.dp,
            pressedElevation = 0.dp,
            focusedElevation = 0.dp,
            hoveredElevation = 0.dp
        )
    ) {
        Text(text, fontSize = MaterialTheme.typography.titleMedium.fontSize, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
fun StatblockGlassCard(
    modifier: Modifier = Modifier,
    color: Color? = null,
    shape: Shape = RoundedCornerShape(16.dp),
    content: @Composable ColumnScope.() -> Unit
) {
    Surface(
        modifier = modifier.fillMaxWidth().statblockCardShadow(shape),
        shape = shape,
        color = color ?: MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f),
        tonalElevation = 0.dp,
        shadowElevation = 0.dp
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp), content = content)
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
    hazeState: HazeState? = spec.hazeState,
    settingsViewModel: SettingsViewModel? = null,
    wrapInDialog: Boolean = true,
    customContent: (@Composable ColumnScope.() -> Unit)? = null
) {
    val colorScheme = MaterialTheme.colorScheme
    StatblockGlassWindow(
        onDismiss = onDismiss,
        title = title,
        hazeState = hazeState,
        settingsViewModel = settingsViewModel,
        wrapInDialog = wrapInDialog
    ) {
        Box(modifier = Modifier.fillMaxSize().padding(horizontal = 24.dp), contentAlignment = Alignment.Center) {
            Surface(
                modifier = Modifier.widthIn(max = 440.dp).fillMaxWidth().statblockCardShadow(RoundedCornerShape(16.dp)),
                shape = RoundedCornerShape(16.dp),
                color = if (spec.active) colorScheme.surfaceVariant.copy(alpha = 0.85f) else colorScheme.surfaceContainer,
                tonalElevation = 0.dp,
                shadowElevation = 0.dp
            ) {
                Column(modifier = Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    if (!text.isNullOrBlank()) {
                        Text(text, style = MaterialTheme.typography.bodyMedium, color = colorScheme.onSurfaceVariant)
                    }
                    if (customContent != null) customContent()
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        TextButton(onClick = onDismiss) { Text(dismissText, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                        Button(
                            onClick = onConfirm,
                            enabled = confirmEnabled,
                            colors = if (isDestructive) ButtonDefaults.buttonColors(
                                containerColor = colorScheme.errorContainer,
                                contentColor = colorScheme.onErrorContainer
                            ) else ButtonDefaults.buttonColors(),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Text(confirmText, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        }
    }
}
