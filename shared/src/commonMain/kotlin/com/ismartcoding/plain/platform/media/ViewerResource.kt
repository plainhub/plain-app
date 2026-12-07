package com.ismartcoding.plain.platform.media

import com.ismartcoding.plain.features.files.RemoteFiles
import com.ismartcoding.plain.models.ManagedResource
import com.ismartcoding.plain.models.ManagedThumbnail

internal data class ViewerResource(
    val path: String,
    val tlsCertificateSha256: String?,
    val thumbnail: ManagedThumbnail? = null,
)
internal expect fun viewerResourceRequiresDownload(video: Boolean, size: Long): Boolean
internal suspend fun prepareViewerResource(
    resource: ManagedResource,
    name: String,
    video: Boolean,
    size: Long,
    reportProgress: Boolean,
): ViewerResource =
    if (viewerResourceRequiresDownload(video, size)) {
        ViewerResource(RemoteFiles.download(resource.url, name, resource.tlsCertificateSha256, reportProgress), null)
    } else {
        ViewerResource(resource.url, resource.tlsCertificateSha256)
    }
