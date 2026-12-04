package com.ismartcoding.plain.ui.media.viewer.previewer

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.runtime.BroadcastFrameClock
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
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
        val item = TransformItemState()
        item.updateIntrinsicSize(Size(900f, 300f))
        item.updateIntrinsicSize(Size.Zero)
        assertEquals(Size(900f, 300f), item.intrinsicSize)
    }

    @Test
    fun squareCellFitsLandscapeAndPortraitImagesWithoutStretching() = runTest {
        val item = TransformItemState()
        val thumbnail = Rect(Offset.Zero, Size(300f, 300f))
        val transform = TransformContentState().apply { containerBounds = Rect(0f, 0f, 1080f, 2400f) }
        item.updateIntrinsicSize(Size(900f, 300f))
        assertEquals(Size(1080f, 360f), transform.prepareEnter(item, thumbnail).size)
        item.updateIntrinsicSize(Size(300f, 900f))
        assertEquals(Size(800f, 2400f), transform.prepareEnter(item, thumbnail).size)
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun squareThumbnailRevealsAndRestoresTheCropAtAUniformScale() = runTest {
        val thumbnail = Rect(Offset(24f, 72f), Size(40f, 40f))
        val progress = FastOutSlowInEasing.transform(0.5f)
        for (imageSize in listOf(Size(80f, 40f), Size(40f, 80f))) {
            val clock = BroadcastFrameClock()
            val item = TransformItemState().apply { updateIntrinsicSize(imageSize) }
            val transform = TransformContentState().apply { containerBounds = Rect(0f, 0f, 240f, 400f) }
            val fit = transform.prepareEnter(item, thumbnail)
            val revealedHeight = thumbnail.width * imageSize.height / imageSize.width
            val fitScale = fit.width / thumbnail.width

            fun frameAt(millis: Long) {
                assertTrue(clock.hasAwaiters)
                clock.sendFrame(millis * 1_000_000L)
                runCurrent()
            }

            val opening = launch(clock) { transform.enter(fit, thumbnail.width) }
            runCurrent()
            assertEquals(thumbnail, transform.bounds)
            frameAt(1_000)
            frameAt(1_160)
            assertEquals(40f + (revealedHeight - 40f) * progress, transform.displayHeight.value, 0.001f)
            assertEquals(1f + (fitScale - 1f) * progress, transform.graphicScale.value, 0.001f)
            frameAt(1_320)
            assertTrue(opening.isCompleted)
            assertEquals(fit, transform.bounds)

            val closing = launch(clock) { transform.exit(thumbnail) }
            runCurrent()
            assertEquals(fit, transform.bounds)
            frameAt(1_400)
            frameAt(1_560)
            assertEquals(revealedHeight + (40f - revealedHeight) * progress, transform.displayHeight.value, 0.001f)
            assertEquals(fitScale + (1f - fitScale) * progress, transform.graphicScale.value, 0.001f)
            frameAt(1_720)
            assertTrue(closing.isCompleted)
            assertFalse(transform.onAction)
            assertEquals(thumbnail, transform.bounds)
        }
    }
}
