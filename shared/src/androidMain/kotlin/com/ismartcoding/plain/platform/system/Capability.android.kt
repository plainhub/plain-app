package com.ismartcoding.plain.platform.system

import android.os.Build
import android.content.pm.PackageManager
import com.ismartcoding.plain.appContext
import com.ismartcoding.plain.buildChannel
import com.ismartcoding.plain.platform.system.AppChannelType
import com.ismartcoding.plain.platform.network.isBluetoothSupported
import com.ismartcoding.plain.platform.network.isWifiAwareSupported

actual fun getDeviceCapabilities(): List<Capability> = Capability.entries.filter { capability ->
    when (capability) {
        Capability.HARDWARE_MICROPHONE -> appContext.packageManager.hasSystemFeature(PackageManager.FEATURE_MICROPHONE)
        Capability.HARDWARE_CAMERA -> appContext.packageManager.hasSystemFeature(PackageManager.FEATURE_CAMERA_ANY)
        Capability.ADB -> true
        Capability.BLE -> isBluetoothSupported()
        Capability.WIFI_AWARE -> isWifiAwareSupported
        Capability.MEDIA_SCAN, Capability.DISK_MANAGER, Capability.HTTP_SERVER -> false
        Capability.MEDIA_FAVORITE -> Build.VERSION.SDK_INT >= Build.VERSION_CODES.R
        Capability.MEDIA_MOVE, Capability.MIRROR_AUDIO -> Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q
        Capability.PACKAGES, Capability.NOTIFICATIONS -> buildChannel != AppChannelType.GOOGLE.name
        Capability.APP_UPDATES -> buildChannel == AppChannelType.GITHUB.name
        Capability.APP_RELAUNCH,
        Capability.TELEPHONY,
        Capability.SCREEN_MIRROR,
        Capability.HARDWARE_SPEAKER,
        Capability.CLIPBOARD -> true
    }
}
