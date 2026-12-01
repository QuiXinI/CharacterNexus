package ru.quasaris.characternexus.tabs.notion

import androidx.compose.runtime.Composable
import ru.quasaris.characternexus.model.DynamicContentBlock
import ru.quasaris.characternexus.tabs.table.TableBlockComponent

@Composable
internal fun TableBlockRow(
    block: DynamicContentBlock.Table,
    canEdit: Boolean,
    isActive: Boolean,
    absoluteIndex: Int,
    onActivate: () -> Unit,
    onUpdateBlock: (DynamicContentBlock.Table) -> Unit,
    onDeleteRequest: (Int) -> Unit
) {
    TableBlockComponent(
        table = block,
        onUpdate = onUpdateBlock,
        canEdit = canEdit,
        isActive = isActive,
        onActivate = onActivate,
        onDeleteRequest = { onDeleteRequest(absoluteIndex) }
    )
}
