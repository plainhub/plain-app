package com.ismartcoding.plain.tests

import android.content.ComponentName
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SdkSuppress
import androidx.test.platform.app.InstrumentationRegistry
import com.ismartcoding.plain.features.ClipboardTileService
import com.ismartcoding.plain.services.QSTileService
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class QuickSettingsIconTest {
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
