package com.ismartcoding.plain.lib.pdfviewer.link

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PdfLinkSchemeTest {
    @Test
    fun allowsWebAndMailLinks() {
        assertTrue(PdfLinkScheme.isAllowed("http://example.com"))
        assertTrue(PdfLinkScheme.isAllowed("https://example.com/a?b=c"))
        assertTrue(PdfLinkScheme.isAllowed("HTTPS://example.com"))
        assertTrue(PdfLinkScheme.isAllowed("mailto:example"))
        assertTrue(PdfLinkScheme.isAllowed("MailTo:example"))
        assertTrue(PdfLinkScheme.isAllowed("  https://example.com  "))
    }

    @Test
    fun blocksLocalAndAppSchemes() {
        assertFalse(PdfLinkScheme.isAllowed("file:///etc/hosts"))
        assertFalse(PdfLinkScheme.isAllowed("content://com.ismartcoding.plain.provider/cache/x"))
        assertFalse(PdfLinkScheme.isAllowed("intent://scan/#Intent;scheme=zxing;end"))
        assertFalse(PdfLinkScheme.isAllowed("tel:12345"))
        assertFalse(PdfLinkScheme.isAllowed("sms:12345"))
        assertFalse(PdfLinkScheme.isAllowed("javascript:alert(1)"))
        assertFalse(PdfLinkScheme.isAllowed("JAVASCRIPT:alert(1)"))
        assertFalse(PdfLinkScheme.isAllowed("market://details?id=x"))
        assertFalse(PdfLinkScheme.isAllowed("android-app://com.example"))
    }

    @Test
    fun blocksMissingOrMalformedSchemes() {
        assertFalse(PdfLinkScheme.isAllowed(null))
        assertFalse(PdfLinkScheme.isAllowed(""))
        assertFalse(PdfLinkScheme.isAllowed("example.com/page"))
        assertFalse(PdfLinkScheme.isAllowed("//example.com"))
        assertFalse(PdfLinkScheme.isAllowed("/sdcard/a.pdf"))
        assertFalse(PdfLinkScheme.isAllowed("1http://example.com"))
    }
}
