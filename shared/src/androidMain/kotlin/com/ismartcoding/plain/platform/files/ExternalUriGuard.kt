package com.ismartcoding.plain.platform.files

import android.content.Context
import android.net.Uri
import java.io.File
import java.net.URI

/**
 * Validates URIs and paths that arrive from other apps through exported components
 * (MainActivity ACTION_VIEW, ShareActivity SEND / SEND_MULTIPLE, internal-only
 * navigation extras).
 *
 * PlainApp runs with its own UID, so it can read its own private storage and its own
 * (non-exported) FileProvider. Without this check another app could hand PlainApp a
 * URI pointing at PlainApp's private files (prefs with keys/tokens, databases, logs,
 * cached attachments) and have PlainApp open, preview or export them on its behalf
 * (confused deputy).
 *
 * The decision logic is pure Kotlin ([ExternalUriPolicy]) so it can be unit tested on
 * the host; [ExternalUriGuard] supplies the app's real package name and private roots.
 */
internal object ExternalUriPolicy {
    private val PROC_ROOTS = listOf("/proc", "/sys")

    /**
     * Returns true when [raw] is safe to open on behalf of an external caller.
     *
     * - content:// : rejected when the authority is the app's own FileProvider
     *   ([selfProviderAuthority]), the package name itself, or any other authority
     *   under "<packageName>." (e.g. the Shizuku provider).
     * - file:// or a bare absolute path: rejected when the canonical path is inside
     *   one of [privateRoots] or under /proc or /sys.
     * - anything else (other content providers, other schemes) is left to the caller.
     */
    fun isAllowedExternalSource(
        raw: String?,
        selfPackageName: String,
        selfProviderAuthority: String,
        privateRoots: Collection<String>,
    ): Boolean {
        val value = raw?.trim().orEmpty()
        if (value.isEmpty()) return false
        if (value.indexOf('\u0000') >= 0) return false
        val scheme = schemeOf(value)
        return when {
            scheme == null -> {
                // Bare path (internal extras carry absolute paths).
                if (value.startsWith("/")) isAllowedFilePath(value, privateRoots) else true
            }
            scheme == "content" -> isAllowedContentAuthority(authorityOf(value), selfPackageName, selfProviderAuthority)
            scheme == "file" -> {
                val path = filePathOf(value) ?: return false
                isAllowedFilePath(path, privateRoots)
            }
            else -> true
        }
    }

    fun isAllowedContentAuthority(authority: String?, selfPackageName: String, selfProviderAuthority: String): Boolean {
        val auth = authority?.trim()?.lowercase().orEmpty()
        if (auth.isEmpty()) return false
        val pkg = selfPackageName.lowercase()
        val provider = selfProviderAuthority.lowercase()
        if (auth == provider || auth == pkg) return false
        if (pkg.isNotEmpty() && auth.startsWith("$pkg.")) return false
        return true
    }

    fun isAllowedFilePath(path: String, privateRoots: Collection<String>): Boolean {
        if (path.isEmpty() || path.indexOf('\u0000') >= 0) return false
        val canonical = canonical(path) ?: return false
        val roots = (privateRoots.filter { it.isNotBlank() }.mapNotNull { canonical(it) } + PROC_ROOTS)
        return roots.none { isInside(canonical, it) }
    }

    internal fun schemeOf(value: String): String? {
        val colon = value.indexOf(':')
        if (colon <= 0) return null
        val candidate = value.substring(0, colon)
        if (!candidate[0].isLetter()) return null
        if (!candidate.all { it.isLetterOrDigit() || it == '+' || it == '-' || it == '.' }) return null
        return candidate.lowercase()
    }

    /** Extracts and percent-decodes the authority of a hierarchical URI string. */
    internal fun authorityOf(value: String): String? {
        val colon = value.indexOf(':')
        if (colon < 0) return null
        var rest = value.substring(colon + 1)
        if (!rest.startsWith("//")) return null
        rest = rest.substring(2)
        val end = rest.indexOfFirst { it == '/' || it == '?' || it == '#' || it == '\\' }
        var authority = if (end >= 0) rest.substring(0, end) else rest
        val at = authority.lastIndexOf('@')
        if (at >= 0) authority = authority.substring(at + 1)
        return percentDecode(authority)
    }

    internal fun filePathOf(value: String): String? {
        val parsed = runCatching { URI(value) }.getOrNull()
        if (parsed != null && parsed.scheme?.lowercase() == "file") {
            val host = parsed.host
            if (!host.isNullOrEmpty() && !host.equals("localhost", ignoreCase = true)) return null
            parsed.path?.let { return it }
        }
        // Fallback for strings java.net.URI rejects (e.g. unencoded spaces).
        var rest = value.substring(value.indexOf(':') + 1)
        if (rest.startsWith("//")) {
            rest = rest.substring(2)
            val slash = rest.indexOf('/')
            rest = if (slash >= 0) rest.substring(slash) else return null
        }
        val end = rest.indexOfFirst { it == '?' || it == '#' }
        if (end >= 0) rest = rest.substring(0, end)
        return percentDecode(rest)
    }

    private fun percentDecode(s: String): String {
        if (!s.contains('%')) return s
        val bytes = java.io.ByteArrayOutputStream()
        var i = 0
        val raw = s.toByteArray(Charsets.UTF_8)
        // Work on UTF-8 bytes so multi-byte sequences survive.
        while (i < raw.size) {
            val b = raw[i]
            if (b == '%'.code.toByte() && i + 2 < raw.size) {
                val hi = Character.digit(raw[i + 1].toInt().toChar(), 16)
                val lo = Character.digit(raw[i + 2].toInt().toChar(), 16)
                if (hi >= 0 && lo >= 0) {
                    bytes.write((hi shl 4) or lo)
                    i += 3
                    continue
                }
            }
            bytes.write(b.toInt())
            i++
        }
        return String(bytes.toByteArray(), Charsets.UTF_8)
    }

    private fun canonical(path: String): String? =
        runCatching { File(path).canonicalPath }.getOrNull()
            ?: runCatching { File(path).absoluteFile.normalize().path }.getOrNull()

    private fun isInside(path: String, root: String): Boolean {
        val r = root.trimEnd('/').ifEmpty { "/" }
        return path == r || path.startsWith(if (r == "/") "/" else "$r/")
    }
}

/** Android entry point for [ExternalUriPolicy]; resolves the app's identity and private roots. */
object ExternalUriGuard {
    fun isAllowed(context: Context, uri: Uri?): Boolean =
        uri != null && isAllowed(context, uri.toString())

    fun isAllowed(context: Context, raw: String?): Boolean {
        val pkg = context.packageName
        return ExternalUriPolicy.isAllowedExternalSource(
            raw = raw,
            selfPackageName = pkg,
            selfProviderAuthority = "$pkg.provider",
            privateRoots = privateRoots(context),
        )
    }

    fun privateRoots(context: Context): List<String> {
        val roots = mutableListOf<String?>()
        roots += context.applicationInfo?.dataDir
        roots += runCatching { context.applicationInfo?.deviceProtectedDataDir }.getOrNull()
        roots += context.filesDir?.path
        roots += context.cacheDir?.path
        roots += context.noBackupFilesDir?.path
        roots += context.codeCacheDir?.path
        roots += runCatching { context.dataDir?.path }.getOrNull()
        runCatching { context.getExternalFilesDirs(null) }.getOrNull()?.forEach { roots += it?.path }
        runCatching { context.externalCacheDirs }.getOrNull()?.forEach { roots += it?.path }
        return roots.filterNotNull().filter { it.isNotBlank() }.distinct()
    }
}
