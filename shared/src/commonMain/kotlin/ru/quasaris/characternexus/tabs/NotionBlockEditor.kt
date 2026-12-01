package ru.quasaris.characternexus.tabs

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import dev.chrisbanes.haze.HazeState
import ru.quasaris.characternexus.backend.SettingsViewModel
import ru.quasaris.characternexus.model.DynamicNoteState
import ru.quasaris.characternexus.model.RollResult
import ru.quasaris.characternexus.ui.CharacterDetailState

@Composable
fun NotionBlockEditor(
    field: DynamicNoteState,
    onFieldChange: (DynamicNoteState) -> Unit,
    canEdit: Boolean,
    isReorderMode: Boolean,
    contentPlaceholder: String,
    statsMap: Map<String, String> = emptyMap(),
    hazeState: HazeState? = null,
    forceBlurEnabled: Boolean = false,
    blurDynamicFields: Boolean = true,
    settingsViewModel: SettingsViewModel? = null,
    onFullscreenDialogOpenChange: (Boolean) -> Unit = {},
    state: CharacterDetailState? = null,
    viewportTopY: Float = 0f,
    popupHazeState: HazeState? = null,
    isBasicMode: Boolean = false,
    isPlainTextMode: Boolean = false,
    onIsPlainTextModeChange: ((Boolean) -> Unit)? = null,
    modifier: Modifier = Modifier,
    onRoll: (RollResult) -> Unit = {},
    bottomActionRow: (@Composable (
        onInsertTextLine: () -> Unit,
        onInsertDivider: () -> Unit,
        onInsertResource: () -> Unit,
        onInsertInfoBlock: () -> Unit,
        onInsertAttack: () -> Unit,
        onInsertSpell: () -> Unit
    ) -> Unit)? = null,
    isDesktop: Boolean = false
) {
    ru.quasaris.characternexus.tabs.notion.NotionBlockEditor(
        field = field,
        onFieldChange = onFieldChange,
        canEdit = canEdit,
        isReorderMode = isReorderMode,
        contentPlaceholder = contentPlaceholder,
        statsMap = statsMap,
        hazeState = hazeState,
        forceBlurEnabled = forceBlurEnabled,
        blurDynamicFields = blurDynamicFields,
        settingsViewModel = settingsViewModel,
        onFullscreenDialogOpenChange = onFullscreenDialogOpenChange,
        state = state,
        viewportTopY = viewportTopY,
        popupHazeState = popupHazeState,
        isBasicMode = isBasicMode,
        isPlainTextMode = isPlainTextMode,
        onIsPlainTextModeChange = onIsPlainTextModeChange,
        modifier = modifier,
        onRoll = onRoll,
        bottomActionRow = bottomActionRow,
        isDesktop = isDesktop
    )
}
