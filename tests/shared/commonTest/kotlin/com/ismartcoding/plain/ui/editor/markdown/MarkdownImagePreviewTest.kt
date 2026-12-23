package com.ismartcoding.plain.ui.editor.markdown

import com.ismartcoding.plain.ui.markdown.model.Input
import com.ismartcoding.plain.ui.markdown.model.MarkdownStateImpl
import com.ismartcoding.plain.ui.markdown.model.ReferenceLinkHandlerImpl
import com.ismartcoding.plain.ui.markdown.model.State
import kotlinx.coroutines.test.runTest
import org.intellij.markdown.flavours.gfm.GFMFlavourDescriptor
import org.intellij.markdown.parser.MarkdownParser
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import com.ismartcoding.plain.ui.markdown.utils.mediaWidth
import com.ismartcoding.plain.ui.markdown.utils.mediaChildren
import com.ismartcoding.plain.ui.markdown.utils.htmlVideoSource
import org.intellij.markdown.MarkdownElementTypes
import org.intellij.markdown.MarkdownTokenTypes
import org.intellij.markdown.ast.getTextInNode
import com.ismartcoding.plain.ui.markdown.utils.withMediaWidth
import com.ismartcoding.plain.ui.editor.markdown.blocks.MdBlockKind
import com.ismartcoding.plain.ui.editor.markdown.blocks.MdBlockParser

class MarkdownImagePreviewTest {
    @Test
    fun videoInsertionProducesOneStandaloneDesktopCompatibleEmbed() = runTest {
        val link = "fid:" + "a".repeat(64) + ".mp4"
        val markdown = "before" + videoMarkdown(link) + "after"
        assertEquals("""<video src="$link" controls></video>""", MdBlockParser.parse(markdown).single { it.kind == MdBlockKind.IMAGE }.content)
        assertEquals(emptyList(), imageLinks(markdown))
        assertTrue(isNoteVideo(link, null))
        assertTrue(isNoteVideo("fid:opaque", "video"))
        assertTrue(isNoteVideo("https://example.org/demo.MOV?token=123", "Demo"))
        assertFalse(isNoteVideo("fid:photo.png", "image"))
        assertFalse(isNoteVideo("file:///private/movie.mp4", "video"))
        val html = videoMarkdown("https://example.org/a (1).mp4?x=1&y=2").trim()
        assertEquals("https://example.org/a%20(1).mp4?x=1&y=2", htmlVideoSource(html))
        val parsed = parse(html)
        val top = parsed.node.children.first()
        val video = if (top.type == MarkdownElementTypes.HTML_BLOCK) top else top.children.first { it.type == MarkdownTokenTypes.HTML_TAG }
        assertEquals("https://example.org/a%20(1).mp4?x=1&y=2", htmlVideoSource(video.getTextInNode(html).toString()))
    }

    @Test
    fun braceWidthIsConsumedWithoutLosingTheFollowingTextOrTreatingTitlesAsWidths() = runTest {
        val source = "![video](fid:xxx.mp4){width=40%}"
        val content = source + "after"
        val paragraph = parse(content).node.children.first()
        val nodes = mediaChildren(paragraph.children, content)
        assertEquals(source, nodes.first().getTextInNode(content).toString())
        assertEquals("after", nodes.drop(1).joinToString("") { it.getTextInNode(content).toString() })
        assertEquals("40%", mediaWidth(source))
        assertEquals(null, mediaWidth("""![video](fid:xxx.mp4 "width=40%")"""))
        assertEquals(null, mediaWidth("![video](fid:xxx.mp4){width=120%}"))
        assertEquals(MdBlockKind.IMAGE, MdBlockParser.parse(source).single().kind)
        val updated = withMediaWidth(source, 65)
        assertEquals("""<video src="fid:xxx.mp4" width="65%" controls></video>""", updated)
        assertEquals("65%", mediaWidth(updated))
        assertEquals(MdBlockKind.IMAGE, MdBlockParser.parse(updated).single().kind)
        assertEquals("![caption](fid:photo.jpg)", imageMarkup("fid:photo.jpg", "caption", ""))
        assertEquals("""<img src="fid:photo.jpg" width="55%" alt="a &amp; b" />""", imageMarkup("fid:photo.jpg", "a & b", "55%"))
    }

    @Test
    fun resizedMediaKeepsItsReferenceAndTitle() = runTest {
        val resized = withMediaWidth("""![caption](fid:photo.jpg "Title")""", 72)
        assertEquals("""<img src="fid:photo.jpg" width="72%" alt="caption" title="Title" />""", resized)
        assertEquals("72%", mediaWidth(resized))
        assertEquals(listOf("fid:photo.jpg"), imageLinks(resized))
        val html = withMediaWidth("""<img src="fid:p.jpg" alt="Caption" />""", 50)
        assertEquals("""<img src="fid:p.jpg" width="50%" alt="Caption" />""", html)
        assertEquals("50%", mediaWidth(html))
        assertEquals(listOf("fid:p.jpg"), imageLinks(html))
    }

    @Test
    fun titledFeedImagesAreIncludedInThePreviewGallery() = runTest {
        assertEquals(
            listOf("fid:fixture-image"),
            imageLinks("""![Feed image](fid:fixture-image "Image title")"""),
        )
    }

    @Test
    fun previewGalleryUsesRenderedImageOrderAndResolvesReferences() = runTest {
        val content = """
            ![First](https://example.test/photo(1).jpg "Title")
            <img src="fid:fixture-html" alt="Second">
            ![Third][photo]

            [photo]: fid:fixture-reference "Reference title"
        """.trimIndent()
        assertEquals(
            listOf("https://example.test/photo(1).jpg", "fid:fixture-html", "fid:fixture-reference"),
            imageLinks(content),
        )
    }

    @Test
    fun imageExamplesInCodeAreNotPreviewImages() = runTest {
        val content = """
            `![not an image](fid:code)`

            ```markdown
            ![also not an image](fid:fence)
            ```

            ![Real image](fid:real)
        """.trimIndent()
        assertEquals(listOf("fid:real"), imageLinks(content))
    }

    private suspend fun imageLinks(content: String): List<String> = extractImageLinksFromMarkdown(parse(content))

    private suspend fun parse(content: String): State.Success {
        val flavour = GFMFlavourDescriptor()
        val state = MarkdownStateImpl(Input(content, true, flavour, MarkdownParser(flavour), ReferenceLinkHandlerImpl())).parse()
        return state as State.Success
    }
}
