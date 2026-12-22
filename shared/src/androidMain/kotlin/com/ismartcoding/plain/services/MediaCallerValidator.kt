package com.ismartcoding.plain.services

import android.content.Context
import android.content.pm.PackageManager
import android.os.Process
import com.ismartcoding.plain.isDebugBuild
import com.ismartcoding.plain.lib.logcat.LogCat
import org.xmlpull.v1.XmlPullParser
import java.security.MessageDigest

/**
 * Caller allowlist for the exported AudioPlayerService media session, backed by
 * res/xml/allowed_media_browser_callers.xml (package name + SHA-256 signing certificate).
 *
 * Allowed: PlainApp itself / same UID, the system (UID 1000), controllers the platform
 * marks trusted (e.g. System UI / media controls holding MEDIA_CONTENT_CONTROL), and
 * allowlisted packages whose signing certificate matches an entry.
 */
internal object MediaCallerPolicy {
    fun isAllowed(
        callerPackage: String?,
        callerUid: Int,
        selfPackage: String,
        selfUid: Int,
        platformTrusted: Boolean,
        callerCertDigests: Set<String>,
        allowlist: Map<String, Set<String>>,
    ): Boolean {
        if (callerUid == selfUid || callerUid == Process.SYSTEM_UID) return true
        if (!callerPackage.isNullOrEmpty() && callerPackage == selfPackage) return true
        if (platformTrusted) return true
        if (callerPackage.isNullOrEmpty()) return false
        val allowed = allowlist[callerPackage] ?: return false
        val normalizedAllowed = allowed.map { normalizeDigest(it) }.toSet()
        return callerCertDigests.map { normalizeDigest(it) }.any { it.isNotEmpty() && it in normalizedAllowed }
    }

    internal fun normalizeDigest(value: String): String =
        value.replace(":", "").replace(" ", "").trim().lowercase()

    fun parseAllowlist(parser: XmlPullParser, debug: Boolean): Map<String, Set<String>> {
        val result = mutableMapOf<String, MutableSet<String>>()
        var currentPackage: String? = null
        var inKey = false
        val text = StringBuilder()
        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            when (event) {
                XmlPullParser.START_TAG -> when (parser.name) {
                    "signature" -> currentPackage = parser.getAttributeValue(null, "package")
                    "key" -> {
                        inKey = debug || parser.getAttributeValue(null, "release") == "true"
                        text.setLength(0)
                    }
                }
                XmlPullParser.TEXT -> if (inKey) text.append(parser.text)
                XmlPullParser.END_TAG -> when (parser.name) {
                    "key" -> {
                        val pkg = currentPackage
                        val key = normalizeDigest(text.toString())
                        if (!pkg.isNullOrEmpty() && key.isNotEmpty()) {
                            result.getOrPut(pkg) { mutableSetOf() }.add(key)
                        }
                        inKey = false
                    }
                    "signature" -> currentPackage = null
                }
            }
            event = parser.next()
        }
        return result
    }
}

internal class MediaCallerValidator(private val context: Context) {
    private val allowlist: Map<String, Set<String>> by lazy { loadAllowlist() }

    fun isAllowed(callerPackage: String?, callerUid: Int, platformTrusted: Boolean): Boolean =
        MediaCallerPolicy.isAllowed(
            callerPackage = callerPackage,
            callerUid = callerUid,
            selfPackage = context.packageName,
            selfUid = Process.myUid(),
            platformTrusted = platformTrusted,
            callerCertDigests = if (callerPackage.isNullOrEmpty()) emptySet() else signingDigests(callerPackage),
            allowlist = allowlist,
        )

    private fun loadAllowlist(): Map<String, Set<String>> {
        return runCatching {
            context.resources.getXml(com.ismartcoding.plain.shared.R.xml.allowed_media_browser_callers).use { parser ->
                MediaCallerPolicy.parseAllowlist(parser, isDebugBuild())
            }
        }.onFailure { LogCat.e("Unable to read media caller allowlist", it) }.getOrDefault(emptyMap())
    }

    private fun signingDigests(packageName: String): Set<String> = runCatching {
        val pm = context.packageManager
        // minSdk is 28, so GET_SIGNING_CERTIFICATES is always available.
        val info = pm.getPackageInfo(packageName, PackageManager.GET_SIGNING_CERTIFICATES).signingInfo
        val signatures = when {
            info == null -> emptyArray()
            info.hasMultipleSigners() -> info.apkContentsSigners
            else -> info.signingCertificateHistory ?: info.apkContentsSigners
        }
        signatures.orEmpty().mapNotNull { sig ->
            runCatching {
                MessageDigest.getInstance("SHA-256").digest(sig.toByteArray())
                    .joinToString("") { "%02x".format(it) }
            }.getOrNull()
        }.toSet()
    }.getOrDefault(emptySet())
}
