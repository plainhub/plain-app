package com.ismartcoding.plain.ui.media.viewer.previewer

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.mapSaver
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.toSize
import com.ismartcoding.plain.ui.media.viewer.DEFAULT_SOFT_ANIMATION_SPEC
import com.ismartcoding.plain.ui.media.viewer.MediaViewerState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.first

internal class ViewerContainerState(
    var scope: CoroutineScope = MainScope(),
    var viewerState: MediaViewerState = MediaViewerState(),
) {
    val transformState = TransformContentState()
    var showViewer by mutableStateOf(true)
    internal var showLoading by mutableStateOf(true)
    private var openTransformJob: Deferred<Unit>? = null
    var offsetX = Animatable(0F)
    var offsetY = Animatable(0F)
    var scale = Animatable(1F)

    internal fun cancelOpenTransform() {
        openTransformJob?.cancel()
        openTransformJob = null
    }

    suspend fun reset(animationSpec: AnimationSpec<Float> = DEFAULT_SOFT_ANIMATION_SPEC): Unit = coroutineScope {
        launch { offsetX.animateTo(0F, animationSpec) }
        launch { offsetY.animateTo(0F, animationSpec) }
        launch { scale.animateTo(1F, animationSpec) }
    }

    suspend fun resetImmediately() {
        offsetX.snapTo(0F)
        offsetY.snapTo(0F)
        scale.snapTo(1F)
    }

    suspend fun awaitOpenTransform() {
        cancelOpenTransform()
        val opening = scope.async(start = CoroutineStart.UNDISPATCHED) {
            ensureActive()
            viewerState.mountedFlow.first { it }
            showViewer = true
        }
        openTransformJob = opening
        try {
            opening.await()
        } finally {
            opening.cancel()
            if (openTransformJob === opening) openTransformJob = null
        }
    }

    suspend fun prepareExit(item: TransformItemState): Rect? {
        val thumbnail = item.bounds ?: return null
        val container = transformState.containerBounds ?: return null
        val center = Offset(container.width / 2, container.height / 2)
        val image = if (showViewer) {
            if (!viewerState.mountedFlow.value || viewerState.defaultSize == IntSize.Zero) return null
            val size = viewerState.defaultSize.toSize() * viewerState.scale.value
            val pan = Offset(viewerState.offsetX.value, viewerState.offsetY.value)
            Rect(center + pan - Offset(size.width / 2, size.height / 2), size)
        } else {
            if (!transformState.onAction) return null
            transformState.bounds
        }

        val drag = Offset(offsetX.value, offsetY.value)
        val position = center + (image.topLeft - center) * scale.value + drag
        val bounds = Rect(position, image.size * scale.value)
        if (bounds.isEmpty) return null
        transformState.prepareExit(item, bounds, thumbnail.width)
        resetImmediately()
        showViewer = false
        return thumbnail.translate(-container.topLeft)
    }

    companion object {
        val Saver: Saver<ViewerContainerState, *> = mapSaver(
            save = { mapOf<String, Any>(it::offsetX.name to it.offsetX.value, it::offsetY.name to it.offsetY.value, it::scale.name to it.scale.value) },
            restore = {
                ViewerContainerState().also { s ->
                    s.offsetX = Animatable(it[s::offsetX.name] as Float)
                    s.offsetY = Animatable(it[s::offsetY.name] as Float)
                    s.scale = Animatable(it[s::scale.name] as Float)
                }
            }
        )
    }
}
