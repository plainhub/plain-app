@file:OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)

package com.ismartcoding.plain.ui.media

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.use
import com.ismartcoding.plain.ui.media.viewer.RawGesture
import com.ismartcoding.plain.ui.media.viewer.video.VideoState
import com.ismartcoding.plain.ui.media.viewer.video.videoGestures
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlin.test.*

class VideoGestureTest {
    @Test
    fun onlyAnUninterruptedHoldBoostsVideo() = runTest {
        val video = VideoState()
        var taps = 0
        var holds = 0
        var timeout = 0L
        var consumeRelease = false
        val gesture = RawGesture(onTap = { taps++ }, onLongPress = { holds++ })
        ImageComposeScene(240, 240, coroutineContext = UnconfinedTestDispatcher(testScheduler)) {
            timeout = LocalViewConfiguration.current.longPressTimeoutMillis
            Box(Modifier.fillMaxSize().videoGestures(true, true, video, gesture).pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent()
                        if (consumeRelease && event.type == PointerEventType.Release) {
                            event.changes.forEach { it.consume() }
                        }
                    }
                }
            })
        }.use { scene ->
            scene.render(0L).close()
            fun touch(type: PointerEventType, x: Float = 80f) {
                scene.sendPointerEvent(type, Offset(x, 80f), timeMillis = testScheduler.currentTime + 1, type = PointerType.Touch)
            }
            touch(PointerEventType.Press)
            touch(PointerEventType.Release)
            assertEquals(1, taps)
            assertFalse(video.isSpeedBoostActive)

            consumeRelease = true
            touch(PointerEventType.Press)
            touch(PointerEventType.Release)
            assertEquals(0, holds)
            assertFalse(video.isSpeedBoostActive)

            consumeRelease = false
            touch(PointerEventType.Press)
            touch(PointerEventType.Move, 180f)
            testScheduler.advanceTimeBy(timeout + 10)
            assertFalse(video.isSpeedBoostActive)
            touch(PointerEventType.Release, 180f)

            touch(PointerEventType.Press)
            testScheduler.advanceTimeBy(timeout - 1)
            assertFalse(video.isSpeedBoostActive)
            testScheduler.advanceTimeBy(10)
            assertTrue(video.isSpeedBoostActive)
            touch(PointerEventType.Release)
            assertFalse(video.isSpeedBoostActive)
            assertEquals(1, holds)
            assertEquals(1, taps)
        }
    }
}
