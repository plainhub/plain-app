package com.ismartcoding.plain.services

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.lang.reflect.Proxy
import javax.xml.stream.XMLInputFactory
import javax.xml.stream.XMLStreamConstants
import org.xmlpull.v1.XmlPullParser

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
    fun releaseBuildUsesOnlyReleaseKeysFromShippedAllowlist() {
        var dir = File(".").canonicalFile
        while (!File(dir, "settings.gradle.kts").exists()) dir = requireNotNull(dir.parentFile)
        val xml = File(dir, "shared/src/androidMain/res/xml/allowed_media_browser_callers.xml")
        fun parse(debug: Boolean): Map<String, Set<String>> {
            val reader = XMLInputFactory.newFactory().createXMLStreamReader(xml.readText().reader())
            fun event() = when (reader.eventType) {
                XMLStreamConstants.START_ELEMENT -> XmlPullParser.START_TAG
                XMLStreamConstants.END_ELEMENT -> XmlPullParser.END_TAG
                XMLStreamConstants.CHARACTERS -> XmlPullParser.TEXT
                XMLStreamConstants.END_DOCUMENT -> XmlPullParser.END_DOCUMENT
                else -> XmlPullParser.IGNORABLE_WHITESPACE
            }
            val parser = Proxy.newProxyInstance(javaClass.classLoader, arrayOf(XmlPullParser::class.java)) { _, method, args ->
                when (method.name) {
                    "getEventType" -> event()
                    "next" -> { reader.next(); event() }
                    "getName" -> reader.localName
                    "getText" -> reader.text
                    "getAttributeValue" -> reader.getAttributeValue(null, args[1] as String)
                    else -> error(method.name)
                }
            } as XmlPullParser
            return try {
                MediaCallerPolicy.parseAllowlist(parser, debug)
            } finally {
                reader.close()
            }
        }
        val keys = parse(false)
        val debugKeys = parse(true).getValue(auto)
        assertTrue(debugKeys.containsAll(keys.getValue(auto)))
        assertTrue(debugKeys.size > 1)
        assertTrue(keys.getValue(auto) == setOf(autoReleaseKey))
        assertTrue(keys.getValue("com.google.android.wearable.app").isNotEmpty())
    }
}
