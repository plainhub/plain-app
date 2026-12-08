package com.ismartcoding.plain.tests

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.ismartcoding.plain.platform.network.ble.BleStream
import com.ismartcoding.plain.platform.network.ble.BleUuids
import com.ismartcoding.plain.platform.network.ble.RustBleWire
import com.ismartcoding.plain.platform.network.ble.server.BleServerProtocol
import com.ismartcoding.plain.platform.network.ble.server.BleServerSession
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class BleGattResponseTest {
    @Test
    fun httpExchangeReturnsPeerGraphqlResponse() = runBlocking {
        val session = BleServerSession(BleServerProtocol(), "02:00:00:00:00:01")
        val request = BleBinaryFixture.peer("fixture-peer", byteArrayOf(1))
        val decoder = BleStream.Decoder()
        try {
            val replies = session.push(BleStream.encode(BleUuids.HTTP, request))
            val payload = decoder.push(replies.single()).single().second
            assertTrue(BleBinaryFixture.status(payload) in 400..499)
        } finally {
            decoder.close()
            session.close()
        }
    }

    @Test
    fun droppedPartialFrameIsNotDeliveredToTheNextSession() = runBlocking {
        val protocol = BleServerProtocol()
        val request = RustBleWire.nearby("DISCOVER:".encodeToByteArray())
        val frame = BleStream.encode(BleUuids.NEARBY, request)
        val first = BleServerSession(protocol, "02:00:00:00:00:02")
        try {
            assertTrue(first.push(frame.copyOf(3)).isEmpty())
        } finally {
            first.close()
        }
        val second = BleServerSession(protocol, "02:00:00:00:00:02")
        try {
            assertEquals(1, second.push(frame).size)
        } finally {
            second.close()
        }
    }
}
