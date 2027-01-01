package com.ismartcoding.plain.ui.media.viewer.previewer

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.isSpecified
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.painter.ColorPainter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.toSize
import org.jetbrains.compose.resources.painterResource
import coil3.compose.AsyncImagePainter
import coil3.compose.LocalPlatformContext
import coil3.compose.rememberAsyncImagePainter
import coil3.request.ImageRequest
import coil3.request.crossfade
import coil3.network.HttpException
import com.ismartcoding.plain.features.chat.peer.ResourceSize
import com.ismartcoding.plain.lib.logcat.LogCat
import kotlin.math.roundToInt
import kotlin.time.Instant
import com.ismartcoding.plain.lib.extensions.isImageFast
import com.ismartcoding.plain.platform.files.isContentUri
import com.ismartcoding.plain.platform.files.localMediaPath
import com.ismartcoding.plain.platform.media.applyForceVideoDecoder
import com.ismartcoding.plain.platform.system.ThumbnailNetworkSchedule
import com.ismartcoding.plain.ui.media.ThumbnailPlaceholder
import com.ismartcoding.plain.ui.resources.Res as UiRes
import com.ismartcoding.plain.ui.resources.file_video as ui_drawable_file_video
import com.ismartcoding.plain.ui.resources.image as ui_drawable_image

@Composable
internal fun TransformImageViewWithUri(
    modifier: Modifier = Modifier,
    path: String, fileName: String, key: String, uri: String? = null,
    itemState: TransformItemState, previewerState: MediaPreviewerState,
    widthPx: Int, forceVideoDecoder: Boolean = false, version: Instant? = null,
    networkSchedule: ThumbnailNetworkSchedule? = null,
    showPlaceholder: Boolean = false,
    thumbHash: String? = null,
    resourceSize: ResourceSize = ResourceSize.SM,
) {
    val source = com.ismartcoding.plain.ui.navigation.LocalContentSource.current
    val managedThumbnail = if (source is com.ismartcoding.plain.rust.graphql.ContentSource.Remote && version != null) {
        val info = source.client.currentInfo
        remember(source, path, version, info.urlToken, info.tlsCertificateSha256, networkSchedule, resourceSize) {
            source.client.versionedThumbnail(path, resourceSize, version, networkSchedule)
        }
    } else null
    val resource = if (managedThumbnail == null) {
        com.ismartcoding.plain.ui.navigation.rememberContentResource(source, path, resourceSize, version).value
    } else null
    val localPhotoPlaceholder = if (showPlaceholder && thumbHash == null && fileName.isImageFast() &&
        source is com.ismartcoding.plain.rust.graphql.ContentSource.Local && uri?.let(::isContentUri) == true
    ) ColorPainter(MaterialTheme.colorScheme.surfaceContainerHighest) else null
    val model = if (source is com.ismartcoding.plain.rust.graphql.ContentSource.Local) {
        uri ?: remember(path) { path.localMediaPath() }
    } else managedThumbnail ?: resource?.getOrNull()
    val painter = rememberAsyncImagePainter(
        model = ImageRequest.Builder(LocalPlatformContext.current)
            .data(model)
            .size(widthPx)
            .apply { if (managedThumbnail != null || showPlaceholder) crossfade(false) }
            .applyForceVideoDecoder(forceVideoDecoder && source is com.ismartcoding.plain.rust.graphql.ContentSource.Local).build(),
        placeholder = localPhotoPlaceholder,
        error = localPhotoPlaceholder,
        onError = { state ->
            if (managedThumbnail != null || source is com.ismartcoding.plain.rust.graphql.ContentSource.Remote && resource?.isSuccess == true) {
                val cause = state.result.throwable
                val reason = if (cause is HttpException) "HTTP ${cause.response.code}" else cause::class.simpleName
                LogCat.w("Remote thumbnail request failed: $reason")
            }
        },
        filterQuality = FilterQuality.None
    )
    val imageState by painter.state.collectAsState()
    LaunchedEffect(imageState) {
        if (imageState is AsyncImagePainter.State.Success) itemState.updateIntrinsicSize(painter.intrinsicSize)
    }
    TransformImageView(modifier, key, itemState, previewerState) {
        val imageModifier = Modifier.fillMaxSize()
        val failed = resource?.isFailure == true || imageState is AsyncImagePainter.State.Error
        if (showPlaceholder && localPhotoPlaceholder == null && (failed || imageState !is AsyncImagePainter.State.Success)) {
            ThumbnailPlaceholder(
                thumbHash,
                if (failed) imageModifier.semantics { contentDescription = path } else imageModifier,
            )
        }
        when {
            failed && !showPlaceholder -> Image(
                modifier = imageModifier,
                painter = painterResource(if (fileName.isImageFast()) UiRes.drawable.ui_drawable_image else UiRes.drawable.ui_drawable_file_video),
                contentDescription = path,
                contentScale = ContentScale.Crop,
            )
            !failed || localPhotoPlaceholder != null -> Image(
                modifier = if (!showPlaceholder && fileName.endsWith(".svg", true)) {
                    imageModifier.background(Color.White)
                } else {
                    imageModifier
                },
                painter = painter,
                contentDescription = path,
                contentScale = ContentScale.Crop,
            )
        }
    }
}

@Composable
private fun TransformImageView(
    modifier: Modifier,
    key: String,
    itemState: TransformItemState,
    previewerState: MediaPreviewerState,
    content: @Composable () -> Unit,
) {
    val currentContent by rememberUpdatedState(content)
    DisposableEffect(previewerState, key, itemState) {
        itemState.content = { currentContent() }
        onDispose { previewerState.updateTransformItem(key, itemState, null) }
    }
    Box(
        modifier = modifier.fillMaxSize().onGloballyPositioned { coordinates ->
            val position = coordinates.positionInRoot()
            val bounds = if (position.isSpecified && !coordinates.boundsInRoot().isEmpty) {
                Rect(position, coordinates.size.toSize())
            } else null
            previewerState.updateTransformItem(key, itemState, bounds)
        },
    ) {
        val transform = previewerState.transformState
        if (transform?.itemState !== itemState || !transform.onAction) content()
    }
}

@Composable
internal fun TransformContentView(state: TransformContentState, modifier: Modifier) {
    val item = state.itemState
    if (!state.onAction || item == null) return
    val density = LocalDensity.current
    Box(
        modifier = modifier
            .absoluteOffset { IntOffset(state.offsetX.value.roundToInt(), state.offsetY.value.roundToInt()) }
            .size(
                with(density) { state.displayWidth.value.toDp() },
                with(density) { state.displayHeight.value.toDp() },
            )
            .graphicsLayer {
                transformOrigin = TransformOrigin(0F, 0F)
                scaleX = state.graphicScale.value
                scaleY = state.graphicScale.value
            },
    ) { item.content() }
}
