package com.ismartcoding.plain.ui.chat

import androidx.lifecycle.ViewModelStore
import com.ismartcoding.plain.features.nearby.PeerStatus
import com.ismartcoding.plain.models.Peer
import com.ismartcoding.plain.platform.system.DeviceType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.*
import kotlin.test.Test
import kotlin.test.assertTrue
import kotlin.test.assertEquals
import kotlin.time.Instant

class PeerViewModelTest {
    @Test
    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    fun channel_sync_awaits_the_mutation_and_only_the_subscription_reloads_the_list() = runTest {
        val response = kotlinx.coroutines.CompletableDeferred<Unit>()
        val changes = kotlinx.coroutines.flow.MutableSharedFlow<Unit>()
        var syncs = 0
        var reads = 0
        val api = com.ismartcoding.plain.rust.graphql.graphqlClient(mutate = { operation ->
            assertEquals("mutation { syncChatChannels }", operation.query)
            syncs++
            response.await()
            kotlinx.serialization.json.buildJsonObject {
                put("syncChatChannels", kotlinx.serialization.json.JsonPrimitive(true))
            }
        })
        val vm = ChannelViewModel(api = api, readChannels = { reads++; emptyList() }, sourceChanges = changes)
        backgroundScope.launch { vm.observe() }
        runCurrent()
        assertEquals(1, reads)
        val sync = launch { vm.syncChannels() }
        runCurrent()
        assertEquals(1, syncs)
        assertTrue(sync.isActive)
        assertEquals(1, reads)
        response.complete(Unit)
        sync.join()
        assertEquals(1, reads)
        changes.emit(Unit)
        runCurrent()
        assertEquals(2, reads)
    }

    @Test
    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    fun recipient_observers_share_target_updates_and_reconnect_after_the_picker_reopens() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        val events = kotlinx.coroutines.flow.MutableSharedFlow<Unit>()
        var connections = 0
        var closed = 0
        var peerReads = 0
        var channelReads = 0
        val changes = kotlinx.coroutines.flow.flow {
            connections++
            try { events.collect { emit(it) } }
            finally { closed++ }
        }
        val peers = PeerViewModel(
            readPeers = { peerReads++; emptyList() }, readLatestChats = { emptyMap() }, sourceChanges = changes,
        )
        val channels = ChannelViewModel(readChannels = { channelReads++; emptyList() }, sourceChanges = peers.sourceUpdates)
        val store = ViewModelStore().apply { put("peers", peers); put("channels", channels) }
        try {
            repeat(2) { opening ->
                val peerObserver = backgroundScope.launch { peers.observe() }
                val channelObserver = backgroundScope.launch { channels.observe() }
                runCurrent()
                assertEquals(opening + 1, connections)
                val peerBefore = peerReads
                val channelBefore = channelReads
                events.emit(Unit)
                runCurrent()
                assertEquals(peerBefore + 1, peerReads)
                assertEquals(channelBefore + 1, channelReads)
                peerObserver.cancel()
                channelObserver.cancel()
                runCurrent()
                assertEquals(opening + 1, closed)
            }
        } finally {
            store.clear()
            runCurrent()
            Dispatchers.resetMain()
        }
    }

    @Test
    fun pairing_changes_never_render_the_same_peer_twice() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        val time = Instant.fromEpochMilliseconds(0)
        val fixture = Peer(id = "fixture-peer", name = "Device", ip = "", port = 8443,
            status = PeerStatus.UNPAIRED, deviceType = DeviceType.PHONE,
            publicKey = "fixture-key", createdAt = time, updatedAt = time)
        var current = listOf(fixture)
        val vm = PeerViewModel(readPeers = { current }, readLatestChats = { emptyMap() })
        val store = ViewModelStore().apply { put("fixture", vm) }
        val rendered = mutableListOf<List<String>>()
        val collecting = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            vm.peerList.collect { rendered += it.map { peer -> peer.id } }
        }
        try {
            vm.load()
            runCurrent()
            repeat(4) { index ->
                current = listOf(fixture.copy(status = if (index % 2 == 0) PeerStatus.PAIRED else PeerStatus.UNPAIRED))
                vm.load()
                runCurrent()
            }
            assertTrue(rendered.any { it == listOf(fixture.id) })
            assertTrue(rendered.dropWhile { it.isEmpty() }.all { it == listOf(fixture.id) }, "Pairing transitions duplicated or removed the peer: $rendered")
        } finally {
            collecting.cancel()
            store.clear()
            runCurrent()
            Dispatchers.resetMain()
        }
    }

    @Test
    fun unpaired_conversations_remain_until_the_peer_is_deleted_or_retained_only_for_a_channel() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        val time = Instant.fromEpochMilliseconds(0)
        val fixture = Peer(id = "unpair-fixture", name = "Device", ip = "", port = 8443,
            status = PeerStatus.PAIRED, deviceType = DeviceType.PHONE,
            publicKey = "fixture-key", createdAt = time, updatedAt = time)
        var current = listOf(fixture)
        val changes = kotlinx.coroutines.flow.MutableSharedFlow<Unit>()
        val vm = PeerViewModel(readPeers = { current }, readLatestChats = { emptyMap() }, sourceChanges = changes)
        val store = ViewModelStore().apply { put("fixture", vm) }
        val collecting = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.peerList.collect {} }
        val observing = backgroundScope.launch { vm.observe() }
        try {
            runCurrent()
            assertEquals(listOf(fixture.id), vm.peerList.value.map { it.id })
            current = listOf(fixture.copy(status = PeerStatus.UNPAIRED))
            changes.emit(Unit)
            runCurrent()
            assertEquals(listOf(fixture.id), vm.peerList.value.map { it.id })
            current = listOf(fixture.copy(status = PeerStatus.CHANNEL))
            changes.emit(Unit)
            runCurrent()
            assertTrue(vm.peerList.value.isEmpty())
            current = listOf(fixture.copy(status = PeerStatus.UNPAIRED))
            changes.emit(Unit)
            runCurrent()
            assertEquals(listOf(fixture.id), vm.peerList.value.map { it.id })
            current = emptyList()
            changes.emit(Unit)
            runCurrent()
            assertTrue(vm.peerList.value.isEmpty())
        } finally {
            observing.cancel()
            collecting.cancel()
            store.clear()
            runCurrent()
            Dispatchers.resetMain()
        }
    }

}
