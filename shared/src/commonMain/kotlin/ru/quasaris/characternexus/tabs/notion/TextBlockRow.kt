package ru.quasaris.characternexus.tabs.notion

import androidx.compose.runtime.Composable
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import ru.quasaris.characternexus.model.DynamicContentBlock
import ru.quasaris.characternexus.model.NoteBlockState

@Composable
internal fun TextBlockRow(
    item: NoteBlockState,
    block: DynamicContentBlock.Text,
    isFirstAndOnly: Boolean,
    contentPlaceholder: String,
    isActive: Boolean,
    canEdit: Boolean,
    selection: TextRange,
    focusRequester: FocusRequester,
    isBasicMode: Boolean,
    onActivate: (offset: Int?) -> Unit,
    onValueChange: (TextFieldValue) -> Unit,
    onBackspaceEmpty: () -> Unit,
    onDismissActive: () -> Unit,
    onLinkRequest: () -> Unit,
    onInsertResource: () -> Unit,
    onInsertInfoBlock: () -> Unit,
    onInsertAttack: () -> Unit,
    onInsertSpell: () -> Unit
) {
    LineTextBlockRow(
        item = item,
        text = block.content,
        placeholder = if (isFirstAndOnly) contentPlaceholder else null,
        isActive = isActive,
        canEdit = canEdit,
        selection = selection,
        focusRequester = focusRequester,
        isBasicMode = isBasicMode,
        onActivate = onActivate,
        onValueChange = onValueChange,
        onBackspaceEmpty = onBackspaceEmpty,
        onDismissActive = onDismissActive,
        onLinkRequest = onLinkRequest,
        onInsertResource = onInsertResource,
        onInsertInfoBlock = onInsertInfoBlock,
        onInsertAttack = onInsertAttack,
        onInsertSpell = onInsertSpell
    )
}
