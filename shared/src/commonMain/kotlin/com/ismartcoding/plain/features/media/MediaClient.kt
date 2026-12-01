package com.ismartcoding.plain.features.media

import com.ismartcoding.plain.graphql.Mutation
import com.ismartcoding.plain.graphql.Query
import com.ismartcoding.plain.models.AudioItem
import com.ismartcoding.plain.models.ImageFileInfo
import com.ismartcoding.plain.models.VideoFileInfo
import com.ismartcoding.plain.rust.graphql.GraphqlClient
import com.ismartcoding.plain.rust.graphql.GraphqlApi

object MediaClient : MediaApi()

open class MediaApi internal constructor(protected val api: GraphqlClient = GraphqlApi) {
    suspend fun audioInfo(path: String): AudioItem =
        api.execute(Query.audioByPath(path))

    suspend fun lyricsByPath(path: String): String =
        api.execute(Query.audioLyricsByPath(path)).orEmpty()

    // PhotoKit rows supply their basic metadata; fileInfo requires a filesystem path.
    suspend fun videoInfo(path: String): VideoFileInfo? =
        if (isPhotoCatalogPath(path)) null else api.execute(Query.videoFileInfo(path))?.data

    suspend fun imageInfo(path: String): ImageFileInfo? =
        if (isPhotoCatalogPath(path)) null else api.execute(Query.imageFileInfo(path))?.data

    suspend fun durationMs(path: String): Long = readMediaDurationMs(path, api)
}
internal suspend fun readMediaDurationMs(
    path: String,
    api: GraphqlClient = GraphqlApi,
): Long {
    val info = api.execute(Query.audioDuration(path))
    return info?.data?.durationMs ?: 0L
}
