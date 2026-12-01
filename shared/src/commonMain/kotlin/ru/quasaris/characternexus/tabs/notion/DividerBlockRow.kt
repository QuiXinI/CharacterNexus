package ru.quasaris.characternexus.tabs.notion

import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import ru.quasaris.characternexus.model.NoteBlockState

@Composable
internal fun DividerBlockRow(
    item: NoteBlockState,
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
    if (isActive) {
        LineTextBlockRow(
            item = item,
            text = "---",
            placeholder = null,
            isActive = true,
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
    } else {
        DividerLineView(
            modifier = Modifier.clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null
            ) {
                if (canEdit) {
                    onActivate(3)
                }
            }
        )
    }
}

@Composable
internal fun DividerLineView(modifier: Modifier = Modifier) {
    val colorScheme = MaterialTheme.colorScheme
    Row(verticalAlignment = Alignment.CenterVertically, modifier = modifier.fillMaxWidth()) {
        HorizontalDivider(
            modifier = Modifier.weight(1f).padding(vertical = 8.dp),
            thickness = 1.dp,
            color = colorScheme.outlineVariant
        )
    }
}
