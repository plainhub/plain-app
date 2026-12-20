package com.ismartcoding.plain.tests

import android.content.ComponentName
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.os.ParcelFileDescriptor
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SdkSuppress
import androidx.test.platform.app.InstrumentationRegistry
import com.ismartcoding.plain.features.ClipboardFloatingActivity
import com.ismartcoding.plain.features.ClipboardTileService
import com.ismartcoding.plain.services.QSTileService
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class QuickSettingsIconTest {
    @SdkSuppress(minSdkVersion = 34)
    @Test
    fun clipboardTileOpensCaptureActivity() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val tile = ComponentName(instrumentation.targetContext, ClipboardTileService::class.java).flattenToString()
        fun shell(command: String): String =
            ParcelFileDescriptor.AutoCloseInputStream(instrumentation.uiAutomation.executeShellCommand(command))
                .bufferedReader().use { it.readText().trim() }

        val installed = "custom($tile)" in shell("settings get secure sysui_qs_tiles").split(',')
        val monitor = instrumentation.addMonitor(ClipboardFloatingActivity::class.java.name, null, false)
        try {
            if (!installed) shell("cmd statusbar add-tile $tile")
            shell("cmd statusbar expand-settings")
            instrumentation.uiAutomation.waitForIdle(500, 5000)
            shell("cmd statusbar click-tile $tile")
            val activity = requireNotNull(instrumentation.waitForMonitorWithTimeout(monitor, 10000))
            assertTrue(activity.intent.getBooleanExtra("SHOW_TOAST", false))
        } finally {
            instrumentation.removeMonitor(monitor)
            shell("cmd statusbar collapse")
            if (!installed) shell("cmd statusbar remove-tile $tile")
        }
    }

    @SdkSuppress(minSdkVersion = 33)
    @Test
    fun tileIconsKeepTheDotWhenTinted() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        for (service in listOf(ClipboardTileService::class.java, QSTileService::class.java)) {
            val info = context.packageManager.getServiceInfo(
                ComponentName(context, service),
                PackageManager.ComponentInfoFlags.of(0),
            )
            val icon = requireNotNull(info.loadIcon(context.packageManager)).mutate()
            val bitmap = Bitmap.createBitmap(240, 240, Bitmap.Config.ARGB_8888)
            icon.setTint(Color.MAGENTA)
            icon.setBounds(0, 0, bitmap.width, bitmap.height)
            icon.draw(Canvas(bitmap))

            assertEquals(service.simpleName, 0, Color.alpha(bitmap.getPixel(121, 104)))
            assertTrue(service.simpleName, Color.alpha(bitmap.getPixel(84, 104)) > 240)
        }
    }
}
