package com.ismartcoding.plain.ui.shares.browser

import com.ismartcoding.plain.models.File
import com.ismartcoding.plain.rust.graphql.ContentSource
import com.ismartcoding.plain.platform.system.cacheDirPath

internal object SharePreview {
    suspend fun copy(entry: File, thumbnail: Boolean = false, directory: String = cacheDirPath(), files: com.ismartcoding.plain.features.files.FilesApi = ContentSource.Local.files): String {
        val reference = if (thumbnail) {
            entry.path.replaceFirst("#", "?action=PREVIEW&size=SM&v=${entry.updatedAt.toEpochMilliseconds()}#")
        } else entry.path
        return files.copyToDirectory(reference, directory, if (thumbnail) "thumbnail" else entry.name).also { check(it.isNotEmpty()) { "Share preview unavailable" } }
    }
}
