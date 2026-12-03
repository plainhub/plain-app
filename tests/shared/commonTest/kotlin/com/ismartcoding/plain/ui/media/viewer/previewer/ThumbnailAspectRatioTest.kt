package com.ismartcoding.plain.ui.media.viewer.previewer

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.runtime.BroadcastFrameClock
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.unit.IntSize
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ThumbnailAspectRatioTest {
    @Test
    fun unknownMetadataDoesNotReplaceTheKnownThumbnailAspectRatio() = runTest {
        val item = TransformItemState(scope = backgroundScope)
        item.updateIntrinsicSize(Size(900f, 300f))
        item.updateIntrinsicSize(Size.Zero)
        assertEquals(Size(900f, 300f), item.intrinsicSize)
    }

    @Test
    fun squareCellFitsLandscapeAndPortraitImagesWithoutStretching() = runTest {
        val item = TransformItemState(scope = backgroundScope, blockSize = IntSize(300, 300))
        val transform = TransformContentState(scope = backgroundScope)
        transform.itemState = item
        transform.containerSize = IntSize(1080, 2400)
        item.updateIntrinsicSize(Size(900f, 300f))
        assertEquals(Size(300f, 100f), transform.displayRatioSize)
        assertEquals(Size(1080f, 360f), transform.fitSize)
        item.updateIntrinsicSize(Size(300f, 900f))
        assertEquals(Size(300f, 900f), transform.displayRatioSize)
        assertEquals(Size(800f, 2400f), transform.fitSize)
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun squareThumbnailRevealsAndRestoresTheCropAtAUniformScale() = runTest {
        val animation = tween<Float>(durationMillis = 100, easing = LinearEasing)
        val origin = Offset(24f, 72f)
        val square = IntSize(40, 40)
        for (imageSize in listOf(Size(80f, 40f), Size(40f, 80f))) {
            val clock = BroadcastFrameClock()
            val scope = CoroutineScope(backgroundScope.coroutineContext + clock)
            val item = TransformItemState(scope = scope, blockPosition = origin, blockSize = square, intrinsicSize = imageSize)
            val transform = TransformContentState(scope = scope).apply { containerSize = IntSize(240, 400) }
            val revealedHeight = square.width * imageSize.height / imageSize.width

            fun frameAt(millis: Long) {
                assertTrue(clock.hasAwaiters)
                clock.sendFrame(millis * 1_000_000L)
                runCurrent()
            }

            val opening = launch { transform.enterTransform(item, animation) }
            runCurrent()
            assertEquals(Size(40f, 40f), transform.realSize)
            assertEquals(origin, Offset(transform.offsetX.value, transform.offsetY.value))
            frameAt(1_000)
            frameAt(1_050)
            val halfwayScale = (1f + transform.fitScale) / 2
            assertEquals((40f + revealedHeight) / 2, transform.displayHeight.value)
            assertEquals(halfwayScale, transform.graphicScaleX.value)
            assertEquals(halfwayScale, transform.graphicScaleY.value)
            frameAt(1_100)
            assertTrue(opening.isCompleted)
            val openedSize = transform.realSize
            assertEquals(imageSize.width / imageSize.height, openedSize.width / openedSize.height)

            val closing = launch { transform.exitTransform(animation) }
            runCurrent()
            assertEquals(openedSize, transform.realSize)
            frameAt(1_200)
            frameAt(1_250)
            assertEquals((40f + revealedHeight) / 2, transform.displayHeight.value)
            assertEquals(halfwayScale, transform.graphicScaleX.value)
            assertEquals(halfwayScale, transform.graphicScaleY.value)
            frameAt(1_300)
            assertTrue(closing.isCompleted)
            assertFalse(transform.onAction)
            assertEquals(Size(40f, 40f), transform.realSize)
            assertEquals(origin, Offset(transform.offsetX.value, transform.offsetY.value))
        }
    }
}
