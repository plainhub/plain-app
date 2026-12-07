package com.ismartcoding.plain.platform.media

internal const val TILED_IMAGE_MIN_BYTES = 2_000_000L

internal actual fun viewerResourceRequiresDownload(video: Boolean, size: Long): Boolean = !video && size > TILED_IMAGE_MIN_BYTES
