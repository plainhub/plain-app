package com.ismartcoding.plain.ui.audio

import com.ismartcoding.plain.features.chat.peer.ManagedDeviceClient
import com.ismartcoding.plain.features.nearby.PeerStatus
import com.ismartcoding.plain.lib.JsonHelper
import com.ismartcoding.plain.models.Peer
import com.ismartcoding.plain.platform.system.DeviceType
import com.ismartcoding.plain.rust.graphql.ContentSource
import com.ismartcoding.plain.rust.graphql.GraphqlResponse
import com.ismartcoding.plain.rust.graphql.PeerHttpClient
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.time.Instant

class PlaylistAddItemsViewModelTest {
    @Test
    fun loadsBeyondTheOldLimitWithoutRepeatingPages() = runTest {
        val fixture = Fixture()
        val picker = fixture.picker()
        picker.loadAsync("playlist")
        repeat(10) { picker.nextPage.value?.let { picker.moreAsync(it) } }
        assertEquals((0..500).map { "track-$it" }, picker.items.value.map { it.id })
        assertEquals(listOf(0, 100, 200, 300, 400, 500), fixture.pages.map { it.second })
        assertNull(picker.nextPage.value)
    }

    @Test
    fun searchPagesReplaceTheOldQueryButSavingKeepsSelectionsFromBoth() = runTest {
        val fixture = Fixture()
        val picker = fixture.picker()
        picker.loadAsync("playlist")
        val oldCursor = assertNotNull(picker.nextPage.value)
        picker.toggle("track-1")
        picker.toggle("track-0")

        picker.queryText.value = "needle"
        picker.searchAsync()
        picker.moreAsync(oldCursor)
        picker.moreAsync(assertNotNull(picker.nextPage.value))
        assertEquals(101, picker.items.value.size)
        assertEquals("match-100", picker.items.value.last().id)
        assertEquals(listOf(0, 0, 100), fixture.pages.map { it.second })
        picker.toggle("match-100")

        picker.save("playlist")
        assertEquals(
            listOf("add" to "ids:=track-1,match-100", "remove" to "ids:=track-0"),
            fixture.saved,
        )
        assertNull(picker.nextPage.value)
    }

    private class Fixture {
        val pages = mutableListOf<Pair<String, Int>>()
        val saved = mutableListOf<Pair<String, String>>()

        suspend fun picker(): PlaylistAddItemsViewModel {
            val now = Instant.fromEpochMilliseconds(0)
            val peer = Peer(
                id = "fixture-peer", name = "Fixture", ip = "device.test", port = 8443,
                status = PeerStatus.PAIRED, deviceType = DeviceType.COMPUTER,
                createdAt = now, updatedAt = now, publicKey = "fixture-key", token = "fixture-token",
            )
            val http = PeerHttpClient(peer, peers = { listOf(peer) }, executeGraphql = { _, operation ->
                val vars = operation.variables
                val response = when {
                    "app {" in operation.query ->
                        """{"app":{"deviceName":"Fixture","capabilities":[],"access":["AUDIO"],"appDir":"app://","downloadsDir":"/downloads","urlToken":"fixture-resource","tlsCertificateSha256":"fixture-certificate"}}"""
                    "audioPlaylistItems(" in operation.query ->
                        """{"audioPlaylistItems":[{"mediaId":"track-0","title":"First","artist":"Fixture","path":"/music/track-0.wav","durationMs":1234}]}"""
                    "audios(" in operation.query -> {
                        val query = vars.getValue("query").jsonPrimitive.content
                        val offset = vars.getValue("offset").jsonPrimitive.int
                        val limit = vars.getValue("limit").jsonPrimitive.int
                        pages += query to offset
                        val filtered = "needle" in query
                        val total = if (filtered) 101 else 501
                        val kind = if (filtered) "match" else "track"
                        val rows = (offset until minOf(offset + limit, total)).joinToString(",") { audio("$kind-$it") }
                        """{"audios":[$rows]}"""
                    }
                    "addAudioPlaylistItems(" in operation.query -> {
                        saved += "add" to vars.getValue("query").jsonPrimitive.content
                        """{"addAudioPlaylistItems":true}"""
                    }
                    "removeAudioPlaylistItems(" in operation.query -> {
                        saved += "remove" to vars.getValue("query").jsonPrimitive.content
                        """{"removeAudioPlaylistItems":{"affectedCount":1}}"""
                    }
                    else -> error("Unexpected GraphQL operation")
                }
                GraphqlResponse(data = JsonHelper.jsonDecode(response))
            })
            return PlaylistAddItemsViewModel(ContentSource.Remote(ManagedDeviceClient.load(peer, http)))
        }

        private fun audio(id: String) = """{"id":"$id","title":"$id","artist":"Fixture","path":"/music/$id.wav","durationMs":1234,"size":2000,"bucketId":"music","albumId":"album","albumFileId":"cover","createdAt":"2026-01-01T00:00:00Z","updatedAt":"2026-01-01T00:00:00Z","isFavorite":false}"""
    }
}
