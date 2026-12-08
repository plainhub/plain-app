package com.ismartcoding.plain.tests

import android.os.Build
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.ismartcoding.plain.platform.network.ble.BleUuids
import com.ismartcoding.plain.platform.network.ble.RustBleWire
import com.ismartcoding.plain.platform.network.ble.client.AndroidBleScanner
import com.ismartcoding.plain.platform.network.ble.client.AndroidL2capLink
import com.ismartcoding.plain.platform.network.ble.server.AndroidBleGattServer
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.json.JSONObject
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Opt in on two Bluetooth-enabled Android devices: run receiver, then client. */
@RunWith(AndroidJUnit4::class)
class BleRadioTest {
    @Test fun l2capDiscoveryOverTheRadio() = runBlocking {
        val role = InstrumentationRegistry.getArguments().getString("plainBleRole")
        assumeTrue(role == "receiver" || role == "client")
        assumeTrue(Build.VERSION.SDK_INT >= 29)
        val service = "706c6169-d284-8fff-8fff-f311a5c25e88"
        if (role == "receiver") {
            assertTrue(AndroidBleScanner.isAdvertiseReady())
            val server = AndroidBleGattServer()
            try {
                server.start(service, 1)
                delay(40_000)
            } finally {
                server.stop()
            }
        } else {
            assertTrue(AndroidBleScanner.isReadyToUse())
            val device = withTimeout(20_000) { AndroidBleScanner.scan(service).first() }
            try {
                assertTrue(device.ensureConnected())
                val link = device.openTransport()
                try {
                    assertTrue("L2CAP required; GATT fallback cannot pass", link is AndroidL2capLink)
                    val discover = RustBleWire.nearby("DISCOVER:".encodeToByteArray())
                    link.send(BleUuids.NEARBY, discover)
                    link.send(BleUuids.NEARBY, discover)
                    val first = link.receive(BleUuids.NEARBY, 10_000)
                    val second = link.receive(BleUuids.NEARBY, 10_000)
                    val firstBody = JSONObject(RustBleWire.nearbyBody(requireNotNull(first)).decodeToString())
                    val secondBody = JSONObject(RustBleWire.nearbyBody(requireNotNull(second)).decodeToString())
                    assertTrue(firstBody.getString("id").startsWith("706c6169-"))
                    assertEquals(firstBody.getString("id"), secondBody.getString("id"))
                    // GET /, zero headers, large fixture body. The BLE router returns 404 for this path.
                    val http = byteArrayOf(0, 1, '/'.code.toByte(), 0) + ByteArray(32 * 1024) { it.toByte() }
                    link.send(BleUuids.HTTP, http)
                    assertArrayEquals(byteArrayOf(0x94.toByte(), 0x01, 0), link.receive(BleUuids.HTTP, 10_000))
                } finally {
                    link.close()
                }
            } finally {
                device.disconnect()
            }
        }
    }
}
