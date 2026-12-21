package ru.quasaris.characternexus.tabs.notion

import androidx.compose.runtime.Composable
import dev.chrisbanes.haze.HazeState
import ru.quasaris.characternexus.backend.SettingsViewModel
import ru.quasaris.characternexus.model.DynamicContentBlock
import ru.quasaris.characternexus.tabs.infoblocks.InfoBlockComponent
import ru.quasaris.characternexus.ui.CharacterDetailState

@Composable
internal fun InfoBlockRow(
    infoBlock: DynamicContentBlock.InfoBlock,
    hazeState: HazeState?,
    forceBlurEnabled: Boolean,
    blurDynamicFields: Boolean,
    settingsViewModel: SettingsViewModel?,
    onFullscreenDialogOpenChange: (Boolean) -> Unit,
    state: CharacterDetailState?,
    absoluteIndex: Int,
    fieldId: String,
    isDesktop: Boolean = false,
    onUpdateBlock: (DynamicContentBlock.InfoBlock) -> Unit,
    onConvertToResource: (DynamicContentBlock.InfoBlock) -> Unit,
    onDeleteRequest: (Int) -> Unit
) {
    InfoBlockComponent(
        infoBlock = infoBlock,
        onUpdate = { updated ->
            onUpdateBlock(updated)
            if (updated.id.isNotEmpty()) state?.infoBlockManager?.upsert(updated)
        },
        onConvertToResource = onConvertToResource,
        onDeleteRequest = {
            onDeleteRequest(absoluteIndex)
            if (infoBlock.id.isNotEmpty()) state?.infoBlockManager?.deleteCompletely(infoBlock.id)
        },
        hazeState = hazeState,
        forceBlurEnabled = forceBlurEnabled,
        blurDynamicFields = blurDynamicFields,
        settingsViewModel = settingsViewModel,
        onFullscreenDialogOpenChange = onFullscreenDialogOpenChange,
        onOpenConfig = state?.let { s ->
            { info: DynamicContentBlock.InfoBlock ->
                s.activeInfoBlockConfig = info
                s.activeResourceIndex = absoluteIndex
                s.activeNoteId = fieldId
                s.isInfoBlockConfigOpen = true
            }
        },
        isDesktop = isDesktop
    )
}

@Composable
internal fun InfoBlockRefRow(
    refBlock: DynamicContentBlock.InfoBlockRef,
    hazeState: HazeState?,
    forceBlurEnabled: Boolean,
    blurDynamicFields: Boolean,
    settingsViewModel: SettingsViewModel?,
    onFullscreenDialogOpenChange: (Boolean) -> Unit,
    state: CharacterDetailState?,
    absoluteIndex: Int,
    fieldId: String,
    isDesktop: Boolean = false,
    onConvertToResource: (String) -> Unit,
    onDeleteRequest: (Int) -> Unit
) {
    val infoBlock = state?.infoBlockManager?.get(refBlock.id)
        ?: DynamicContentBlock.InfoBlock(title = "Загрузка...", id = refBlock.id)
    InfoBlockComponent(
        infoBlock = infoBlock,
        onUpdate = { updated -> state?.infoBlockManager?.upsert(updated) },
        onConvertToResource = { _ -> onConvertToResource(refBlock.id) },
        onDeleteRequest = {
            onDeleteRequest(absoluteIndex)
            if (refBlock.id.isNotEmpty()) state?.infoBlockManager?.deleteCompletely(refBlock.id)
        },
        hazeState = hazeState,
        forceBlurEnabled = forceBlurEnabled,
        blurDynamicFields = blurDynamicFields,
        settingsViewModel = settingsViewModel,
        onFullscreenDialogOpenChange = onFullscreenDialogOpenChange,
        onOpenConfig = state?.let { s ->
            { info: DynamicContentBlock.InfoBlock ->
                s.activeInfoBlockConfig = info
                s.activeResourceIndex = absoluteIndex
                s.activeNoteId = fieldId
                s.isInfoBlockConfigOpen = true
            }
        },
        isDesktop = isDesktop
    )
}
