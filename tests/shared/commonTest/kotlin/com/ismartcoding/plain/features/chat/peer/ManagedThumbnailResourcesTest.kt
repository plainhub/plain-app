package com.ismartcoding.plain.features.chat.peer

import com.ismartcoding.plain.features.nearby.PeerStatus
import com.ismartcoding.plain.lib.JsonHelper
import com.ismartcoding.plain.models.Peer
import com.ismartcoding.plain.models.Image
import com.ismartcoding.plain.models.Video
import com.ismartcoding.plain.models.MediaBucketCover
import com.ismartcoding.plain.platform.system.DeviceType
import com.ismartcoding.plain.platform.system.imageCacheKey
import com.ismartcoding.plain.platform.system.thumbnailDiskCacheKey
import com.ismartcoding.plain.rust.graphql.PeerHttpClient
import com.ismartcoding.plain.rust.graphql.ContentSource
import com.ismartcoding.plain.ui.media.MediaPreviewData
import com.ismartcoding.plain.ui.media.viewer.previewer.TransformItemState
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertFailsWith
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.time.Instant

class ManagedThumbnailResourcesTest {
    private val version = Instant.fromEpochMilliseconds(10)
    private fun covers(vararg paths: String) = paths.map { MediaBucketCover(it, version, null) }

    @Test
    fun folder_covers_share_a_peer_check_and_reuse_file_ids() = runTest {
        val fixture = Fixture()
        val client = fixture.client()
        val photo = "/fixtures/cover.jpg"
        val video = "/fixtures/cover.mov"
        val covers = client.folderThumbnailResources(covers(photo, video, photo), ResourceSize.XS)

        assertEquals(listOf(photo, video), covers.keys.toList())
        assertEquals("https://media.test:8443/fs?id=reference-1&action=PREVIEW&size=XS&v=1970-01-01T00%3A00%3A00.010Z", covers.getValue(photo).url)
        assertEquals("https://media.test:8443/fs?id=reference-2&action=PREVIEW&size=XS&v=1970-01-01T00%3A00%3A00.010Z", covers.getValue(video).url)
        assertEquals(1, fixture.peerChecks)
        assertEquals(2, fixture.encryptions)
        assertEquals(covers, client.folderThumbnailResources(covers(photo, video), ResourceSize.XS))
        assertEquals(2, fixture.peerChecks)
        assertEquals(2, fixture.encryptions)

        fixture.peer = fixture.peer.copy(token = "revoked-pairing")
        assertFailsWith<IllegalStateException> { client.folderThumbnailResources(covers(video), ResourceSize.XS) }
        assertEquals(2, fixture.encryptions)
    }

    @Test
    fun thumbnail_disk_identity_survives_client_reload_and_changes_with_version_or_authority() = runTest {
        val fixture = Fixture()
        val photo = "/fixtures/cover.jpg"
        val originalClient = fixture.client()
        val first = originalClient.folderThumbnailResources(covers(photo), ResourceSize.XS).getValue(photo)
        val firstKey = assertNotNull(first.thumbnailDiskCacheKey())
        assertEquals(firstKey, first.imageCacheKey())
        assertNull(originalClient.resource(photo).thumbnailDiskCacheKey())

        fixture.peer = fixture.peer.copy(ip = "new-address.test")
        val reloaded = fixture.client().folderThumbnailResources(covers(photo), ResourceSize.XS).getValue(photo)
        assertNotEquals(first.url, reloaded.url)
        assertEquals(firstKey, reloaded.thumbnailDiskCacheKey())

        val firstVersion = originalClient.resource(photo, ResourceSize.SM, version = Instant.fromEpochMilliseconds(1))
        val laterVersion = originalClient.resource(photo, ResourceSize.SM, version = Instant.fromEpochMilliseconds(2))
        assertEquals(firstVersion.thumbnailDiskCacheKey(), firstVersion.imageCacheKey())
        assertNotEquals(firstVersion.imageCacheKey(), laterVersion.imageCacheKey())
        assertNotEquals(firstKey, first.copy(tlsCertificateSha256 = "new-certificate").thumbnailDiskCacheKey())

        fixture.urlToken = "rotated-resource-token"
        originalClient.info()
        assertNotEquals(firstKey, originalClient.folderThumbnailResources(covers(photo), ResourceSize.XS).getValue(photo).thumbnailDiskCacheKey())
    }

    @Test
    fun remote_album_opens_and_swipes_using_large_previews_without_downloading_originals() = runTest {
        val source = ContentSource.Remote(Fixture().client())
        val photos = listOf(100_000L, 8_000_000L).mapIndexed { index, bytes ->
            Image("photo-$index", "Photo $index", "/fixtures/photo-$index.jpg", bytes, "photos",
                version, version, null, width = 4000, height = 3000)
        }
        val previous = MediaPreviewData.items
        try {
            MediaPreviewData.setDataAsync(TransformItemState(), photos, photos.first(), source)
            assertEquals(photos.map { it.id }, MediaPreviewData.items.map { it.id })
            MediaPreviewData.items.forEachIndexed { index, photo ->
                assertFalse(photo.requiresResourceDownload)
                photo.prepareResource()
                assertEquals(
                    "https://media.test:8443/fs?id=reference-${index + 1}&action=PREVIEW&size=LG&v=1970-01-01T00%3A00%3A00.010Z",
                    photo.resourcePath,
                )
                assertEquals("fixture-certificate", photo.tlsCertificateSha256)
                assertEquals(photos[index].path, photo.path)
            }
        } finally {
            MediaPreviewData.items = previous
        }
    }

    @Test
    fun remote_album_original_is_opt_in_and_leaves_both_previews_unchanged() = runTest {
        val source = ContentSource.Remote(Fixture().client())
        val photos = (0..1).map { index ->
            Image("photo-$index", "Photo $index", "/fixtures/photo-$index.jpg", 100_000, "photos",
                version, version, null, width = 4000, height = 3000)
        }
        val previous = MediaPreviewData.items
        try {
            MediaPreviewData.setDataAsync(TransformItemState(), photos, photos.first(), source)
            val (first, next) = MediaPreviewData.items
            first.prepareResource()
            next.prepareResource()
            val previews = listOf(first.resourcePath, next.resourcePath)
            val original = assertNotNull(first.originalForViewer())
            assertEquals("", original.resourcePath)
            original.prepareResource()
            assertEquals("https://media.test:8443/fs?id=reference-1&action=PREVIEW", original.resourcePath)
            assertEquals("fixture-certificate", original.tlsCertificateSha256)
            assertEquals(previews, listOf(first.resourcePath, next.resourcePath))
            assertNull(first.copy(source = ContentSource.Local).originalForViewer())
            assertNull(first.copy(path = "https://example.test/photo.jpg").originalForViewer())
            assertNull(original.originalForViewer())
        } finally {
            MediaPreviewData.items = previous
        }
    }

    @Test
    fun remote_video_grid_passes_the_pinned_stream_to_the_player_without_downloading() = runTest {
        val source = ContentSource.Remote(Fixture().client())
        val clip = Video("clip", "Clip", "/fixtures/clip.mp4", 120_000, 500_000_000, "videos",
            version, version, null, width = 1920, height = 1080)
        val previous = MediaPreviewData.items
        try {
            MediaPreviewData.setDataAsync(TransformItemState(), listOf(clip), clip, source)
            val item = MediaPreviewData.items.single()
            assertFalse(item.requiresResourceDownload)
            item.prepareResource()
            assertEquals("https://media.test:8443/fs?id=reference-1&action=PREVIEW", item.resourcePath)
            assertEquals("fixture-certificate", item.tlsCertificateSha256)
            assertEquals(clip.id, item.mediaId)
        } finally {
            MediaPreviewData.items = previous
        }
    }

    internal class Fixture {
        var peer = Peer(
            id = "folder-cover-peer", name = "Media", ip = "media.test", port = 8443, status = PeerStatus.PAIRED,
            deviceType = DeviceType.COMPUTER, publicKey = "fixture-key", token = "fixture-pairing-token",
            createdAt = Instant.fromEpochMilliseconds(0), updatedAt = Instant.fromEpochMilliseconds(0),
        )
        var peerChecks = 0
        var encryptions = 0
        var urlToken = "resource-token"

        suspend fun client(onQuery: (String) -> Unit = {}): ManagedDeviceClient {
            val http = PeerHttpClient(
                peer,
                peers = { peerChecks++; listOf(peer) },
                clientId = { "fixture-client" },
                encryptResourceReference = { _, _, _ -> "reference-${++encryptions}" },
                executeGraphql = { _, operation ->
                    onQuery(operation.query)
                    JsonHelper.jsonDecode("""{"data":{"app":{"deviceName":"Media","capabilities":[],"access":["VIDEOS"],"appDir":"app://","downloadsDir":"/downloads","urlToken":"$urlToken","tlsCertificateSha256":"fixture-certificate"}}}""")
                },
            )
            return ManagedDeviceClient.load(peer, http).also { peerChecks = 0 }
        }
    }
}
