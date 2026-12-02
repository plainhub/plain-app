package com.ismartcoding.plain.ui.shares.browser

import com.ismartcoding.plain.features.files.FilesApi
import com.ismartcoding.plain.lib.JsonHelper
import com.ismartcoding.plain.ui.files.components.inlineAudioPath
import com.ismartcoding.plain.models.File
import com.ismartcoding.plain.rust.graphql.GraphqlError
import com.ismartcoding.plain.rust.graphql.GraphqlClient
import com.ismartcoding.plain.rust.graphql.GraphqlResponse
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.time.Instant

class SharePreviewTest {
    private val entry = File(name = "note.txt", path = "https://device.test/s/share/note.txt#key", url = "https://device.test/fs?id=s.encrypted&action=DOWNLOAD", createdAt = null, updatedAt = Instant.fromEpochMilliseconds(1234), size = 8, isDir = false, childCount = 0)

    @Test
    fun sharedAudioRowMatchesThePlayedCacheFileNotTheShareUrl() = runTest {
        val song = entry.copy(name = "song.mp3", path = "https://device.test/s/share/song.mp3#key")
        val cachedPath = "/owned/cache/song.mp3"
        val files = FilesApi(GraphqlClient {
            GraphqlResponse(data = JsonHelper.jsonDecode("""{"copyFileToDirectory":"$cachedPath"}"""))
        }, upload = { _, _ -> error("unexpected upload") })

        val copied = SharePreview.copy(song, directory = "/owned/cache", files = files)
        assertEquals(cachedPath, song.inlineAudioPath(copied, cachedPath))
        assertNull(song.inlineAudioPath(null, cachedPath))
        assertNull(song.inlineAudioPath(copied, "/owned/cache/another.mp3"))
        assertNull(song.copy(isDir = true).inlineAudioPath(copied, cachedPath))
        assertEquals(cachedPath, song.copy(path = cachedPath).inlineAudioPath(cachedPath, cachedPath))
    }

    @Test
    fun original_and_versioned_thumbnail_use_generic_copy_with_current_cache_destination() = runTest {
        val sources = mutableListOf<String>()
        val files = FilesApi(GraphqlClient { operation ->
            assertEquals(JsonHelper.jsonEncodeToElement("/owned/cache"), operation.variables["directory"])
            sources += operation.variables["src"].toString().trim('"')
            GraphqlResponse(data = JsonHelper.jsonDecode("""{"copyFileToDirectory":"/owned/cache/output.txt"}"""))
        }, upload = { _, _ -> error("unexpected upload") })
        assertEquals("/owned/cache/output.txt", SharePreview.copy(entry, directory = "/owned/cache", files = files))
        SharePreview.copy(entry, thumbnail = true, directory = "/owned/cache", files = files)
        assertEquals(listOf(entry.url, "https://device.test/fs?id=s.encrypted&action=PREVIEW&size=SM&v=1234"), sources)
    }

    @Test
    fun unsuccessful_copy_does_not_open_a_remote_path() = runTest {
        val files = FilesApi(GraphqlClient { GraphqlResponse(errors = listOf(GraphqlError("cannot copy or move into source"))) }, upload = { _, _ -> error("unexpected upload") })
        val error = assertFailsWith<IllegalStateException> { SharePreview.copy(entry, directory = "/owned/cache", files = files) }
        assertEquals("cannot copy or move into source", error.message)
    }
}
