package com.ismartcoding.plain.platform.network.ble.client

import com.ismartcoding.plain.platform.network.ble.BleTransportLink
import kotlinx.coroutines.CancellationException

class BleDeviceApi(val device: BleGattClient) {
    val id = device.id
    val name: String get() = device.name ?: "unknown"
    fun isConnected(): Boolean = device.isConnected()
    fun disconnect() = device.disconnect()
    suspend fun ensureConnected(retries: Int = 3): Boolean = device.ensureConnected(retries)

    suspend fun exchange(channel: Int, message: ByteArray, timeoutMs: Long = 120_000): ByteArray {
        var link: BleTransportLink? = null
        var complete = false
        try {
            check(device.ensureConnected()) { "BLE connect failed" }
            link = device.openTransport()
            link.send(channel, message)
            val response = checkNotNull(link.receive(channel, timeoutMs)) { "BLE response timed out" }
            complete = true
            return response
        } catch (canceled: CancellationException) {
            throw canceled
        } finally {
            link?.close()
            if (!complete) device.disconnect()
        }
    }
}
