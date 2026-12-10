package com.ismartcoding.plain.ui.feeds

import com.ismartcoding.plain.features.chat.peer.ManagedDeviceClient
import com.ismartcoding.plain.features.feeds.FeedWorkerStatus
import com.ismartcoding.plain.features.nearby.PeerStatus
import com.ismartcoding.plain.lib.JsonHelper
import com.ismartcoding.plain.models.Peer
import com.ismartcoding.plain.platform.system.DeviceType
import com.ismartcoding.plain.rust.graphql.ContentSource
import com.ismartcoding.plain.rust.graphql.GraphqlResponse
import com.ismartcoding.plain.rust.graphql.PeerHttpClient
import com.ismartcoding.plain.rust.graphql.SubscriptionUpdate
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.*
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Instant

@OptIn(ExperimentalCoroutinesApi::class)
class FeedSyncUpdatesTest {
    @Test
    fun remoteRefreshFollowsOnlyActiveAttachmentsAndFeedCompletions() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        try {
            val now = Instant.fromEpochMilliseconds(0)
            val peer = Peer(
                id = "feeds", name = "Fixture", ip = "device.test", port = 8443,
                status = PeerStatus.PAIRED, deviceType = DeviceType.COMPUTER,
                createdAt = now, updatedAt = now, publicKey = "fixture-key", token = "fixture-token",
            )
            var reads = 0
            val late = CompletableDeferred<Unit>()
            val updates = MutableSharedFlow<SubscriptionUpdate<GraphqlResponse>>()
            val http = PeerHttpClient(peer, peers = { listOf(peer) }, executeGraphql = { _, operation ->
                val data = when {
                    "app {" in operation.query ->
                        """{"app":{"deviceName":"Fixture","capabilities":[],"access":[],"appDir":"app://","downloadsDir":"/downloads","urlToken":"fixture","tlsCertificateSha256":"fixture"}}"""
                    "feedSyncStates" in operation.query -> {
                        reads++
                        if (reads == 4) late.await()
                        """{"feedSyncStates":[{"feedId":"feed","taskId":"task","revision":$reads,"status":"COMPLETED","error":""}]}"""
                    }
                    else -> error("Unexpected operation")
                }
                GraphqlResponse(data = JsonHelper.jsonDecode(data))
            })
            val model = FeedsViewModel(ContentSource.Remote(ManagedDeviceClient.load(peer, http, updates = {
                assertEquals("subscription { feedsFetched { feedId } }", it.single().query)
                updates
            })))
            val active = backgroundScope.launch { model.observeSync() }
            runCurrent()
            assertEquals(0, reads)
            updates.emit(SubscriptionUpdate.Attached)
            advanceTimeBy(60_000)
            assertEquals(1, reads)
            val fetched = SubscriptionUpdate.Data(GraphqlResponse(data = JsonHelper.jsonDecode("""{"feedsFetched":{"feedId":"feed"}}""")))
            updates.emit(fetched)
            runCurrent()
            assertEquals(2, reads)
            assertEquals(FeedWorkerStatus.COMPLETED, model.syncState.status("feed"))
            updates.emit(SubscriptionUpdate.Attached)
            runCurrent()
            assertEquals(3, reads)
            updates.emit(fetched)
            runCurrent()
            active.cancelAndJoin()
            late.complete(Unit)
            updates.emit(fetched)
            runCurrent()
            assertEquals(4, reads)
            assertEquals(3L, model.syncState.completed().getValue("feed").revision)
            val next = backgroundScope.launch { model.observeSync() }
            runCurrent()
            updates.emit(SubscriptionUpdate.Attached)
            runCurrent()
            assertEquals(5, reads)
            next.cancelAndJoin()
        } finally {
            Dispatchers.resetMain()
        }
    }
}
