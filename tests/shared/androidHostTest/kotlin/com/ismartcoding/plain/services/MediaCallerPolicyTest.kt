package com.ismartcoding.plain.services

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class MediaCallerPolicyTest {
    private val self = "com.ismartcoding.plain"
    private val selfUid = 10123
    private val auto = "com.google.android.projection.gearhead"
    private val autoReleaseKey = "fdb00c43dbde8b51cb312aa81d3b5fa17713adb94b28f598d77f8eb89daceedf"
    private val allowlist = mapOf(auto to setOf(autoReleaseKey))

    private fun check(
        pkg: String?,
        uid: Int,
        trusted: Boolean = false,
        certs: Set<String> = emptySet(),
    ) = MediaCallerPolicy.isAllowed(pkg, uid, self, selfUid, trusted, certs, allowlist)

    @Test
    fun allowsSelfAndSameUid() {
        assertTrue(check(self, selfUid))
        assertTrue(check("whatever", selfUid))
    }

    @Test
    fun allowsSystemAndPlatformTrustedControllers() {
        assertTrue(check("android", 1000))
        assertTrue(check("com.android.systemui", 10100, trusted = true))
    }

    @Test
    fun allowsAllowlistedPackageWithMatchingSignature() {
        assertTrue(check(auto, 10200, certs = setOf(autoReleaseKey)))
        assertTrue(check(auto, 10200, certs = setOf("FD:B0:0C:43:DB:DE:8B:51:CB:31:2A:A8:1D:3B:5F:A1:77:13:AD:B9:4B:28:F5:98:D7:7F:8E:B8:9D:AC:EE:DF")))
    }

    @Test
    fun rejectsAllowlistedPackageWithWrongSignature() {
        assertFalse(check(auto, 10200, certs = setOf("00".repeat(32))))
        assertFalse(check(auto, 10200, certs = emptySet()))
    }

    @Test
    fun rejectsUnknownUntrustedApps() {
        assertFalse(check("com.example.malicious", 10300, certs = setOf(autoReleaseKey)))
        assertFalse(check(null, 10300))
        assertFalse(check("", 10300))
    }

    @Test
    fun projectAllowlistXmlListsTrustedPackagesWithKeys() {
        // android.content XmlPullParser is not mocked on the host JVM, so check the
        // shipped allowlist file contents directly (the runtime parser uses the same format).
        var dir = File(System.getProperty("user.dir"))
        while (!File(dir, "settings.gradle.kts").exists() && dir.parentFile != null) dir = dir.parentFile
        val xml = File(dir, "app/src/main/res/xml/allowed_media_browser_callers.xml")
        assertTrue("allowlist xml present", xml.isFile)
        val text = xml.readText()
        assertTrue(text.contains("package=\"$auto\""))
        assertTrue(text.lowercase().replace(":", "").contains(autoReleaseKey))
        assertTrue(text.contains("package=\"com.google.android.wearable.app\""))
        val keys = Regex("<key[^>]*>\\s*([0-9a-fA-F:\\s]+?)\\s*</key>").findAll(text).toList()
        assertTrue(keys.isNotEmpty())
        keys.forEach { assertTrue(it.groupValues[1], MediaCallerPolicy.normalizeDigest(it.groupValues[1]).matches(Regex("[0-9a-f]{64}"))) }
    }
}
