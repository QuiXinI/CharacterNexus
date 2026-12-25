package ru.quasaris.characternexus.tabs.notion

import androidx.compose.runtime.Composable
import dev.chrisbanes.haze.HazeState
import ru.quasaris.characternexus.backend.SettingsViewModel
import ru.quasaris.characternexus.model.DynamicContentBlock
import ru.quasaris.characternexus.model.DynamicFieldScope
import ru.quasaris.characternexus.model.RollResult
import ru.quasaris.characternexus.tabs.spells.SingleSpellBlockCard
import ru.quasaris.characternexus.ui.CharacterDetailState

@Composable
internal fun SpellBlockRow(
    block: DynamicContentBlock.SpellRef,
    statsMap: Map<String, String>,
    hazeState: HazeState?,
    popupHazeState: HazeState?,
    forceBlurEnabled: Boolean,
    settingsViewModel: SettingsViewModel?,
    state: CharacterDetailState?,
    absoluteIndex: Int,
    isDesktop: Boolean,
    onRoll: (RollResult) -> Unit,
    onUpdateBlock: (DynamicContentBlock.SpellRef) -> Unit,
    onDeleteRequest: (Int) -> Unit,
    scope: DynamicFieldScope? = null
) {
    SingleSpellBlockCard(
        block = block,
        onUpdateBlock = onUpdateBlock,
        onDeleteBlock = { onDeleteRequest(absoluteIndex) },
        state = state,
        spellbookManager = state?.spellbookManager,
        hazeState = hazeState,
        popupHazeState = popupHazeState,
        forceBlurEnabled = forceBlurEnabled,
        settingsViewModel = settingsViewModel,
        statsMap = statsMap,
        characterLevel = scope?.characterLevel ?: state?.level?.toIntOrNull() ?: 1,
        onRoll = onRoll,
        isDesktop = isDesktop,
        scope = scope
    )
}
