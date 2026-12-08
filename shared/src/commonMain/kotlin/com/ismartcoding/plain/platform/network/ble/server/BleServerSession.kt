package com.ismartcoding.plain.platform.network.ble.server

import com.ismartcoding.plain.platform.network.ble.BleStream
import com.ismartcoding.plain.platform.network.ble.BleUuids
import com.ismartcoding.plain.platform.network.ble.RustBleWire
import kotlinx.atomicfu.atomic

class BleServerSession(
    private val protocol: BleServerProtocol,
    val address: String,
) {
    private val decoder = BleStream.Decoder()
    private val ready = atomic(false)

    suspend fun push(bytes: ByteArray): List<ByteArray> {
        val messages = decoder.push(bytes)
        return messages.map { (channel, payload) ->
            if (channel == BleUuids.NEARBY) ready.value = true
            BleStream.encode(channel, protocol.handle(address, BleStream.name(channel), payload))
        }
    }

    fun close() = decoder.close()

    fun nearbyNotification(body: ByteArray): ByteArray? {
        if (!ready.value) return null
        return BleStream.encode(BleUuids.NEARBY, RustBleWire.nearby(body))
    }
}
