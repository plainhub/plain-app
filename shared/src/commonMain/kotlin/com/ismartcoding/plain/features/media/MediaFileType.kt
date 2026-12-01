package com.ismartcoding.plain.features.media

import com.ismartcoding.plain.lib.extensions.getMimeType
import com.ismartcoding.plain.models.MediaItem

internal fun MediaItem.fileMimeType(path: String = this.path): String {
    if (!path.startsWith("ph://")) return path.getMimeType()
    return if (title.endsWith(".heic", ignoreCase = true)) "image/heic" else title.getMimeType()
}
