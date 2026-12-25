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
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import ru.quasaris.characternexus.backend.glossary.Statblock
import ru.quasaris.characternexus.model.AttackEntry
import ru.quasaris.characternexus.model.DynamicContentBlock
import ru.quasaris.characternexus.model.SpellCard

/**
 * Диалог вставки существующей атаки / заклинания / ресурса добавленного на лист существа
 * в любое DynamicField персонажа (вне самого статблока).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StatblockLinkPickerDialog(
    statblocks: List<Statblock>,
    onDismiss: () -> Unit,
    onInsertAttack: (AttackEntry) -> Unit,
    onInsertSpell: (SpellCard) -> Unit,
    onInsertResource: (DynamicContentBlock.Resource) -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    var selectedTab by remember { mutableIntStateOf(0) }
    var query by remember { mutableStateOf("") }

    val nonEmptyBlocks = statblocks.filter { sb ->
        val hasAny = sb.attacks.isNotEmpty() || sb.spells.isNotEmpty() || sb.spellSettings.spellOverrides.isNotEmpty() || sb.resources.isNotEmpty()
        hasAny
    }

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(
            modifier = Modifier.fillMaxWidth(0.94f).widthIn(max = 640.dp).fillMaxHeight(0.82f),
            shape = RoundedCornerShape(28.dp),
            color = colorScheme.surfaceContainer
        ) {
            Column(modifier = Modifier.fillMaxSize().padding(20.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Из статблока существа", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.ExtraBold, modifier = Modifier.weight(1f))
                    IconButton(onClick = onDismiss) { Icon(Icons.Default.Close, contentDescription = "Закрыть") }
                }
                Text(
                    "Выберите атаку, заклинание или ресурс существа — оно вставится как живой блок с формулами и трекерами существа.",
                    style = MaterialTheme.typography.bodySmall,
                    color = colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(10.dp))
                SecondaryTabRow(selectedTabIndex = selectedTab) {
                    Tab(selected = selectedTab == 0, onClick = { selectedTab = 0 }, text = { Text("Атаки") })
                    Tab(selected = selectedTab == 1, onClick = { selectedTab = 1 }, text = { Text("Заклинания") })
                    Tab(selected = selectedTab == 2, onClick = { selectedTab = 2 }, text = { Text("Ресурсы") })
                }
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = { Text("Поиск...") },
                    leadingIcon = { Icon(Icons.Default.Search, contentDescription = null, modifier = Modifier.size(18.dp)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp)
                )
                Spacer(Modifier.height(8.dp))

                LazyColumn(
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (nonEmptyBlocks.isEmpty()) {
                        item {
                            Box(modifier = Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
                                Text(
                                    if (statblocks.isEmpty()) "На листе персонажа пока нет добавленных существ. Добавьте их на вкладке «Статблоки»."
                                    else "У добавленных существ пока нет атак, заклинаний или ресурсов — добавьте их через полный редактор внутри статблока.",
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
        style = MaterialTheme.typography.labelLarge,
        fontWeight = FontWeight.Bold,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(top = 6.dp)
    )
}

@Composable
private fun PickRow(title: String, subtitle: String, icon: @Composable () -> Unit, onClick: () -> Unit) {
    val colorScheme = MaterialTheme.colorScheme
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(14.dp),
        color = colorScheme.surface,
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
