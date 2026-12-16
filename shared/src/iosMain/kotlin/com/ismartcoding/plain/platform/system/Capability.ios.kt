package com.ismartcoding.plain.platform.system

import com.ismartcoding.plain.platform.network.isBluetoothSupported

actual fun getDeviceCapabilities(): List<Capability> = buildList {
    addAll(listOf(
        Capability.CLIPBOARD,
        Capability.MEDIA_MOVE,
        Capability.MEDIA_SCAN,
    ))
    if (IosPlatformRegistry.cameraHost?.available() == true) add(Capability.HARDWARE_CAMERA)
    if (isBluetoothSupported()) add(Capability.BLE)
}
