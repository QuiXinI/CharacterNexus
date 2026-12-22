package ru.quasaris.characternexus.tabs.spells

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import dev.chrisbanes.haze.HazeState
import ru.quasaris.characternexus.backend.*
import ru.quasaris.characternexus.model.*
import ru.quasaris.characternexus.tabs.DynamicFieldsTab
import ru.quasaris.characternexus.ui.CharacterDetailState

/**
 * Вкладка заклинаний. Здесь только сборка:
 *  - состояние          -> SpellsTabState.kt
 *  - расчёты            -> SpellCalculations.kt, SpellLevelUtils.kt
 *  - шапка              -> SpellsHeaderBar.kt
 *  - ячейки уровня      -> SpellLevelSlots.kt
 *  - список карточек    -> SpellLevelCardList.kt, SpellLevelCardRow.kt
 *  - диалоги            -> SpellsDialogs.kt
 */
@OptIn(ExperimentalLayoutApi::class, ExperimentalFoundationApi::class)
@Composable
fun SpellsTab(
    spells: List<DynamicNoteState>,
    onSpellsChange: (List<DynamicNoteState>) -> Unit,
    characterLevel: Int = 1,
    spellSettings: SpellSettings = SpellSettings(),
    onSpellSettingsChange: (SpellSettings) -> Unit = {},
    hazeState: HazeState? = null,
    popupHazeState: HazeState? = null,
    forceBlurEnabled: Boolean = false,
    blurPopups: Boolean = false,
    isEditMode: Boolean = false,
    onToggleEditMode: () -> Unit = {},
    onToggleAllExpansion: () -> Unit = {},
    anyCollapsed: Boolean = false,
    onShowSpellSettings: () -> Unit = {},
    settingsViewModel: SettingsViewModel? = null,
    onRoll: (RollResult) -> Unit = {},
    statsMap: Map<String, String> = emptyMap(),
    exhaustion: Int = 0,
    advantageLogic: AdvantageLogic = AdvantageLogic.TOTAL,
    spellbookManager: SpellbookManager? = null,
    onSpellEditorOpenChange: (Boolean) -> Unit = {},
    onMagicBonusSettingsOpenChange: (Boolean) -> Unit = {},
    onFullscreenDialogOpenChange: (Boolean) -> Unit = {},
    onFullscreenVisibilityChanged: (Boolean) -> Unit = {},
    onSpellbookSelectionOpenChange: (Boolean) -> Unit = {},
    state: CharacterDetailState? = null,
    isDesktop: Boolean = false,
    header: @Composable () -> Unit = {}
) {
    val ui = remember { SpellsTabState() }

    SyncSpellsTabState(
        ui = ui,
        state = state,
        onSpellEditorOpenChange = onSpellEditorOpenChange,
        onMagicBonusSettingsOpenChange = onMagicBonusSettingsOpenChange,
        onSpellbookSelectionOpenChange = onSpellbookSelectionOpenChange
    )

    val renderDiceInOrder by settingsViewModel?.renderDiceInOrder?.collectAsState() ?: remember { mutableStateOf(true) }
    val collapseSpellsOnEdit by settingsViewModel?.collapseSpellsOnEdit?.collectAsState() ?: remember { mutableStateOf(true) }
    val blurCards by settingsViewModel?.blurCards?.collectAsState() ?: remember { mutableStateOf(true) }
    val slotPrefs = rememberSlotLayoutPrefs(settingsViewModel)

    val characterSpells = rememberCharacterSpells(
        spells = spells,
        spellSettings = spellSettings,
        spellbookManager = spellbookManager,
        refreshKey = (state?.refreshTrigger ?: 0) + ui.refreshTrigger,
        onSpellSettingsChange = onSpellSettingsChange
    )

    val slots = remember(spellSettings, characterLevel) {
        SpellSlotsCalc(spellSettings, characterLevel)
    }

    val magic = remember(
        spellSettings.spellcastingAbility,
        spellSettings.spellAttackBonuses,
        spellSettings.spellSaveDcBonuses,
        characterLevel,
        statsMap,
        exhaustion,
        renderDiceInOrder
    ) {
        SpellMagicStats(spellSettings, characterLevel, statsMap, renderDiceInOrder, exhaustion)
    }

    val processedSpells = remember(
        spells,
        spellSettings.selectedSpellIds,
        spellSettings.specialSlots,
        spellSettings.pactSlotLevel,
        spellSettings.isPactEnabled,
        spellSettings.casterType,
        spellSettings.isMulticlass,
        characterSpells
    ) {
        buildProcessedSpells(spells, spellSettings, characterSpells)
    }

    val cardEnv = SpellCardEnv(
        settings = spellSettings,
        onSettingsChange = onSpellSettingsChange,
        characterSpells = characterSpells,
        baseSpells = spellbookManager?.loadSpells() ?: emptyList(),
        statsMap = statsMap,
        magic = magic,
        slots = slots,
        characterLevel = characterLevel,
        exhaustion = exhaustion,
        advantageLogic = advantageLogic,
        renderDiceInOrder = renderDiceInOrder,
        collapseOnEdit = collapseSpellsOnEdit,
        blurCards = blurCards,
        hazeState = hazeState,
        popupHazeState = popupHazeState,
        forceBlurEnabled = forceBlurEnabled,
        settingsViewModel = settingsViewModel,
        onRoll = onRoll,
        onTrackSpell = { ui.requestTrackSpell(it, spellSettings, onSpellSettingsChange) },
        state = state,
        isDesktop = isDesktop
    )

    Column(modifier = Modifier.fillMaxSize()) {
        if (spellSettings.isMagicEnabled) {
            SpellsHeaderBar(
                magic = magic,
                spellSettings = spellSettings,
                onSpellSettingsChange = onSpellSettingsChange,
                statsMap = statsMap,
                exhaustion = exhaustion,
                advantageLogic = advantageLogic,
                onRoll = onRoll,
                hazeState = hazeState,
                popupHazeState = popupHazeState
            )
        }

        Box(modifier = Modifier.weight(1f)) {
            DynamicFieldsTab(
                fields = if (spellSettings.isMagicEnabled) processedSpells else emptyList(),
                onFieldsChange = onSpellsChange,
                hazeState = hazeState,
                forceBlurEnabled = forceBlurEnabled,
                blurPopups = blurPopups,
                isEditMode = isEditMode,
                emptyListText = if (spellSettings.isMagicEnabled) "Список заклинаний пуст" else "Магия нужна слабым",
                titlePlaceholder = "Заголовок",
                contentPlaceholder = "Список заклинаний...",
                settingsViewModel = settingsViewModel,
                statsMap = statsMap,
                isCollapsible = true,
                isTitleReadOnly = true,
                isAddButtonVisible = false,
                isReorderButtonVisible = true,
                isContentVisible = { spellSettings.spellMode != SpellMode.CARDS },
                collapseOnEdit = collapseSpellsOnEdit,
                onFullscreenDialogOpenChange = onFullscreenDialogOpenChange,
                onFullscreenVisibilityChanged = onFullscreenVisibilityChanged,
                isDesktop = isDesktop,
                isSingleColumn = true,
                state = state,
                onRoll = onRoll,
                header = header,
                footer = {
                    if (spellSettings.isMagicEnabled) {
                        AddLevelFooter(onClick = { ui.showAddLevelDialog = true })
                    }
                },
                extraContent = { spell ->
                    val level = parseSpellLevelFromTitle(spell.title)

                    if (level > 0) {
                        SpellLevelSlots(
                            level = level,
                            spellSettings = spellSettings,
                            slots = slots,
                            prefs = slotPrefs,
                            onSpellSettingsChange = onSpellSettingsChange
                        )
                    }

                    if (spellSettings.spellMode == SpellMode.CARDS || spellSettings.spellMode == SpellMode.HYBRID) {
                        SpellLevelCardList(level = level, env = cardEnv, ui = ui)
                    }
                }
            )

            if (spellSettings.isMagicEnabled) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(8.dp)
                        .background(
                            brush = Brush.verticalGradient(
                                colors = listOf(
                                    Color.Black.copy(alpha = 0.12f),
                                    Color.Transparent
                                )
                            )
                        )
                )
            }
        }
    }

    SpellsDialogs(
        ui = ui,
        spells = spells,
        onSpellsChange = onSpellsChange,
        spellSettings = spellSettings,
        onSpellSettingsChange = onSpellSettingsChange,
        spellbookManager = spellbookManager,
        state = state,
        forceBlurEnabled = forceBlurEnabled,
        settingsViewModel = settingsViewModel,
        isDesktop = isDesktop
    )
}

@Composable
private fun AddLevelFooter(onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 16.dp),
        contentAlignment = Alignment.Center
    ) {
        Button(
            onClick = onClick,
            modifier = Modifier.height(48.dp),
            shape = RoundedCornerShape(24.dp)
        ) {
            Icon(Icons.Default.Add, contentDescription = null)
            Spacer(modifier = Modifier.width(8.dp))
            Text("ДОБАВИТЬ УРОВЕНЬ")
        }
    }
}
