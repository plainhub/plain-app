package com.ismartcoding.plain.ui.media

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImagePainter
import coil3.compose.LocalPlatformContext
import coil3.compose.rememberAsyncImagePainter
import coil3.request.ImageRequest
import com.ismartcoding.plain.features.chat.peer.ResourceSize
import com.ismartcoding.plain.lib.extensions.isVideoFast
import com.ismartcoding.plain.models.MediaBucketCover
import com.ismartcoding.plain.platform.media.applyForceVideoDecoder
import com.ismartcoding.plain.platform.system.DataType
import com.ismartcoding.plain.rust.graphql.ContentSource
import com.ismartcoding.plain.ui.base.PIcon
import com.ismartcoding.plain.ui.extensions.rememberImageResource
import com.ismartcoding.plain.ui.navigation.LocalContentSource
import com.ismartcoding.plain.ui.platform.media.loadAudioCoverBitmap
import com.ismartcoding.plain.ui.resources.Res as UiRes
import com.ismartcoding.plain.ui.resources.folder
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import org.jetbrains.compose.resources.painterResource

@Composable
fun MediaThumbnailGrid(
    items: List<MediaBucketCover>,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    dataType: DataType = DataType.DEFAULT,
    placeholder: (@Composable () -> Unit)? = null,
) {
    val covers = remember(items) { items.take(4) }
    val versions = remember(covers) { covers.map { it.path to it.updatedAt } }
    val source = LocalContentSource.current
    val useLocalAudioCover = source == ContentSource.Local && dataType == DataType.AUDIO
    val semantics = if (contentDescription == null) Modifier else Modifier.semantics {
        this.contentDescription = contentDescription
    }

    BoxWithConstraints(modifier.then(semantics), contentAlignment = Alignment.Center) {
        val previewSize = minOf(maxWidth, maxHeight)
        val requestPixels = with(LocalDensity.current) { previewSize.roundToPx().coerceAtLeast(1) }
        val resourceSize = if (requestPixels <= 128) ResourceSize.XS else ResourceSize.SM
        val remoteThumbnails = if (source is ContentSource.Remote && covers.isNotEmpty()) {
            val info = source.client.currentInfo
            key(source, versions, resourceSize, info.urlToken, info.tlsCertificateSha256) {
                val scope = rememberCoroutineScope()
                remember {
                    val resources = scope.async(start = CoroutineStart.LAZY) {
                        try {
                            Result.success(source.client.folderThumbnailResources(covers, resourceSize))
                        } catch (canceled: CancellationException) {
                            throw canceled
                        } catch (error: Exception) {
                            Result.failure(error)
                        }
                    }
                    covers.associate { cover ->
                        cover.path to source.client.versionedThumbnail(cover.path, resourceSize, cover.updatedAt) {
                            resources.await().getOrThrow().getValue(cover.path)
                        }
                    }
                }
            }
        } else {
            emptyMap()
        }

        val context = LocalPlatformContext.current
        var pending = false
        val loaded = covers.mapNotNull { cover ->
            val path = cover.path
            key(path, cover.updatedAt) {
                if (useLocalAudioCover) {
                    val artwork by produceState<ImageBitmap?>(null) {
                        value = loadAudioCoverBitmap(path)
                    }
                    remember(artwork) { artwork?.let { BitmapPainter(it) } }
                } else {
                    val data = if (source is ContentSource.Remote) {
                        remoteThumbnails[path]
                    } else {
                        rememberImageResource(path, source)
                    }
                    val request = remember(context, source, path, data, requestPixels) {
                        ImageRequest.Builder(context)
                            .data(data)
                            .size(requestPixels)
                            .applyForceVideoDecoder(source == ContentSource.Local && path.isVideoFast())
                            .build()
                    }
                    val painter = rememberAsyncImagePainter(request)
                    val state by painter.state.collectAsState()
                    when (state) {
                        is AsyncImagePainter.State.Success -> painter
                        is AsyncImagePainter.State.Error -> null
                        else -> {
                            pending = true
                            null
                        }
                    }
                }
            }
        }

        val painters = if (dataType == DataType.IMAGE && pending) emptyList() else loaded
        val frame = Modifier.size(previewSize).clip(CircleShape)
        if (painters.isEmpty() && placeholder != null) {
            placeholder()
        } else if (painters.isEmpty()) {
            Box(
                modifier = frame.background(MaterialTheme.colorScheme.surfaceContainerHighest),
                contentAlignment = Alignment.Center,
            ) {
                PIcon(
                    icon = painterResource(UiRes.drawable.folder),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.size(24.dp),
                )
            }
        } else {
            val rows = if (painters.size == 3) listOf(painters.take(1), painters.drop(1)) else painters.chunked(2)
            Column(frame) {
                for (row in rows) {
                    Row(Modifier.fillMaxWidth().weight(1f)) {
                        for (painter in row) {
                            Image(
                                painter,
                                contentDescription = null,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.weight(1f).fillMaxHeight(),
                            )
                        }
                    }
                }
            }
        }
    }
}
