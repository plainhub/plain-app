package com.ismartcoding.plain.platform.network.ble.client

import com.ismartcoding.plain.platform.network.ble.BleL2capLink
import com.ismartcoding.plain.platform.network.ble.BleTransportLink
import com.ismartcoding.plain.platform.network.ble.BleUuids

class BleDeviceApi(val device: BleGattClient) {
    val id = device.id
    val name: String get() = device.name ?: "unknown"
    fun isConnected(): Boolean = device.isConnected()
    fun disconnect() = device.disconnect()
    suspend fun ensureConnected(retries: Int = 3): Boolean = device.ensureConnected(retries)

    suspend fun exchange(channel: Int, message: ByteArray, timeoutMs: Long = 120_000, transport: BleTransportLink? = null): ByteArray {
        var link: BleTransportLink? = null
        var complete = false
        try {
            check(device.ensureConnected()) { "BLE connect failed" }
            link = transport ?: device.l2capLink?.takeIf { channel == BleUuids.HTTP && it.isOpen } ?: device.openTransport()
            link.send(channel, message)
            val response = checkNotNull(link.receive(channel, timeoutMs)) { "BLE response timed out" }
            complete = true
            return response
        } finally {
            if (channel != BleUuids.HTTP || link !is BleL2capLink) link?.close()
            if (!complete) device.disconnect()
        }
    }
}
