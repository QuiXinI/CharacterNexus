package ru.quasaris.characternexus.tabs.spells

import androidx.compose.runtime.*
import ru.quasaris.characternexus.backend.*
import ru.quasaris.characternexus.model.*
import ru.quasaris.characternexus.ui.CharacterDetailState

/** Локальное UI-состояние вкладки заклинаний (диалоги, режимы редактирования). */
internal class SpellsTabState {
    var showAddLevelDialog by mutableStateOf(false)
    var editingSpell by mutableStateOf<SpellCard?>(null)
    var showMagicBonusSettings by mutableStateOf(false)
    var showSelectionDialog by mutableStateOf(false)
    var refreshTrigger by mutableIntStateOf(0)
    var pendingConcentrationSpell by mutableStateOf<SpellCard?>(null)
    var existingConcentrationTracked by mutableStateOf<TrackedSpellDuration?>(null)
    var levelInEditMode by mutableStateOf<Float?>(null)
    var showDividerEditor by mutableStateOf<Pair<Float, SpellLevelDivider?>?>(null)
}

/** Двусторонняя синхронизация диалогов с внешним CharacterDetailState и колбэками родителя. */
@Composable
internal fun SyncSpellsTabState(
    ui: SpellsTabState,
    state: CharacterDetailState?,
    onSpellEditorOpenChange: (Boolean) -> Unit,
    onMagicBonusSettingsOpenChange: (Boolean) -> Unit,
    onSpellbookSelectionOpenChange: (Boolean) -> Unit
) {
    LaunchedEffect(ui.editingSpell, ui.showMagicBonusSettings) {
        onSpellEditorOpenChange(ui.editingSpell != null)
        onMagicBonusSettingsOpenChange(ui.showMagicBonusSettings)
        state?.editingSpell = ui.editingSpell
        state?.isSpellEditorOpen = ui.editingSpell != null
    }

    LaunchedEffect(state?.isSpellEditorOpen) {
        if (state?.isSpellEditorOpen == false) {
            ui.editingSpell = null
        }
    }

    LaunchedEffect(state?.isMagicBonusSettingsOpen) {
        if (state?.isMagicBonusSettingsOpen == false) {
            ui.showMagicBonusSettings = false
        }
    }

    LaunchedEffect(ui.showSelectionDialog) {
        onSpellbookSelectionOpenChange(ui.showSelectionDialog)
    }

    LaunchedEffect(state?.isSpellbookSelectionOpen) {
        if (state?.isSpellbookSelectionOpen == false) {
            ui.showSelectionDialog = false
        }
    }
}

/** Заклинания персонажа из книги + автодобавление недостающих id в выбранные/подготовленные. */
@Composable
internal fun rememberCharacterSpells(
    spells: List<DynamicNoteState>,
    spellSettings: SpellSettings,
    spellbookManager: SpellbookManager?,
    refreshKey: Int,
    onSpellSettingsChange: (SpellSettings) -> Unit
): List<SpellCard> {
    val baseSpells = remember(refreshKey) {
        spellbookManager?.loadSpells() ?: emptyList()
    }

    val characterSpells = remember(
        spells,
        baseSpells,
        spellSettings.selectedSpellIds,
        spellSettings.preparedSpellIds,
        spellSettings.isSpellbookEnabled,
        spellSettings.spellOverrides
    ) {
        spellSettings.getCharacterSpells(baseSpells, spells)
    }

    LaunchedEffect(characterSpells) {
        if (characterSpells.isNotEmpty()) {
            val charSpellIds = characterSpells.map { it.id }.toSet()
            val missingSelected = charSpellIds.filter { id ->
                !spellSettings.selectedSpellIds.any { selectedId ->
                    characterSpells.find { it.id == id }?.matchesId(selectedId) == true
                }
            }
            if (missingSelected.isNotEmpty()) {
                val updatedSelected = (spellSettings.selectedSpellIds + missingSelected).distinct()
                val updatedPrepared = (spellSettings.preparedSpellIds + missingSelected).distinct()
                onSpellSettingsChange(
                    spellSettings.copy(
                        selectedSpellIds = updatedSelected,
                        preparedSpellIds = updatedPrepared
                    )
                )
            }
        }
    }

    return characterSpells
}

private fun newTrackedDuration(spell: SpellCard, isConcentration: Boolean): TrackedSpellDuration {
    val isPerm = spell.durationUnit == DurationUnit.PERMANENT
    val initialRounds = if (isPerm) 0 else parseSpellDurationToRounds(spell)
    return TrackedSpellDuration(
        spellId = spell.id,
        spellName = spell.name,
        isConcentration = isConcentration,
        initialDurationRounds = initialRounds,
        remainingRounds = initialRounds,
        isPermanent = isPerm
    )
}

/** Включить/выключить отслеживание длительности; при конфликте концентраций откроется диалог. */
internal fun SpellsTabState.requestTrackSpell(
    spell: SpellCard,
    settings: SpellSettings,
    onSettingsChange: (SpellSettings) -> Unit
) {
    val isConc = spell.hasConcentration
    val activeConc = settings.trackedDurations.find { it.isConcentration }

    if (isConc && activeConc != null && activeConc.spellId != spell.id) {
        existingConcentrationTracked = activeConc
        pendingConcentrationSpell = spell
        return
    }

    val alreadyTracked = settings.trackedDurations.find { it.spellId == spell.id }
    val newTrackedList = if (alreadyTracked != null) {
        settings.trackedDurations.filter { it.id != alreadyTracked.id }
    } else {
        val newEntry = newTrackedDuration(spell, isConc)
        if (isConc) {
            settings.trackedDurations.filter { !it.isConcentration } + newEntry
        } else {
            settings.trackedDurations + newEntry
        }
    }
    onSettingsChange(settings.copy(trackedDurations = newTrackedList))
}

/** Подтверждение: сбросить старую концентрацию и начать отслеживать [spell]. */
internal fun SpellsTabState.confirmConcentrationSwitch(
    spell: SpellCard,
    settings: SpellSettings,
    onSettingsChange: (SpellSettings) -> Unit
) {
    val updated = settings.trackedDurations.filter { !it.isConcentration } + newTrackedDuration(spell, true)
    onSettingsChange(settings.copy(trackedDurations = updated))
    pendingConcentrationSpell = null
    existingConcentrationTracked = null
}

internal fun SpellsTabState.dismissConcentrationSwitch() {
    pendingConcentrationSpell = null
    existingConcentrationTracked = null
}
