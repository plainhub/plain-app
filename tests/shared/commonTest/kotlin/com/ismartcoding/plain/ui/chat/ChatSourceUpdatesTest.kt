package com.ismartcoding.plain.ui.chat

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
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.test.*
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Instant

@OptIn(ExperimentalCoroutinesApi::class)
class ChatSourceUpdatesTest {
    @Test
    fun downloadPushRefreshesOnlyDownloadsAndReconnectStillReloadsHistory() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        val store = ViewModelStore()
        try {
            val now = Instant.fromEpochMilliseconds(0)
            val peer = Peer(
                id = "chat", name = "Fixture", ip = "device.test", port = 8443,
                status = PeerStatus.PAIRED, deviceType = DeviceType.COMPUTER,
                createdAt = now, updatedAt = now, publicKey = "fixture-key", token = "fixture-token",
            )
            val finished = CompletableDeferred<Unit>()
            val pushes = flow {
                val progress = SubscriptionUpdate.Data(GraphqlResponse(data = JsonHelper.jsonDecode("""{"downloadsChanged":true}""")))
                repeat(10) { emit(progress) }
                emit(SubscriptionUpdate.Attached)
                emit(SubscriptionUpdate.Data(GraphqlResponse(data = JsonHelper.jsonDecode("""{"messagesDeleted":"ids=fixture"}"""))))
                finished.complete(Unit)
            }
            var history = 0
            var downloads = 0
            val http = PeerHttpClient(peer, peers = { listOf(peer) }, executeGraphql = { _, operation ->
                val data = when {
                    "chatItems(" in operation.query -> {
                        history++
                        """{"chatItems":[]}"""
                    }
                    "query { downloads {" in operation.query -> {
                        downloads++
                        """{"downloads":[]}"""
                    }
                    "app {" in operation.query ->
                        """{"app":{"deviceName":"Fixture","capabilities":[],"access":[],"appDir":"app://","downloadsDir":"/downloads","urlToken":"fixture","tlsCertificateSha256":"fixture"}}"""
                    else -> error(operation.query)
                }
                GraphqlResponse(data = JsonHelper.jsonDecode(data))
            })
            val source = ContentSource.Remote(ManagedDeviceClient.load(peer, http, updates = { pushes }))
            val model = ChatViewModel(source)
            store.put("chat", model)
            finished.await()
            assertEquals(2, history)
            assertEquals(13, downloads)
        } finally {
            store.clear()
            Dispatchers.resetMain()
        }
    }
}
