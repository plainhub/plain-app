package com.ismartcoding.plain.ui.web.components

import kotlin.test.Test
import kotlin.test.assertEquals

class WebAddressBarTest {
    @Test
    fun usbAddressIsAvailableWithoutBackupLanAddresses() {
        assertEquals(
            listOf(null to "https://plain.icu/usb"),
            backupWebUrls("http", 8080, emptyList()),
        )
    }

    @Test
    fun usbAddressIsFixedAcrossBothProtocolsAndPreservesLocalAddresses() {
        val addresses = listOf("plainapp.local", "192.0.2.1")
        assertEquals(
            listOf(
                "plainapp.local" to "http://plainapp.local:8080",
                "192.0.2.1" to "http://192.0.2.1:8080",
                null to "https://plain.icu/usb",
            ),
            backupWebUrls("http", 8080, addresses),
        )
        assertEquals(
            listOf(
                "plainapp.local" to "https://plainapp.local:8443",
                "192.0.2.1" to "https://192.0.2.1:8443",
                null to "https://plain.icu/usb",
            ),
            backupWebUrls("https", 8443, addresses),
        )
    }
}
