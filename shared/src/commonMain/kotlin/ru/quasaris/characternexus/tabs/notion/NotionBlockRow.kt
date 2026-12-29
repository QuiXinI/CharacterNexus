package ru.quasaris.characternexus.tabs.notion

import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DragIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import dev.chrisbanes.haze.HazeState
import ru.quasaris.characternexus.backend.SettingsViewModel
import ru.quasaris.characternexus.model.DynamicContentBlock
import ru.quasaris.characternexus.model.NoteBlockState
import ru.quasaris.characternexus.model.RollResult
import ru.quasaris.characternexus.tabs.BlockRowInfo
import ru.quasaris.characternexus.ui.CharacterDetailState

@Composable
internal fun NotionBlockRow(
    item: NoteBlockState,
    absoluteIndex: Int,
    row: BlockRowInfo,
    dragHandleModifier: Modifier,
    isReorderMode: Boolean,
    canEdit: Boolean,
    activeKey: String?,
    liveSelections: Map<String, TextRange>,
    focusRequesterFor: (String) -> FocusRequester,
    contentPlaceholder: String,
    isFirstAndOnly: Boolean,
    isBasicMode: Boolean,
    fieldId: String,
    statsMap: Map<String, String>,
    hazeState: HazeState?,
    popupHazeState: HazeState?,
    forceBlurEnabled: Boolean,
    blurDynamicFields: Boolean,
    settingsViewModel: SettingsViewModel?,
    state: CharacterDetailState?,
    isDesktop: Boolean,
    onFullscreenDialogOpenChange: (Boolean) -> Unit,
    onActivate: (key: String, offset: Int?) -> Unit,
    onValueChange: (key: String, newValue: TextFieldValue) -> Unit,
    onBackspaceEmpty: (key: String) -> Unit,
    onDismissActive: () -> Unit,
    onUpdateBlockState: (index: Int, newBlock: DynamicContentBlock) -> Unit,
    onRequestDelete: (index: Int) -> Unit,
    onConvertToResource: (infoId: String) -> Unit,
    onRoll: (RollResult) -> Unit,
    onLinkRequest: () -> Unit,
    onInsertResource: () -> Unit,
    onInsertInfoBlock: () -> Unit,
    onInsertAttack: () -> Unit,
    onInsertSpell: () -> Unit,
    scope: ru.quasaris.characternexus.model.DynamicFieldScope? = null,
    onEditInfoBlock: ((InfoBlockEditRequest) -> Unit)? = null
) {
    val colorScheme = MaterialTheme.colorScheme
    key(item.key) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .then(
                    if (isReorderMode) {
                        Modifier.clickable(
                            indication = null,
                            interactionSource = remember { MutableInteractionSource() }
                        ) { /* swallow clicks */ }
                    } else Modifier
                )
        ) {
            if (isReorderMode) {
                Icon(
                    imageVector = Icons.Default.DragIndicator,
                    contentDescription = "Reorder",
                    tint = colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                    modifier = Modifier
                        .padding(end = 4.dp)
                        .size(20.dp)
                        .then(dragHandleModifier)
                )
            }

            Box(modifier = Modifier.weight(1f)) {
                val isActive = item.key == activeKey && canEdit && !isReorderMode
                val canEditBlock = canEdit && !isReorderMode
                val selection = liveSelections[item.key] ?: TextRange(item.textContent?.length ?: 0)
                val focusRequester = focusRequesterFor(item.key)

                when (val block = item.block) {
                    is DynamicContentBlock.Text -> TextBlockRow(
                        item = item,
                        block = block,
                        isFirstAndOnly = isFirstAndOnly,
                        contentPlaceholder = contentPlaceholder,
                        isActive = isActive,
                        canEdit = canEditBlock,
                        selection = selection,
                        focusRequester = focusRequester,
                        isBasicMode = isBasicMode,
                        onActivate = { offset -> onActivate(item.key, offset) },
                        onValueChange = { newValue -> onValueChange(item.key, newValue) },
                        onBackspaceEmpty = { onBackspaceEmpty(item.key) },
                        onDismissActive = onDismissActive,
                        onLinkRequest = onLinkRequest,
                        onInsertResource = onInsertResource,
                        onInsertInfoBlock = onInsertInfoBlock,
                        onInsertAttack = onInsertAttack,
                        onInsertSpell = onInsertSpell
                    )

                    is DynamicContentBlock.Spoiler -> SpoilerBlockRow(
                        item = item,
                        block = block,
                        isActive = isActive,
                        canEdit = canEditBlock,
                        selection = selection,
                        focusRequester = focusRequester,
                        isBasicMode = isBasicMode,
                        onActivate = { offset -> onActivate(item.key, offset) },
                        onValueChange = { newValue -> onValueChange(item.key, newValue) },
                        onBackspaceEmpty = { onBackspaceEmpty(item.key) },
                        onDismissActive = onDismissActive,
                        onLinkRequest = onLinkRequest,
                        onInsertResource = onInsertResource,
                        onInsertInfoBlock = onInsertInfoBlock,
                        onInsertAttack = onInsertAttack,
                        onInsertSpell = onInsertSpell
                    )

                    is DynamicContentBlock.Quote -> QuoteBlockRow(
                        item = item,
                        block = block,
                        isActive = isActive,
                        canEdit = canEditBlock,
                        selection = selection,
                        focusRequester = focusRequester,
                        isBasicMode = isBasicMode,
                        onActivate = { offset -> onActivate(item.key, offset) },
                        onValueChange = { newValue -> onValueChange(item.key, newValue) },
                        onBackspaceEmpty = { onBackspaceEmpty(item.key) },
                        onDismissActive = onDismissActive,
                        onLinkRequest = onLinkRequest,
                        onInsertResource = onInsertResource,
                        onInsertInfoBlock = onInsertInfoBlock,
                        onInsertAttack = onInsertAttack,
                        onInsertSpell = onInsertSpell
                    )

                    is DynamicContentBlock.Divider -> DividerBlockRow(
                        item = item,
                        isActive = isActive,
                        canEdit = canEditBlock,
                        selection = selection,
                        focusRequester = focusRequester,
                        isBasicMode = isBasicMode,
                        onActivate = { offset -> onActivate(item.key, offset) },
                        onValueChange = { newValue -> onValueChange(item.key, newValue) },
                        onBackspaceEmpty = { onBackspaceEmpty(item.key) },
                        onDismissActive = onDismissActive,
                        onLinkRequest = onLinkRequest,
                        onInsertResource = onInsertResource,
                        onInsertInfoBlock = onInsertInfoBlock,
                        onInsertAttack = onInsertAttack,
                        onInsertSpell = onInsertSpell
                    )

                    is DynamicContentBlock.Resource -> ResourceBlockRow(
                        resource = block,
                        statsMap = statsMap,
                        hazeState = hazeState,
                        forceBlurEnabled = forceBlurEnabled,
                        blurDynamicFields = blurDynamicFields,
                        settingsViewModel = settingsViewModel,
                        onFullscreenDialogOpenChange = onFullscreenDialogOpenChange,
                        state = state,
                        absoluteIndex = absoluteIndex,
                        fieldId = fieldId,
                        onUpdateBlock = { updated -> onUpdateBlockState(absoluteIndex, updated) },
                        onDeleteRequest = onRequestDelete,
                        isDesktop = isDesktop,
                        scope = scope
                    )

                    is DynamicContentBlock.ResourceRef -> ResourceRefBlockRow(
                        refBlock = block,
                        statsMap = statsMap,
                        hazeState = hazeState,
                        forceBlurEnabled = forceBlurEnabled,
                        blurDynamicFields = blurDynamicFields,
                        settingsViewModel = settingsViewModel,
                        onFullscreenDialogOpenChange = onFullscreenDialogOpenChange,
                        state = state,
                        absoluteIndex = absoluteIndex,
                        fieldId = fieldId,
                        onDeleteRequest = onRequestDelete,
                        isDesktop = isDesktop,
                        scope = scope
                    )

                    is DynamicContentBlock.InfoBlock -> InfoBlockRow(
                        infoBlock = block,
                        hazeState = hazeState,
                        forceBlurEnabled = forceBlurEnabled,
                        blurDynamicFields = blurDynamicFields,
                        settingsViewModel = settingsViewModel,
                        onFullscreenDialogOpenChange = onFullscreenDialogOpenChange,
                        state = state,
                        absoluteIndex = absoluteIndex,
                        fieldId = fieldId,
                        onUpdateBlock = { updated -> onUpdateBlockState(absoluteIndex, updated) },
                        onDeleteRequest = onRequestDelete,
                        isDesktop = isDesktop,
                        onEditInfoBlock = onEditInfoBlock,
                        onReplaceBlock = { newBlock -> onUpdateBlockState(absoluteIndex, newBlock) }
                    )

                    is DynamicContentBlock.InfoBlockRef -> InfoBlockRefRow(
                        refBlock = block,
                        hazeState = hazeState,
                        forceBlurEnabled = forceBlurEnabled,
                        blurDynamicFields = blurDynamicFields,
                        settingsViewModel = settingsViewModel,
                        onFullscreenDialogOpenChange = onFullscreenDialogOpenChange,
                        state = state,
                        absoluteIndex = absoluteIndex,
                        fieldId = fieldId,
                        onConvertToResource = { infoId -> onConvertToResource(infoId) },
                        onDeleteRequest = onRequestDelete,
                        isDesktop = isDesktop,
                        onEditInfoBlock = onEditInfoBlock,
                        onReplaceBlock = { newBlock -> onUpdateBlockState(absoluteIndex, newBlock) }
                    )

                    is DynamicContentBlock.Attack -> AttackBlockRow(
                        block = block,
                        statsMap = statsMap,
                        hazeState = hazeState,
                        popupHazeState = popupHazeState,
                        forceBlurEnabled = forceBlurEnabled,
                        settingsViewModel = settingsViewModel,
                        state = state,
                        absoluteIndex = absoluteIndex,
                        fieldId = fieldId,
                        onRoll = onRoll,
                        onDeleteRequest = onRequestDelete,
                        isDesktop = isDesktop,
                        scope = scope
                    )

                    is DynamicContentBlock.AttackRef -> AttackRefBlockRow(
                        block = block,
                        statsMap = statsMap,
                        hazeState = hazeState,
                        popupHazeState = popupHazeState,
                        forceBlurEnabled = forceBlurEnabled,
                        settingsViewModel = settingsViewModel,
                        state = state,
                        absoluteIndex = absoluteIndex,
                        fieldId = fieldId,
                        isDesktop = isDesktop,
                        onRoll = onRoll,
                        onDeleteRequest = onRequestDelete,
                        scope = scope
                    )

                    is DynamicContentBlock.SpellRef -> SpellBlockRow(
                        block = block,
                        statsMap = statsMap,
                        hazeState = hazeState,
                        popupHazeState = popupHazeState,
                        forceBlurEnabled = forceBlurEnabled,
                        settingsViewModel = settingsViewModel,
                        state = state,
                        absoluteIndex = absoluteIndex,
                        isDesktop = isDesktop,
                        onRoll = onRoll,
                        onUpdateBlock = { updated -> onUpdateBlockState(absoluteIndex, updated) },
                        onDeleteRequest = onRequestDelete,
                        scope = scope
                    )

                    is DynamicContentBlock.FolderRef -> FolderBlockRow(
                        block = block,
                        childCount = row.childCount,
                        state = state,
                        hazeState = hazeState,
                        forceBlurEnabled = forceBlurEnabled,
                        settingsViewModel = settingsViewModel
                    )

                    is DynamicContentBlock.Table -> TableBlockRow(
                        block = block,
                        canEdit = canEditBlock,
                        isActive = item.key == activeKey,
                        absoluteIndex = absoluteIndex,
                        onActivate = { onActivate(item.key, null) },
                        onUpdateBlock = { updated -> onUpdateBlockState(absoluteIndex, updated) },
                        onDeleteRequest = onRequestDelete
                    )
                }
            }

            if (isReorderMode) {
                IconButton(onClick = { onRequestDelete(absoluteIndex) }, modifier = Modifier.size(28.dp)) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = "Delete Block",
                        modifier = Modifier.size(18.dp),
                        tint = colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
                    )
                }
            }
        }
    }
}
