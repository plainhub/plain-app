@file:OptIn(coil3.annotation.DelicateCoilApi::class, androidx.compose.ui.InternalComposeUiApi::class, kotlinx.cinterop.ExperimentalForeignApi::class)

package com.ismartcoding.plain.ui.platform.media

import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.FrameRecomposer
import androidx.compose.ui.platform.registerSkikoComposeImplementation
import androidx.compose.ui.scene.CanvasLayersComposeScene
import androidx.compose.ui.unit.IntSize
import coil3.PlatformContext
import coil3.SingletonImageLoader
import com.ismartcoding.plain.platform.files.writeBytesToPath
import com.ismartcoding.plain.platform.system.newImageLoader
import com.ismartcoding.plain.ui.media.viewer.PreviewItem
import kotlinx.coroutines.Dispatchers
import platform.CoreFoundation.CFRunLoopRunInMode
import platform.CoreFoundation.kCFRunLoopDefaultMode
import platform.Foundation.NSDate
import platform.Foundation.NSFileManager
import platform.Foundation.NSTemporaryDirectory
import platform.Foundation.NSUUID
import platform.Foundation.dateWithTimeIntervalSinceNow
import platform.Foundation.timeIntervalSinceNow
import kotlin.io.encoding.Base64
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class MediaNormalImageTest {
    @Test
    fun firstVisibleFrameAfterThumbnailHandoffIsOpaque() {
        registerSkikoComposeImplementation()
        val path = NSTemporaryDirectory() + NSUUID().UUIDString + ".png"
        val green = "iVBORw0KGgoAAAANSUhEUgAAABAAAAAQCAIAAACQkWg2AAAAFUlEQVR4nGNg+M9AGhrVMKph+GoAAJHq/wEkpOWMAAAAAElFTkSuQmCC"
        val context = PlatformContext.INSTANCE
        val previous = SingletonImageLoader.get(context)
        val loader = newImageLoader(context)
        val size = IntSize(16, 16)
        val recomposer = FrameRecomposer(Dispatchers.Main)
        val scene = CanvasLayersComposeScene(recomposer, size = size)
        try {
            assertTrue(writeBytesToPath(path, Base64.decode(green)))
            SingletonImageLoader.setUnsafe(loader)
            val item = PreviewItem(path, path).apply { intrinsicSize = size }
            var mounted = false
            scene.setContent { MediaNormalImage(model = item, onMounted = { mounted = true }) }
            var frame = 0L
            val deadline = NSDate.dateWithTimeIntervalSinceNow(5.0)
            while (!mounted && deadline.timeIntervalSinceNow > 0) {
                recomposer.performFrame(frame)
                scene.measureAndLayout()
                frame += 16_000_000L
                CFRunLoopRunInMode(kCFRunLoopDefaultMode, 0.001, false)
            }
            assertTrue(mounted)
            val bitmap = ImageBitmap(16, 16)
            scene.draw(Canvas(bitmap))
            assertEquals(Color.Green, bitmap.toPixelMap()[8, 8])
        } finally {
            scene.close()
            recomposer.close()
            SingletonImageLoader.setUnsafe(previous)
            loader.shutdown()
            NSFileManager.defaultManager.removeItemAtPath(path, null)
        }
    }
}
