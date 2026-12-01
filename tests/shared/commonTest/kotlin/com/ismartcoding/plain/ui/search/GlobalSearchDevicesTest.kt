package com.ismartcoding.plain.ui.search

import com.ismartcoding.plain.models.AccessErrorCode
import com.ismartcoding.plain.models.PeerConnectionErrorCode

import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.ismartcoding.plain.features.chat.peer.ManagedDeviceClient
import com.ismartcoding.plain.features.nearby.PeerStatus
import com.ismartcoding.plain.lib.JsonHelper
import com.ismartcoding.plain.models.ManagedDeviceInfo
import com.ismartcoding.plain.models.Note
import com.ismartcoding.plain.models.BusinessException
import com.ismartcoding.plain.rust.graphql.GraphqlHttpException
import com.ismartcoding.plain.models.Peer
import com.ismartcoding.plain.platform.system.DeviceType
import com.ismartcoding.plain.rust.graphql.ContentSource
import com.ismartcoding.plain.rust.graphql.SubscriptionUpdate
import com.ismartcoding.plain.rust.graphql.GraphqlOperation
import com.ismartcoding.plain.rust.graphql.GraphqlResponse
import com.ismartcoding.plain.rust.graphql.PeerHttpClient
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.*
import kotlin.time.Instant

@OptIn(ExperimentalCoroutinesApi::class)
class GlobalSearchDevicesTest {
    private val stores = mutableListOf<ViewModelStore>()

    @BeforeTest
    fun setup() { Dispatchers.setMain(StandardTestDispatcher()) }

    @AfterTest
    fun cleanup() { stores.forEach { it.clear() }; Dispatchers.resetMain() }

    private fun model(
        peers: List<Peer> = emptyList(),
        readDevices: suspend (Set<String>?) -> GlobalSearchDevices,
    ): GlobalSearchViewModel {
        val owner = object : ViewModelStoreOwner { override val viewModelStore = ViewModelStore() }
        stores.add(owner.viewModelStore)
        return ViewModelProvider.create(owner, viewModelFactory {
            initializer {
                GlobalSearchViewModel(
                    readDevices = { _, selected -> readDevices(selected) },
                    initialDomains = listOf(GlobalSearchDomain.NOTES),
                    readPeers = { peers },
                )
            }
        })[GlobalSearchViewModel::class].also {
            it.domain.value = GlobalSearchDomain.NOTES
            it.onQueryChange("needle")
        }
    }

    @Test
    fun pages_each_device_independently_and_keeps_equal_record_ids_distinct() = runTest {
        val first = Device("first", 25)
        val second = Device("second", 3)
        val a = first.source()
        val b = second.source()
        val vm = model { GlobalSearchDevices(listOf(a, b)) }
        vm.search()
        advanceUntilIdle()
        val state = checkNotNull(vm.domainStates[GlobalSearchDomain.NOTES])
        assertEquals(28, state.total.value)
        assertEquals(23, state.loaded.value)
        assertEquals(23, state.hits.value.map { it.key }.toSet().size)
        vm.loadMore(GlobalSearchDomain.NOTES)
        advanceUntilIdle()
        assertEquals(28, state.loaded.value)
        assertEquals(28, state.hits.value.map { it.key }.toSet().size)
        assertEquals(25, state.hits.value.count { it.device === a })
        assertEquals(3, state.hits.value.count { it.device === b })
        assertEquals(listOf(0, 20), first.pages().map { it.variables.getValue("offset").jsonPrimitive.int })
        assertEquals(listOf(0), second.pages().map { it.variables.getValue("offset").jsonPrimitive.int })
        state.hits.value.forEach { assertTrue(it.key.startsWith(it.device.key + ":")) }
    }

    @Test
    fun replayed_access_event_preserves_pages_and_a_new_event_rechecks_permissions() = runTest {
        val device = Device("notes", 25)
        val source = device.source()
        val vm = model { GlobalSearchDevices(listOf(source)) }
        val event = SubscriptionUpdate.Data(true)
        vm.onAccessUpdated(event)
        advanceUntilIdle()
        vm.loadMore(GlobalSearchDomain.NOTES)
        advanceUntilIdle()
        device.requests.clear()
        vm.onAccessUpdated(event)
        advanceUntilIdle()
        assertTrue(device.requests.isEmpty())
        assertEquals(25, vm.domainStates.getValue(GlobalSearchDomain.NOTES).loaded.value)
        vm.onAccessUpdated(SubscriptionUpdate.Data(true))
        advanceUntilIdle()
        assertEquals(listOf(0), device.pages().map { it.variables.getValue("offset").jsonPrimitive.int })
        assertEquals(20, vm.domainStates.getValue(GlobalSearchDomain.NOTES).loaded.value)
    }

    @Test
    fun refresh_batches_loaded_ids_and_removes_missing_results_without_crossing_devices() = runTest {
        val first = Device("first", 3)
        val second = Device("second", 2)
        val vm = model { GlobalSearchDevices(listOf(first.source(), second.source())) }
        vm.search()
        advanceUntilIdle()
        first.rows = first.rows.drop(1).map { it.copy(title = "First updated") }
        second.rows = second.rows.map { it.copy(title = "Second updated") }
        first.requests.clear()
        second.requests.clear()
        vm.refreshHits(GlobalSearchDomain.NOTES)
        advanceUntilIdle()
        val state = checkNotNull(vm.domainStates[GlobalSearchDomain.NOTES])
        assertEquals(4, state.total.value)
        assertEquals(4, state.loaded.value)
        assertEquals(2, state.hits.value.count { it.title == "First updated" })
        assertEquals(2, state.hits.value.count { it.title == "Second updated" })
        assertEquals(1, first.requests.size)
        assertEquals(1, second.requests.size)
        assertTrue(first.requests.single().variables.getValue("query").jsonPrimitive.content.contains("trash:false"))
    }

    @Test
    fun a_device_failure_keeps_other_results_and_recovery_clears_its_own_error() = runTest {
        val first = Device("first", 1)
        val second = Device("second", 1)
        val sources = listOf(first.source(), second.source())
        val vm = model { GlobalSearchDevices(sources) }
        first.failure = "NO_PERMISSION"
        vm.search()
        advanceUntilIdle()
        val state = checkNotNull(vm.domainStates[GlobalSearchDomain.NOTES])
        assertEquals(AccessErrorCode.NO_PERMISSION.wire, assertIs<BusinessException>(state.devices.first().error.value).code)
        assertEquals(1, state.hits.value.size)
        assertSame(sources.last(), state.hits.value.single().device)
        assertTrue(state.hasErrors.value)
        assertFalse(vm.empty.value)
        first.failure = null
        vm.search()
        advanceUntilIdle()
        assertEquals(2, vm.domainStates.getValue(GlobalSearchDomain.NOTES).hits.value.size)
        assertFalse(vm.domainStates.getValue(GlobalSearchDomain.NOTES).hasErrors.value)
    }

    @Test
    fun refresh_failure_is_reported_on_its_device_and_can_recover() = runTest {
        val first = Device("first", 1)
        val second = Device("second", 1)
        val sources = listOf(first.source(), second.source())
        val vm = model { GlobalSearchDevices(sources) }
        vm.search()
        advanceUntilIdle()
        first.failure = "CONNECTION_TIMEOUT"
        second.rows = second.rows.map { it.copy(title = "Live target update") }
        vm.refreshHits()
        advanceUntilIdle()
        val state = vm.domainStates.getValue(GlobalSearchDomain.NOTES)
        assertEquals(PeerConnectionErrorCode.CONNECTION_TIMEOUT.wire, assertIs<BusinessException>(state.devices.first().error.value).code)
        assertEquals("Live target update", state.devices.last().hits.value.single().title)
        first.failure = null
        vm.refreshHits()
        advanceUntilIdle()
        assertNull(state.devices.first().error.value)
    }

    @Test
    fun discovery_omits_disabled_devices_but_preserves_other_errors() = runTest {
        val disabled = Device("disabled", 1).also { it.httpStatus = 404 }
        val forbidden = Device("forbidden", 1).also { it.httpStatus = 403 }
        val available = Device("available", 1)
        val broken = Device("broken", 1).also { it.httpStatus = 503 }
        val devices = listOf(disabled, forbidden, available, broken).associateBy { it.name }
        val result = searchDevices(
            readPeers = { devices.values.map { it.peer() } },
            loadDevice = { devices.getValue(it.id).source().client },
        )
        assertEquals(listOf(ContentSource.Local.key, available.source().key), result.devices.map { it.key })
        assertEquals(listOf("broken"), result.errors.map { it.name })
        assertEquals(503, assertIs<GraphqlHttpException>(result.errors.single().error).status)
    }

    @Test
    fun selecting_one_remote_only_connects_to_that_device() = runTest {
        val first = Device("first", 1)
        val other = Device("other", 1)
        val requested = mutableListOf<String>()
        val result = searchDevices(
            readPeers = { listOf(first.peer(), other.peer()) },
            loadDevice = {
                requested += it.id
                first.source().client
            },
            selectedIds = setOf(first.peer().id),
        )
        assertEquals(listOf(first.peer().id), requested)
        assertEquals(listOf(first.source().key), result.devices.map { it.key })
    }

    @Test
    fun confirmation_researches_once_and_rejects_an_empty_selection() = runTest {
        val first = Device("first", 1)
        val other = Device("other", 1)
        val requested = mutableListOf<Set<String>?>()
        val vm = model(listOf(first.peer(), other.peer())) {
            requested += it
            GlobalSearchDevices(emptyList())
        }
        vm.refreshSearchDevices()
        val local = ContentSource.Local.key
        assertEquals(setOf(local, "first", "other"), vm.selectedSearchDevices.value)
        assertTrue(requested.isEmpty())

        vm.setSearchDevices(setOf("first"))
        advanceUntilIdle()
        assertEquals(listOf<Set<String>?>(setOf("first")), requested)
        vm.setSearchDevices(setOf("first"))
        vm.setSearchDevices(emptySet())
        advanceUntilIdle()
        assertEquals(listOf<Set<String>?>(setOf("first")), requested)
        assertEquals(setOf("first"), vm.selectedSearchDevices.value)

        vm.setSearchDevices(setOf(local, "first", "other"))
        advanceUntilIdle()
        assertEquals(listOf<Set<String>?>(setOf("first"), null), requested)
    }

    @Test
    fun disabled_remote_access_has_no_results_or_error_during_search() = runTest {
        val device = Device("disabled", 1)
        val source = device.source()
        device.httpStatus = 404
        val vm = model { GlobalSearchDevices(listOf(source)) }
        vm.search()
        advanceUntilIdle()
        val state = vm.domainStates.getValue(GlobalSearchDomain.NOTES)
        assertTrue(state.hits.value.isEmpty())
        assertEquals(0, state.total.value)
        assertFalse(state.hasErrors.value)
        assertTrue(vm.deviceErrors.value.isEmpty())
        assertTrue(vm.empty.value)
    }

    @Test
    fun disabling_remote_access_clears_paged_results_and_keeps_other_devices() = runTest {
        val disabled = Device("disabled", 25)
        val available = Device("available", 1)
        val sources = listOf(disabled.source(), available.source())
        val vm = model { GlobalSearchDevices(sources) }
        vm.search()
        advanceUntilIdle()
        disabled.httpStatus = 404
        vm.loadMore(GlobalSearchDomain.NOTES)
        advanceUntilIdle()
        val state = vm.domainStates.getValue(GlobalSearchDomain.NOTES)
        assertEquals(1, state.total.value)
        assertEquals(1, state.loaded.value)
        assertSame(sources.last(), state.hits.value.single().device)
        assertFalse(state.hasErrors.value)
    }

    @Test
    fun disabling_remote_access_clears_refreshed_results_without_error() = runTest {
        val device = Device("disabled", 1)
        val source = device.source()
        val vm = model { GlobalSearchDevices(listOf(source)) }
        vm.search()
        advanceUntilIdle()
        device.httpStatus = 404
        vm.refreshHits()
        advanceUntilIdle()
        val state = vm.domainStates.getValue(GlobalSearchDomain.NOTES)
        assertTrue(state.hits.value.isEmpty())
        assertEquals(0, state.total.value)
        assertEquals(0, state.loaded.value)
        assertFalse(state.hasErrors.value)
        assertTrue(vm.empty.value)
    }

    @Test
    fun a_canceled_query_does_not_finish_or_populate_its_replacement() = runTest {
        val device = Device("first", 1)
        val source = device.source()
        val old = CompletableDeferred<Unit>()
        val fresh = CompletableDeferred<Unit>()
        device.beforeResponse = { operation ->
            if ("noteCount(" in operation.query) {
                if ("old" in operation.variables.getValue("query").jsonPrimitive.content) old.await() else fresh.await()
            }
        }
        val vm = model { GlobalSearchDevices(listOf(source)) }
        vm.onQueryChange("needle old")
        vm.search()
        runCurrent()
        assertTrue(vm.searching.value)
        vm.onQueryChange("needle new")
        vm.search()
        runCurrent()
        old.complete(Unit)
        runCurrent()
        assertTrue(vm.searching.value)
        fresh.complete(Unit)
        advanceUntilIdle()
        assertFalse(vm.searching.value)
        assertEquals("needle new", vm.searchedQuery.value)
        assertEquals(1, device.pages().size)
        assertTrue("new" in device.pages().single().variables.getValue("query").jsonPrimitive.content)
    }

    @Test
    fun chat_snippets_include_a_long_match_after_the_chat_list_preview_boundary() = runTest {
        val device = Device("first", 0)
        val source = device.source()
        val query = "needle-long-guid-at-the-end-of-a-message"
        val text = "Earlier message text. ".repeat(10) + query + " surrounding context"
        device.chats = listOf(com.ismartcoding.plain.models.ChatItem(
            id = "owned-chat", fromId = "first", toId = "me", status = com.ismartcoding.plain.features.chat.ChatStatus.SENT,
            content = com.ismartcoding.plain.models.ChatContent.Message(text, com.ismartcoding.plain.features.chat.models.ChatTextFormat.PLAIN, emptyList(), emptyList()), createdAt = Instant.parse("2026-01-01T00:00:00Z"), updatedAt = Instant.parse("2026-01-01T00:00:00Z"),
        ))
        val vm = model { GlobalSearchDevices(listOf(source)) }
        vm.domain.value = GlobalSearchDomain.CHAT
        vm.onQueryChange(query)
        vm.search()
        advanceUntilIdle()
        val hit = vm.domainStates.getValue(GlobalSearchDomain.CHAT).hits.value.single()
        assertTrue(query in hit.snippet)
        assertTrue("surrounding context" in hit.snippet)
        assertSame(source, hit.device)
    }

    @Test
    fun chat_search_loads_two_pages_in_the_requested_order_without_duplicates() = runTest {
        val device = Device("first", 0)
        val now = Instant.parse("2026-01-01T00:00:00Z")
        device.chats = (25 downTo 1).map { index ->
            com.ismartcoding.plain.models.ChatItem(
                id = "message-$index", fromId = "first", toId = "me",
                status = com.ismartcoding.plain.features.chat.ChatStatus.SENT,
                content = com.ismartcoding.plain.models.ChatContent.Message("needle $index", com.ismartcoding.plain.features.chat.models.ChatTextFormat.PLAIN, emptyList(), emptyList()),
                createdAt = now, updatedAt = now,
            )
        }
        val vm = model { GlobalSearchDevices(listOf(device.source())) }
        vm.domain.value = GlobalSearchDomain.CHAT
        vm.search()
        advanceUntilIdle()
        val state = vm.domainStates.getValue(GlobalSearchDomain.CHAT)
        val expected = (25 downTo 1).map { "needle $it" }
        assertEquals(expected.take(20), state.hits.value.map { it.snippet })
        vm.loadMore(GlobalSearchDomain.CHAT)
        advanceUntilIdle()
        assertEquals(expected, state.hits.value.map { it.snippet })
        assertEquals(25, state.hits.value.map { it.key }.toSet().size)
        val pages = device.requests.filter { "chatItems(" in it.query }
        assertEquals(listOf(0, 20), pages.map { it.variables.getValue("offset").jsonPrimitive.int })
        assertTrue(pages.all { it.variables.getValue("sortBy").jsonPrimitive.content == "NEWEST_FIRST" })
    }

    private class Device(val name: String, count: Int) {
        private val now = Instant.parse("2026-01-01T00:00:00Z")
        var rows = (0 until count).map { Note("row-$it", "$name $it", "$name needle $it", null, now, now) }
        var chats = emptyList<com.ismartcoding.plain.models.ChatItem>()
        var failure: String? = null
        var httpStatus = 200
        var beforeResponse: suspend (GraphqlOperation) -> Unit = {}
        val requests = mutableListOf<GraphqlOperation>()
        fun pages() = requests.filter { "notes(" in it.query }

        fun peer() = Peer(
            id = name, name = name, ip = "device.test", status = PeerStatus.PAIRED, port = 8443,
            deviceType = DeviceType.PHONE, createdAt = now, updatedAt = now,
            publicKey = "public-$name", token = "token-$name",

        )

        suspend fun source(): ContentSource.Remote {
            val peer = peer()
            val http = PeerHttpClient(peer, peers = { listOf(peer) }, clientId = { "706c6169-b9ef-8b64-b37d-1162ef232835" },
                executeGraphql = { _, operation ->
                    when (httpStatus) {
                        401 -> throw BusinessException(com.ismartcoding.plain.models.AccessErrorCode.UNAUTHORIZED.wire)
                        403 -> throw BusinessException(com.ismartcoding.plain.models.AuthErrorCode.REMOTE_ACCESS_DISABLED.wire)
                        !in 200..299 -> throw GraphqlHttpException(httpStatus)
                    }
                    val data = if ("app {" in operation.query) {
                        JsonHelper.jsonEncodeToElement(AppData(ManagedDeviceInfo(name, emptyList(), emptyList(), "app://", "/downloads", "resource-token", null)))
                    } else {
                        requests.add(operation)
                        beforeResponse(operation)
                        failure?.let { throw BusinessException(it) }
                        val offset = operation.variables["offset"]?.jsonPrimitive?.int ?: 0
                        val limit = operation.variables["limit"]?.jsonPrimitive?.int ?: rows.size
                        if ("chatItems(" in operation.query || "chatCount(" in operation.query || "peers {" in operation.query) {
                            JsonHelper.jsonEncodeToElement(ChatData(chats.size, chats.drop(offset).take(limit), listOf(peer)))
                        } else JsonHelper.jsonEncodeToElement(NotesData(rows.size, rows.drop(offset).take(limit), rows.firstOrNull { it.id == operation.variables["id"]?.jsonPrimitive?.content }))
                    }
                    GraphqlResponse(data = data.jsonObject)
                },
            )
            return ContentSource.Remote(ManagedDeviceClient.load(peer, http))
        }
    }

    @Serializable private data class ChatData(val chatCount: Int, val chatItems: List<com.ismartcoding.plain.models.ChatItem>, val peers: List<Peer>)
    @Serializable private data class AppData(val app: ManagedDeviceInfo)
    @Serializable private data class NotesData(val noteCount: Int, val notes: List<Note>, val note: Note?)
}
