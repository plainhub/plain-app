package com.ismartcoding.plain.ui.platform.media



import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.pager.PagerState
import androidx.compose.runtime.key
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import com.ismartcoding.plain.i18n.Res
import com.ismartcoding.plain.i18n.load_failed
import com.ismartcoding.plain.ui.components.ToastManager
import com.ismartcoding.plain.ui.media.viewer.GestureScope
import com.ismartcoding.plain.ui.media.viewer.MediaViewerState
import com.ismartcoding.plain.ui.media.viewer.PreviewItem
import com.ismartcoding.plain.ui.media.viewer.RawGesture
import com.ismartcoding.plain.ui.media.viewer.SizeChangeContent
import com.ismartcoding.plain.ui.media.viewer.rememberMediaViewerGesture
import com.ismartcoding.plain.ui.media.viewer.rememberViewerState
import com.ismartcoding.plain.ui.media.viewer.video.MediaVideo
import com.ismartcoding.plain.ui.media.viewer.video.VideoState
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.first
import org.jetbrains.compose.resources.stringResource

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun MediaViewer(
    modifier: Modifier = Modifier,
    pagerState: PagerState,
    videoState: VideoState,
    page: Int,
    model: PreviewItem,
    state: MediaViewerState = rememberViewerState(),
    gesture: GestureScope,
    boundClip: Boolean = true,
    original: PreviewItem? = null,
    originalReady: Boolean = false,
    onOriginalReady: () -> Unit = {},
    onOriginalError: () -> Unit = {},
) {
    LaunchedEffect(model.source, model.path) {
        try {
            model.prepareResource()
        } catch (canceled: kotlinx.coroutines.CancellationException) {
            throw canceled
        } catch (error: Exception) {
            if (model.isVideo()) snapshotFlow { pagerState.settledPage }.first { it == page }
            com.ismartcoding.plain.ui.components.DialogHelper.showMessage(error)
            state.mountedFlow.emit(true)
        }
    }
    LaunchedEffect(original) {
        if (original != null) {
            try {
                original.prepareResource()
            } catch (canceled: kotlinx.coroutines.CancellationException) {
                throw canceled
            } catch (_: Exception) {
                onOriginalError()
            }
        }
    }
    if (model.resourcePath.isEmpty() && original?.resourcePath.isNullOrEmpty()) return
    val scope = rememberCoroutineScope()
    val (rawGesture, sizeChange) = rememberMediaViewerGesture(state, gesture, scope)
    Box(modifier = modifier) {
        val onMounted: () -> Unit = { scope.launch { state.mountedFlow.emit(true) } }
        if (model.isVideo()) {
            key(model.source, model.id, model.resourcePath, model.tlsCertificateSha256) {
                MediaVideo(
                    pagerState = pagerState, videoState = videoState, page = page, model = model,
                    scale = state.scale.value, offsetX = state.offsetX.value, offsetY = state.offsetY.value,
                    rotation = state.rotation.value, gesture = rawGesture, onMounted = onMounted,
                    onSizeChange = sizeChange, boundClip = boundClip,
                )
            }
        } else {
            if (original != null && original.resourcePath.isNotEmpty()) {
                ViewerImage(original, state, rawGesture, sizeChange, onOriginalReady, boundClip, onOriginalError)
            }
            if (!originalReady && model.resourcePath.isNotEmpty()) {
                val loadFailed = stringResource(Res.string.load_failed)
                ViewerImage(model, state, rawGesture, sizeChange, onMounted, boundClip) {
                    if (pagerState.currentPage == page) {
                        ToastManager.showErrorToast(loadFailed)
                        onMounted()
                    }
                }
            }
        }
    }
}

@Composable
private fun ViewerImage(
    model: PreviewItem,
    state: MediaViewerState,
    gesture: RawGesture,
    onSizeChange: suspend (SizeChangeContent) -> Unit,
    onMounted: () -> Unit,
    boundClip: Boolean,
    onError: (() -> Unit)? = null,
) {
    val renderer = LocalImageRenderer.current
    if (renderer != null) {
        renderer.Content(
            model, state.scale.value, state.offsetX.value, state.offsetY.value,
            state.rotation.value, gesture, onSizeChange, onMounted, boundClip, onError,
        )
    } else {
        MediaNormalImage(
            model = model, scale = state.scale.value,
            offsetX = state.offsetX.value, offsetY = state.offsetY.value,
            rotation = state.rotation.value, gesture = gesture,
            onSizeChange = onSizeChange, onMounted = onMounted, boundClip = boundClip, onError = onError,
        )
    }
}
