package com.ismartcoding.plain.platform.network.ble.server

interface BleServiceHandler {
    val channel: String
    suspend fun handleRequest(message: ByteArray, clientMac: String): ByteArray
}
