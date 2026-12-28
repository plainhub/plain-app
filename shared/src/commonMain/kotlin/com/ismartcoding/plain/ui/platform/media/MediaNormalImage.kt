package com.ismartcoding.plain.ui.platform.media

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import com.ismartcoding.plain.rust.graphql.ContentSource
import androidx.compose.ui.unit.IntSize
import coil3.compose.AsyncImagePainter
import coil3.compose.LocalPlatformContext
import coil3.compose.rememberAsyncImagePainter
import coil3.compose.rememberConstraintsSizeResolver
import coil3.request.ImageRequest
import coil3.request.crossfade
import coil3.size.Size
import com.ismartcoding.plain.lib.extensions.isUrl
import com.ismartcoding.plain.ui.media.viewer.DEFAULT_CROSS_FADE_ANIMATE_SPEC
import com.ismartcoding.plain.ui.media.viewer.DEFAULT_OFFSET_X
import com.ismartcoding.plain.ui.media.viewer.DEFAULT_OFFSET_Y
import com.ismartcoding.plain.ui.media.viewer.DEFAULT_ROTATION
import com.ismartcoding.plain.ui.media.viewer.DEFAULT_SCALE
import com.ismartcoding.plain.ui.media.viewer.PreviewItem
import com.ismartcoding.plain.ui.media.viewer.RawGesture
import com.ismartcoding.plain.ui.media.viewer.SizeChangeContent
import com.ismartcoding.plain.ui.media.viewer.detectTransformGestures

@Composable
fun MediaNormalImage(
    modifier: Modifier = Modifier,
    model: PreviewItem,
    scale: Float = DEFAULT_SCALE,
    offsetX: Float = DEFAULT_OFFSET_X,
    offsetY: Float = DEFAULT_OFFSET_Y,
    rotation: Float = DEFAULT_ROTATION,
    gesture: RawGesture = RawGesture(),
    onMounted: () -> Unit = {},
    onSizeChange: suspend (SizeChangeContent) -> Unit = {},
    boundClip: Boolean = true,
    onError: (() -> Unit)? = null,
) {
    var containerSize by remember { mutableStateOf(IntSize.Zero) }
    val useDecodedSize = model.resourcePath.isUrl() || model.pickedMediaType != null
    var sourceSize by remember(model) { mutableStateOf(model.intrinsicSize) }
    LaunchedEffect(model.resourcePath) {
        if (!useDecodedSize && sourceSize == IntSize.Zero) {
            model.initImageAsync()
            sourceSize = model.intrinsicSize
        }
    }

    val context = LocalPlatformContext.current
    val imageModel = model.imageModel
    val sizeResolver = rememberConstraintsSizeResolver()
    val request = remember(context, imageModel, useDecodedSize, sizeResolver) {
        ImageRequest.Builder(context)
            .data(imageModel)
            .crossfade(false)
            .apply { if (useDecodedSize) size(Size.ORIGINAL) else size(sizeResolver) }
            .build()
    }
    val painter = rememberAsyncImagePainter(request, contentScale = ContentScale.Fit)
    val painterState by painter.state.collectAsState()
    LaunchedEffect(painterState) {
        if (painterState is AsyncImagePainter.State.Error) onError?.invoke()
    }
    val decoded = (painterState as? AsyncImagePainter.State.Success)?.result?.image
    val decodedSize = decoded?.let { IntSize(it.width, it.height) } ?: IntSize.Zero
    val imageSize = if (useDecodedSize || sourceSize == IntSize.Zero) decodedSize else sourceSize
    val layout = remember(imageSize, containerSize) { imageLayout(imageSize, containerSize) }
    LaunchedEffect(decodedSize) {
        if (useDecodedSize && decodedSize != IntSize.Zero) model.intrinsicSize = decodedSize
    }
    LaunchedEffect(layout) {
        if (layout != null) onSizeChange(layout)
    }

    val viewerAlpha = remember { Animatable(0F) }
    val gestureEnabled = !useDecodedSize || decoded != null
    val ready = decoded != null && layout != null
    val failedLocalImage = painterState is AsyncImagePainter.State.Error &&
        model.source is ContentSource.Local && !useDecodedSize && model.resourcePath.isNotBlank()
    LaunchedEffect(ready) {
        if (ready) {
            viewerAlpha.animateTo(1F, DEFAULT_CROSS_FADE_ANIMATE_SPEC)
            onMounted()
        }
    }

    Box(
        modifier = modifier.fillMaxSize()
            .then(sizeResolver)
            .then(if (failedLocalImage) Modifier.semantics { contentDescription = model.resourcePath } else Modifier)
            .graphicsLayer { clip = boundClip; alpha = if (failedLocalImage) 1f else viewerAlpha.value }
            .onSizeChanged { containerSize = it }
            .pointerInput(Unit) { detectTapGestures(onLongPress = gesture.onLongPress) }
            .pointerInput(gestureEnabled) {
                if (gestureEnabled) detectTransformGestures(
                    onTap = gesture.onTap,
                    onDoubleTap = gesture.onDoubleTap,
                    gestureStart = gesture.gestureStart,
                    gestureEnd = gesture.gestureEnd,
                    onGesture = gesture.onGesture,
                )
            },
        contentAlignment = Alignment.Center,
    ) {
        if (ready) {
            val density = LocalDensity.current
            val displaySize = layout.defaultSize
            val svg = !useDecodedSize && model.resourcePath.endsWith(".svg", true)
            Image(
                painter = painter,
                contentDescription = if (useDecodedSize) null else model.resourcePath,
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .graphicsLayer {
                        scaleX = scale
                        scaleY = scale
                        translationX = offsetX
                        translationY = offsetY
                        rotationZ = rotation
                    }
                    .let { if (svg) it.background(Color.White) else it }
                    .size(
                        with(density) { displaySize.width.toDp() },
                        with(density) { displaySize.height.toDp() },
                    ),
            )
        }
    }
}

private fun imageLayout(image: IntSize, container: IntSize): SizeChangeContent? {
    if (image.width <= 0 || image.height <= 0 || container.width <= 0 || container.height <= 0) return null
    val widthScale = container.width.toFloat() / image.width
    val heightScale = container.height.toFloat() / image.height
    val displaySize = if (widthScale < heightScale) {
        IntSize(container.width, (image.height * widthScale).toInt().coerceAtLeast(1))
    } else {
        IntSize((image.width * heightScale).toInt().coerceAtLeast(1), container.height)
    }
    val maxScale = if (image.width > container.width && image.height > container.height) {
        image.width.toFloat() / displaySize.width
    } else {
        maxOf(container.width.toFloat() / displaySize.width, container.height.toFloat() / displaySize.height)
    }
    return SizeChangeContent(defaultSize = displaySize, containerSize = container, maxScale = maxScale)
}
