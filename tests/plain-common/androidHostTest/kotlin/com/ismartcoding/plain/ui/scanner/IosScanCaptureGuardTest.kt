package com.ismartcoding.plain.ui.scanner

import java.io.File
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class IosScanCaptureGuardTest {
    @Test
    fun cameraStartupCannotRaceSessionConfigurationOrDisposal() {
        val relative = "src/iosMain/kotlin/com/ismartcoding/plain/ui/scanner/Scan.ios.kt"
        val source = listOf(File(relative), File("plain-common/$relative"))
            .first { it.isFile }.readText()
        val camera = source.substringBefore("internal class CameraPreviewContainerView")
        assertFalse(camera.contains("withContext(Dispatchers.Default)"),
            "Independent workers let startRunning race an open AVFoundation configuration")
        assertTrue(camera.contains("""dispatch_queue_create("com.ismartcoding.plain.scan-capture", null)"""))
        val update = camera.substringAfter("fun setDetecting(").substringBefore("fun close()")
        assertTrue(update.indexOf("dispatch_async(scanCaptureQueue)") in 0 until update.indexOf("configure()"))
        assertTrue(update.indexOf("configure()") in 0 until update.indexOf("session.startRunning()"))
        val configuration = camera.substringAfter("private fun configure()")
        assertTrue(configuration.contains(Regex("""finally\s*\{\s*session\.commitConfiguration\(\)""")))
        val close = camera.substringAfter("fun close()").substringBefore("private fun configure()")
        assertTrue(close.indexOf("dispatch_async(scanCaptureQueue)") in 0 until close.indexOf("session.stopRunning()"))
    }
}
