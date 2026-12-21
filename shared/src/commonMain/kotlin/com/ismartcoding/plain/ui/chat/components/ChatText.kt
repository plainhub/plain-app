package com.ismartcoding.plain.ui.chat.components

import androidx.compose.foundation.text.InlineTextContent
import androidx.compose.foundation.text.appendInlineContent
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.Placeholder
import androidx.compose.ui.text.PlaceholderVerticalAlign
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.UriHandler
import com.ismartcoding.plain.features.web.WebHelper
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusManager
import androidx.compose.ui.unit.dp
import com.ismartcoding.plain.features.chat.models.ChatMessage
import com.ismartcoding.plain.features.chat.models.ChatTextFormat
import com.ismartcoding.plain.ui.editor.markdown.MarkdownText
import com.ismartcoding.plain.ui.base.PClickableText
import com.ismartcoding.plain.ui.base.linkify
import com.ismartcoding.plain.ui.components.urlAt
import com.ismartcoding.plain.ui.chat.VChat

@Composable
fun ChatText(
    focusManager: FocusManager,
    m: VChat,
    message: ChatMessage,
    body: String,
    isSelectMode: Boolean,
    onSelect: (String) -> Unit,
    onDoubleClick: () -> Unit,
    onLongClick: () -> Unit,
) {
    if (message.format == ChatTextFormat.MARKDOWN) {
        val openLink: (String) -> Unit = { url -> if (isChatMarkdownLink(url)) WebHelper.open(url) }
        CompositionLocalProvider(LocalUriHandler provides object : UriHandler {
            override fun openUri(uri: String) = openLink(uri)
        }) {
            MarkdownText(body, modifier = Modifier.padding(vertical = 8.dp).fillMaxWidth(), loadImages = false, openLink = openLink)
        }
        return
    }
    val linked = body.linkify()
    val links = linked.getStringAnnotations("URL", 0, linked.length).filter {
        it.item.startsWith("https://") || it.item.startsWith("http://")
    }
    val text = withPreviewIcons(linked, links)
    val placeholder = with(LocalDensity.current) {
        Placeholder(48.dp.toSp(), 24.dp.toSp(), PlaceholderVerticalAlign.TextCenter)
    }
    val inlineContent = links.associate { link ->
        link.item to InlineTextContent(placeholder) {
            ChatLinkPreview(link.item, message.linkPreviews.firstOrNull { it.url == link.item }, isSelectMode) { onSelect(m.id) }
        }
    }

    PClickableText(
        text = text,
        inlineContent = inlineContent,
        style = MaterialTheme.typography.bodyLarge.copy(color = MaterialTheme.colorScheme.onSurface),
        modifier = Modifier
            .padding(vertical = 8.dp)
            .fillMaxWidth(),
        onClick = { position ->
            if (isSelectMode) {
                onSelect(m.id)
            } else {
                focusManager.clearFocus()
                text.urlAt(position)
            }
        },
        onDoubleClick = onDoubleClick,
        onLongClick = onLongClick
    )
}

internal fun withPreviewIcons(linked: AnnotatedString, links: List<AnnotatedString.Range<String>>): AnnotatedString {
    if (links.isEmpty()) return linked
    return buildAnnotatedString {
        var start = 0
        for (link in links) {
            append(linked, start, link.end)
            appendInlineContent(link.item)
            start = link.end
        }
        append(linked, start, linked.length)
    }
}

internal fun isChatMarkdownLink(url: String): Boolean {
    if (url.any { it.isWhitespace() || it.isISOControl() || it == '\\' }) return false
    if (url.startsWith("mailto:", ignoreCase = true)) {
        return url.substringAfter(':').substringBefore('?').contains('@')
    }
    if (!url.startsWith("https://", ignoreCase = true) && !url.startsWith("http://", ignoreCase = true)) return false
    val host = url.substringAfter("://").substringBefore('/').substringBefore('?').substringBefore('#')
    return host.isNotEmpty() && '@' !in host
}
