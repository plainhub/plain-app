package com.ismartcoding.plain.platform.network.ble

import com.ismartcoding.plain.rust.native.RustBleBridge

object RustBleWire {
    fun nearby(body: ByteArray): ByteArray = checkNotNull(RustBleBridge.call(0, body))
    fun nearbyBody(message: ByteArray): ByteArray = checkNotNull(RustBleBridge.call(1, message))
}
