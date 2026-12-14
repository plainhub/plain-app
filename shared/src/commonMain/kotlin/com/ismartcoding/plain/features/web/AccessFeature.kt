package com.ismartcoding.plain.features.web

import kotlinx.serialization.Serializable

@Serializable
enum class AccessFeature {
    IMAGES,
    VIDEOS,
    AUDIO,
    DOCS,
    FILES,
    CONTACTS,
    SMS,
    CALLS,
    CALL_PHONE,
    PHONE_NUMBER,
    APPS,
    NOTIFICATIONS,
    CLIPBOARD,
    ADB,
    HARDWARE_SPEAKER,
    HARDWARE_MICROPHONE,
    HARDWARE_CAMERA;

    companion object {
        val hardware = listOf(HARDWARE_SPEAKER, HARDWARE_MICROPHONE, HARDWARE_CAMERA)
    }
}
