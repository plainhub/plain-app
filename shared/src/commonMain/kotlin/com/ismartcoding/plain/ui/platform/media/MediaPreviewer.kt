package com.ismartcoding.plain.ui.platform.media

import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue

import com.ismartcoding.plain.ui.platform.system.exitImmersiveFullscreen
import com.ismartcoding.plain.ui.platform.system.setSystemBarsVisible

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.isSpecified
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.toSize
import androidx.lifecycle.viewmodel.compose.viewModel
import com.ismartcoding.plain.i18n.Res
import com.ismartcoding.plain.i18n.load_failed
import com.ismartcoding.plain.models.Tag
import com.ismartcoding.plain.ui.components.ToastManager
import com.ismartcoding.plain.models.TagRelation
import com.ismartcoding.plain.ui.media.viewer.GestureScope
import com.ismartcoding.plain.ui.media.viewer.ImagePreviewActions
import com.ismartcoding.plain.ui.media.viewer.PreviewItem
import com.ismartcoding.plain.ui.media.viewer.PreviewTrashActions
import com.ismartcoding.plain.ui.media.viewer.ViewMediaBottomSheet
import com.ismartcoding.plain.ui.media.viewer.previewer.MediaPreviewerState
import com.ismartcoding.plain.ui.media.viewer.previewer.TransformContentView
import com.ismartcoding.plain.ui.media.viewer.previewer.ViewerContainerState
import com.ismartcoding.plain.ui.media.viewer.rememberViewerState
import com.ismartcoding.plain.ui.media.viewer.video.VideoPreviewActions
import com.ismartcoding.plain.ui.casting.CastViewModel
import com.ismartcoding.plain.ui.media.MediaPreviewData
import com.ismartcoding.plain.ui.tags.TagsViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource

internal const val LOADING_GRACE_MILLIS = 1000L

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun MediaPreviewer(
    state: MediaPreviewerState,
    castVM: CastViewModel = viewModel { CastViewModel() },
    tagsVM: TagsViewModel? = null,
    tagsMap: Map<String, List<TagRelation>>? = null,
    tagsState: List<Tag> = emptyList(),
    onRenamed: () -> Unit = {},
    trashActions: PreviewTrashActions? = null,
    onTagsChanged: () -> Unit = {},
    preloadAdjacentVideos: Boolean = false,
) {
    val items = MediaPreviewData.items
    if (state.visible) {
        // System bar policy (see docs/media-viewer-system-bars.md):
        //  - Bottom system bar (gesture / 3-button) is ALWAYS hidden.
        //  - Status bar follows the control overlay, but only for video.
        //    Image preview has no top bar (floating chips only), so it stays
        //    fully immersive regardless of showActions.
        //  - Fullscreen video forces immersive (handled by VideoPlayerSurface).
        val currentIsVideo = items.getOrNull(state.pagerState.currentPage)?.isVideo() == true
        LaunchedEffect(currentIsVideo, state.showActions, state.videoState.isFullscreenMode) {
            when {
                state.videoState.isFullscreenMode -> setSystemBarsVisible(false)
                currentIsVideo -> setSystemBarsVisible(state.showActions)
                else -> setSystemBarsVisible(false)
            }
        }
        DisposableEffect(Unit) {
            onDispose {
                exitImmersiveFullscreen()
            }
        }
    }

    AnimatedVisibility(
        modifier = Modifier.fillMaxSize(),
        visibleState = state.animateContainerVisibleState,
        enter = DEFAULT_PREVIEWER_ENTER_TRANSITION,
        exit = DEFAULT_PREVIEWER_EXIT_TRANSITION,
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(Unit) {
                    state.verticalDrag(this)
                },
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .alpha(state.uiAlpha.value)
                    .background(Color.Black),
            )
            val currentItem = items.getOrNull(state.pagerState.currentPage)
            var original by remember(currentItem) { mutableStateOf<PreviewItem?>(null) }
            var originalReady by remember(currentItem) { mutableStateOf(false) }
            val loadFailed = stringResource(Res.string.load_failed)
            HorizontalPager(
                state = state.pagerState,
                modifier = Modifier.fillMaxSize(),
                pageSpacing = 16.dp,
                beyondViewportPageCount = 1,
                userScrollEnabled = state.pagerUserScrollEnabled,
            ) { page ->
                val item = items.getOrNull(page)
                key(item?.id) {
                    val viewerContainerState = rememberSaveable(saver = ViewerContainerState.Saver) { ViewerContainerState() }
                    viewerContainerState.scope = rememberCoroutineScope()
                    val video = item?.isVideo() == true
                    val settledPage = state.pagerState.settledPage
                    val selectedVideo = video && settledPage == page
                    val prepareVideo = selectedVideo || (video && preloadAdjacentVideos && state.videoState.isPreviewerOpen &&
                        kotlin.math.abs(page - settledPage) == 1 && !item.requiresResourceDownload)
                    viewerContainerState.viewerState = key(prepareVideo) { rememberViewerState() }
                    LaunchedEffect(selectedVideo) {
                        if (prepareVideo && !selectedVideo) viewerContainerState.viewerState.resetImmediately()
                    }
                    val current = state.pagerState.currentPage == page
                    DisposableEffect(current, viewerContainerState) {
                        if (current) state.viewerContainerState = viewerContainerState
                        onDispose {
                            if (state.viewerContainerState === viewerContainerState) state.viewerContainerState = null
                        }
                    }

                    viewerContainerState.PreviewerPage(
                        state, item, page, prepareVideo, selectedVideo,
                        original = original.takeIf { current },
                        originalReady = current && originalReady,
                        onOriginalReady = { originalReady = true },
                        onOriginalError = {
                            original = null
                            originalReady = false
                            ToastManager.showErrorToast(loadFailed)
                        },
                    )
                }
            }
            if (currentItem != null) {
                if (currentItem.isVideo()) {
                    VideoPreviewActions(m = currentItem, state = state)
                } else if (currentItem.pickedMediaType == null) {
                    ImagePreviewActions(
                        castViewModel = castVM,
                        m = currentItem,
                        state = state,
                        originalRequested = original != null,
                        originalReady = originalReady,
                        onLoadOriginal = { original = currentItem.originalForViewer() },
                    )
                }
            }
            PreviewerCloseButton(state)
            SpeedBoostIndicator(state)
        }
    }
    if (state.showMediaInfo) {
        val m = items.getOrNull(state.pagerState.currentPage)
        if (m != null) {
            ViewMediaBottomSheet(
                m,
                tagsVM,
                tagsMap,
                tagsState,
                onDismiss = { state.showMediaInfo = false },
                onRenamedAsync = onRenamed,
                trashActions = trashActions,
                onTagsChangedAsync = onTagsChanged,
                castViewModel = castVM,
            )
        } else {
            state.showMediaInfo = false
        }
    }
}

@Composable
private fun ViewerContainerState.PreviewerPage(
    state: MediaPreviewerState,
    item: PreviewItem?,
    page: Int,
    prepareVideo: Boolean,
    selectedVideo: Boolean,
    original: PreviewItem?,
    originalReady: Boolean,
    onOriginalReady: () -> Unit,
    onOriginalError: () -> Unit,
) {
    val video = item?.isVideo() == true
    Box(
        modifier = Modifier
            .fillMaxSize()
            .onGloballyPositioned { coordinates ->
                val size = coordinates.size.toSize()
                val position = coordinates.positionInRoot()
                transformState.containerBounds =
                    if (size.width > 0f && size.height > 0f && position.isSpecified) Rect(position, size) else null
            },
    ) {
        Box(
            modifier = Modifier.fillMaxSize().graphicsLayer {
                alpha = if (state.showPage) 1F else 0F
                scaleX = scale.value
                scaleY = scale.value
                translationX = offsetX.value
                translationY = offsetY.value
            },
        ) {
            TransformContentView(transformState, Modifier.graphicsLayer { alpha = if (showViewer) 0F else 1F })
            val viewerMounted by viewerState.mountedFlow.collectAsState(initial = false)
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer { alpha = if (showViewer) 1F else 0F },
            ) {
                if (video && !viewerMounted) {
                    state.findTransformItem(item.id)?.let { cover ->
                        BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            val side = minOf(maxWidth, maxHeight, 360.dp)
                            Box(Modifier.size(side)) { cover.content() }
                        }
                    }
                }
                if (item != null && (!video || prepareVideo)) {
                    MediaViewer(
                        modifier = Modifier.fillMaxSize(),
                        pagerState = state.pagerState,
                        videoState = state.videoState,
                        page = page,
                        model = item,
                        state = viewerState,
                        boundClip = false,
                        original = original,
                        originalReady = originalReady,
                        onOriginalReady = onOriginalReady,
                        onOriginalError = onOriginalError,
                        gesture = GestureScope(
                            onTap = { state.showActions = !state.showActions },
                            onDoubleTap = {
                                scope.launch { viewerState.toggleScale(it) }
                                false
                            },
                            onLongPress = {},
                        ),
                    )
                }
            }
            if (showLoading && (!video || selectedVideo)) {
                val placeholder = PreviewerPlaceholder()
                var showLoadingIcon by remember { mutableStateOf(false) }
                LaunchedEffect(viewerMounted) {
                    if (!viewerMounted) {
                        delay(LOADING_GRACE_MILLIS)
                        showLoadingIcon = true
                    } else {
                        showLoadingIcon = false
                    }
                }
                AnimatedVisibility(
                    visible = showLoadingIcon,
                    enter = placeholder.enterTransition,
                    exit = placeholder.exitTransition,
                ) { placeholder.content() }
            }
        }
    }
}
