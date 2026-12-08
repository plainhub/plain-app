package com.ismartcoding.plain.tests

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.ismartcoding.plain.platform.network.ble.RustBleWire
import com.ismartcoding.plain.platform.network.ble.server.BleFragmentSession
import com.ismartcoding.plain.platform.network.ble.server.BleServerProtocol
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class BleGattFragmentTest {
    @Test
    fun eachGattReplyKeepsItsRequestIdAndIncompleteFramesDoNotDispatch() = runBlocking {
        val peer = BleFragmentSession(BleServerProtocol(), "02:00:00:00:00:01")
        val request = BleBinaryFixture.peer("fixture-peer", byteArrayOf(1))
        try {
            val first = accept(peer, BleFragmentSession.Message("http", 41, request))
            val second = accept(peer, BleFragmentSession.Message("http", 42, request))

            val firstReply = accept(peer, peer.respond(first))
            val secondReply = accept(peer, peer.respond(second))
            assertEquals(41, firstReply.id)
            assertEquals(42, secondReply.id)
            assertTrue(BleBinaryFixture.status(firstReply.payload) in 400..499)
            assertNull(peer.nearbyNotification(byteArrayOf(1)))
        } finally {
            peer.close()
        }
    }

    @Test
    fun nearbyNotificationUsesOnlyItsPeerAndChannelAndStopsAfterFailedSend() = runBlocking {
        val protocol = BleServerProtocol()
        val first = BleFragmentSession(protocol, "02:00:00:00:00:02")
        val second = BleFragmentSession(protocol, "02:00:00:00:00:03")
        val nearbyRequest = RustBleWire.nearby("DISCOVER:".encodeToByteArray())
        val notification = ByteArray(80) { it.toByte() }
        try {
            accept(first, BleFragmentSession.Message("nearby", 12, nearbyRequest))
            accept(first, BleFragmentSession.Message("http", 21, byteArrayOf(1)))
            accept(second, BleFragmentSession.Message("nearby", 23, nearbyRequest))
            val outgoing = checkNotNull(first.nearbyNotification(notification))
            assertEquals(12, outgoing.id)
            assertEquals(23, second.nearbyNotification(notification)?.id)
            assertArrayEquals(notification, RustBleWire.nearbyBody(outgoing.payload))
            var attempts = 0
            assertFalse(BleFragmentSession.send(outgoing, 20) { ++attempts < 2 })
            assertEquals(2, attempts)
        } finally {
            first.close()
            second.close()
        }
        assertNull(first.nearbyNotification(notification))
    }

    private suspend fun accept(
        peer: BleFragmentSession,
        message: BleFragmentSession.Message,
    ): BleFragmentSession.Message {
        val fragments = mutableListOf<ByteArray>()
        assertTrue(BleFragmentSession.send(message, 20) { fragments.add(it) })
        fragments.dropLast(1).forEach { assertNull(peer.assemble(message.channel, it)) }
        return checkNotNull(peer.assemble(message.channel, fragments.last()))
    }
}
