package com.ismartcoding.plain.ui.media.viewer.video

import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue

import com.ismartcoding.plain.models.Video as MediaVideo
import com.ismartcoding.plain.platform.files.isContentUri
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.pager.PagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import com.ismartcoding.plain.ui.extensions.getRotatedSize
import androidx.compose.ui.unit.IntSize
import com.ismartcoding.plain.ui.platform.media.VideoPlayerSurface
import com.ismartcoding.plain.ui.media.viewer.DEFAULT_OFFSET_X
import com.ismartcoding.plain.ui.media.viewer.DEFAULT_OFFSET_Y
import com.ismartcoding.plain.ui.media.viewer.DEFAULT_ROTATION
import com.ismartcoding.plain.ui.media.viewer.DEFAULT_SCALE
import com.ismartcoding.plain.ui.media.viewer.PreviewItem
import com.ismartcoding.plain.ui.media.viewer.RawGesture
import com.ismartcoding.plain.ui.media.viewer.SizeChangeContent
import com.ismartcoding.plain.ui.media.viewer.detectTransformGestures

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun MediaVideo(
    modifier: Modifier = Modifier,
    pagerState: PagerState,
    videoState: VideoState,
    page: Int,
    model: PreviewItem,
    scale: Float = DEFAULT_SCALE,
    offsetX: Float = DEFAULT_OFFSET_X,
    offsetY: Float = DEFAULT_OFFSET_Y,
    rotation: Float = DEFAULT_ROTATION,
    gesture: RawGesture = RawGesture(),
    onMounted: () -> Unit = {},
    onSizeChange: suspend (SizeChangeContent) -> Unit = {},
    boundClip: Boolean = true,
) {
    val selected = page == pagerState.settledPage
    val viewerAlpha = remember { Animatable(0F) }
    var bSize by remember { mutableStateOf(IntSize(0, 0)) }
    var vSize by remember(model) {
        val size = if (model.intrinsicSize != IntSize.Zero) model.intrinsicSize
            else (model.data as? MediaVideo)?.getRotatedSize() ?: IntSize.Zero
        mutableStateOf(size)
    }
    val sizing = MediaVideoSizing(bSize, vSize)
    val videoSpecified = vSize.width > 0 && vSize.height > 0
    LaunchedEffect(vSize, bSize) {
        if (vSize != IntSize.Zero && bSize != IntSize.Zero) {
            onSizeChange(SizeChangeContent(defaultSize = sizing.displaySize, containerSize = bSize, maxScale = sizing.maxScale))
        }
    }

    LaunchedEffect(model.path, selected) {
        if (!selected) return@LaunchedEffect
        if (model.intrinsicSize == IntSize.Zero && !isContentUri(model.path)) {
            when (val data = model.data) {
                is MediaVideo -> model.initAsync(data)
                else -> {
                    val meta = model.source.media.videoInfo(model.path)
                    if (meta != null) {
                        model.intrinsicSize = if (meta.rotation == 90 || meta.rotation == 270) {
                            IntSize(meta.height, meta.width)
                        } else {
                            IntSize(meta.width, meta.height)
                        }
                    }
                }
            }
        }
        if (model.intrinsicSize != IntSize.Zero) {
            vSize = model.intrinsicSize
        }
    }

    var firstFrameRendered by remember { mutableStateOf(false) }
    val controller = rememberMediaVideoController(pagerState, videoState, page, model) {
        firstFrameRendered = true
    }
    LaunchedEffect(firstFrameRendered) {
        if (firstFrameRendered) {
            viewerAlpha.snapTo(1F)
            onMounted()
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .graphicsLayer { clip = boundClip; alpha = viewerAlpha.value }
            .onSizeChanged { bSize = it }
            .videoGestures(selected, videoSpecified, videoState, gesture),
        contentAlignment = Alignment.Center,
    ) {
        val videoModifier = Modifier.graphicsLayer {
            if (videoSpecified) {
                scaleX = scale; scaleY = scale
                translationX = offsetX; translationY = offsetY
                rotationZ = rotation
            }
        }
        val activeVideoState = videoState.takeIf { selected }
        val surfaceModifier = videoModifier.align(Alignment.Center).then(
            if (activeVideoState?.isFullscreenMode == true || !videoSpecified) Modifier.fillMaxSize()
            else Modifier.aspectRatio(sizing.videoRatio)
        )
        VideoPlayerSurface(
            modifier = surfaceModifier,
            controller = controller,
            videoState = activeVideoState,
        )
    }
}

internal fun Modifier.videoGestures(
    selected: Boolean,
    videoSpecified: Boolean,
    videoState: VideoState,
    gesture: RawGesture,
): Modifier = this
    .pointerInput(selected) {
        if (!selected) return@pointerInput
        awaitEachGesture {
            val down = awaitFirstDown(pass = PointerEventPass.Final)
            val ended = withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
                do {
                    val touch = awaitPointerEvent(PointerEventPass.Final).changes.singleOrNull()
                } while (touch != null && touch.pressed && !touch.isConsumed &&
                    (touch.position - down.position).getDistance() <= viewConfiguration.touchSlop)
            }
            if (ended != null) return@awaitEachGesture
            gesture.onLongPress(down.position)
            videoState.startSpeedBoost()
            try {
                waitForUpOrCancellation()
            } finally {
                videoState.stopSpeedBoost()
            }
        }
    }
    .pointerInput(videoSpecified, selected) {
        if (videoSpecified && selected) {
            detectTransformGestures(
                onTap = gesture.onTap,
                onDoubleTap = gesture.onDoubleTap,
                gestureStart = gesture.gestureStart,
                gestureEnd = gesture.gestureEnd,
                onGesture = gesture.onGesture,
            )
        }
    }
