package com.ismartcoding.plain.platform.network.ble

interface BleWire {
    fun nextRequestId(): Int
    fun encoder(message: ByteArray, requestId: Int, valueLimit: Int): BleEncoder
    fun frame(message: ByteArray, requestId: Int, sequence: Int, valueLimit: Int): ByteArray?
    fun nearby(body: ByteArray): ByteArray
    fun nearbyBody(message: ByteArray): ByteArray
    fun assembler(): BleAssembler
}
