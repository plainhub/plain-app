@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package com.ismartcoding.plain.ui.media

import com.ismartcoding.plain.features.audio.AudioCommands
import com.ismartcoding.plain.features.chat.peer.ManagedThumbnailResourcesTest.Fixture
import com.ismartcoding.plain.models.AudioItem
import com.ismartcoding.plain.platform.files.withResourceFile
import com.ismartcoding.plain.platform.media.PhotoFile
import com.ismartcoding.plain.rust.graphql.ContentSource
import com.ismartcoding.plain.ui.files.text.TextFileViewModel
import com.ismartcoding.plain.ui.platform.media.tryDecodeQrCode
import kotlinx.coroutines.test.runTest
import platform.Foundation.NSTemporaryDirectory
import platform.Foundation.NSUUID
import platform.posix.*
import kotlin.test.*

class MediaResourceRegressionTest {
    @Test
    fun resolvedFileAudioGoesStraightToPlaybackSettings() = runTest {
        val queries = mutableListOf<String>()
        val source = ContentSource.Remote(Fixture().client { query ->
            if ("audio" in query) {
                queries.add(query)
                error("Stop before rendering")
            }
        })
        val audio = AudioItem(title = "Track", artist = "", path = "/track.mp3", durationMs = 1000)
        assertFails { AudioCommands.play(audio, source) }
        assertTrue("audioPlayback" in queries.single(), queries.toString())
    }

    @Test
    fun qrScanRequestsLargePreview() = runTest {
        val source = ContentSource.Remote(Fixture().client())
        var url = ""
        tryDecodeQrCode("/image.jpg", source) { url = it.url; null }
        assertTrue("&size=LG" in url, url)
    }

    @Test
    fun remoteEditorWritesWithoutDownloadingAgain() = runTest {
        val source = ContentSource.Remote(Fixture().client())
        var reads = 0
        var writes = 0
        val page = TextFileViewModel(source, download = { reads++; it }, upload = { path, chunks ->
            assertEquals("/note.txt", path)
            assertEquals("new", chunks.next().decodeToString())
            ++writes == 1
        })
        repeat(2) {
            assertEquals(it == 0, page.fileIO.writeByteChunksStreaming("/note.txt", listOf("new".encodeToByteArray()).iterator()))
        }
        assertEquals(2, writes)
        assertEquals(0, reads)
    }

    @Test
    fun photoVideoOpensSeekableFileWithoutStaging() = runTest {
        val path = NSTemporaryDirectory() + NSUUID().UUIDString + ".mov"
        val file = checkNotNull(fopen(path, "wb"))
        fputs("video", file)
        fclose(file)
        try {
            var opens = 0
            withResourceFile("ph://fixture", openPhoto = { opens++; PhotoFile.Video(path) }) { fd, _ ->
                assertEquals(1, opens)
                val writer = checkNotNull(fopen(path, "ab"))
                fputs("!", writer)
                fclose(writer)
                assertEquals(6L, lseek(fd, 0L, SEEK_END))
                assertEquals(1L, lseek(fd, 1L, SEEK_SET))
            }
        } finally {
            unlink(path)
        }
    }
}
