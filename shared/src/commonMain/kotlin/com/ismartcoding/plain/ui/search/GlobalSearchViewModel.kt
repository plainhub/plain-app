package com.ismartcoding.plain.ui.search

import com.ismartcoding.plain.models.AuthErrorCode

import com.ismartcoding.plain.models.BusinessException
import androidx.compose.foundation.lazy.grid.LazyGridState
import com.ismartcoding.plain.rust.graphql.SubscriptionUpdate
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ismartcoding.plain.features.chat.peer.ManagedDeviceClient
import com.ismartcoding.plain.features.media.mediaSearchQuery
import com.ismartcoding.plain.i18n.devices
import com.ismartcoding.plain.graphql.Query
import com.ismartcoding.plain.models.Peer
import com.ismartcoding.plain.lib.logcat.LogCat
import com.ismartcoding.plain.rust.graphql.GraphqlHttpException
import com.ismartcoding.plain.rust.graphql.ContentSource
import com.ismartcoding.plain.rust.graphql.GraphqlApi
import com.ismartcoding.plain.ui.navigation.Routing
import com.ismartcoding.plain.ui.state.launchSafe
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope

internal data class SearchScope(val route: Routing.Search, val device: ContentSource)

class GlobalSearchViewModel internal constructor(
    private val readDevices: suspend (List<Peer>, Set<String>?) -> GlobalSearchDevices = { peers, selected ->
        searchDevices(readPeers = { peers }, selectedIds = selected)
    },
    initialDomains: List<GlobalSearchDomain> = globalSearchDomains(),
    private val readPeers: suspend () -> List<Peer> = { GraphqlApi.execute(Query.peers()) },
    internal val searchScope: SearchScope? = null,
) : ViewModel() {
    val queryText = mutableStateOf("")
    val domain = mutableStateOf(searchScope?.route?.domain)
    val submitted = mutableStateOf(false)
    val searching = mutableStateOf(false)
    val searchedQuery = mutableStateOf("")
    val domainStates = mutableStateMapOf<GlobalSearchDomain, GlobalSearchDomainState>()
    val domains = mutableStateOf(searchScope?.route?.domain?.let { listOf(it) } ?: initialDomains)
    internal val deviceErrors = mutableStateOf<List<GlobalSearchDeviceError>>(emptyList())
    internal val searchPeers = mutableStateOf<List<GlobalSearchPeer>>(emptyList())
    private val recentDomain = searchScope?.route?.domain
    internal val recentKeywords: List<String>
        get() = recentDomain?.let { recentKeywordsByDomain[it] }.orEmpty()
    private var selectedDeviceIds by mutableStateOf<Set<String>?>(null)
    internal val selectedSearchDevices = derivedStateOf {
        val all = searchDeviceIds(searchPeers.value)
        selectedDeviceIds?.intersect(all)?.ifEmpty { setOf(ContentSource.Local.key) } ?: all
    }
    val empty = derivedStateOf {
        searchedQuery.value.isNotEmpty() && !searching.value && deviceErrors.value.isEmpty() &&
            domainStates.values.all { it.total.value == 0 && !it.hasErrors.value }
    }
    internal var gridState by mutableStateOf(LazyGridState())
        private set
    private var lastAccessUpdate: SubscriptionUpdate.Data<Boolean>? = null
    private var revision = 0L
    private var searchJob: Job? = null
    private val refreshJobs = mutableMapOf<GlobalSearchDeviceState, Job>()

    internal suspend fun refreshSearchDevices() {
        try {
            discoverSearchPeers()
        } catch (canceled: CancellationException) {
            throw canceled
        } catch (error: Exception) {
            LogCat.e(error)
        }
    }

    private suspend fun discoverSearchPeers(): List<Peer> =
        readPeers().filter { it.isPaired() && it.token.isNotEmpty() }.also { peers ->
            searchPeers.value = peers.map { GlobalSearchPeer(it.id, it.name, it.online) }
        }

    internal fun setSearchDevices(ids: Set<String>) {
        val all = searchDeviceIds(searchPeers.value)
        val checked = ids.intersect(all)
        if (checked.isEmpty() || checked == selectedSearchDevices.value) return
        selectedDeviceIds = checked.takeUnless { it == all }
        if (queryText.value.isNotBlank()) search()
    }

    internal fun onAccessUpdated(update: SubscriptionUpdate.Data<Boolean>) {
        if (lastAccessUpdate === update) return
        lastAccessUpdate = update
        if (queryText.value.isNotBlank()) search()
    }

    fun onQueryChange(query: String) {
        if (queryText.value == query) return
        queryText.value = query
        submitted.value = false
        resetResults()
    }
    fun setDomain(value: GlobalSearchDomain?) {
        if (domain.value == value) return
        domain.value = value
        if (queryText.value.isNotBlank()) search()
    }
    fun submit(text: String = queryText.value) {
        val keyword = text.trim()
        if (keyword.isEmpty()) return
        recentDomain?.let { domain ->
            val previous = recentKeywords.filterNot { it.equals(keyword, ignoreCase = true) }
            recentKeywordsByDomain[domain] = (listOf(keyword) + previous).take(RECENT_KEYWORD_LIMIT)
        }
        queryText.value = text
        submitted.value = true
        search()
    }

    internal fun clearRecentKeywords() {
        recentDomain?.let { recentKeywordsByDomain.remove(it) }
    }

    fun loadMore(value: GlobalSearchDomain, pageSize: Int = PAGE_SIZE) {
        val query = searchedQuery.value
        if (query.isEmpty() || query != queryText.value.trim()) return
        domainStates[value]?.devices?.filter { !it.loading.value && it.error.value == null && it.loaded.intValue < it.total.intValue }?.forEach { state ->
            state.loading.value = true
            viewModelScope.launchSafe {
                try {
                    val hits = queryDomain(value, query, pageSize, state.loaded.intValue, state.device, mediaQuery(query, state.device))
                    if (domainStates[value]?.devices?.contains(state) == true) {
                        state.hits.value += hits
                        state.loaded.intValue += hits.size
                    }
                } catch (canceled: CancellationException) { throw canceled }
                catch (error: Exception) { handleDeviceError(state, error) }
                finally { state.loading.value = false }
            }
        }
    }
    private fun resetResults() {
        gridState = LazyGridState()
        revision++
        searchJob?.cancel()
        refreshJobs.values.forEach { it.cancel() }
        refreshJobs.clear()
        domainStates.clear()
        deviceErrors.value = emptyList()
        searchedQuery.value = ""
        searching.value = false
    }
    fun search() {
        val query = queryText.value.trim()
        resetResults()
        if (query.isEmpty()) return
        val request = revision
        searchedQuery.value = query
        searching.value = true
        searchJob = viewModelScope.launchSafe {
            try {
                val available = if (searchScope == null) {
                    val peers = discoverSearchPeers()
                    val selected = selectedDeviceIds?.let { selectedSearchDevices.value }
                    readDevices(peers, selected)
                } else {
                    GlobalSearchDevices(listOf(searchScope.device))
                }
                deviceErrors.value = available.errors
                val candidates = searchScope?.route?.domain?.let { listOf(it) } ?: GlobalSearchDomain.entries
                domains.value = candidates.filter { entry -> available.devices.any { entry.supportedBy(it) } }
                val selectedDomains = domain.value?.let { listOf(it) } ?: domains.value
                val size = if (domain.value == null) PAGE_SIZE else SCROLL_PAGE_SIZE
                selectedDomains.forEach { entry ->
                    domainStates[entry] = GlobalSearchDomainState(available.devices.filter { entry.supportedBy(it) }.map { GlobalSearchDeviceState(it) })
                }
                coroutineScope {
                    domainStates.toMap().forEach { (entry, state) -> state.devices.forEach { device ->
                        async {
                            try {
                                val filter = mediaQuery(query, device.device)
                                device.total.intValue = countDomain(entry, query, device.device, filter)
                                if (device.total.intValue > 0) {
                                    device.hits.value = queryDomain(entry, query, size, 0, device.device, filter)
                                    device.loaded.intValue = device.hits.value.size
                                }
                            } catch (canceled: CancellationException) { throw canceled }
                            catch (error: Exception) { handleDeviceError(device, error) }
                            finally { device.loading.value = false }
                        }
                    } }
                }
            } catch (canceled: CancellationException) { throw canceled }
            catch (error: Exception) {
                deviceErrors.value = listOf(GlobalSearchDeviceError(com.ismartcoding.plain.ui.i18n.LocaleHelper.getString(com.ismartcoding.plain.i18n.Res.string.devices), error))
            } finally { if (revision == request) searching.value = false }
        }
    }

    private suspend fun mediaQuery(query: String, device: ContentSource): String =
        searchScope?.route?.let { route ->
            mediaSearchQuery(
                keyword = query,
                trash = route.trash,
                bucketId = route.bucketId,
                ids = route.tagId?.let { device.tags.keys(it) },
                fileExtension = route.fileExtension,
            )
        } ?: mediaSearchQuery(query)

    fun refreshHits(onlyDomain: GlobalSearchDomain? = null) {
        val query = searchedQuery.value
        if (query.isEmpty() || query != queryText.value.trim()) return
        domainStates.forEach { (entry, state) ->
            if (onlyDomain != null && entry != onlyDomain) return@forEach
            state.devices.forEach devices@{ device ->
                val hits = device.hits.value
                if (hits.isEmpty()) return@devices
                refreshJobs.remove(device)?.cancel()
                refreshJobs[device] = viewModelScope.launchSafe {
                    try {
                        val filter = searchScope?.let { mediaQuery(query, device.device) }
                        val fresh = if (filter == null) reloadDomainHits(entry, hits, query, device.device)
                        else queryDomain(entry, query, hits.size, 0, device.device, filter)
                        val total = filter?.let { countDomain(entry, query, device.device, it) }
                        if (searchedQuery.value != query || queryText.value.trim() != query || domainStates[entry] !== state || device.hits.value != hits) return@launchSafe
                        if (fresh != null) {
                            device.total.intValue = total ?: (device.total.intValue - hits.size + fresh.size).coerceAtLeast(0)
                            device.hits.value = fresh
                            device.loaded.intValue = fresh.size
                        }
                        device.error.value = null
                    } catch (canceled: CancellationException) { throw canceled }
                    catch (error: Exception) { handleDeviceError(device, error) }
                }
            }
        }
    }
    private fun handleDeviceError(state: GlobalSearchDeviceState, error: Exception) {
        if (state.device is ContentSource.Remote && error.isRemoteAccessDisabled()) {
            state.hits.value = emptyList()
            state.total.intValue = 0
            state.loaded.intValue = 0
            state.error.value = null
        } else {
            state.error.value = error
        }
    }
    companion object {
        const val PAGE_SIZE = 8
        const val SCROLL_PAGE_SIZE = 20
        private const val RECENT_KEYWORD_LIMIT = 5
        private val recentKeywordsByDomain = mutableStateMapOf<GlobalSearchDomain, List<String>>()
    }
}

private fun Exception.isRemoteAccessDisabled(): Boolean =
    this is GraphqlHttpException && status == 404 || this is BusinessException && code == AuthErrorCode.REMOTE_ACCESS_DISABLED.wire

internal data class GlobalSearchPeer(val id: String, val name: String, val online: Boolean)

internal fun searchDeviceIds(peers: List<GlobalSearchPeer>): Set<String> =
    setOf(ContentSource.Local.key) + peers.map(GlobalSearchPeer::id)

internal suspend fun searchDevices(
    readPeers: suspend () -> List<Peer> = { GraphqlApi.execute(Query.peers()) },
    loadDevice: suspend (Peer) -> ManagedDeviceClient = { ManagedDeviceClient.load(it) },
    selectedIds: Set<String>? = null,
): GlobalSearchDevices = coroutineScope {
    val peers = if (selectedIds == setOf(ContentSource.Local.key)) emptyList() else readPeers().filter {
        it.isPaired() && it.token.isNotEmpty() && (selectedIds == null || it.id in selectedIds)
    }
    val remote = peers.map { peer -> async {
        try {
            val client = loadDevice(peer)
            GlobalSearchDevices(listOf(ContentSource.Remote(client)))
        } catch (canceled: CancellationException) { throw canceled }
        catch (error: Exception) {
            GlobalSearchDevices(emptyList(), if (error.isRemoteAccessDisabled()) emptyList() else listOf(GlobalSearchDeviceError(peer.name, error)))
        }
    } }.awaitAll()
    val local = if (selectedIds == null || ContentSource.Local.key in selectedIds) listOf(ContentSource.Local) else emptyList()
    GlobalSearchDevices(local + remote.flatMap { it.devices }, remote.flatMap { it.errors })
}
