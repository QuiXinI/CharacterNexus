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
    val glass = rememberStatblockGlassSpec(hazeState = popupHazeState ?: hazeState, settingsViewModel = settingsViewModel)
    var selectedTab by remember { mutableIntStateOf(0) }
    var query by remember { mutableStateOf("") }

    val nonEmptyBlocks = statblocks.filter { sb ->
        sb.attacks.isNotEmpty() || sb.spells.isNotEmpty() || sb.spellSettings.spellOverrides.isNotEmpty() || sb.resources.isNotEmpty()
    }

    StatblockGlassDialog(
        onDismiss = onDismiss,
        spec = glass,
        modifier = Modifier.fillMaxWidth(0.94f).widthIn(max = 640.dp).fillMaxHeight(0.85f)
    ) {
        Column(modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "Из статблока существа",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.ExtraBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                IconButton(onClick = onDismiss, modifier = Modifier.size(40.dp)) {
                    Icon(Icons.Default.Close, contentDescription = "Закрыть", modifier = Modifier.size(20.dp))
                }
            }
            Text(
                "Живой блок с формулами и трекерами существа.",
                style = MaterialTheme.typography.bodySmall,
                color = colorScheme.onSurfaceVariant,
                maxLines = 2
            )
            Spacer(Modifier.height(8.dp))
            SecondaryTabRow(
                selectedTabIndex = selectedTab,
                containerColor = androidx.compose.ui.graphics.Color.Transparent,
                divider = {}
            ) {
                Tab(selected = selectedTab == 0, onClick = { selectedTab = 0 }, text = { Text("Атаки", maxLines = 1) })
                Tab(selected = selectedTab == 1, onClick = { selectedTab = 1 }, text = { Text("Заклинания", maxLines = 1) })
                Tab(selected = selectedTab == 2, onClick = { selectedTab = 2 }, text = { Text("Ресурсы", maxLines = 1) })
            }
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                placeholder = { Text("Поиск", maxLines = 1) },
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null, modifier = Modifier.size(18.dp)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
                shape = RoundedCornerShape(16.dp)
            )
            Spacer(Modifier.height(8.dp))

            LazyColumn(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                if (nonEmptyBlocks.isEmpty()) {
                    item {
                        Box(modifier = Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
                            Text(
                                if (statblocks.isEmpty()) "На листе персонажа пока нет добавленных существ. Добавьте их на вкладке «Статблоки»."
                                else "У добавленных существ пока нет атак, заклинаний или ресурсов — добавьте их в разделах существа.",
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
                                            glass = glass,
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
                                            glass = glass,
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
                                            glass = glass,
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

@Composable
private fun GroupHeader(title: String) {
    Text(
        title,
        style = MaterialTheme.typography.labelLarge,
        fontWeight = FontWeight.Bold,
        color = MaterialTheme.colorScheme.primary,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.padding(top = 6.dp)
    )
}

@Composable
private fun PickRow(title: String, subtitle: String, glass: StatblockGlassSpec, icon: @Composable () -> Unit, onClick: () -> Unit) {
    val colorScheme = MaterialTheme.colorScheme
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(14.dp),
        color = glass.innerCardColor,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            icon()
            Spacer(Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (subtitle.isNotBlank()) Text(subtitle, style = MaterialTheme.typography.labelSmall, color = colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Icon(Icons.Default.Add, contentDescription = "Вставить", tint = colorScheme.primary, modifier = Modifier.size(18.dp))
        }
    }
}
