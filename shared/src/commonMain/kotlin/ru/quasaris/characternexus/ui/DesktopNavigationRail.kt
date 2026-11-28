package ru.quasaris.characternexus.ui

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.SubcomposeLayout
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
    var isHovered by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        onRegisterTogglePin?.invoke { isPinned = !isPinned }
    }

    val isExpanded = isPinned || isHovered
    val expandedWidth = 340.dp
    val collapsedWidth = 64.dp
    val railWidth by animateDpAsState(
        targetValue = if (isExpanded) expandedWidth else collapsedWidth,
        animationSpec = tween(durationMillis = 200, easing = FastOutSlowInEasing)
    )
    val progress = ((railWidth - collapsedWidth) / (expandedWidth - collapsedWidth)).coerceIn(0f, 1f)
    val colorScheme = MaterialTheme.colorScheme
    val uriHandler = LocalUriHandler.current

    SubcomposeLayout(modifier = Modifier.fillMaxSize()) { constraints ->
        val totalWidth = constraints.maxWidth
        val totalHeight = constraints.maxHeight

        // 1. Measure rail with current railWidth
        val railPlaceables = subcompose("rail") {
            Surface(
                modifier = Modifier
                    .fillMaxHeight()
                    .width(railWidth)
                    .pointerInput(Unit) {
                        awaitPointerEventScope {
                            while (true) {
                                val event = awaitPointerEvent(PointerEventPass.Main)
                                when (event.type) {
                                    PointerEventType.Enter -> isHovered = true
                                    PointerEventType.Exit -> isHovered = false
                                }
                            }
                        }
                    },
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
                        // Hamburger / Pin toggle button (always aligned to start/left)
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
        }.map { it.measure(Constraints.fixed(railWidth.roundToPx(), totalHeight)) }

        val actualRailWidth = railWidth.roundToPx()

        // 2. Content width is fixed to (totalWidth - collapsedWidth), so content never resizes or reflows when rail expands!
        val collapsedWidthPx = collapsedWidth.roundToPx()
        val contentWidth = maxOf(0, totalWidth - collapsedWidthPx)

        val contentPlaceables = subcompose("content") {
            content(PaddingValues(0.dp))
        }.map { it.measure(Constraints.fixed(contentWidth, totalHeight)) }

        layout(totalWidth, totalHeight) {
            railPlaceables.forEach { it.placeRelative(0, 0) }
            contentPlaceables.forEach { it.placeRelative(actualRailWidth, 0) }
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
