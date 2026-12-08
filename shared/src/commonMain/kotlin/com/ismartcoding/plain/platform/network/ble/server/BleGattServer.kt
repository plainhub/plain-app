package com.ismartcoding.plain.platform.network.ble.server

interface BleGattServer {
    fun start(serviceUuid: String, revision: Long)
    fun stop()
    fun sendNearby(mac: String, body: ByteArray): Boolean
}
