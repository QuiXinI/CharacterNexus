package ru.quasaris.characternexus.tabs.notion

import androidx.compose.runtime.Composable
import dev.chrisbanes.haze.HazeState
import ru.quasaris.characternexus.backend.SettingsViewModel
import ru.quasaris.characternexus.model.DynamicContentBlock
import ru.quasaris.characternexus.tabs.folders.DynamicFolderCard
import ru.quasaris.characternexus.ui.CharacterDetailState

@Composable
internal fun FolderBlockRow(
    block: DynamicContentBlock.FolderRef,
    childCount: Int,
    state: CharacterDetailState?,
    hazeState: HazeState?,
    forceBlurEnabled: Boolean,
    settingsViewModel: SettingsViewModel?
) {
    if (!block.isEnd) {
        DynamicFolderCard(
            folderId = block.id,
            childCount = childCount,
            state = state,
            hazeState = hazeState,
            forceBlurEnabled = forceBlurEnabled,
            settingsViewModel = settingsViewModel
        )
    }
}
