package com.ismartcoding.plain.rust.host

import kotlin.test.Test
import kotlin.test.assertEquals

class HardwareCameraOrientationTest {
    @Test
    fun camera2UsesSensorMountAndOppositeDeviceRotationForFrontLens() {
        val back = CameraLens("back", 90, false)
        val front = CameraLens("front", 270, true)
        val angles = listOf(0, 90, 180, 270, 0)
        assertEquals(listOf(90, 180, 270, 0, 90), angles.map(back::jpegOrientation))
        assertEquals(listOf(270, 180, 90, 0, 270), angles.map(front::jpegOrientation))
        assertEquals(90, CameraLens("front", 0, true).jpegOrientation(270))
    }
}
