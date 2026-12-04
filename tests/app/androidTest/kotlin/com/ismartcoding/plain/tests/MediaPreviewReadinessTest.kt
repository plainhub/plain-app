package com.ismartcoding.plain.tests

import android.graphics.Bitmap
import android.graphics.Color
import androidx.activity.compose.setContent
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.compose.ui.unit.IntSize
import coil3.ImageLoader
import coil3.SingletonImageLoader
import coil3.asImage
import coil3.intercept.Interceptor
import coil3.request.SuccessResult
import com.ismartcoding.plain.MainActivity
import com.ismartcoding.plain.ui.media.viewer.PreviewItem
import com.ismartcoding.plain.ui.platform.media.MediaNormalImage
import kotlinx.coroutines.CompletableDeferred
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

@RunWith(AndroidJUnit4::class)
class MediaPreviewReadinessTest {
    @Test
    fun localImageDoesNotSignalHandoffWhileItsPixelsAreStillLoading() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val originalLoader = SingletonImageLoader.get(context)
        val path = "fixture:///preview-readiness.png"
        val bitmap = Bitmap.createBitmap(64, 48, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.GREEN) }
        val decoding = CountDownLatch(1)
        val pixels = CompletableDeferred<Unit>()
        val mounted = CountDownLatch(1)
        val loader = ImageLoader.Builder(context).components {
            add(Interceptor { chain ->
                if (chain.request.data != path) return@Interceptor chain.proceed()
                decoding.countDown()
                pixels.await()
                SuccessResult(bitmap.asImage(), chain.request)
            })
        }.build()

        try {
            SingletonImageLoader.setUnsafe(loader)
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                val item = PreviewItem(id = path, path = path).apply { intrinsicSize = IntSize(64, 48) }
                scenario.onActivity { activity ->
                    activity.setContent { MediaNormalImage(model = item, onMounted = { mounted.countDown() }) }
                }
                assertTrue("The fullscreen image request reached the decoder", decoding.await(10, TimeUnit.SECONDS))
                assertFalse("The thumbnail was released before the fullscreen image was ready", mounted.await(1, TimeUnit.SECONDS))
                pixels.complete(Unit)
                assertTrue("The loaded image takes over from the thumbnail", mounted.await(5, TimeUnit.SECONDS))
            }
        } finally {
            pixels.cancel()
            SingletonImageLoader.setUnsafe(originalLoader)
            loader.shutdown()
            bitmap.recycle()
        }
    }
}
