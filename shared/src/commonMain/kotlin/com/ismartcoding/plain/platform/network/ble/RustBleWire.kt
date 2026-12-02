package com.ismartcoding.plain.platform.network.ble

import com.ismartcoding.plain.platform.system.PlatformLock
import com.ismartcoding.plain.rust.native.RustBleBridge

object RustBleWire : BleWire {
    private val idLock = PlatformLock()
    private var requestId = 0

    override fun nextRequestId(): Int = idLock.withLock {
        requestId = requestId % 255 + 1
        requestId
    }

    override fun encoder(message: ByteArray, requestId: Int, valueLimit: Int): BleEncoder = RustBleEncoder(message, requestId, valueLimit)
    override fun frame(message: ByteArray, requestId: Int, sequence: Int, valueLimit: Int): ByteArray? =
        RustBleBridge.call(2, 0, requestId, sequence, valueLimit, message)
    override fun nearby(body: ByteArray): ByteArray = checkNotNull(RustBleBridge.call(0, 0, 0, 0, 0, body))
    override fun nearbyBody(message: ByteArray): ByteArray = checkNotNull(RustBleBridge.call(1, 0, 0, 0, 0, message))
    override fun assembler(): BleAssembler = RustBleAssembler()
}
