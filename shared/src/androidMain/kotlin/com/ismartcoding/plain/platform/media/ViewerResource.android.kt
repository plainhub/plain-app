package com.ismartcoding.plain.platform.media

internal const val TILED_IMAGE_MIN_BYTES = 2_000_000L

internal actual fun imageRequiresLocalFile(size: Long): Boolean = size > TILED_IMAGE_MIN_BYTES
