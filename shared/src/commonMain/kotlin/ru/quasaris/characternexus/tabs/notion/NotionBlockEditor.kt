package ru.quasaris.characternexus.tabs.notion

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.chrisbanes.haze.HazeState
import ru.quasaris.characternexus.backend.SettingsViewModel
import ru.quasaris.characternexus.model.AttackEntry
import ru.quasaris.characternexus.model.DynamicContentBlock
import ru.quasaris.characternexus.model.DynamicFolder
import ru.quasaris.characternexus.model.DynamicNoteState
import ru.quasaris.characternexus.model.NoteBlockState
import ru.quasaris.characternexus.model.RollResult
import ru.quasaris.characternexus.tabs.BlockContentParser
import ru.quasaris.characternexus.tabs.BlockIndent
import ru.quasaris.characternexus.tabs.BlockReorderTree
import ru.quasaris.characternexus.tabs.BlockRowInfo
import ru.quasaris.characternexus.tabs.FormattingToolbar
import ru.quasaris.characternexus.tabs.HyperlinkDialog
import ru.quasaris.characternexus.tabs.blockStripes
import ru.quasaris.characternexus.tabs.parseBlockTree
import ru.quasaris.characternexus.tabs.visibleRows
import ru.quasaris.characternexus.ui.BackHandler
import ru.quasaris.characternexus.ui.CharacterDetailState
import ru.quasaris.characternexus.ui.DeleteConfirmationDialog
import ru.quasaris.characternexus.util.generateUuid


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
    clickBelowAddsLine: Boolean = false,
    bottomTapAreaMinHeight: androidx.compose.ui.unit.Dp = 360.dp,
    appendLineTrigger: Int = 0,
    useInlineInfoBlocks: Boolean = false,
    onEditInfoBlock: ((InfoBlockEditRequest) -> Unit)? = null,
    modifier: Modifier = Modifier,
    onRoll: (RollResult) -> Unit = {},
    scope: ru.quasaris.characternexus.model.DynamicFieldScope? = null,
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
    val colorScheme = MaterialTheme.colorScheme
    val focusManager = LocalFocusManager.current

    val topMarginStep by settingsViewModel?.topMarginStep?.collectAsState() ?: remember { mutableStateOf(2) }
    val customTopMargin by settingsViewModel?.customTopMargin?.collectAsState() ?: remember { mutableStateOf(96) }
    val topMarginDp = remember(topMarginStep, customTopMargin) {
        when (topMarginStep) {
            0 -> 0.dp
            1 -> 48.dp
            2 -> 96.dp
            3 -> 144.dp
            else -> customTopMargin.dp
        }
    }

    var localIsPlainTextMode by remember(field.id) { mutableStateOf(false) }
    val effectiveIsPlainText = if (onIsPlainTextModeChange != null) isPlainTextMode else localIsPlainTextMode

    var plainTextValue by remember(field.id) {
        mutableStateOf(TextFieldValue(field.content, TextRange(field.content.length)))
    }

    val blocks = remember(field.id) {
        mutableStateListOf<NoteBlockState>().apply { addAll(BlockContentParser.toNoteBlocks(field.content)) }
    }
    var lastEmittedText by remember(field.id) { mutableStateOf(field.content) }

    fun togglePlainText() {
        if (!effectiveIsPlainText) {
            val currentBlockText = BlockContentParser.toText(blocks.map { it.block })
            val textToUse = if (currentBlockText.isNotEmpty() || field.content.isEmpty()) currentBlockText else field.content
            plainTextValue = TextFieldValue(textToUse, TextRange(textToUse.length))
            lastEmittedText = textToUse

            if (onIsPlainTextModeChange != null) {
                onIsPlainTextModeChange(true)
            } else {
                localIsPlainTextMode = true
            }
        } else {
            val currentText = plainTextValue.text
            val fresh = BlockContentParser.toBlocks(currentText)
            val reconciled = BlockContentParser.reconcile(blocks, fresh)
            if (blocks.size == reconciled.size) {
                reconciled.forEachIndexed { i, r ->
                    if (blocks[i] != r) blocks[i] = r
                }
            } else {
                blocks.clear()
                blocks.addAll(reconciled)
            }
            lastEmittedText = currentText
            onFieldChange(field.copy(content = currentText))

            if (onIsPlainTextModeChange != null) {
                onIsPlainTextModeChange(false)
            } else {
                localIsPlainTextMode = false
            }
        }
    }

    // Synchronize external field.content changes to blocks or plainTextValue
    LaunchedEffect(effectiveIsPlainText, field.content) {
        if (!effectiveIsPlainText) {
            if (field.content != lastEmittedText) {
                val fresh = BlockContentParser.toBlocks(field.content)
                val reconciled = BlockContentParser.reconcile(blocks, fresh)
                if (blocks.size == reconciled.size) {
                    reconciled.forEachIndexed { i, r ->
                        if (blocks[i] != r) blocks[i] = r
                    }
                } else {
                    blocks.clear()
                    blocks.addAll(reconciled)
                }
                lastEmittedText = field.content
            }
        } else {
            if (field.content != plainTextValue.text && field.content != lastEmittedText) {
                plainTextValue = TextFieldValue(field.content, TextRange(field.content.length))
                lastEmittedText = field.content
            }
        }
    }

    var activeKey by remember { mutableStateOf<String?>(null) }
    var isAnyFocused by remember { mutableStateOf(false) }
    val isEditingActive = canEdit && (if (effectiveIsPlainText) isAnyFocused else (activeKey != null))
    val effectiveTopMargin by animateDpAsState(
        targetValue = if (isEditingActive) topMarginDp else 0.dp,
        label = "effectiveTopMargin"
    )
    var pendingFocusKey by remember { mutableStateOf<String?>(null) }
    var pendingFocusOffset by remember { mutableIntStateOf(0) }

    var blockToDeleteIndex by remember { mutableStateOf<Int?>(null) }

    val focusRequesters = remember { mutableStateMapOf<String, FocusRequester>() }
    fun focusRequesterFor(key: String) = focusRequesters.getOrPut(key) { FocusRequester() }

    val liveSelections = remember { mutableStateMapOf<String, TextRange>() }

    LaunchedEffect(isAnyFocused, activeKey, pendingFocusKey) {
        if (!isAnyFocused && activeKey != null && pendingFocusKey == null) {
            activeKey = null
        }
    }

    if (canEdit && activeKey != null) {
        val localFocusManager = LocalFocusManager.current
        BackHandler(enabled = true) {
            localFocusManager.clearFocus()
            activeKey = null
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            activeKey = null
        }
    }

    fun emit() {
        val text = BlockContentParser.toText(blocks.map { it.block })
        lastEmittedText = text
        onFieldChange(field.copy(content = text))
    }

    fun deleteBlockAt(idx: Int) {
        if (idx !in blocks.indices) return
        val removed = blocks.removeAt(idx)
        (removed.block as? DynamicContentBlock.FolderRef)?.let { fr ->
            if (!fr.isEnd) {
                val endIdx = blocks.indexOfFirst {
                    (it.block as? DynamicContentBlock.FolderRef)?.let { x -> x.isEnd && x.id == fr.id } == true
                }
                if (endIdx != -1) blocks.removeAt(endIdx)
            }
        }
        if (activeKey == removed.key) {
            activeKey = null
            liveSelections.remove(removed.key)
        }
        emit()
    }

    fun requestDelete(idx: Int) {
        if (idx !in blocks.indices) return
        val item = blocks[idx]
        val text = item.textContent
        val shouldDeleteImmediately = item.isTextLike && text?.isBlank() == true
        if (shouldDeleteImmediately) {
            deleteBlockAt(idx)
        } else {
            blockToDeleteIndex = idx
        }
    }

    fun mergeIntoPrevious(key: String) {
        val idx = blocks.indexOfFirst { it.key == key }
        if (idx <= 0) return
        val current = blocks[idx]
        val previous = blocks[idx - 1]

        if (current.isTextLike && previous.isTextLike) {
            val prevText = previous.textContent ?: ""
            val currText = current.textContent ?: ""
            val combinedText = prevText + currText

            blocks[idx - 1] = previous.withTextContent(combinedText)
            blocks.removeAt(idx)

            activeKey = previous.key
            pendingFocusKey = previous.key
            pendingFocusOffset = prevText.length
            liveSelections[previous.key] = TextRange(prevText.length)
            emit()
        } else if (current.textContent?.isEmpty() == true) {
            blocks.removeAt(idx)
            emit()
        }
    }

    LaunchedEffect(pendingFocusKey) {
        val key = pendingFocusKey ?: return@LaunchedEffect
        activeKey = key
        liveSelections[key] = TextRange(pendingFocusOffset)
        runCatching { focusRequesterFor(key).requestFocus() }
        pendingFocusKey = null
    }

    fun spliceBlockValue(key: String, newValue: TextFieldValue) {
        val idx = blocks.indexOfFirst { it.key == key }
        if (idx == -1) return
        val originalBlock = blocks[idx].block

        if (!newValue.text.contains('\n')) {
            blocks[idx] = blocks[idx].withTextContent(newValue.text)
            liveSelections[key] = newValue.selection
            emit()
            return
        }

        val lines = newValue.text.split('\n')
        val newStates = mutableListOf<NoteBlockState>()

        lines.forEachIndexed { i, line ->
            val trimmedLine = line.trim().replace("\u200B", "").replace("\uFEFF", "")
            val isDivider = trimmedLine == "---"

            val finalBlock = if (isDivider) {
                DynamicContentBlock.Divider
            } else {
                val block = when {
                    i == 0 -> originalBlock
                    i == lines.lastIndex && line.isEmpty() -> DynamicContentBlock.Text("")
                    else -> originalBlock
                }
                when (block) {
                    is DynamicContentBlock.Spoiler -> block.copy(content = line)
                    is DynamicContentBlock.Quote -> block.copy(content = line)
                    else -> DynamicContentBlock.Text(line)
                }
            }
            newStates.add(if (i == 0) blocks[idx].copy(block = finalBlock) else NoteBlockState(block = finalBlock))
        }

        blocks.removeAt(idx)
        blocks.addAll(idx, newStates)

        var consumed = 0
        var targetSubIndex = 0
        var targetOffset = 0
        for ((i, line) in lines.withIndex()) {
            val lineLen = line.length
            if (newValue.selection.start <= consumed + lineLen) {
                targetSubIndex = i
                targetOffset = (newValue.selection.start - consumed).coerceIn(0, lineLen)
                break
            }
            consumed += lineLen + 1
        }
        pendingFocusKey = newStates[targetSubIndex].key
        pendingFocusOffset = targetOffset
        emit()
    }

    fun insertAfterActive(newBlock: DynamicContentBlock) {
        val idx = activeKey?.let { k -> blocks.indexOfFirst { it.key == k } } ?: (blocks.size - 1)
        val insertAt = (idx + 1).coerceIn(0, blocks.size)
        val inserted = NoteBlockState(block = newBlock)
        blocks.add(insertAt, inserted)
        if (inserted.isTextLike) {
            pendingFocusKey = inserted.key
            pendingFocusOffset = 0
        }
        emit()
    }

    fun appendNewLineAndFocus() {
        val lastIdx = blocks.lastIndex
        val target: NoteBlockState
        if (lastIdx >= 0 && blocks[lastIdx].isTextLike && blocks[lastIdx].textContent.isNullOrEmpty()) {
            target = blocks[lastIdx]
        } else {
            target = NoteBlockState(block = DynamicContentBlock.Text(""))
            blocks.add(target)
        }
        activeKey = target.key
        pendingFocusKey = target.key
        pendingFocusOffset = 0
        liveSelections[target.key] = TextRange(0)
        emit()
    }

    LaunchedEffect(appendLineTrigger) {
        if (appendLineTrigger > 0) appendNewLineAndFocus()
    }

    fun insertBlockAtSelection(newBlock: DynamicContentBlock) {
        val key = activeKey ?: return
        val idx = blocks.indexOfFirst { it.key == key }
        if (idx == -1) return

        val selection = liveSelections[key] ?: return
        val text = blocks[idx].textContent ?: ""

        val min = selection.min.coerceIn(0, text.length)
        val max = selection.max.coerceIn(0, text.length)

        val before = text.substring(0, min)
        val after = text.substring(max)

        val newStates = mutableListOf<NoteBlockState>()
        if (before.isNotEmpty() || idx == 0) {
            newStates.add(blocks[idx].withTextContent(before))
        }

        val inserted = NoteBlockState(block = newBlock)
        newStates.add(inserted)

        val trailing = NoteBlockState(block = DynamicContentBlock.Text(after))
        newStates.add(trailing)

        blocks.removeAt(idx)
        blocks.addAll(idx, newStates)

        pendingFocusKey = trailing.key
        pendingFocusOffset = 0
        emit()
    }

    val activeValue = activeKey?.let { key ->
        val idx = blocks.indexOfFirst { it.key == key }
        if (idx == -1) null else {
            val text = blocks[idx].textContent ?: return@let null
            val sel = liveSelections[key] ?: TextRange(text.length)
            val coercedSel = TextRange(
                sel.start.coerceIn(0, text.length),
                sel.end.coerceIn(0, text.length)
            )
            TextFieldValue(text = text, selection = coercedSel)
        }
    }
    var showLinkDialog by remember { mutableStateOf(false) }

    if (showLinkDialog) {
        if (effectiveIsPlainText) {
            val selection = plainTextValue.selection
            val selectedText = plainTextValue.text.substring(
                selection.min.coerceIn(0, plainTextValue.text.length),
                selection.max.coerceIn(0, plainTextValue.text.length)
            )
            HyperlinkDialog(
                initialText = selectedText,
                initialUrl = "",
                onConfirm = { text, url ->
                    val min = selection.min.coerceIn(0, plainTextValue.text.length)
                    val max = selection.max.coerceIn(0, plainTextValue.text.length)
                    val newText = plainTextValue.text.substring(0, min) + "[" + text + "](" + url + ")" + plainTextValue.text.substring(max)
                    val newSelection = TextRange(min + text.length + url.length + 4)
                    plainTextValue = plainTextValue.copy(text = newText, selection = newSelection)
                    lastEmittedText = newText
                    onFieldChange(field.copy(content = newText))
                    showLinkDialog = false
                },
                onDismiss = { showLinkDialog = false }
            )
        } else if (activeKey != null && activeValue != null) {
            val selection = activeValue.selection
            val min = selection.min.coerceIn(0, activeValue.text.length)
            val max = selection.max.coerceIn(0, activeValue.text.length)
            val selectedText = activeValue.text.substring(min, max)
            HyperlinkDialog(
                initialText = selectedText,
                initialUrl = "",
                onConfirm = { text, url ->
                    val newMin = selection.min.coerceIn(0, activeValue.text.length)
                    val newMax = selection.max.coerceIn(0, activeValue.text.length)
                    val newText = activeValue.text.substring(0, newMin) + "[" + text + "](" + url + ")" + activeValue.text.substring(newMax)
                    val newSelection = TextRange(newMin + text.length + url.length + 4)
                    spliceBlockValue(activeKey!!, activeValue.copy(text = newText, selection = newSelection))
                    showLinkDialog = false
                },
                onDismiss = { showLinkDialog = false }
            )
        }
    }

    var editorWidthPx by remember { mutableIntStateOf(0) }
    var editorHeightPx by remember { mutableIntStateOf(0) }
    var editorLeftPx by remember { mutableFloatStateOf(0f) }
    var editorTopPx by remember { mutableFloatStateOf(0f) }
    var isEditorAttached by remember { mutableStateOf(false) }

    DisposableEffect(Unit) {
        onDispose {
            activeKey = null
            isAnyFocused = false
            isEditorAttached = false
        }
    }

    val insertLinkAction = { showLinkDialog = true }

    fun makeResourceForInsert(): DynamicContentBlock.Resource {
        if (scope != null) {
            val res = DynamicContentBlock.Resource(name = "Новый ресурс", current = "0", max = "0", id = generateUuid())
            scope.onResourceUpsert(res)
            return res
        }
        return state?.resourceManager?.create("Новый ресурс")
            ?: DynamicContentBlock.Resource(name = "Новый ресурс", current = "0", max = "0", id = generateUuid()).also { state?.resourceManager?.upsert(it) }
    }

    fun makeAttackForInsert(): AttackEntry {
        val atk = AttackEntry(name = "Новая атака")
        if (scope != null) scope.onAttacksChange(scope.attacks + atk)
        else state?.let { s -> s.attacks = s.attacks + atk }
        return atk
    }

    val insertResourceAction = {
        val res = makeResourceForInsert()
        if (effectiveIsPlainText) {
            val tag = res.toTag()
            val cur = plainTextValue
            val insert = (if (cur.text.isNotEmpty() && !cur.text.endsWith("\n")) "\n" else "") + tag + "\n"
            val min = cur.selection.min.coerceIn(0, cur.text.length)
            val max = cur.selection.max.coerceIn(0, cur.text.length)
            val newText = cur.text.substring(0, min) + insert + cur.text.substring(max)
            plainTextValue = cur.copy(text = newText, selection = TextRange(min + insert.length))
            lastEmittedText = newText
            onFieldChange(field.copy(content = newText))
        } else {
            insertBlockAtSelection(DynamicContentBlock.ResourceRef(res.id))
        }
    }

    fun insertNewInfoBlock() {
        if (useInlineInfoBlocks) {
            val info = DynamicContentBlock.InfoBlock(title = "Новый инфоблок", id = generateUuid())
            if (effectiveIsPlainText) {
                val tag = info.toTag()
                val cur = plainTextValue
                val insert = (if (cur.text.isNotEmpty() && !cur.text.endsWith("\n")) "\n" else "") + tag + "\n"
                val min = cur.selection.min.coerceIn(0, cur.text.length)
                val max = cur.selection.max.coerceIn(0, cur.text.length)
                val newText = cur.text.substring(0, min) + insert + cur.text.substring(max)
                plainTextValue = cur.copy(text = newText, selection = TextRange(min + insert.length))
                lastEmittedText = newText
                onFieldChange(field.copy(content = newText))
            } else if (activeKey != null) {
                insertBlockAtSelection(info)
            } else {
                insertAfterActive(info)
            }
        } else {
            val info = state?.infoBlockManager?.create("Новый инфоблок")
                ?: DynamicContentBlock.InfoBlock(title = "Новый инфоблок", id = generateUuid())
            if (effectiveIsPlainText) {
                val tag = info.toTag()
                val cur = plainTextValue
                val insert = (if (cur.text.isNotEmpty() && !cur.text.endsWith("\n")) "\n" else "") + tag + "\n"
                val min = cur.selection.min.coerceIn(0, cur.text.length)
                val max = cur.selection.max.coerceIn(0, cur.text.length)
                val newText = cur.text.substring(0, min) + insert + cur.text.substring(max)
                plainTextValue = cur.copy(text = newText, selection = TextRange(min + insert.length))
                lastEmittedText = newText
                onFieldChange(field.copy(content = newText))
            } else {
                insertBlockAtSelection(DynamicContentBlock.InfoBlockRef(info.id))
            }
        }
    }

    val insertInfoBlockAction = {
        insertNewInfoBlock()
    }

    val insertAttackAction = {
        val atk = makeAttackForInsert()
        if (effectiveIsPlainText) {
            val tag = "{Атака: id=${atk.id}}"
            val cur = plainTextValue
            val insert = (if (cur.text.isNotEmpty() && !cur.text.endsWith("\n")) "\n" else "") + tag + "\n"
            val min = cur.selection.min.coerceIn(0, cur.text.length)
            val max = cur.selection.max.coerceIn(0, cur.text.length)
            val newText = cur.text.substring(0, min) + insert + cur.text.substring(max)
            plainTextValue = cur.copy(text = newText, selection = TextRange(min + insert.length))
            lastEmittedText = newText
            onFieldChange(field.copy(content = newText))
        } else {
            insertBlockAtSelection(DynamicContentBlock.AttackRef(atk.id))
        }
    }

    val insertSpellAction = {
        val newSpellId = generateUuid()
        if (effectiveIsPlainText) {
            val tag = "{Заклинание: id=$newSpellId}"
            val cur = plainTextValue
            val insert = (if (cur.text.isNotEmpty() && !cur.text.endsWith("\n")) "\n" else "") + tag + "\n"
            val min = cur.selection.min.coerceIn(0, cur.text.length)
            val max = cur.selection.max.coerceIn(0, cur.text.length)
            val newText = cur.text.substring(0, min) + insert + cur.text.substring(max)
            plainTextValue = cur.copy(text = newText, selection = TextRange(min + insert.length))
            lastEmittedText = newText
            onFieldChange(field.copy(content = newText))
        } else {
            insertBlockAtSelection(DynamicContentBlock.SpellRef(id = newSpellId))
        }
    }

    val insertFolderAction = {
        val folder = state?.folderManager?.create("Папка")
            ?: DynamicFolder(title = "Папка", id = generateUuid())
        if (effectiveIsPlainText) {
            val tag = "{Папка: id=${folder.id}}"
            val cur = plainTextValue
            val insert = (if (cur.text.isNotEmpty() && !cur.text.endsWith("\n")) "\n" else "") + tag + "\n"
            val min = cur.selection.min.coerceIn(0, cur.text.length)
            val max = cur.selection.max.coerceIn(0, cur.text.length)
            val newText = cur.text.substring(0, min) + insert + cur.text.substring(max)
            plainTextValue = cur.copy(text = newText, selection = TextRange(min + insert.length))
            lastEmittedText = newText
            onFieldChange(field.copy(content = newText))
        } else {
            insertBlockAtSelection(DynamicContentBlock.FolderRef(id = folder.id))
        }
    }

    val currentClipboardManager = androidx.compose.ui.platform.LocalClipboardManager.current
    val richTextClipboardManager = remember(currentClipboardManager) { RichTextClipboardManager(currentClipboardManager) }

    CompositionLocalProvider(
        androidx.compose.ui.platform.LocalClipboardManager provides richTextClipboardManager
    ) {
        Column(
            modifier = modifier
                .fillMaxWidth()
                .onFocusChanged { isAnyFocused = it.hasFocus }
                .onGloballyPositioned { coords ->
                    isEditorAttached = coords.isAttached
                    if (coords.isAttached) {
                        editorWidthPx = coords.size.width
                        editorHeightPx = coords.size.height
                        val pos = coords.positionInWindow()
                        editorLeftPx = pos.x
                        editorTopPx = pos.y
                    }
                }
        ) {
            if (effectiveTopMargin > 0.dp) {
                Spacer(modifier = Modifier.height(effectiveTopMargin))
            }

            val toolbarValue = if (effectiveIsPlainText) plainTextValue else activeValue
            val showToolbar = canEdit && isEditorAttached && (if (effectiveIsPlainText) isAnyFocused else (activeKey != null && activeValue != null))
            if (showToolbar && toolbarValue != null) {
                val isOled = colorScheme.background == Color.Black
                FormattingToolbar(
                    value = toolbarValue,
                    onValueChange = { newValue ->
                        if (effectiveIsPlainText) {
                            plainTextValue = newValue
                            lastEmittedText = newValue.text
                            onFieldChange(field.copy(content = newValue.text))
                        } else if (activeKey != null) {
                            spliceBlockValue(activeKey!!, newValue)
                        }
                    },
                    isFocused = true,
                    isAttached = isEditorAttached,
                    isSelectionActive = toolbarValue.selection.length > 0,
                    onLinkRequest = insertLinkAction,
                    onSave = {
                        focusManager.clearFocus()
                        if (!effectiveIsPlainText) activeKey = null
                    },
                    viewportTopY = viewportTopY,
                    onInsertResource = insertResourceAction,
                    onInsertInfoBlock = insertInfoBlockAction,
                    onInsertAttack = insertAttackAction,
                    onInsertSpell = insertSpellAction,
                    onInsertFolder = insertFolderAction,
                    onInsertDivider = {
                        if (effectiveIsPlainText) {
                            val cur = plainTextValue
                            val insert = (if (cur.text.isNotEmpty() && !cur.text.endsWith("\n")) "\n" else "") + "---\n"
                            val min = cur.selection.min.coerceIn(0, cur.text.length)
                            val max = cur.selection.max.coerceIn(0, cur.text.length)
                            val newText = cur.text.substring(0, min) + insert + cur.text.substring(max)
                            plainTextValue = cur.copy(text = newText, selection = TextRange(min + insert.length))
                            lastEmittedText = newText
                            onFieldChange(field.copy(content = newText))
                        } else {
                            insertBlockAtSelection(DynamicContentBlock.Divider)
                        }
                    },
                    hazeState = popupHazeState ?: hazeState,
                    settingsViewModel = settingsViewModel,
                    isOled = isOled,
                    editorWidthPx = editorWidthPx,
                    editorLeftPx = editorLeftPx,
                    editorTopPx = editorTopPx,
                    editorHeightPx = editorHeightPx,
                    isBasicMode = isBasicMode,
                    isPlainTextMode = effectiveIsPlainText,
                    onTogglePlainText = { togglePlainText() }
                )
            }

            DeleteConfirmationDialog(
                showDialog = blockToDeleteIndex != null,
                onDismiss = { blockToDeleteIndex = null },
                onConfirm = {
                    blockToDeleteIndex?.let { idx -> deleteBlockAt(idx) }
                    blockToDeleteIndex = null
                },
                settingsViewModel = settingsViewModel
            )

            if (effectiveIsPlainText) {
                BasicTextField(
                    value = plainTextValue,
                    onValueChange = { newValue ->
                        plainTextValue = newValue
                        lastEmittedText = newValue.text
                        onFieldChange(field.copy(content = newValue.text))
                    },
                    enabled = canEdit,
                    textStyle = MaterialTheme.typography.bodyLarge.copy(
                        fontSize = 17.sp,
                        lineHeight = 24.sp,
                        color = colorScheme.onSurface
                    ),
                    cursorBrush = SolidColor(colorScheme.primary),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp)
                        .onPreviewKeyEvent { event ->
                            handleFormattingKeyCombination(
                                event = event,
                                value = plainTextValue,
                                onValueChange = { newValue ->
                                    plainTextValue = newValue
                                    lastEmittedText = newValue.text
                                    onFieldChange(field.copy(content = newValue.text))
                                },
                                isBasicMode = isBasicMode,
                                onLinkRequest = insertLinkAction,
                                onInsertResource = insertResourceAction,
                                onInsertInfoBlock = insertInfoBlockAction,
                                onInsertAttack = insertAttackAction,
                                onInsertSpell = insertSpellAction
                            )
                        },
                    decorationBox = { innerTextField ->
                        Box(modifier = Modifier.fillMaxWidth()) {
                            if (plainTextValue.text.isEmpty() && contentPlaceholder.isNotEmpty()) {
                                Text(
                                    contentPlaceholder,
                                    fontSize = 17.sp,
                                    color = colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
                                )
                            }
                            innerTextField()
                        }
                    }
                )
            } else {
                // Performance optimization: compute tree and visible rows lazily with derivedStateOf
                val tree by remember { derivedStateOf { parseBlockTree(blocks) } }
                val folderManager = state?.folderManager
                val folderItems = folderManager?.items
                val expandedById = remember(tree, folderItems) {
                    tree.folderIds.associateWith { id -> folderManager?.get(id)?.isExpanded ?: false }
                }
                val stripeColor = colorScheme.outlineVariant

                if (isReorderMode) {
                    BlockReorderTree(
                        tree = tree,
                        expandedById = expandedById,
                        folderTitle = { id -> folderManager?.get(id)?.title.orEmpty() },
                        onApply = { newFlat ->
                            blocks.clear()
                            blocks.addAll(newFlat)
                            emit()
                        },
                        rowContent = { item, row, handle ->
                            NotionBlockRow(
                                item = item,
                                absoluteIndex = blocks.indexOfFirst { it.key == item.key },
                                row = row,
                                dragHandleModifier = handle,
                                isReorderMode = true,
                                canEdit = canEdit,
                                activeKey = activeKey,
                                liveSelections = liveSelections,
                                focusRequesterFor = { focusRequesterFor(it) },
                                contentPlaceholder = contentPlaceholder,
                                isFirstAndOnly = blocks.size == 1,
                                isBasicMode = isBasicMode,
                                fieldId = field.id,
                                statsMap = statsMap,
                                hazeState = hazeState,
                                popupHazeState = popupHazeState,
                                forceBlurEnabled = forceBlurEnabled,
                                blurDynamicFields = blurDynamicFields,
                                settingsViewModel = settingsViewModel,
                                state = state,
                                isDesktop = isDesktop,
                                onFullscreenDialogOpenChange = onFullscreenDialogOpenChange,
                                onActivate = { key, offset ->
                                    activeKey = key
                                    pendingFocusKey = key
                                    pendingFocusOffset = offset ?: (blocks.find { it.key == key }?.textContent?.length ?: 0)
                                    liveSelections[key] = TextRange(pendingFocusOffset)
                                },
                                onValueChange = { key, newValue -> spliceBlockValue(key, newValue) },
                                onBackspaceEmpty = { key -> mergeIntoPrevious(key) },
                                onDismissActive = { activeKey = null },
                                onUpdateBlockState = { index, newBlock ->
                                    if (index in blocks.indices) {
                                        blocks[index] = blocks[index].copy(block = newBlock)
                                        emit()
                                    }
                                },
                                onRequestDelete = { idx -> requestDelete(idx) },
                                onConvertToResource = { infoId ->
                                    val idx = blocks.indexOfFirst { (it.block as? DynamicContentBlock.InfoBlockRef)?.id == infoId }
                                    val res = state?.infoBlockManager?.convertToResource(infoId)
                                    if (idx != -1 && res != null) {
                                        blocks[idx] = blocks[idx].copy(block = DynamicContentBlock.ResourceRef(res.id))
                                        emit()
                                    }
                                },
                                onRoll = onRoll,
                                onLinkRequest = insertLinkAction,
                                onInsertResource = insertResourceAction,
                                onInsertInfoBlock = insertInfoBlockAction,
                                onInsertAttack = insertAttackAction,
                                onInsertSpell = insertSpellAction,
                                scope = scope,
                                onEditInfoBlock = onEditInfoBlock
                            )
                        }
                    )
                } else {
                    @Composable
                    fun RenderSubtree(parentKey: String?, depth: Int) {
                        val children = tree.model.childrenOf(parentKey)
                        children.forEachIndexed { idx, key ->
                            val item = tree.byKey[key] ?: return@forEachIndexed
                            val absoluteIndex = blocks.indexOfFirst { it.key == item.key }
                            val row = BlockRowInfo(
                                key = key,
                                depth = depth,
                                parentKey = parentKey,
                                isFolder = item.block is DynamicContentBlock.FolderRef,
                                folderId = (item.block as? DynamicContentBlock.FolderRef)?.takeIf { !it.isEnd }?.id,
                                childCount = tree.model.childrenOf(key).size
                            )
                            val isFolder = row.isFolder && !(item.block as DynamicContentBlock.FolderRef).isEnd
                            val folderId = row.folderId
                            val isExpanded = folderId?.let { expandedById[it] } ?: false

                            if ((item.block as? DynamicContentBlock.FolderRef)?.isEnd == true) return@forEachIndexed

                            Column(modifier = Modifier.fillMaxWidth()) {
                                Box(
                                    Modifier
                                        .fillMaxWidth()
                                        .blockStripes(depth, stripeColor)
                                        .padding(start = BlockIndent * depth)
                                ) {
                                    NotionBlockRow(
                                        item = item,
                                        absoluteIndex = absoluteIndex,
                                        row = row,
                                        dragHandleModifier = Modifier,
                                        isReorderMode = false,
                                        canEdit = canEdit,
                                        activeKey = activeKey,
                                        liveSelections = liveSelections,
                                        focusRequesterFor = { focusRequesterFor(it) },
                                        contentPlaceholder = contentPlaceholder,
                                        isFirstAndOnly = blocks.size == 1,
                                        isBasicMode = isBasicMode,
                                        fieldId = field.id,
                                        statsMap = statsMap,
                                        hazeState = hazeState,
                                        popupHazeState = popupHazeState,
                                        forceBlurEnabled = forceBlurEnabled,
                                        blurDynamicFields = blurDynamicFields,
                                        settingsViewModel = settingsViewModel,
                                        state = state,
                                        isDesktop = isDesktop,
                                        onFullscreenDialogOpenChange = onFullscreenDialogOpenChange,
                                        onActivate = { k, offset ->
                                            activeKey = k
                                            pendingFocusKey = k
                                            pendingFocusOffset = offset ?: (blocks.find { it.key == k }?.textContent?.length ?: 0)
                                            liveSelections[k] = TextRange(pendingFocusOffset)
                                        },
                                        onValueChange = { k, newValue -> spliceBlockValue(k, newValue) },
                                        onBackspaceEmpty = { k -> mergeIntoPrevious(k) },
                                        onDismissActive = { activeKey = null },
                                        onUpdateBlockState = { index, newBlock ->
                                            if (index in blocks.indices) {
                                                blocks[index] = blocks[index].copy(block = newBlock)
                                                emit()
                                            }
                                        },
                                        onRequestDelete = { i -> requestDelete(i) },
                                        onConvertToResource = { infoId ->
                                            val i = blocks.indexOfFirst { (it.block as? DynamicContentBlock.InfoBlockRef)?.id == infoId }
                                            val res = state?.infoBlockManager?.convertToResource(infoId)
                                            if (i != -1 && res != null) {
                                                blocks[i] = blocks[i].copy(block = DynamicContentBlock.ResourceRef(res.id))
                                                emit()
                                            }
                                        },
                                        onRoll = onRoll,
                                        onLinkRequest = insertLinkAction,
                                        onInsertResource = insertResourceAction,
                                        onInsertInfoBlock = insertInfoBlockAction,
                                        onInsertAttack = insertAttackAction,
                                        onInsertSpell = insertSpellAction,
                                        scope = scope,
                                        onEditInfoBlock = onEditInfoBlock
                                    )
                                }

                                if (isFolder && folderId != null) {
                                    AnimatedVisibility(
                                        visible = isExpanded,
                                        enter = expandVertically(animationSpec = spring(dampingRatio = 0.8f, stiffness = Spring.StiffnessMediumLow)) + fadeIn(),
                                        exit = shrinkVertically(animationSpec = spring(dampingRatio = 0.8f, stiffness = Spring.StiffnessMediumLow)) + fadeOut()
                                    ) {
                                        Column(modifier = Modifier.fillMaxWidth()) {
                                            RenderSubtree(parentKey = key, depth = depth + 1)
                                        }
                                    }
                                }
                                if (idx != children.lastIndex) Spacer(Modifier.height(4.dp))
                            }
                        }
                    }

                    Column(modifier = Modifier.fillMaxWidth()) {
                        RenderSubtree(parentKey = null, depth = 0)
                    }

                    if (clickBelowAddsLine && !isReorderMode) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = bottomTapAreaMinHeight)
                                .pointerInput(Unit) {
                                    detectTapGestures {
                                        appendNewLineAndFocus()
                                    }
                                }
                        )
                    }
                }
            }

            bottomActionRow?.invoke(
                { insertAfterActive(DynamicContentBlock.Text("")) },
                { insertAfterActive(DynamicContentBlock.Divider) },
                {
                    val res = makeResourceForInsert()
                    insertAfterActive(DynamicContentBlock.ResourceRef(res.id))
                },
                {
                    insertNewInfoBlock()
                },
                {
                    val atk = makeAttackForInsert()
                    insertAfterActive(DynamicContentBlock.AttackRef(atk.id))
                },
                {
                    val newSpellId = generateUuid()
                    insertAfterActive(DynamicContentBlock.SpellRef(id = newSpellId))
                }
            )
        }
    }
}
