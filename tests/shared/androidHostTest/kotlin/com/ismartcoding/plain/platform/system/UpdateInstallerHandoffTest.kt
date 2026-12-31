package com.ismartcoding.plain.platform.system

import java.io.File
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class UpdateInstallerHandoffTest {
    @Test
    fun openingTheInstallerDoesNotTerminateTheApp() {
        val relative = "shared/src/androidMain/kotlin/com/ismartcoding/plain/platform/system/AppInitialization.android.kt"
        val source = generateSequence(File(requireNotNull(System.getProperty("user.dir")))) { it.parentFile }
            .map { File(it, relative) }.first { it.isFile }.readText()
        val handoff = source.substringAfter("MainViewModel.installAppUpdate =").substringBefore("MainViewModel.addMediaShortcut =")
        assertTrue(handoff.contains("PackageHelper.install(appContext, File(path))"))
        assertFalse(handoff.contains("exitProcess("), "The Android installer owns process termination after a successful update.")
    }
}
