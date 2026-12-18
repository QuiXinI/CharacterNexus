package ru.quasaris.characternexus.ui

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.SubcomposeLayout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import ru.quasaris.characternexus.model.CharacterSummary
import org.jetbrains.compose.resources.painterResource
import characternexus.shared.generated.resources.Res
import characternexus.shared.generated.resources.ic_github
import characternexus.shared.generated.resources.ic_reddit
import characternexus.shared.generated.resources.ic_telegram

@Composable
fun DesktopNavigationRail(
    currentRoute: String?,
    onNavigate: (String) -> Unit,
    lastCharacterUuid: String?,
    characters: List<CharacterSummary>,
    onRegisterTogglePin: ((() -> Unit) -> Unit)? = null,
    content: @Composable (PaddingValues) -> Unit
) {
    var isPinned by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        onRegisterTogglePin?.invoke { isPinned = !isPinned }
    }

    val expandedWidth = 340.dp
    val collapsedWidth = 64.dp
    val colorScheme = MaterialTheme.colorScheme
    val uriHandler = LocalUriHandler.current
    val density = LocalDensity.current
    val isPotato = LocalPotatoMode.current
    val minWidthPx = with(density) { 2.dp.toPx() }.toInt()

    var mouseX by remember { mutableFloatStateOf(-1f) }
    var isMouseInWindow by remember { mutableStateOf(false) }

    val pinProgress by animateFloatAsState(
        targetValue = if (isPinned) 1f else 0f,
        animationSpec = tween(durationMillis = 250, easing = FastOutSlowInEasing)
    )

    // Animates reserved width for main window layout when pinning/unpinning
    val contentReservedWidth by animateDpAsState(
        targetValue = if (isPinned) expandedWidth else collapsedWidth,
        animationSpec = tween(durationMillis = 250, easing = FastOutSlowInEasing)
    )

    var containerWidthPx by remember { mutableFloatStateOf(0f) }
    Box(
        modifier = Modifier
            .fillMaxSize()
            .onSizeChanged { containerWidthPx = it.width.toFloat() }
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        val change = event.changes.firstOrNull()
                        if (change != null) {
                            mouseX = change.position.x
                            isMouseInWindow = true
                        }
                        if (event.type == PointerEventType.Exit) {
                            isMouseInWindow = false
                            mouseX = -1f
                        }
                    }
                }
            }
    ) {
        val totalWidthPx = containerWidthPx
        val collapsedWidthPx = with(density) { collapsedWidth.toPx() }

        var currentRailWidthPx by remember { mutableFloatStateOf(collapsedWidthPx) }
        val baseWidth = maxOf(currentRailWidthPx, collapsedWidthPx)

        // Highlight activates at 5% distance from screen width
        val highlightThreshold = totalWidthPx * 0.05f
        val isHighlighted = !isPinned && isMouseInWindow && mouseX >= 0f &&
                mouseX <= (baseWidth + highlightThreshold)

        // Sidebar expands at 2% distance from screen width
        val expandThreshold = totalWidthPx * 0.02f
        val isExpandedByProximity = !isPinned && isMouseInWindow && mouseX >= 0f &&
                mouseX <= (baseWidth + expandThreshold)

        val isExpanded = isPinned || isExpandedByProximity

        val railWidth by animateDpAsState(
            targetValue = if (isExpanded) expandedWidth else collapsedWidth,
            animationSpec = tween(durationMillis = 200, easing = FastOutSlowInEasing)
        )
        currentRailWidthPx = with(density) { railWidth.toPx() }

        val progress = ((railWidth - collapsedWidth) / (expandedWidth - collapsedWidth)).coerceIn(0f, 1f)

        // Highlight alpha based on 5% proximity condition
        val highlightAlpha by animateFloatAsState(
            targetValue = if (isHighlighted) 1f else 0f,
            animationSpec = tween(durationMillis = 200, easing = FastOutSlowInEasing)
        )

        // Gradient dimming alpha over main content area when unpinned drawer is open
        val gradientAlpha = (1f - pinProgress) * progress

        SubcomposeLayout(modifier = Modifier.fillMaxSize()) { constraints ->
            val totalWidth = constraints.maxWidth
            val totalHeight = constraints.maxHeight

            val reservedWidthPx = contentReservedWidth.roundToPx()
            val actualRailWidthPx = railWidth.roundToPx()
            val contentWidth = maxOf(0, totalWidth - reservedWidthPx)

            // 1. Measure main content recalculated for contentWidth
            val contentPlaceables = subcompose("content") {
                Box(modifier = Modifier.fillMaxSize()) {
                    content(PaddingValues(0.dp))
                }
            }.map { it.measure(Constraints.fixed(contentWidth, totalHeight)) }

            // 2. Measure navigation rail
            val railPlaceables = subcompose("rail") {
                Surface(
                    modifier = Modifier
                        .fillMaxHeight()
                        .width(railWidth),
                    color = colorScheme.surfaceContainerLow,
                    tonalElevation = 3.dp
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxHeight()
                            .padding(vertical = 12.dp, horizontal = 8.dp),
                        verticalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .verticalScroll(rememberScrollState()),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            // Pin toggle button
                            IconButton(
                                onClick = { isPinned = !isPinned },
                                modifier = Modifier.align(Alignment.Start)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Menu,
                                    contentDescription = if (isPinned) "Свернуть панель" else "Закрепить панель",
                                    tint = if (isPinned) colorScheme.primary else colorScheme.onSurface
                                )
                            }

                            Spacer(modifier = Modifier.height(8.dp))

                            RailNavItem(
                                icon = Icons.Default.Person,
                                label = "Главный экран",
                                selected = currentRoute == "menu",
                                progress = progress,
                                onClick = { onNavigate("menu") }
                            )

                            if (lastCharacterUuid != null) {
                                RailNavItem(
                                    icon = Icons.Default.History,
                                    label = "Последний персонаж",
                                    selected = false,
                                    progress = progress,
                                    onClick = {
                                        val lastChar = characters.find { it.uuid == lastCharacterUuid }
                                        if (lastChar != null) {
                                            onNavigate("edit/${lastChar.uuid}")
                                        }
                                    }
                                )
                            }

                            RailNavItem(
                                icon = Icons.Default.Settings,
                                label = "Настройки",
                                selected = currentRoute == "settings",
                                progress = progress,
                                onClick = { onNavigate("settings") }
                            )

                            HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp, horizontal = 12.dp))

                            RailNavItem(
                                icon = Icons.Default.Functions,
                                label = "Справочник формул",
                                selected = currentRoute == "formula_info",
                                progress = progress,
                                onClick = { onNavigate("formula_info") }
                            )

                            RailNavItem(
                                icon = Icons.Default.HistoryEdu,
                                label = "Глоссарий",
                                selected = currentRoute == "glossary",
                                progress = progress,
                                onClick = { onNavigate("glossary") }
                            )

                            RailNavItem(
                                icon = Icons.Default.Extension,
                                label = "Модули",
                                selected = currentRoute == "modules",
                                progress = progress,
                                onClick = { onNavigate("modules") }
                            )
                        }

                        if (progress > 0.05f) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 12.dp)
                                    .graphicsLayer { alpha = progress },
                                horizontalArrangement = Arrangement.Center,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Image(
                                        painter = painterResource(Res.drawable.ic_github),
                                        contentDescription = "GitHub",
                                        colorFilter = ColorFilter.tint(colorScheme.primary),
                                        modifier = Modifier.size(24.dp).clickable { uriHandler.openUri("https://github.com/QuiXinI/CharacterNexus") }
                                    )
                                    Image(
                                        painter = painterResource(Res.drawable.ic_reddit),
                                        contentDescription = "Reddit",
                                        colorFilter = ColorFilter.tint(colorScheme.primary),
                                        modifier = Modifier.size(24.dp).clickable { uriHandler.openUri("https://www.reddit.com/r/CharacterNexus/") }
                                    )
                                    Image(
                                        painter = painterResource(Res.drawable.ic_telegram),
                                        contentDescription = "Telegram",
                                        colorFilter = ColorFilter.tint(colorScheme.primary),
                                        modifier = Modifier.size(24.dp).clickable { uriHandler.openUri("https://t.me/CharacterNexus") }
                                    )
                                }
                            }
                        }
                    }
                }
            }.map { it.measure(Constraints.fixed(actualRailWidthPx, totalHeight)) }

            val highlightWidthPx = if (isPotato) {
                maxOf(minWidthPx, (totalWidth * 0.005f).toInt())
            } else {
                (totalWidth * 0.05f).toInt()
            }
            val highlightWidthDp = with(density) { highlightWidthPx.toDp() }

            val gradientWidthPx = if (isPotato) {
                maxOf(minWidthPx, (totalWidth * 0.005f).toInt())
            } else {
                (totalWidth * 0.05f).toInt()
            }
            val gradientWidthDp = with(density) { gradientWidthPx.toDp() }

            // 3. Measure external highlight placed OUTSIDE the sidebar on the right edge
            val highlightPlaceables = subcompose("highlight") {
                if (highlightAlpha > 0.001f) {
                    Box(
                        modifier = Modifier
                            .fillMaxHeight()
                            .width(highlightWidthDp)
                            .graphicsLayer { alpha = if (isPotato) 1f else highlightAlpha }
                            .then(
                                if (isPotato) {
                                    Modifier.background(colorScheme.primary)
                                } else {
                                    Modifier.background(
                                        Brush.horizontalGradient(
                                            0.0f to colorScheme.primary,
                                            0.3f to colorScheme.primary.copy(alpha = 0.5f),
                                            1.0f to Color.Transparent
                                        )
                                    )
                                }
                            )
                    )
                }
            }.map { it.measure(Constraints.fixed(if (highlightAlpha > 0.001f) highlightWidthPx else 0, totalHeight)) }

            // 4. Measure gradient container / solid object placed on the right edge of window
            val gradientPlaceables = subcompose("gradient") {
                if (gradientAlpha > 0.001f) {
                    Box(
                        modifier = Modifier
                            .fillMaxHeight()
                            .width(gradientWidthDp)
                            .graphicsLayer { alpha = if (isPotato) 1f else gradientAlpha }
                            .then(
                                if (isPotato) {
                                    Modifier.background(colorScheme.surface)
                                } else {
                                    Modifier.background(
                                        Brush.horizontalGradient(
                                            colors = listOf(
                                                Color.Transparent,
                                                colorScheme.background.copy(alpha = 0.85f)
                                            )
                                        )
                                    )
                                }
                            )
                    )
                }
            }.map { it.measure(Constraints.fixed(if (gradientAlpha > 0.001f) gradientWidthPx else 0, totalHeight)) }

            layout(totalWidth, totalHeight) {
                contentPlaceables.forEach { it.placeRelative(reservedWidthPx, 0) }
                railPlaceables.forEach { it.placeRelative(0, 0) }
                highlightPlaceables.forEach { it.placeRelative(actualRailWidthPx, 0) }
                if (gradientAlpha > 0.001f && gradientPlaceables.isNotEmpty()) {
                    gradientPlaceables.forEach { it.placeRelative(totalWidth - gradientWidthPx, 0) }
                }
            }
        }
    }
}

@Composable
fun RailNavItem(
    icon: ImageVector,
    label: String,
    selected: Boolean,
    progress: Float,
    onClick: () -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    val containerColor = if (selected) colorScheme.secondaryContainer else Color.Transparent
    val contentColor = if (selected) colorScheme.onSecondaryContainer else colorScheme.onSurfaceVariant

    Surface(
        selected = selected,
        onClick = onClick,
        shape = MaterialTheme.shapes.large,
        color = containerColor,
        contentColor = contentColor,
        modifier = Modifier
            .fillMaxWidth()
            .height(56.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Start
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                modifier = Modifier.size(24.dp)
            )
            if (progress > 0f) {
                Spacer(modifier = Modifier.width(16.dp))
                Box(
                    modifier = Modifier
                        .graphicsLayer { alpha = progress }
                ) {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelLarge,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}
