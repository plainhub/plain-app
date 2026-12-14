package com.ismartcoding.plain.platform.network.ble.client

import com.ismartcoding.plain.platform.network.ble.BleL2capLink
import com.ismartcoding.plain.platform.network.ble.BleTransportLink
import com.ismartcoding.plain.platform.network.ble.BleUuids
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class BleDeviceApiTest {
    private class Client : BleGattClient {
        override val id = "peer"
        override val name = null
        override var rssi = 0
        override var l2capLink: BleL2capLink? = null
        var opens = 0
        var closes = 0
        var disconnects = 0
        var timeout = false

        override fun isConnected() = true
        override suspend fun ensureConnected(retries: Int) = true
        override fun disconnect() {
            l2capLink?.close()
            l2capLink = null
            disconnects++
        }
        override suspend fun openTransport(): BleTransportLink {
            opens++
            return object : BleL2capLink {
                override var isOpen = true
                lateinit var bytes: ByteArray
                override suspend fun send(channel: Int, payload: ByteArray) { bytes = payload }
                override suspend fun receive(channel: Int, timeoutMs: Long) = if (timeout) null else bytes
                override fun close() {
                    isOpen = false
                    closes++
                }
            }.also { l2capLink = it }
        }
    }

    @Test
    fun consecutiveFileRangesShareOneChannelUntilDisconnect() = runTest {
        val peer = Client()
        repeat(12) { index ->
            val bytes = ByteArray(if (index == 11) 2870 else 8192) { (it + index).toByte() }
            assertContentEquals(bytes, BleDeviceApi(peer).exchange(BleUuids.HTTP, bytes))
        }
        assertEquals(1, peer.opens)
        assertEquals(0, peer.closes)
        peer.disconnect()
        assertEquals(1, peer.closes)
    }

    @Test
    fun nearbyRequestsStillCloseTheirOwnChannel() = runTest {
        val peer = Client()
        BleDeviceApi(peer).exchange(BleUuids.NEARBY, byteArrayOf(1))
        assertEquals(1, peer.closes)
        BleDeviceApi(peer).exchange(BleUuids.HTTP, byteArrayOf(2))
        assertEquals(2, peer.opens)
    }

    @Test
    fun failedReadReleasesTheChannelBeforeNextRequest() = runTest {
        val peer = Client()
        val api = BleDeviceApi(peer)
        peer.timeout = true
        assertFailsWith<IllegalStateException> { api.exchange(BleUuids.HTTP, byteArrayOf(1)) }
        assertEquals(1, peer.disconnects)
        assertEquals(1, peer.closes)
        peer.timeout = false
        api.exchange(BleUuids.HTTP, byteArrayOf(2))
        assertEquals(2, peer.opens)
    }
}
