package com.ismartcoding.plain.ui.markdown.utils

import com.ismartcoding.plain.lib.extensions.isVideoFast
import org.intellij.markdown.MarkdownElementTypes
import org.intellij.markdown.ast.ASTNode

internal const val WIDTH_SUFFIX = """\{width=((?:100|[1-9]\d?)%)\}"""
private val suffix = Regex(WIDTH_SUFFIX)
private val markdownMedia = Regex("""!\[([^\]]*)\]\(([^\s)]+)(?:\s+"([^"]*)")?\)(?:$WIDTH_SUFFIX)?""")
private val htmlAttribute = Regex("""\s+([\w-]+)\s*=\s*(?:"([^"]*)"|'([^']*)'|([^\s>]+))""")
private val videoTag = Regex("""<video\s[^<>]*>\s*(?:</video>)?""", RegexOption.IGNORE_CASE)
private val widthValue = Regex("""(?:[1-9]\d{0,4}|(?:100|[1-9]\d?)%)""")

internal fun validMediaWidth(value: String) = widthValue.matches(value)

private fun String.attribute(name: String) = htmlAttribute.findAll(this)
    .firstOrNull { it.groupValues[1].equals(name, ignoreCase = true) }

private fun MatchResult.attributeValue() = groupValues.drop(2).firstOrNull { it.isNotEmpty() }
    ?.let { EntityConverter.replaceEntities(it, processEntities = true, processEscapes = false) }

internal fun htmlVideoSource(raw: String): String? {
    val text = raw.trim()
    if (!videoTag.matches(text)) return null
    return text.attribute("src")?.attributeValue()
}

internal fun mediaWidth(source: String): String? {
    val text = source.trim()
    if (text.startsWith('<')) return text.attribute("width")?.attributeValue()?.takeIf(::validMediaWidth)
    return markdownMedia.matchEntire(text)?.groups?.get(4)?.value
}

private fun String.escapedAttr() = replace("&", "&amp;").replace("\"", "&quot;").replace("<", "&lt;").replace(">", "&gt;")

internal fun mediaHtml(url: String, video: Boolean, width: String = "", alt: String = "", title: String = ""): String {
    val src = "src=\"${url.escapedAttr()}\"" + if (validMediaWidth(width)) " width=\"$width\"" else ""
    val caption = if (title.isEmpty()) "" else " title=\"${title.escapedAttr()}\""
    if (video) {
        val label = if (alt.isEmpty() || alt == "video") "" else " aria-label=\"${alt.escapedAttr()}\""
        return "<video $src$label$caption controls></video>"
    }
    val label = if (alt.isEmpty()) "" else " alt=\"${alt.escapedAttr()}\""
    return "<img $src$label$caption />"
}

internal fun withMediaWidth(source: String, percent: Int): String {
    val width = "${percent.coerceIn(1, 100)}%"
    val text = source.trim()
    val updated = if (text.startsWith('<')) {
        val attribute = " width=\"$width\""
        val old = text.attribute("width")
        if (old != null) text.replaceRange(old.range, attribute)
        else {
            val at = text.attribute("src")?.range?.last?.plus(1) ?: return source
            text.replaceRange(at, at, attribute)
        }
    } else {
        val (alt, link, title) = markdownMedia.matchEntire(text)?.destructured ?: return source
        val video = link.substringBefore('?').substringBefore('#').isVideoFast() || (link.startsWith("fid:") && alt == "video")
        mediaHtml(link, video, width, alt, title)
    }
    return source.replaceRange(source.indexOf(text), source.indexOf(text) + text.length, updated)
}

// JetBrains Markdown leaves the brace suffix in the following text token.
// Extend only image nodes and retain any following prose at its original offset.
internal fun mediaChildren(children: List<ASTNode>, content: String): List<ASTNode> {
    if (!content.contains("{width=")) return children
    var consumed = 0
    return buildList {
        for (node in children) {
            if (node.endOffset <= consumed) continue
            val start = maxOf(node.startOffset, consumed)
            val match = if (node.type == MarkdownElementTypes.IMAGE) suffix.matchAt(content, node.endOffset) else null
            val end = match?.range?.last?.plus(1) ?: node.endOffset
            if (match != null) consumed = end
            if (start == node.startOffset && end == node.endOffset) add(node)
            else add(object : ASTNode by node {
                override val startOffset = start
                override val endOffset = end
            })
        }
    }
}
