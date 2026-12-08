package com.ismartcoding.plain.platform.network.ble.server

class BleServerProtocol {
    private val handlers = listOf(NearbyServiceHandler(), HttpServiceHandler()).associateBy { it.channel }

    suspend fun handle(mac: String, channel: String, payload: ByteArray): ByteArray {
        val handler = checkNotNull(handlers[channel]) { "Unknown BLE channel" }
        return handler.handleRequest(payload, mac)
    }
}
