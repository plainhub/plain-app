package com.ismartcoding.plain.features.media

import com.ismartcoding.plain.rust.graphql.graphqlClient
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class PhotoCatalogMetadataClientTest {
    @Test
    fun photo_catalog_details_do_not_stat_an_opaque_system_identifier() = runTest {
        val paths = mutableListOf<String>()
        val media = MediaApi(graphqlClient(query = { request ->
            val path = (request.variables.getValue("path") as JsonPrimitive).content
            check(!path.startsWith("ph://")) { "absolute file path required" }
            paths += path
            JsonObject(mapOf("fileInfo" to JsonNull))
        }))

        assertNull(media.imageInfo("ph://synthetic-image/L0/001"))
        assertNull(media.videoInfo("ph://synthetic-video/L0/001"))
        assertEquals(emptyList(), paths)
        media.imageInfo("/fixture/photo.jpg")
        media.videoInfo("/fixture/clip.mov")
        assertEquals(listOf("/fixture/photo.jpg", "/fixture/clip.mov"), paths)
    }
}
