package com.ismartcoding.plain.ui.media.viewer.previewer

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.mapSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.util.fastAny
import com.ismartcoding.plain.ui.media.viewer.DEFAULT_SOFT_ANIMATION_SPEC
import com.ismartcoding.plain.ui.media.viewer.MediaViewerState
import com.ismartcoding.plain.ui.media.viewer.video.VideoState
import com.ismartcoding.plain.ui.media.MediaPreviewData
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.absoluteValue

const val DEFAULT_SCALE_TO_CLOSE_MIN_VALUE = 0.9F

enum class VerticalDragType { None, Down, UpAndDown }

internal enum class PreviewerPhase { Closed, Opening, Open, Closing }

@OptIn(ExperimentalFoundationApi::class)
class MediaPreviewerState(
    var scope: CoroutineScope = MainScope(),
    val pagerState: PagerState,
) {
    var verticalDragType by mutableStateOf(VerticalDragType.None)
    val videoState = VideoState()
    private val phaseState = mutableStateOf(PreviewerPhase.Closed)
    internal var phase: PreviewerPhase
        get() = phaseState.value
        set(value) {
            phaseState.value = value
            videoState.isPreviewerOpen = value == PreviewerPhase.Open
        }

    internal var animateContainerVisibleState by mutableStateOf(MutableTransitionState(false))
    internal var uiAlpha = Animatable(0F)
    internal var showPage by mutableStateOf(true)
    internal var viewerContainerState by mutableStateOf<ViewerContainerState?>(null)

    internal val transformState: TransformContentState?
        get() = viewerContainerState?.transformState

    var showActions by mutableStateOf(true)
    var showMediaInfo by mutableStateOf(false)
    var pagerUserScrollEnabled by mutableStateOf(true)

    val animating: Boolean
        get() = phase == PreviewerPhase.Opening || phase == PreviewerPhase.Closing
    val visible: Boolean
        get() = phase == PreviewerPhase.Open || phase == PreviewerPhase.Closing

    val mediaViewerState: MediaViewerState?
        get() = viewerContainerState?.viewerState

    private val transformItems = mutableStateMapOf<String, TransformItemState>()

    internal fun findTransformItem(key: String): TransformItemState? = transformItems[key]

    internal fun updateTransformItem(key: String, item: TransformItemState, bounds: Rect?) {
        item.bounds = bounds?.takeUnless { it.isEmpty }
        if (item.bounds != null) {
            transformItems[key] = item
        } else if (transformItems[key] === item) {
            transformItems.remove(key)
        }
    }

    suspend fun open(index: Int = 0) {
        showActions = true
        phase = PreviewerPhase.Opening
        uiAlpha.snapTo(1F)
        showPage = true
        val transition = MutableTransitionState(false).apply { targetState = true }
        animateContainerVisibleState = transition
        pagerState.scrollToPage(index)
        snapshotFlow { transition.currentState || phase != PreviewerPhase.Opening }.first { it }
        if (animateContainerVisibleState === transition && phase == PreviewerPhase.Opening) {
            phase = PreviewerPhase.Open
        }
    }

    fun close() {
        viewerContainerState?.cancelOpenTransform()
        animateContainerVisibleState = MutableTransitionState(false)
        finishClose()
    }

    suspend fun openTransform(index: Int, itemState: TransformItemState) {
        val thumbnail = itemState.bounds ?: return open(index)
        phase = PreviewerPhase.Opening
        uiAlpha.snapTo(0F)
        showPage = false
        pagerState.requestScrollToPage(index.coerceIn(0, (pagerState.pageCount - 1).coerceAtLeast(0)))
        animateContainerVisibleState = MutableTransitionState(true)

        val container = snapshotFlow { viewerContainerState }.filterNotNull().first()
        val fit = container.transformState.prepareEnter(itemState, thumbnail)
        container.showLoading = false
        container.showViewer = false
        showPage = true
        animateTransform(1F) { container.transformState.enter(fit, thumbnail.width) }
        if (phase != PreviewerPhase.Opening) return
        container.showLoading = true
        phase = PreviewerPhase.Open
        container.awaitOpenTransform()
    }

    suspend fun closeTransform() {
        if (phase == PreviewerPhase.Closed || phase == PreviewerPhase.Closing) return
        phase = PreviewerPhase.Closing
        val container = viewerContainerState
        container?.cancelOpenTransform()
        val item = MediaPreviewData.items.getOrNull(pagerState.currentPage)?.id?.let(::findTransformItem)
        val destination = if (item != null) container?.prepareExit(item) else null
        if (container != null && destination != null) {
            container.showLoading = false
            animateTransform(0F) { container.transformState.exit(destination) }
            animateContainerVisibleState = MutableTransitionState(false)
        } else {
            animateContainerVisibleState.targetState = false
        }
        finishClose()
    }

    private suspend fun animateTransform(alpha: Float, transform: suspend () -> Unit) =
        withContext(scope.coroutineContext.minusKey(Job)) {
            launch { uiAlpha.animateTo(alpha, DEFAULT_SOFT_ANIMATION_SPEC) }
            transform()
        }

    private fun finishClose() {
        showActions = true
        phase = PreviewerPhase.Closed
    }

    suspend fun verticalDrag(pointerInputScope: PointerInputScope) {
        if (verticalDragType == VerticalDragType.None) return
        pointerInputScope.apply {
            awaitEachGesture {
                val firstDown = awaitFirstDown(requireUnconsumed = false)
                var vStartOffset: Offset? = null
                var vOrientationDown: Boolean? = null
                var dragActivated = false
                var directionLocked = false

                val viewer = mediaViewerState
                if (viewer?.scale?.value == 1F) {
                    vStartOffset = firstDown.position
                    dragActivated = true
                    viewer.allowGestureInput = false
                }

                do {
                    val event = awaitPointerEvent()
                    if (event.changes.size > 1) {
                        if (dragActivated) {
                            scope.launch { uiAlpha.animateTo(1F, DEFAULT_SOFT_ANIMATION_SPEC) }
                            scope.launch { viewerContainerState?.reset(DEFAULT_SOFT_ANIMATION_SPEC) }
                            dragActivated = false; vStartOffset = null; vOrientationDown = null
                        }
                        pagerUserScrollEnabled = true
                        mediaViewerState?.allowGestureInput = true
                        break
                    }
                    val change = event.changes.firstOrNull() ?: break
                    when {
                        dragActivated && event.type == PointerEventType.Move -> {
                            val start = vStartOffset ?: continue
                            val container = viewerContainerState ?: continue
                            val containerHeight = container.transformState.containerBounds?.height ?: continue
                            val dx = change.position.x - start.x
                            val dy = change.position.y - start.y
                            if (!directionLocked) {
                                if (dx.absoluteValue < viewConfiguration.touchSlop && dy.absoluteValue < viewConfiguration.touchSlop) continue
                                directionLocked = true
                                if (dx.absoluteValue > dy.absoluteValue) {
                                    pagerUserScrollEnabled = true; mediaViewerState?.allowGestureInput = true
                                    dragActivated = false; vStartOffset = null; continue
                                }
                                pagerUserScrollEnabled = false; vOrientationDown = dy > 0
                            }
                            if (vOrientationDown == true || verticalDragType == VerticalDragType.UpAndDown) {
                                val scale = (containerHeight - dy.absoluteValue).div(containerHeight)
                                scope.launch {
                                    uiAlpha.snapTo(scale)
                                    container.offsetX.snapTo(dx)
                                    container.offsetY.snapTo(dy)
                                    container.scale.snapTo(scale)
                                }
                                change.consume()
                            } else {
                                pagerUserScrollEnabled = true; mediaViewerState?.allowGestureInput = true
                                dragActivated = false; vStartOffset = null
                            }
                        }

                        dragActivated && event.type == PointerEventType.Release -> {
                            pagerUserScrollEnabled = true; mediaViewerState?.allowGestureInput = true
                            vStartOffset = null; vOrientationDown = null; dragActivated = false
                            if ((viewerContainerState?.scale?.value ?: 1F) < DEFAULT_SCALE_TO_CLOSE_MIN_VALUE) {
                                scope.launch { closeTransform() }
                            } else {
                                scope.launch { uiAlpha.animateTo(1F, DEFAULT_SOFT_ANIMATION_SPEC) }
                                scope.launch { viewerContainerState?.reset(DEFAULT_SOFT_ANIMATION_SPEC) }
                            }
                            break
                        }
                    }
                } while (event.changes.fastAny { it.pressed })
                pagerUserScrollEnabled = true; mediaViewerState?.allowGestureInput = true
            }
        }
    }

    companion object {
        fun getSaver(pagerState: PagerState): Saver<MediaPreviewerState, *> {
            return mapSaver(save = {
                mapOf<String, Any>(
                    it::animateContainerVisibleState.name to it.animateContainerVisibleState.currentState,
                    it::uiAlpha.name to it.uiAlpha.value,
                    it::visible.name to it.visible,
                )
            }, restore = {
                val previewerState = MediaPreviewerState(pagerState = pagerState)
                previewerState.animateContainerVisibleState = MutableTransitionState(it[MediaPreviewerState::animateContainerVisibleState.name] as Boolean)
                previewerState.uiAlpha = Animatable(it[MediaPreviewerState::uiAlpha.name] as Float)
                if (it[MediaPreviewerState::visible.name] as Boolean) previewerState.phase = PreviewerPhase.Open
                previewerState
            })
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun rememberPreviewerState(
    scope: CoroutineScope = rememberCoroutineScope(),
    verticalDragType: VerticalDragType = VerticalDragType.UpAndDown,
    initialPage: Int = 0,
    pageCount: () -> Int = { MediaPreviewData.items.size }
): MediaPreviewerState {
    val pagerState = rememberPagerState(initialPage, pageCount = pageCount)
    val mediaPreviewerState = rememberSaveable(saver = MediaPreviewerState.getSaver(pagerState)) {
        MediaPreviewerState(pagerState = pagerState)
    }
    mediaPreviewerState.scope = scope
    mediaPreviewerState.verticalDragType = verticalDragType
    return mediaPreviewerState
}
