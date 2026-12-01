package ru.quasaris.characternexus.tabs.spells

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ru.quasaris.characternexus.backend.*
import ru.quasaris.characternexus.model.*
import ru.quasaris.characternexus.ui.CharacterDetailState
import ru.quasaris.characternexus.ui.editors.SpellEditorWindow

/** Все диалоги вкладки заклинаний. Рисуются поверх содержимого, управляются через [SpellsTabState]. */
@Composable
internal fun SpellsDialogs(
    ui: SpellsTabState,
    spells: List<DynamicNoteState>,
    onSpellsChange: (List<DynamicNoteState>) -> Unit,
    spellSettings: SpellSettings,
    onSpellSettingsChange: (SpellSettings) -> Unit,
    spellbookManager: SpellbookManager?,
    state: CharacterDetailState?,
    forceBlurEnabled: Boolean,
    settingsViewModel: SettingsViewModel?,
    isDesktop: Boolean
) {
    ui.showDividerEditor?.let { (level, existing) ->
        DividerEditorDialog(
            level = level,
            existing = existing,
            spellSettings = spellSettings,
            onSpellSettingsChange = onSpellSettingsChange,
            onDismiss = { ui.showDividerEditor = null }
        )
    }

    if (ui.showAddLevelDialog) {
        AddLevelDialog(
            spells = spells,
            onSpellsChange = onSpellsChange,
            onDismiss = { ui.showAddLevelDialog = false }
        )
    }

    val editing = ui.editingSpell
    if (editing != null && state == null) {
        SpellEditorWindow(
            spell = editing,
            onDismiss = { ui.editingSpell = null },
            onSave = { updated ->
                val saved = spellbookManager?.addOrUpdateSpell(updated) ?: updated
                val idToAdd = saved.id
                val newSelected = if (!spellSettings.selectedSpellIds.any { saved.matchesId(it) }) spellSettings.selectedSpellIds + idToAdd else spellSettings.selectedSpellIds
                val newPrepared = if (!spellSettings.preparedSpellIds.any { saved.matchesId(it) }) spellSettings.preparedSpellIds + idToAdd else spellSettings.preparedSpellIds
                onSpellSettingsChange(
                    spellSettings.copy(
                        selectedSpellIds = newSelected,
                        preparedSpellIds = newPrepared
                    )
                )
                ui.editingSpell = null
                ui.refreshTrigger++
            },
            onDelete = { deletedSpell ->
                spellbookManager?.deleteSpell(deletedSpell.id)
                val newSelected = spellSettings.selectedSpellIds.filter { !deletedSpell.matchesId(it) }
                val newPrepared = spellSettings.preparedSpellIds.filter { !deletedSpell.matchesId(it) }
                onSpellSettingsChange(
                    spellSettings.copy(
                        selectedSpellIds = newSelected,
                        preparedSpellIds = newPrepared
                    )
                )
                ui.editingSpell = null
                ui.refreshTrigger++
            },
            forceBlurEnabled = forceBlurEnabled,
            settingsViewModel = settingsViewModel,
            isDesktop = isDesktop
        )
    }

    val pendingSpell = ui.pendingConcentrationSpell
    val activeConcentration = ui.existingConcentrationTracked
    if (pendingSpell != null && activeConcentration != null) {
        AlertDialog(
            onDismissRequest = { ui.dismissConcentrationSwitch() },
            title = { Text("Сбросить концентрацию?") },
            text = {
                Text("Это действие сбросит концентрацию с заклинания \"${activeConcentration.spellName}\", сбросить?")
            },
            confirmButton = {
                TextButton(onClick = {
                    ui.confirmConcentrationSwitch(pendingSpell, spellSettings, onSpellSettingsChange)
                }) {
                    Text("Да, сбросить")
                }
            },
            dismissButton = {
                TextButton(onClick = { ui.dismissConcentrationSwitch() }) {
                    Text("Отмена")
                }
            }
        )
    }
}

@Composable
private fun DividerEditorDialog(
    level: Float,
    existing: SpellLevelDivider?,
    spellSettings: SpellSettings,
    onSpellSettingsChange: (SpellSettings) -> Unit,
    onDismiss: () -> Unit
) {
    var title by remember { mutableStateOf(existing?.title ?: "") }
    var ability by remember { mutableStateOf(existing?.ability ?: Attribute.NONE) }

    val attributeRows = listOf(
        listOf(Attribute.STRENGTH, Attribute.DEXTERITY, Attribute.CONSTITUTION),
        listOf(Attribute.INTELLIGENCE, Attribute.WISDOM, Attribute.CHARISMA)
    )

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (existing == null) "Новый разделитель" else "Настройка разделителя") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("Заголовок") },
                    modifier = Modifier.fillMaxWidth()
                )

                Text("Характеристика для заклинаний под разделителем:", style = MaterialTheme.typography.labelSmall)
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(0.dp)
                ) {
                    attributeRows.forEach { row ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.Center
                        ) {
                            row.forEach { attr ->
                                FilterChip(
                                    selected = ability == attr,
                                    onClick = { ability = if (ability == attr) Attribute.NONE else attr },
                                    label = { Text(attr.shortName, fontSize = 12.sp, modifier = Modifier.padding(vertical = 2.dp)) },
                                    modifier = Modifier.padding(horizontal = 2.dp)
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val levelStr = spellLevelKey(level)
                val currentList = spellSettings.levelContent[levelStr]?.toMutableList() ?: mutableListOf()

                if (existing == null) {
                    currentList.add(SpellLevelItem(divider = SpellLevelDivider(title = title, ability = ability)))
                } else {
                    val idx = currentList.indexOfFirst { it.divider?.id == existing.id }
                    if (idx != -1) {
                        currentList[idx] = currentList[idx].copy(divider = existing.copy(title = title, ability = ability))
                    }
                }

                onSpellSettingsChange(spellSettings.withLevelItems(levelStr, currentList))
                onDismiss()
            }) {
                Text("Сохранить")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Отмена")
            }
        }
    )
}

@Composable
private fun AddLevelDialog(
    spells: List<DynamicNoteState>,
    onSpellsChange: (List<DynamicNoteState>) -> Unit,
    onDismiss: () -> Unit
) {
    var levelText by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Добавить уровень заклинаний") },
        text = {
            OutlinedTextField(
                value = levelText,
                onValueChange = { levelText = it },
                label = { Text("Уровень (число)") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
        },
        confirmButton = {
            TextButton(
                onClick = {
                    val level = levelText.toFloatOrNull()
                    if (level != null) {
                        val title = formatSpellLevelTitle(level)
                        if (spells.none { it.title.equals(title, ignoreCase = true) }) {
                            onSpellsChange(
                                (spells + DynamicNoteState(title = title, isExpanded = false))
                                    .sortedBy { parseSpellLevelFromTitle(it.title) }
                            )
                        }
                    }
                    onDismiss()
                }
            ) {
                Text("Добавить")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Отмена")
            }
        }
    )
}
