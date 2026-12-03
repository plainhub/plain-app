package com.ismartcoding.plain.platform.files

import com.ismartcoding.plain.graphql.Mutation
import com.ismartcoding.plain.graphql.Query
import com.ismartcoding.plain.models.VolumeBookmark
import com.ismartcoding.plain.rust.graphql.GraphqlApi
import kotlinx.coroutines.runBlocking

object IosVolumeBookmarks {
    @Throws(Exception::class)
    fun list(): List<VolumeBookmark> = runBlocking { GraphqlApi.execute(Query.volumeBookmarks()) }

    @Throws(Exception::class)
    fun save(id: String?, path: String, bookmark: String): VolumeBookmark =
        runBlocking { GraphqlApi.execute(Mutation.saveVolumeBookmark(id, path, bookmark)) }

    @Throws(Exception::class)
    fun rename(id: String, alias: String): String =
        runBlocking { GraphqlApi.execute(Mutation.setVolumeBookmarkAlias(id, alias)) }

    @Throws(Exception::class)
    fun remove(id: String) {
        runBlocking { GraphqlApi.execute(Mutation.deleteVolumeBookmark(id)) }
    }
}
