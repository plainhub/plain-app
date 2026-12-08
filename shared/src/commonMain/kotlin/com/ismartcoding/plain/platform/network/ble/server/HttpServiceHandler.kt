package com.ismartcoding.plain.platform.network.ble.server

import com.ismartcoding.plain.rust.native.RustNativeApi

class HttpServiceHandler : BleServiceHandler {
    override val channel = "http"

    override suspend fun handleRequest(message: ByteArray, clientMac: String): ByteArray =
        RustNativeApi.bleIncoming(clientMac, channel, message)
}
