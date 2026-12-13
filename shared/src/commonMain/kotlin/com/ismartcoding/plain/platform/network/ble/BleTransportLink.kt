package com.ismartcoding.plain.platform.network.ble

interface BleTransportLink {
    suspend fun send(channel: Int, payload: ByteArray)
    suspend fun receive(channel: Int, timeoutMs: Long): ByteArray?
    fun close()
}

interface BleL2capLink : BleTransportLink {
    val isOpen: Boolean
}
