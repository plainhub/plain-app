package com.ismartcoding.plain.tests

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.ismartcoding.plain.platform.network.ble.BleService
import com.ismartcoding.plain.platform.network.ble.BleServices
import com.ismartcoding.plain.platform.network.ble.RustBleWire
import com.ismartcoding.plain.platform.network.ble.client.BleDeviceApi
import com.ismartcoding.plain.platform.network.ble.client.BleGattClient
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class BleBinaryWireRustTest {
    @Test fun binaryJniKeepsEveryByteAcrossBothMtuSizes() {
        val body = ByteArray(8192) { it.toByte() }
        val message = RustBleWire.nearby(body)
        for (limit in listOf(20, 512)) {
            val assembly = RustBleWire.assembler()
            try {
                val id = RustBleWire.nextRequestId()
                val encoder = RustBleWire.encoder(message, id, limit)
                var received: ByteArray? = null
                try {
                    while (true) {
                        val frame = encoder.next() ?: break
                        assertTrue(frame.size <= limit)
                        assembly.push(frame)?.let { received = it }
                    }
                } finally { encoder.close() }
                assertEquals(id, assembly.requestId)
                assertArrayEquals(body, RustBleWire.nearbyBody(checkNotNull(received)))
            } finally { assembly.close() }
        }
    }
    @Test fun idsWrapWithoutZeroAndJniWritesPackedHeader() {
        val ids = List(256) { RustBleWire.nextRequestId() }
        assertEquals(255, ids.take(255).toSet().size)
        assertTrue(ids.all { it in 1..255 })
        assertEquals(ids.first(), ids.last())
        val message = RustBleWire.nearby("DISCOVER:".encodeToByteArray())
        val frame = checkNotNull(RustBleWire.frame(message, 255, 0, 20))
        assertArrayEquals(byteArrayOf(0x13, -1, 0), frame.copyOfRange(0, 3))
        assertEquals(14, frame.size)
    }

    @Test fun incompleteExchangeDisconnectsBeforeIdCanBeReused() = runBlocking {
        val client = object : BleGattClient {
            override val id = "fixture"
            override val name = null
            override var rssi = 0
            override val maximumWriteValueLength = 20
            var disconnected = false

            override fun isConnected() = !disconnected
            override suspend fun ensureConnected(retries: Int) = isConnected()
            override fun disconnect() { disconnected = true }
            override suspend fun writeCharacteristic(service: BleService, value: ByteArray) = true
            override suspend fun readCharacteristic(service: BleService): ByteArray? = null
            override suspend fun setNotification(service: BleService, enable: Boolean) = true
            override suspend fun waitForNotification(service: BleService, timeoutMs: Long): ByteArray? = null
        }
        val failure = runCatching {
            BleDeviceApi(client, RustBleWire).requestAsync(BleServices.http, RustBleWire.nearby(byteArrayOf(1)))
        }.exceptionOrNull()
        assertEquals("BLE notification timed out", failure?.message)
        assertTrue(client.disconnected)
    }
    @Test fun nativeCodecRejectsOutOfOrderAndReleasedHandle() {
        val assembly = RustBleWire.assembler()
        val data = RustBleWire.nearby(ByteArray(40))
        try {
            assembly.push(checkNotNull(RustBleWire.frame(data, 7, 0, 20)))
            try { assembly.push(checkNotNull(RustBleWire.frame(data, 7, 2, 20))); fail("Skipped fragment accepted") }
            catch (_: IllegalStateException) { }
        } finally { assembly.close() }
        try { assembly.push(ByteArray(0)); fail("Released handle accepted") }
        catch (_: IllegalStateException) { }
    }
}
