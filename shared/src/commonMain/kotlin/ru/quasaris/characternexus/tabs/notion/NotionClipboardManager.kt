package ru.quasaris.characternexus.tabs.notion

import androidx.compose.ui.platform.ClipboardManager
import androidx.compose.ui.text.AnnotatedString
import ru.quasaris.characternexus.tabs.HtmlToMarkdownParser
import ru.quasaris.characternexus.tabs.MarkdownHelper
import ru.quasaris.characternexus.util.PlatformUtils

internal class RichTextClipboardManager(
    private val delegate: ClipboardManager
) : ClipboardManager {
    override fun getText(): AnnotatedString? {
        val clip = PlatformUtils.getClipboardContent()
        if (!clip?.htmlText.isNullOrBlank()) {
            val md = HtmlToMarkdownParser.toMarkdown(clip.htmlText)
            return MarkdownHelper.parseMarkdown(md)
        }
        return delegate.getText()
    }

    override fun setText(annotatedString: AnnotatedString) {
        delegate.setText(annotatedString)
        PlatformUtils.setClipboardText("Character Nexus", annotatedString.text)
    }
}
