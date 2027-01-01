package com.ismartcoding.plain.ui.media.viewer

import com.ismartcoding.plain.rust.graphql.ContentSource
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf

import com.ismartcoding.plain.ui.extensions.getRotatedSize
import com.ismartcoding.plain.models.Video as MediaVideo
import com.ismartcoding.plain.models.Image as MediaImage
import androidx.compose.ui.unit.IntSize
import com.ismartcoding.plain.features.chat.models.MessageFile
import com.ismartcoding.plain.features.chat.peer.ResourceSize
import com.ismartcoding.plain.models.ManagedResource
import com.ismartcoding.plain.features.media.MediaType
import com.ismartcoding.plain.features.media.fileMimeType
import com.ismartcoding.plain.models.MediaItem
import com.ismartcoding.plain.IData
import com.ismartcoding.plain.lib.extensions.getMimeType
import com.ismartcoding.plain.lib.extensions.isImageFast
import com.ismartcoding.plain.lib.extensions.isVideoFast
import com.ismartcoding.plain.lib.extensions.isUrl
import com.ismartcoding.plain.platform.files.isSystemFolderPath
import com.ismartcoding.plain.platform.files.fileToUriString
import com.ismartcoding.plain.platform.media.ViewerResource
import com.ismartcoding.plain.platform.media.prepareViewerResource
import com.ismartcoding.plain.platform.media.imageRequiresLocalFile
import kotlin.text.ifEmpty

data class PreviewItem(
    val id: String,
    var path: String = "",
    var size: Long = 0L,
    val mediaId: String = "",
    val source: ContentSource = ContentSource.Local,
    val data: IData? = null, // MessageFile, MediaVideo, MediaImage
    val pickedMediaType: MediaType? = null,
    private val useRemoteThumbnail: Boolean = false,
    private val reportDownloadProgress: Boolean = true,
) {
    private var remoteResource by mutableStateOf<ViewerResource?>(null)
    private val localPath get() = if (path.isSystemFolderPath()) fileToUriString(path) else path
    val resourcePath: String get() = if (source is ContentSource.Local) localPath else remoteResource?.path.orEmpty()

    val imageModel: Any? get() = if (source is ContentSource.Local) localPath else remoteResource?.let { value ->
        value.tlsCertificateSha256?.let { ManagedResource(value.path, it, value.thumbnail) } ?: value.path
    }
    val tlsCertificateSha256: String? get() = remoteResource?.tlsCertificateSha256
    private val isDirectResource: Boolean get() = path.isUrl() || path.startsWith("data:", true)
    internal val requiresResourceDownload: Boolean
        get() = source is ContentSource.Remote && !isDirectResource && !useRemoteThumbnail && !isVideo() && imageRequiresLocalFile(size)

    internal val canShowOriginal: Boolean
        get() = source is ContentSource.Remote && useRemoteThumbnail && !isDirectResource

    internal fun originalForViewer(): PreviewItem? =
        if (canShowOriginal) copy(useRemoteThumbnail = false, reportDownloadProgress = false) else null

    suspend fun prepareResource() {
        if (source !is ContentSource.Remote) return
        remoteResource = when {
            isDirectResource -> ViewerResource(path, null)
            useRemoteThumbnail -> {
                val preview = source.client.resource(path, ResourceSize.LG, version = (data as? MediaImage)?.updatedAt)
                ViewerResource(preview.url, preview.tlsCertificateSha256, preview.thumbnail)
            }
            else -> prepareViewerResource(
                source.client.resource(path), path.substringAfterLast('/'), requiresResourceDownload, reportDownloadProgress,
            )
        }
    }

    var intrinsicSize: IntSize = IntSize.Zero
    var rotation: Int = -1

    init {
        useCatalogGeometry(data)
    }

    private fun useCatalogGeometry(model: IData?) {
        when (model) {
            is MediaImage -> {
                intrinsicSize = model.getRotatedSize()
                rotation = model.rotation
            }
            is MediaVideo -> {
                intrinsicSize = model.getRotatedSize()
                rotation = model.rotation
            }
        }
    }

    fun isVideo(): Boolean {
        pickedMediaType?.let { return it == MediaType.VIDEO }
        if (path.isVideoFast()) return true
        return when (val d = data) {
            is MessageFile -> d.fileName.isVideoFast()
            is MediaVideo -> true
            else -> false
        }
    }

    fun getMimeType(): String {
        return when (val item = data) {
            is MediaItem -> item.fileMimeType(path)
            else -> path.getMimeType().ifEmpty {
                if (item is MessageFile) item.fileName.getMimeType() else ""
            }
        }
    }

    fun isImage(): Boolean {
        pickedMediaType?.let { return it == MediaType.IMAGE }
        if (path.isImageFast()) return true
        return when (val d = data) {
            is MessageFile -> d.fileName.isImageFast()
            is MediaImage -> true
            else -> false
        }
    }

    suspend fun initAsync(m: MediaImage) {
        useCatalogGeometry(m)
        if (intrinsicSize == IntSize.Zero) {
            initImageAsync()
        }
    }

    suspend fun initImageAsync() {
        val meta = source.media.imageInfo(path) ?: return
        rotation = meta.rotation
        intrinsicSize = IntSize(meta.width, meta.height)
    }

    suspend fun initVideoAsync() {
        resolveVideoIntrinsicSize()
    }

    private suspend fun resolveVideoIntrinsicSize() {
        val meta = source.media.videoInfo(path) ?: return
        rotation = meta.rotation
        intrinsicSize = if (rotation == 90 || rotation == 270) {
            IntSize(meta.height, meta.width)
        } else {
            IntSize(meta.width, meta.height)
        }
    }

    suspend fun initAsync(m: MediaVideo) {
        useCatalogGeometry(m)
        if (intrinsicSize == IntSize.Zero) {
            resolveVideoIntrinsicSize()
        }
    }

    suspend fun initAsync(item: MessageFile) {
        if (item.fileName.isImageFast()) {
            val meta = source.media.imageInfo(path)
            rotation = meta?.rotation ?: 0
            intrinsicSize = if (item.width > 0 && item.height > 0) {
                IntSize(item.width, item.height)
            } else {
                meta?.let { IntSize(it.width, it.height) } ?: IntSize.Zero
            }
        } else {
            if (item.width > 0 && item.height > 0) {
                val meta = source.media.videoInfo(path) ?: return
                rotation = meta.rotation
                intrinsicSize = IntSize(item.width, item.height)
            } else {
                resolveVideoIntrinsicSize()
            }
        }
    }
}

object ItemType {
    const val UNKNOWN = -1
    const val IMAGE = 2
    const val VIDEO = 3
}
