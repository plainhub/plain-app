package com.ismartcoding.plain.ui.chat.components

import androidx.compose.ui.text.buildAnnotatedString
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertSame

class ChatLinkPreviewTest {
    @Test
    fun repeatedLinksKeepTheirTargetsAndFollowingEmailOffsets() {
        val url = "https://example.invalid/path"
        val email = listOf("sample", "example.test").joinToString("@")
        val linked = buildAnnotatedString {
            repeat(2) {
                addStringAnnotation("URL", url, length, length + url.length)
                append(url)
                append(" ")
            }
            addStringAnnotation("EMAIL", email, length, length + email.length)
            append(email)
        }
        val result = withPreviewIcons(linked, linked.getStringAnnotations("URL", 0, linked.length))
        assertEquals("$url\uFFFD $url\uFFFD $email", result.text)
        val urls = result.getStringAnnotations("URL", 0, result.length)
        assertEquals(listOf(url, url), urls.map { result.text.substring(it.start, it.end) })
        val last = result.getStringAnnotations("EMAIL", 0, result.length).single()
        assertEquals(email, result.text.substring(last.start, last.end))
        assertSame(linked, withPreviewIcons(linked, emptyList()))
    }
}
