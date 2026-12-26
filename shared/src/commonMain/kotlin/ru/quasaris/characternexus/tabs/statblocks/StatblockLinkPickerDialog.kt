package ru.quasaris.characternexus.tabs.statblocks

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.chrisbanes.haze.HazeState
import ru.quasaris.characternexus.backend.SettingsViewModel
import ru.quasaris.characternexus.backend.glossary.Statblock
import ru.quasaris.characternexus.model.AttackEntry
import ru.quasaris.characternexus.model.DynamicContentBlock
import ru.quasaris.characternexus.model.SpellCard

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StatblockLinkPickerDialog(
    statblocks: List<Statblock>,
    onDismiss: () -> Unit,
    onInsertAttack: (AttackEntry) -> Unit,
    onInsertSpell: (SpellCard) -> Unit,
    onInsertResource: (DynamicContentBlock.Resource) -> Unit,
    hazeState: HazeState? = null,
    popupHazeState: HazeState? = null,
    settingsViewModel: SettingsViewModel? = null
) {
    val colorScheme = MaterialTheme.colorScheme
    val windowHaze = popupHazeState ?: hazeState
    val spec = rememberStatblockGlassSpec(hazeState = windowHaze, settingsViewModel = settingsViewModel)
    var selectedTab by remember { mutableIntStateOf(0) }
    var query by remember { mutableStateOf("") }

    val nonEmptyBlocks = statblocks.filter { sb ->
        sb.attacks.isNotEmpty() || sb.spells.isNotEmpty() || sb.spellSettings.spellOverrides.isNotEmpty() || sb.resources.isNotEmpty()
    }

    StatblockGlassWindow(
        onDismiss = onDismiss,
        title = "Из статблока существа",
        hazeState = windowHaze,
        settingsViewModel = settingsViewModel,
        tabs = {
            PrimaryTabRow(
                selectedTabIndex = selectedTab,
                containerColor = Color.Transparent,
                divider = {}
            ) {
                Tab(selected = selectedTab == 0, onClick = { selectedTab = 0 }, text = { Text("Атаки", fontWeight = FontWeight.Bold, maxLines = 1) })
                Tab(selected = selectedTab == 1, onClick = { selectedTab = 1 }, text = { Text("Заклинания", fontWeight = FontWeight.Bold, maxLines = 1) })
                Tab(selected = selectedTab == 2, onClick = { selectedTab = 2 }, text = { Text("Ресурсы", fontWeight = FontWeight.Bold, maxLines = 1) })
            }
        }
    ) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
            Column(
                modifier = Modifier.widthIn(max = 900.dp).fillMaxWidth().fillMaxHeight().padding(horizontal = 16.dp, vertical = 12.dp)
            ) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    label = { Text("Поиск", maxLines = 1) },
                    leadingIcon = { Icon(Icons.Default.Search, contentDescription = null, modifier = Modifier.size(18.dp)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp)
                )
                Spacer(Modifier.height(12.dp))

                LazyColumn(
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (nonEmptyBlocks.isEmpty()) {
                        item {
                            Box(modifier = Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
                                Text(
                                    if (statblocks.isEmpty()) "На листе персонажа пока нет добавленных существ. Добавьте их на вкладке «Статблоки»."
                                    else "У добавленных существ пока нет атак, заклинаний или ресурсов.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    } else {
                        nonEmptyBlocks.forEach { sb ->
                            when (selectedTab) {
                                0 -> {
                                    val list = sb.attacks.filter { query.isBlank() || it.name.contains(query, ignoreCase = true) }
                                    if (list.isNotEmpty()) {
                                        item(key = "hdr_a_${sb.instanceId}") { GroupHeader(sb.name) }
                                        items(list, key = { "atk_${it.id}" }) { atk ->
                                            PickRow(
                                                title = atk.name.ifBlank { "Атака" },
                                                subtitle = listOfNotNull(
                                                    if (atk.damageFormula.isNotBlank()) "Урон: ${atk.damageFormula}" else null,
                                                    atk.notes.takeIf { it.isNotBlank() }
                                                ).joinToString(" · "),
                                                color = spec.cardColor,
                                                icon = { Icon(Icons.Default.Gavel, contentDescription = null, tint = colorScheme.primary, modifier = Modifier.size(20.dp)) },
                                                onClick = { onInsertAttack(atk); onDismiss() }
                                            )
                                        }
                                    }
                                }
                                1 -> {
                                    val spells = (sb.spells + sb.spellSettings.spellOverrides.values).distinctBy { it.id }
                                        .filter { query.isBlank() || it.name.contains(query, ignoreCase = true) }
                                    if (spells.isNotEmpty()) {
                                        item(key = "hdr_s_${sb.instanceId}") { GroupHeader(sb.name) }
                                        items(spells, key = { "sp_${it.id}" }) { spell ->
                                            PickRow(
                                                title = spell.name.ifBlank { "Заклинание" },
                                                subtitle = "Уровень ${spell.level}",
                                                color = spec.cardColor,
                                                icon = { Icon(Icons.Default.AutoFixHigh, contentDescription = null, tint = colorScheme.primary, modifier = Modifier.size(20.dp)) },
                                                onClick = { onInsertSpell(spell); onDismiss() }
                                            )
                                        }
                                    }
                                }
                                2 -> {
                                    val list = sb.resources.filter { query.isBlank() || it.name.contains(query, ignoreCase = true) }
                                    if (list.isNotEmpty()) {
                                        item(key = "hdr_r_${sb.instanceId}") { GroupHeader(sb.name) }
                                        items(list, key = { "res_${it.id}" }) { res ->
                                            PickRow(
                                                title = res.name,
                                                subtitle = "${res.current} / ${res.max}",
                                                color = spec.cardColor,
                                                icon = { Icon(Icons.Default.BatteryChargingFull, contentDescription = null, tint = colorScheme.primary, modifier = Modifier.size(20.dp)) },
                                                onClick = { onInsertResource(res); onDismiss() }
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun GroupHeader(title: String) {
    Text(
        title,
        style = MaterialTheme.typography.titleSmall,
        fontWeight = FontWeight.Bold,
        color = MaterialTheme.colorScheme.primary,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.padding(top = 8.dp, bottom = 4.dp)
    )
}

@Composable
private fun PickRow(title: String, subtitle: String, color: Color, icon: @Composable () -> Unit, onClick: () -> Unit) {
    val colorScheme = MaterialTheme.colorScheme
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(12.dp),
        color = color,
        modifier = Modifier.fillMaxWidth().statblockCardShadow(RoundedCornerShape(12.dp))
    ) {
        Row(modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            icon()
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (subtitle.isNotBlank()) Text(subtitle, style = MaterialTheme.typography.labelSmall, color = colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Icon(Icons.Default.Add, contentDescription = "Вставить", tint = colorScheme.primary, modifier = Modifier.size(18.dp))
        }
    }
}
