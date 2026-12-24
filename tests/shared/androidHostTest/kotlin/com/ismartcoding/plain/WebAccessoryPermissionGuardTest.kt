package com.ismartcoding.plain

import java.io.File
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class WebAccessoryPermissionGuardTest {
    @Test
    fun launcherOnlyResumesAuthorizedAccessories() {
        val path = "shared/src/androidMain/kotlin/com/ismartcoding/plain"
        val root = generateSequence(File(System.getProperty("user.dir")!!)) { it.parentFile }
            .first { File(it, "$path/WebAccessory.kt").isFile }
        val activity = File(root, "$path/MainActivity.kt").readText()
        val accessory = File(root, "$path/WebAccessory.kt").readText()
        assertTrue(activity.contains("openWebAccessory(intent)"))
        assertTrue(accessory.contains("Intent.ACTION_MAIN"))
        assertTrue(accessory.contains("UsbManager.ACTION_USB_ACCESSORY_ATTACHED"))
        assertFalse(accessory.contains("requestPermission("), "USB authorization must originate from Android accessory attachment, not ordinary app launch")
        assertTrue(accessory.indexOf("hasPermission(accessory)") in 0 until accessory.indexOf("openAccessory(accessory)"))
    }
}
