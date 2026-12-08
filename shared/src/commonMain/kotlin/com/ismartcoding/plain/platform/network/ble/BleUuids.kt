// GENERATED from plain-rs protocols/ble UUID constants. Do not edit by hand.
// Regenerate: cargo run -p plain-rs --no-default-features --features ble --example ble_uuids
package com.ismartcoding.plain.platform.network.ble

object BleUuids {
    const val DISCOVERY_UUID = "706c6169-0000-8000-8000-000000000000"
    const val DISCOVERY_UUID_MASK = "ffffffff-0000-f000-c000-000000000000"
    const val PSM_CHAR_UUID = "d8d5c4a0-8f0a-4e7d-b9e1-706c70616915"
    const val NEARBY_CHAR_UUID = "d8d5c4a0-8f0a-4e7d-b9e1-706c70616911"
    const val HTTP_CHAR_UUID = "d8d5c4a0-8f0a-4e7d-b9e1-706c70616913"
    const val CCC_DESCRIPTOR_UUID = "00002902-0000-1000-8000-00805f9b34fb"
    const val NEARBY = 1
    const val HTTP = 2

    fun charUuid(channel: Int): String = when (channel) {
        NEARBY -> NEARBY_CHAR_UUID
        HTTP -> HTTP_CHAR_UUID
        else -> throw IllegalArgumentException("Invalid BLE channel")
    }

    fun channelName(charUuid: String): String? = when (charUuid.lowercase()) {
        NEARBY_CHAR_UUID -> "nearby"
        HTTP_CHAR_UUID -> "http"
        else -> null
    }
}
