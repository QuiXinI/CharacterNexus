package ru.quasaris.characternexus.tabs.notion

import androidx.compose.ui.input.key.*
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import ru.quasaris.characternexus.tabs.HtmlToMarkdownParser
import ru.quasaris.characternexus.tabs.MarkdownHelper

internal fun handleFormattingKeyCombination(
    event: KeyEvent,
    value: TextFieldValue,
    onValueChange: (TextFieldValue) -> Unit,
    isBasicMode: Boolean = false,
    onLinkRequest: (() -> Unit)? = null,
    onInsertResource: (() -> Unit)? = null,
    onInsertInfoBlock: (() -> Unit)? = null,
    onInsertAttack: (() -> Unit)? = null,
    onInsertSpell: (() -> Unit)? = null
): Boolean {
    if (event.type != KeyEventType.KeyDown) return false
    val isCtrlOrCmd = event.isCtrlPressed || event.isMetaPressed
    if (!isCtrlOrCmd) return false

    return when {
        // Ctrl + V -> Paste rich text with HTML formatting if available
        event.key == Key.V -> {
            val clip = ru.quasaris.characternexus.util.PlatformUtils.getClipboardContent()
            val textToInsert = if (!clip?.htmlText.isNullOrBlank()) {
                HtmlToMarkdownParser.toMarkdown(clip.htmlText)
            } else {
                clip?.plainText ?: return false
            }
            if (textToInsert.isEmpty()) return false

            val min = value.selection.min.coerceIn(0, value.text.length)
            val max = value.selection.max.coerceIn(0, value.text.length)
            val newText = value.text.substring(0, min) + textToInsert + value.text.substring(max)
            val newSelection = TextRange(min + textToInsert.length)
            onValueChange(TextFieldValue(text = newText, selection = newSelection))
            true
        }
        // Ctrl + B -> Bold
        event.key == Key.B -> {
            onValueChange(MarkdownHelper.applyMarkdown(value, "**", "**"))
            true
        }
        // Ctrl + I -> Italic
        event.key == Key.I -> {
            onValueChange(MarkdownHelper.applyMarkdown(value, "_", "_"))
            true
        }
        // Ctrl + T -> Strikethrough
        event.key == Key.T -> {
            onValueChange(MarkdownHelper.applyMarkdown(value, "~~", "~~"))
            true
        }
        // Ctrl + H -> Spoiler (if not basic mode)
        event.key == Key.H && !isBasicMode -> {
            onValueChange(MarkdownHelper.applyMarkdown(value, "::", "::"))
            true
        }
        // Ctrl + Q -> Quote (if not basic mode)
        event.key == Key.Q && !isBasicMode -> {
            onValueChange(MarkdownHelper.applyMarkdown(value, ">> ", " <<"))
            true
        }
        // Ctrl + K -> Hyperlink
        event.key == Key.K -> {
            onLinkRequest?.invoke()
            true
        }
        // Ctrl + 1 -> Header 1
        event.key == Key.One || event.key == Key.NumPad1 -> {
            onValueChange(MarkdownHelper.applyHeader(value, 1))
            true
        }
        // Ctrl + 2 -> Header 2
        event.key == Key.Two || event.key == Key.NumPad2 -> {
            onValueChange(MarkdownHelper.applyHeader(value, 2))
            true
        }
        // Ctrl + 3 -> Header 3
        event.key == Key.Three || event.key == Key.NumPad3 -> {
            onValueChange(MarkdownHelper.applyHeader(value, 3))
            true
        }
        // Ctrl + 0 -> Normal Text
        event.key == Key.Zero || event.key == Key.NumPad0 -> {
            onValueChange(MarkdownHelper.applyHeader(value, 0))
            true
        }
        // Ctrl + = or Ctrl + Plus or Ctrl + NumPadEquals -> Resource (if not basic mode)
        (event.key == Key.Equals || event.key == Key.Plus || event.key == Key.NumPadEquals) && !isBasicMode -> {
            onInsertResource?.invoke()
            true
        }
        // Ctrl + - or Ctrl + NumPadSubtract -> InfoBlock (if not basic mode)
        (event.key == Key.Minus || event.key == Key.NumPadSubtract) && !isBasicMode -> {
            onInsertInfoBlock?.invoke()
            true
        }
        // Ctrl + G or Ctrl + Slash -> Attack (if not basic mode)
        (event.key == Key.G || event.key == Key.Slash) && !isBasicMode -> {
            onInsertAttack?.invoke()
            true
        }
        // Ctrl + J -> Spell (if not basic mode)
        (event.key == Key.J) && !isBasicMode -> {
            onInsertSpell?.invoke()
            true
        }
        else -> false
    }
}
