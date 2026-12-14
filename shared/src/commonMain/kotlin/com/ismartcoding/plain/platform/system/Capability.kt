// Enum values generated from plain-core Capability; do not edit.
package com.ismartcoding.plain.platform.system

enum class Capability {
    ADB,
    BLE,
    WIFI_AWARE,
    APP_RELAUNCH,
    MEDIA_MOVE,
    MEDIA_FAVORITE,
    APP_UPDATES,
    MIRROR_AUDIO,
    MEDIA_SCAN,
    TELEPHONY,
    PACKAGES,
    SCREEN_MIRROR,
    NOTIFICATIONS,
    CLIPBOARD,
    DISK_MANAGER,
    HTTP_SERVER,
    HARDWARE_SPEAKER,
    HARDWARE_MICROPHONE,
    HARDWARE_CAMERA,
}

/**
 * Capabilities supported by this device right now; platform-specific
 * gating (e.g. Android SDK level) stays inside the actuals.
 */
expect fun getDeviceCapabilities(): List<Capability>
