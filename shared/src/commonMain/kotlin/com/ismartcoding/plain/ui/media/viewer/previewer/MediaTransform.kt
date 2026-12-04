package com.ismartcoding.plain.ui.media.viewer.previewer

import androidx.compose.animation.core.Animatable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import com.ismartcoding.plain.ui.media.viewer.DEFAULT_SOFT_ANIMATION_SPEC
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

internal class TransformContentState {
    var itemState by mutableStateOf<TransformItemState?>(null)
        private set
    var containerBounds by mutableStateOf<Rect?>(null)
    var onAction by mutableStateOf(false)

    val displayWidth = Animatable(0F)
    val displayHeight = Animatable(0F)
    val graphicScale = Animatable(1F)
    val offsetX = Animatable(0F)
    val offsetY = Animatable(0F)

    val bounds: Rect
        get() = Rect(
            Offset(offsetX.value, offsetY.value),
            Size(displayWidth.value * graphicScale.value, displayHeight.value * graphicScale.value),
        )

    suspend fun prepareEnter(item: TransformItemState, thumbnail: Rect): Rect {
        val container = snapshotFlow { containerBounds }.filterNotNull().first()
        snap(item, thumbnail.translate(-container.topLeft), thumbnail.size, 1F)
        val intrinsicSize = item.intrinsicSize ?: thumbnail.size
        val widthScale = container.width / intrinsicSize.width
        val heightScale = container.height / intrinsicSize.height
        val fitSize = if (widthScale < heightScale) {
            Size(container.width, intrinsicSize.height * widthScale)
        } else {
            Size(intrinsicSize.width * heightScale, container.height)
        }
        return Rect(Offset((container.width - fitSize.width) / 2, (container.height - fitSize.height) / 2), fitSize)
    }

    suspend fun enter(fit: Rect, thumbnailWidth: Float) {
        val scale = fit.width / thumbnailWidth
        animate(fit.topLeft, fit.size / scale, scale)
    }

    suspend fun prepareExit(item: TransformItemState, from: Rect, thumbnailWidth: Float) {
        val scale = from.width / thumbnailWidth
        snap(item, from, from.size / scale, scale)
    }

    suspend fun exit(destination: Rect) {
        animate(destination.topLeft, destination.size, 1F)
        onAction = false
    }

    private suspend fun snap(item: TransformItemState, bounds: Rect, size: Size, scale: Float) {
        displayWidth.snapTo(size.width)
        displayHeight.snapTo(size.height)
        graphicScale.snapTo(scale)
        offsetX.snapTo(bounds.left)
        offsetY.snapTo(bounds.top)
        itemState = item
        onAction = true
    }

    private suspend fun animate(position: Offset, size: Size, scale: Float): Unit = coroutineScope {
        launch { displayWidth.animateTo(size.width, DEFAULT_SOFT_ANIMATION_SPEC) }
        launch { displayHeight.animateTo(size.height, DEFAULT_SOFT_ANIMATION_SPEC) }
        launch { graphicScale.animateTo(scale, DEFAULT_SOFT_ANIMATION_SPEC) }
        launch { offsetX.animateTo(position.x, DEFAULT_SOFT_ANIMATION_SPEC) }
        launch { offsetY.animateTo(position.y, DEFAULT_SOFT_ANIMATION_SPEC) }
    }
}
