package com.ismartcoding.plain.ui.media.viewer.previewer

import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.foundation.pager.PagerState
import androidx.compose.runtime.MonotonicFrameClock
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.unit.IntSize
import com.ismartcoding.plain.ui.media.MediaPreviewData
import com.ismartcoding.plain.ui.media.viewer.PreviewItem
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class MediaPreviewerStateTest {
    @BeforeTest
    fun setUp() = Dispatchers.setMain(StandardTestDispatcher())

    @AfterTest
    fun tearDown() = Dispatchers.resetMain()

    @Test
    fun openingStartsOnTheTappedPageBeforeThePagerIsLaidOut() = runTest {
        val state = MediaPreviewerState(scope = this, pagerState = PagerState { 3 })
        val thumbnail = TransformItemState()
        state.updateTransformItem("fixture", thumbnail, Rect(140f, 120f, 260f, 240f))

        val opening = launch { state.openTransform(index = 1, itemState = thumbnail) }
        try {
            runCurrent()

            assertTrue(state.animateContainerVisibleState.targetState)
            assertEquals(1, state.pagerState.currentPage, "The first layout must attach the tapped page's viewer")
        } finally {
            opening.cancel()
        }
    }

    @Test
    fun closeDoesNotAnimateTowardAnUnpositionedThumbnail() = runTest {
        val originalItems = MediaPreviewData.items
        MediaPreviewData.items = listOf(PreviewItem("fixture"))
        try {
            val state = MediaPreviewerState(scope = this, pagerState = PagerState { 1 })
            state.viewerContainerState = ViewerContainerState(scope = this).apply {
                transformState.containerBounds = Rect(12f, 24f, 412f, 824f)
                viewerState.defaultSize = IntSize(400, 240)
                viewerState.mountedFlow.value = true
            }
            state.phase = PreviewerPhase.Open
            state.animateContainerVisibleState = MutableTransitionState(true)
            state.updateTransformItem("fixture", TransformItemState(), Rect.Zero)

            val close = launch { state.closeTransform() }
            runCurrent()
            assertTrue(close.isCompleted, "Closing without a laid-out thumbnail must exit without a bounds transform")
            assertFalse(state.animateContainerVisibleState.targetState)
        } finally {
            MediaPreviewData.items = originalItems
        }
    }

    @Test
    fun draggedImageReturnsToTheLatestLaidOutThumbnail() = runTest {
        val originalItems = MediaPreviewData.items
        MediaPreviewData.items = listOf(PreviewItem("fixture"))
        try {
            lateinit var container: ViewerContainerState
            var firstFrame: Rect? = null
            val frameClock = object : MonotonicFrameClock {
                private var time = 0L
                override suspend fun <R> withFrameNanos(onFrame: (Long) -> R): R {
                    if (firstFrame == null) firstFrame = container.transformState.bounds
                    time += 16_000_000L
                    return onFrame(time)
                }
            }

            val compositionScope = CoroutineScope(coroutineContext + frameClock)
            val state = MediaPreviewerState(scope = compositionScope, pagerState = PagerState { 1 })
            container = ViewerContainerState(scope = compositionScope).apply {
                transformState.containerBounds = Rect(12f, 24f, 412f, 824f)
                viewerState.defaultSize = IntSize(400, 240)
                viewerState.offsetX.snapTo(15f)
                viewerState.offsetY.snapTo(-20f)
                viewerState.mountedFlow.value = true
                offsetX.snapTo(30f)
                offsetY.snapTo(90f)
                scale.snapTo(0.75f)
            }
            state.viewerContainerState = container
            state.phase = PreviewerPhase.Open
            state.animateContainerVisibleState = MutableTransitionState(true)

            val oldThumbnail = TransformItemState()
            val thumbnail = TransformItemState()
            state.updateTransformItem("fixture", oldThumbnail, Rect(20f, 80f, 120f, 180f))
            state.updateTransformItem("fixture", thumbnail, Rect(220f, 360f, 320f, 460f))
            state.updateTransformItem("fixture", oldThumbnail, null)

            state.closeTransform()

            assertEquals(Rect(91.25f, 385f, 391.25f, 565f), firstFrame)
            assertEquals(Rect(208f, 336f, 308f, 436f), container.transformState.bounds)
            assertFalse(state.animateContainerVisibleState.targetState)
        } finally {
            MediaPreviewData.items = originalItems
        }
    }
}
