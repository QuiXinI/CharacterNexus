package ru.quasaris.characternexus.tabs.notion

import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.*
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ru.quasaris.characternexus.model.NoteBlockState
import ru.quasaris.characternexus.tabs.MarkdownHelper

@Composable
internal fun LineTextBlockRow(
    item: NoteBlockState,
    text: String,
    placeholder: String?,
    isActive: Boolean,
    canEdit: Boolean,
    selection: TextRange,
    focusRequester: FocusRequester,
    prefixIcon: ImageVector? = null,
    previewWrapper: (@Composable (AnnotatedString) -> Unit)? = null,
    isBasicMode: Boolean = false,
    onActivate: (offset: Int?) -> Unit,
    onValueChange: (TextFieldValue) -> Unit,
    onBackspaceEmpty: () -> Unit,
    onDismissActive: () -> Unit = {},
    onLinkRequest: (() -> Unit)? = null,
    onInsertResource: (() -> Unit)? = null,
    onInsertInfoBlock: (() -> Unit)? = null,
    onInsertAttack: (() -> Unit)? = null,
    onInsertSpell: (() -> Unit)? = null
) {
    val colorScheme = MaterialTheme.colorScheme
    val uriHandler = LocalUriHandler.current
    val focusManager = LocalFocusManager.current

    if (isActive) {
        val initialInternalText = "\u200B" + text
        val initialInternalSelection = TextRange(
            (selection.start + 1).coerceIn(1, initialInternalText.length),
            (selection.end + 1).coerceIn(1, initialInternalText.length)
        )

        var internalValue by remember {
            mutableStateOf(TextFieldValue(text = initialInternalText, selection = initialInternalSelection))
        }

        val currentCleanText = internalValue.text.removePrefix("\u200B")
        val currentCleanSelection = TextRange(
            (internalValue.selection.start - 1).coerceIn(0, currentCleanText.length),
            (internalValue.selection.end - 1).coerceIn(0, currentCleanText.length)
        )

        if (currentCleanText != text || currentCleanSelection != selection) {
            internalValue = TextFieldValue(text = initialInternalText, selection = initialInternalSelection)
        }

        val bringIntoViewRequester = remember { BringIntoViewRequester() }
        var layoutResult by remember { mutableStateOf<TextLayoutResult?>(null) }
        val density = LocalDensity.current
        val imeBottomPx = WindowInsets.ime.getBottom(density)

        LaunchedEffect(isActive, internalValue.selection, internalValue.text, imeBottomPx, layoutResult) {
            if (isActive && !isBasicMode && layoutResult != null) {
                val topMarginPx = with(density) { 80.dp.toPx() }
                val bottomMarginPx = with(density) { 16.dp.toPx() }
                val currentLayout = layoutResult
                if (currentLayout != null) {
                    val maxOffset = currentLayout.layoutInput.text.length
                    if (maxOffset > 0) {
                        val cursorIndex = internalValue.selection.max.coerceIn(0, maxOffset)
                        val cursorRect = runCatching { currentLayout.getCursorRect(cursorIndex) }.getOrNull()

                        if (cursorRect != null) {
                            val rectToBring = Rect(
                                left = cursorRect.left,
                                top = (cursorRect.top - topMarginPx).coerceAtLeast(0f),
                                right = cursorRect.right,
                                bottom = cursorRect.bottom + bottomMarginPx
                            )
                            runCatching {
                                bringIntoViewRequester.bringIntoView(rectToBring)
                            }
                        }
                    }
                }
            }
        }

        val headerLevelActive = remember(currentCleanText) { MarkdownHelper.getHeaderLevelOfLine(currentCleanText) }
        val (activeFontSize, activeLineHeight, activeFontWeight) = remember(headerLevelActive) {
            when (headerLevelActive) {
                3 -> Triple(19.sp, 25.sp, FontWeight.Bold)
                2 -> Triple(21.sp, 27.sp, FontWeight.Bold)
                1 -> Triple(24.sp, 30.sp, FontWeight.Bold)
                else -> Triple(17.sp, 24.sp, FontWeight.Normal)
            }
        }

        BasicTextField(
            value = internalValue,
            onValueChange = { newValue ->
                if (!newValue.text.startsWith("\u200B")) {
                    onBackspaceEmpty()
                } else {
                    val adjustedSelection = TextRange(
                        newValue.selection.start.coerceAtLeast(1),
                        newValue.selection.end.coerceAtLeast(1)
                    )
                    val finalValue = if (adjustedSelection != newValue.selection) {
                        newValue.copy(selection = adjustedSelection)
                    } else {
                        newValue
                    }

                    internalValue = finalValue
                    val cleanText = finalValue.text.removePrefix("\u200B")
                    val cleanSelection = TextRange(
                        (finalValue.selection.start - 1).coerceIn(0, cleanText.length),
                        (finalValue.selection.end - 1).coerceIn(0, cleanText.length)
                    )
                    onValueChange(TextFieldValue(text = cleanText, selection = cleanSelection))
                }
            },
            onTextLayout = { layoutResult = it },
            enabled = canEdit,
            textStyle = MaterialTheme.typography.bodyLarge.copy(
                fontSize = activeFontSize,
                lineHeight = activeLineHeight,
                fontWeight = activeFontWeight,
                color = colorScheme.onSurface
            ),
            cursorBrush = SolidColor(colorScheme.primary),
            modifier = Modifier
                .fillMaxWidth()
                .onPreviewKeyEvent { event ->
                    if (event.key == Key.Escape && event.type == KeyEventType.KeyDown) {
                        focusManager.clearFocus()
                        onDismissActive()
                        true
                    } else {
                        handleFormattingKeyCombination(
                            event = event,
                            value = TextFieldValue(text = currentCleanText, selection = currentCleanSelection),
                            onValueChange = { newValue ->
                                val newInternalText = "\u200B" + newValue.text
                                val newInternalSelection = TextRange(
                                    (newValue.selection.start + 1).coerceIn(1, newInternalText.length),
                                    (newValue.selection.end + 1).coerceIn(1, newInternalText.length)
                                )
                                internalValue = TextFieldValue(text = newInternalText, selection = newInternalSelection)
                                onValueChange(newValue)
                            },
                            isBasicMode = isBasicMode,
                            onLinkRequest = onLinkRequest,
                            onInsertResource = onInsertResource,
                            onInsertInfoBlock = onInsertInfoBlock,
                            onInsertAttack = onInsertAttack,
                            onInsertSpell = onInsertSpell
                        )
                    }
                }
                .bringIntoViewRequester(bringIntoViewRequester)
                .focusRequester(focusRequester),
            decorationBox = { inner ->
                Row(verticalAlignment = Alignment.Top) {
                    if (prefixIcon != null) {
                        Icon(prefixIcon, contentDescription = null, modifier = Modifier.padding(top = 3.dp, end = 6.dp).size(16.dp), tint = colorScheme.onSurfaceVariant)
                    }
                    Box {
                        if (text.isEmpty() && placeholder != null) {
                            Text(placeholder, fontSize = 17.sp, color = colorScheme.onSurfaceVariant.copy(alpha = 0.5f))
                        }
                        inner()
                    }
                }
            }
        )
        LaunchedEffect(item.key) { runCatching { focusRequester.requestFocus() } }
    } else {
        val onSurface = colorScheme.onSurface
        val annotated = remember(text, onSurface) { MarkdownHelper.parseMarkdown(text, onSurface, isEditing = false) }
        var layoutResult by remember { mutableStateOf<TextLayoutResult?>(null) }

        val headerLevelView = remember(text) { MarkdownHelper.getHeaderLevelOfLine(text) }
        val (viewFontSize, viewLineHeight) = remember(headerLevelView) {
            when (headerLevelView) {
                3 -> Pair(19.sp, 25.sp)
                2 -> Pair(21.sp, 27.sp)
                1 -> Pair(24.sp, 30.sp)
                else -> Pair(17.sp, 24.sp)
            }
        }

        val currentCanEdit by rememberUpdatedState(canEdit)
        val currentOnActivate by rememberUpdatedState(onActivate)

        val rowModifier = Modifier
            .fillMaxWidth()
            .pointerInput(Unit) {
                detectTapGestures(onTap = { offset ->
                    val layout = layoutResult
                    if (layout != null) {
                        val pos = layout.getOffsetForPosition(offset)
                        val link = annotated.getLinkAnnotations(pos, pos).firstOrNull()
                        if (link != null && link.item is LinkAnnotation.Url) {
                            uriHandler.openUri((link.item as LinkAnnotation.Url).url)
                            return@detectTapGestures
                        }
                    }
                    if (currentCanEdit) currentOnActivate(layout?.getOffsetForPosition(offset))
                })
            }

        if (previewWrapper != null) {
            Box(modifier = rowModifier) { previewWrapper(annotated) }
        } else if (text.isEmpty() && placeholder != null) {
            Text(placeholder, fontSize = 17.sp, color = colorScheme.onSurfaceVariant.copy(alpha = 0.5f), modifier = rowModifier)
        } else {
            Text(
                text = annotated,
                fontSize = viewFontSize,
                lineHeight = viewLineHeight,
                color = onSurface,
                modifier = rowModifier,
                onTextLayout = { layoutResult = it }
            )
        }
    }
}
