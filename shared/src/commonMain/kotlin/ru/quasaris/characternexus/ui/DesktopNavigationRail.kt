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
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalUriHandler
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
    content: @Composable (PaddingValues) -> Unit
) {
    var isPinned by remember { mutableStateOf(false) }
    var isHovered by remember { mutableStateOf(false) }

    val isExpanded = isPinned || isHovered
    val railWidth by animateDpAsState(
        targetValue = if (isExpanded) 245.dp else 64.dp,
        animationSpec = tween(durationMillis = 200, easing = FastOutSlowInEasing)
    )
    val colorScheme = MaterialTheme.colorScheme
    val uriHandler = LocalUriHandler.current

    Row(modifier = Modifier.fillMaxSize()) {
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
                    // Hamburger / Pin toggle button
                    IconButton(
                        onClick = { isPinned = !isPinned },
                        modifier = Modifier.align(if (isExpanded) Alignment.End else Alignment.CenterHorizontally)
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
                        isExpanded = isExpanded,
                        onClick = { onNavigate("menu") }
                    )

                    if (lastCharacterUuid != null) {
                        RailNavItem(
                            icon = Icons.Default.History,
                            label = "Последний персонаж",
                            selected = false,
                            isExpanded = isExpanded,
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
                        isExpanded = isExpanded,
                        onClick = { onNavigate("settings") }
                    )

                    HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp, horizontal = 12.dp))

                    RailNavItem(
                        icon = Icons.Default.Functions,
                        label = "Справочник формул",
                        selected = currentRoute == "formula_info",
                        isExpanded = isExpanded,
                        onClick = { onNavigate("formula_info") }
                    )

                    RailNavItem(
                        icon = Icons.Default.HistoryEdu,
                        label = "Глоссарий",
                        selected = currentRoute == "glossary",
                        isExpanded = isExpanded,
                        onClick = { onNavigate("glossary") }
                    )

                    RailNavItem(
                        icon = Icons.Default.Extension,
                        label = "Модули",
                        selected = currentRoute == "modules",
                        isExpanded = isExpanded,
                        onClick = { onNavigate("modules") }
                    )
                }

                if (isExpanded) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 12.dp),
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

        Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
            content(PaddingValues(0.dp))
        }
    }
}

@Composable
fun RailNavItem(
    icon: ImageVector,
    label: String,
    selected: Boolean,
    isExpanded: Boolean,
    onClick: () -> Unit
) {
    NavigationDrawerItem(
        icon = { Icon(icon, contentDescription = label) },
        label = { if (isExpanded) Text(label, maxLines = 1) },
        selected = selected,
        onClick = onClick,
        modifier = Modifier.padding(NavigationDrawerItemDefaults.ItemPadding)
    )
}
