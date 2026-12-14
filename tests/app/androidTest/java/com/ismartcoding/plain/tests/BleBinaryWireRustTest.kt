package com.ismartcoding.plain.tests

import com.ismartcoding.plain.platform.network.ble.BleStream
import com.ismartcoding.plain.platform.network.ble.BleTransportLink
import com.ismartcoding.plain.platform.network.ble.BleUuids
import com.ismartcoding.plain.platform.network.ble.RustBleWire
import com.ismartcoding.plain.platform.network.ble.client.BleDeviceApi
import com.ismartcoding.plain.platform.network.ble.client.BleGattClient
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import androidx.test.ext.junit.runners.AndroidJUnit4

@RunWith(AndroidJUnit4::class)
class BleBinaryWireRustTest {
    @Test fun nearbyRoundTripKeepsEveryByte() {
        val body = ByteArray(8192) { it.toByte() }
        assertArrayEquals(body, RustBleWire.nearbyBody(RustBleWire.nearby(body)))
    }

    @Test fun streamRejoinsASplitRead() {
        val nearby = RustBleWire.nearby("DISCOVER:".encodeToByteArray())
        val http = byteArrayOf(1, 2, 3, 4)
        val bytes = BleStream.encode(BleUuids.NEARBY, nearby) + BleStream.encode(BleUuids.HTTP, http)
        val decoder = BleStream.Decoder()
        try {
            assertTrue(decoder.push(bytes.copyOf(4)).isEmpty())
            val messages = decoder.push(bytes.copyOfRange(4, bytes.size))
            assertEquals(listOf(BleUuids.NEARBY, BleUuids.HTTP), messages.map { it.first })
            assertArrayEquals(nearby, messages[0].second)
            assertArrayEquals(http, messages[1].second)
        } finally {
            decoder.close()
        }
    }

    @Test fun incompleteExchangeDisconnects() = runBlocking {
        val client = object : BleGattClient {
            override val id = "fixture"
            override val name = null
            override var rssi = 0
            override val l2capLink = null
            var disconnected = false

            override fun isConnected() = !disconnected
            override suspend fun ensureConnected(retries: Int) = isConnected()
            override fun disconnect() { disconnected = true }
            override suspend fun openTransport(): BleTransportLink = object : BleTransportLink {
                override suspend fun send(channel: Int, payload: ByteArray) = Unit
                override suspend fun receive(channel: Int, timeoutMs: Long): ByteArray? = null
                override fun close() = Unit
            }
        }
        val failure = runCatching {
            BleDeviceApi(client).exchange(BleUuids.HTTP, byteArrayOf(1))
        }.exceptionOrNull()
        assertEquals("BLE response timed out", failure?.message)
        assertTrue(client.disconnected)
    }
}
