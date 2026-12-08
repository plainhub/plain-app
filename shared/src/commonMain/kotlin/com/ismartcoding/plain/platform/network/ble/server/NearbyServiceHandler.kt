package com.ismartcoding.plain.platform.network.ble.server

import com.ismartcoding.plain.rust.native.RustNativeApi

class NearbyServiceHandler : BleServiceHandler {
    override val channel = "nearby"

    override suspend fun handleRequest(message: ByteArray, clientMac: String): ByteArray =
        RustNativeApi.bleIncoming(clientMac, channel, message)
}
