package com.ismartcoding.plain.platform.media

import com.ismartcoding.plain.models.ManagedResource
import com.ismartcoding.plain.models.ManagedThumbnail

internal data class ViewerResource(
    val path: String,
    val tlsCertificateSha256: String?,
    val thumbnail: ManagedThumbnail? = null,
)
internal expect fun viewerResourceRequiresDownload(video: Boolean, size: Long): Boolean
internal expect suspend fun prepareViewerResource(resource: ManagedResource, name: String, video: Boolean, size: Long): ViewerResource
