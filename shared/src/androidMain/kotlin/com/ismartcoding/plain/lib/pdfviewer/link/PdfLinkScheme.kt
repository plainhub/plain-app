package com.ismartcoding.plain.lib.pdfviewer.link

/**
 * Link annotations in PDFs are untrusted input. Only web and mail links may be handed
 * to ACTION_VIEW; schemes such as file, content, intent, tel, sms or javascript could
 * open local files, other apps' components, or re-enter PlainApp's own exported handlers.
 */
object PdfLinkScheme {
    private val ALLOWED_SCHEMES = setOf("http", "https", "mailto")

    fun isAllowed(uri: String?): Boolean {
        val value = uri?.trim().orEmpty()
        if (value.isEmpty()) return false
        val scheme = schemeOf(value) ?: return false
        return scheme in ALLOWED_SCHEMES
    }

    internal fun schemeOf(value: String): String? {
        val colon = value.indexOf(':')
        if (colon <= 0) return null
        val candidate = value.substring(0, colon)
        if (!candidate[0].isLetter()) return null
        if (!candidate.all { it.isLetterOrDigit() || it == '+' || it == '-' || it == '.' }) return null
        return candidate.lowercase()
    }
}
