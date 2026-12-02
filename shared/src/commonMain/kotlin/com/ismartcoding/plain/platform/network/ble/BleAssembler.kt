package com.ismartcoding.plain.platform.network.ble

interface BleAssembler : AutoCloseable {
    val requestId: Int
    fun push(frame: ByteArray): ByteArray?
}
