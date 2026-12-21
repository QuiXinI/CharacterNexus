package ru.quasaris.characternexus.tabs.notion

import androidx.compose.runtime.Composable
import dev.chrisbanes.haze.HazeState
import ru.quasaris.characternexus.backend.SettingsViewModel
import ru.quasaris.characternexus.model.DynamicContentBlock
import ru.quasaris.characternexus.tabs.resources.ResourceBlock
import ru.quasaris.characternexus.ui.CharacterDetailState

@Composable
internal fun ResourceBlockRow(
    resource: DynamicContentBlock.Resource,
    statsMap: Map<String, String>,
    hazeState: HazeState?,
    forceBlurEnabled: Boolean,
    blurDynamicFields: Boolean,
    settingsViewModel: SettingsViewModel?,
    onFullscreenDialogOpenChange: (Boolean) -> Unit,
    state: CharacterDetailState?,
    absoluteIndex: Int,
    fieldId: String,
    isDesktop: Boolean = false,
    onUpdateBlock: (DynamicContentBlock.Resource) -> Unit,
    onDeleteRequest: (Int) -> Unit
) {
    ResourceBlock(
        resource = resource,
        statsMap = statsMap,
        onUpdate = { updated ->
            onUpdateBlock(updated)
            if (updated.id.isNotEmpty()) state?.resourceManager?.upsert(updated)
        },
        hazeState = hazeState,
        forceBlurEnabled = forceBlurEnabled,
        blurDynamicFields = blurDynamicFields,
        settingsViewModel = settingsViewModel,
        onFullscreenDialogOpenChange = onFullscreenDialogOpenChange,
        onSubDialogOpenChange = { },
        state = state,
        onOpenConfig = state?.let { s ->
            { res: DynamicContentBlock.Resource ->
                s.activeResourceConfig = res
                s.activeResourceIndex = absoluteIndex
                s.activeNoteId = fieldId
                s.isResourceConfigOpen = true
            }
        },
        onDeleteRequest = { onDeleteRequest(absoluteIndex) },
        isDesktop = isDesktop
    )
}

@Composable
internal fun ResourceRefBlockRow(
    refBlock: DynamicContentBlock.ResourceRef,
    statsMap: Map<String, String>,
    hazeState: HazeState?,
    forceBlurEnabled: Boolean,
    blurDynamicFields: Boolean,
    settingsViewModel: SettingsViewModel?,
    onFullscreenDialogOpenChange: (Boolean) -> Unit,
    state: CharacterDetailState?,
    absoluteIndex: Int,
    fieldId: String,
    isDesktop: Boolean = false,
    onDeleteRequest: (Int) -> Unit
) {
    val resource = state?.resourceManager?.get(refBlock.id)
        ?: DynamicContentBlock.Resource(name = "Загрузка...", current = "0", max = "0", id = refBlock.id)
    ResourceBlock(
        resource = resource,
        statsMap = statsMap,
        onUpdate = { updated -> state?.resourceManager?.upsert(updated) },
        hazeState = hazeState,
        forceBlurEnabled = forceBlurEnabled,
        blurDynamicFields = blurDynamicFields,
        settingsViewModel = settingsViewModel,
        onFullscreenDialogOpenChange = onFullscreenDialogOpenChange,
        onSubDialogOpenChange = { },
        state = state,
        onOpenConfig = state?.let { s ->
            { res: DynamicContentBlock.Resource ->
                s.activeResourceConfig = res
                s.activeResourceIndex = absoluteIndex
                s.activeNoteId = fieldId
                s.isResourceConfigOpen = true
            }
        },
        onDeleteRequest = { onDeleteRequest(absoluteIndex) },
        isDesktop = isDesktop
    )
}
