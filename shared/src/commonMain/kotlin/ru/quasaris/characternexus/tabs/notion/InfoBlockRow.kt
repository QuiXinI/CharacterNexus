package ru.quasaris.characternexus.tabs.notion

import androidx.compose.runtime.Composable
import dev.chrisbanes.haze.HazeState
import ru.quasaris.characternexus.backend.SettingsViewModel
import ru.quasaris.characternexus.model.DynamicContentBlock
import ru.quasaris.characternexus.tabs.infoblocks.InfoBlockComponent
import ru.quasaris.characternexus.ui.CharacterDetailState
import ru.quasaris.characternexus.util.generateUuid

class InfoBlockEditRequest(
    val infoBlock: DynamicContentBlock.InfoBlock,
    val onSave: (DynamicContentBlock.InfoBlock) -> Unit,
    val onDelete: () -> Unit,
    val onConvertToResource: () -> Unit
)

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
    onDeleteRequest: (Int) -> Unit,
    onEditInfoBlock: ((InfoBlockEditRequest) -> Unit)? = null,
    onReplaceBlock: (DynamicContentBlock) -> Unit = { b -> if (b is DynamicContentBlock.InfoBlock) onUpdateBlock(b) }
) {
    val saveBlock: (DynamicContentBlock.InfoBlock) -> Unit = { updated ->
        onUpdateBlock(updated)
        if (updated.id.isNotEmpty()) state?.infoBlockManager?.upsert(updated)
    }
    val convertBlock: (DynamicContentBlock.InfoBlock) -> Unit = { info ->
        val mgr = state?.infoBlockManager
        if (mgr?.get(info.id) != null) {
            mgr.convertToResource(info.id)?.let { res -> onReplaceBlock(DynamicContentBlock.ResourceRef(res.id)) }
        } else {
            onReplaceBlock(
                DynamicContentBlock.Resource(
                    name = info.title,
                    current = "0",
                    max = "0",
                    link = info.link,
                    notes = info.description,
                    id = info.id.ifEmpty { generateUuid() }
                )
            )
        }
    }
    InfoBlockComponent(
        infoBlock = infoBlock,
        onUpdate = saveBlock,
        onConvertToResource = convertBlock,
        onDeleteRequest = {
            onDeleteRequest(absoluteIndex)
            if (infoBlock.id.isNotEmpty()) state?.infoBlockManager?.deleteCompletely(infoBlock.id)
        },
        hazeState = hazeState,
        forceBlurEnabled = forceBlurEnabled,
        blurDynamicFields = blurDynamicFields,
        settingsViewModel = settingsViewModel,
        onFullscreenDialogOpenChange = onFullscreenDialogOpenChange,
        onOpenConfig = when {
            onEditInfoBlock != null -> ({ info: DynamicContentBlock.InfoBlock ->
                onEditInfoBlock(
                    InfoBlockEditRequest(
                        infoBlock = info,
                        onSave = saveBlock,
                        onDelete = { onReplaceBlock(DynamicContentBlock.Text("")) },
                        onConvertToResource = { convertBlock(info) }
                    )
                )
            })
            else -> state?.let { s ->
                { info: DynamicContentBlock.InfoBlock ->
                    s.activeInfoBlockConfig = info
                    s.activeResourceIndex = absoluteIndex
                    s.activeNoteId = fieldId
                    s.isInfoBlockConfigOpen = true
                }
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
    onDeleteRequest: (Int) -> Unit,
    onEditInfoBlock: ((InfoBlockEditRequest) -> Unit)? = null,
    onReplaceBlock: ((DynamicContentBlock) -> Unit)? = null
) {
    val infoBlock = state?.infoBlockManager?.get(refBlock.id)
        ?: DynamicContentBlock.InfoBlock(title = "Инфоблок", id = refBlock.id)
    val saveRef: (DynamicContentBlock.InfoBlock) -> Unit = { updated ->
        state?.infoBlockManager?.upsert(updated)
    }
    InfoBlockComponent(
        infoBlock = infoBlock,
        onUpdate = saveRef,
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
        onOpenConfig = when {
            onEditInfoBlock != null -> ({ info: DynamicContentBlock.InfoBlock ->
                onEditInfoBlock(
                    InfoBlockEditRequest(
                        infoBlock = info,
                        onSave = saveRef,
                        onDelete = {
                            if (onReplaceBlock != null) {
                                onReplaceBlock.invoke(DynamicContentBlock.Text(""))
                            } else {
                                onDeleteRequest(absoluteIndex)
                            }
                            if (refBlock.id.isNotEmpty()) state?.infoBlockManager?.deleteCompletely(refBlock.id)
                        },
                        onConvertToResource = { onConvertToResource(refBlock.id) }
                    )
                )
            })
            else -> state?.let { s ->
                { info: DynamicContentBlock.InfoBlock ->
                    s.activeInfoBlockConfig = info
                    s.activeResourceIndex = absoluteIndex
                    s.activeNoteId = fieldId
                    s.isInfoBlockConfigOpen = true
                }
            }
        },
        isDesktop = isDesktop
    )
}
