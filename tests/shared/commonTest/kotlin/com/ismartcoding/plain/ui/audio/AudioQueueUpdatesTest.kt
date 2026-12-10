package com.ismartcoding.plain.ui.audio

import androidx.lifecycle.ViewModelStore
import com.ismartcoding.plain.features.chat.peer.ManagedDeviceClient
import com.ismartcoding.plain.features.nearby.PeerStatus
import com.ismartcoding.plain.lib.JsonHelper
import com.ismartcoding.plain.models.Peer
import com.ismartcoding.plain.platform.system.DeviceType
import com.ismartcoding.plain.rust.graphql.ContentSource
import com.ismartcoding.plain.rust.graphql.GraphqlResponse
import com.ismartcoding.plain.rust.graphql.PeerHttpClient
import com.ismartcoding.plain.rust.graphql.SubscriptionUpdate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.test.*
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Instant

@OptIn(ExperimentalCoroutinesApi::class)
class AudioQueueUpdatesTest {
    @Test
    fun remoteQueueRefreshesOnAttachmentAndPushOnlyWhileAuthorized() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        val store = ViewModelStore()
        try {
            val now = Instant.fromEpochMilliseconds(0)
            val peer = Peer(
                id = "audio", name = "Fixture", ip = "device.test", port = 8443,
                status = PeerStatus.PAIRED, deviceType = DeviceType.COMPUTER,
                createdAt = now, updatedAt = now, publicKey = "fixture-key", token = "fixture-token",
            )
            val access = MutableSharedFlow<SubscriptionUpdate<GraphqlResponse>>()
            val queue = MutableSharedFlow<SubscriptionUpdate<GraphqlResponse>>()
            var reads = 0
            var granted = false
            val http = PeerHttpClient(peer, peers = { listOf(peer) }, executeGraphql = { _, operation ->
                val data = when {
                    "audioQueueItems" in operation.query -> {
                        reads++
                        """{"audioPlayback":{"mediaId":null,"path":""},"prefs":{},"count":0,"items":[],"queuedIds":[]}"""
                    }
                    "app {" in operation.query ->
                        """{"app":{"deviceName":"Fixture","capabilities":[],"access":${if (granted) """["AUDIO"]""" else "[]"},"appDir":"app://","downloadsDir":"/downloads","urlToken":"fixture","tlsCertificateSha256":"fixture"}}"""
                    else -> error("Unexpected operation")
                }
                GraphqlResponse(data = JsonHelper.jsonDecode(data))
            })
            val source = ContentSource.Remote(ManagedDeviceClient.load(peer, http, updates = {
                when (it.single().query) {
                    "subscription { accessUpdated }" -> access
                    "subscription { audioQueueChanged }" -> queue
                    else -> error("Unexpected subscription")
                }
            }))
            val model = AudioQueueViewModel(source)
            store.put("queue", model)
            runCurrent()
            access.emit(SubscriptionUpdate.Attached)
            runCurrent()
            assertEquals(0, queue.subscriptionCount.value)
            granted = true
            val change = SubscriptionUpdate.Data(GraphqlResponse(data = JsonHelper.jsonDecode("""{"accessUpdated":true}""")))
            access.emit(change)
            runCurrent()
            assertEquals(1, queue.subscriptionCount.value)
            queue.emit(SubscriptionUpdate.Attached)
            advanceTimeBy(60_000)
            assertEquals(1, reads)
            queue.emit(SubscriptionUpdate.Data(GraphqlResponse(data = JsonHelper.jsonDecode("""{"audioQueueChanged":true}"""))))
            runCurrent()
            assertEquals(2, reads)
            assertEquals(null, model.error.value)
            queue.emit(SubscriptionUpdate.Attached)
            runCurrent()
            assertEquals(3, reads)
            granted = false
            access.emit(change)
            runCurrent()
            assertEquals(0, queue.subscriptionCount.value)
            store.clear()
            runCurrent()
            assertEquals(0, access.subscriptionCount.value)
        } finally {
            store.clear()
            Dispatchers.resetMain()
        }
    }
}
