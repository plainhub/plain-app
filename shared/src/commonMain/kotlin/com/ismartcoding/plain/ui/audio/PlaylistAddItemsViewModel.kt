package com.ismartcoding.plain.ui.audio

import androidx.compose.runtime.mutableStateOf
import androidx.lifecycle.ViewModel
import com.ismartcoding.plain.Prefs
import com.ismartcoding.plain.helpers.SearchHelper
import com.ismartcoding.plain.lib.withIO
import com.ismartcoding.plain.models.Audio
import com.ismartcoding.plain.models.AudioSortBy
import com.ismartcoding.plain.models.MediaSortBy
import com.ismartcoding.plain.platform.system.DataType
import com.ismartcoding.plain.rust.graphql.ContentSource
import com.ismartcoding.plain.ui.state.ISearchableViewModel
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

class PlaylistAddItemsViewModel internal constructor(private val source: ContentSource = ContentSource.Local) :
    ViewModel(), ISearchableViewModel<Audio> {
    override val showSearchBar = mutableStateOf(false)
    override val searchActive = mutableStateOf(false)
    override val queryText = mutableStateOf("")

    internal data class PageCursor(val query: String, val sort: MediaSortBy, val offset: Int)
    private val requests = Mutex()
    private val pageSize = 100
    val items = mutableStateOf<List<Audio>>(emptyList())
    internal val nextPage = mutableStateOf<PageCursor?>(null)

    val existing = mutableStateOf<Set<String>>(emptySet())
    val selected = mutableStateOf<Set<String>>(emptySet())

    suspend fun loadAsync(playlistId: String) = requests.withLock {
        val ids = withIO {
            buildSet {
                var offset = 0
                do {
                    val page = source.playlists.playlistItemsPage(playlistId, offset, pageSize, AudioSortBy.TITLE_ASC)
                    addAll(page.mapNotNull { it.mediaId })
                    offset += page.size
                } while (page.size == pageSize)
            }
        }
        existing.value = ids
        selected.value = ids
        readFirstPage()
    }

    suspend fun searchAsync() = requests.withLock { readFirstPage() }

    private suspend fun readFirstPage() {
        val cursor = PageCursor(SearchHelper.buildTextFilter(queryText.value), Prefs.audioSortBy.value, 0)
        nextPage.value = null
        readPage(cursor, append = false)
    }

    internal suspend fun moreAsync(cursor: PageCursor) = requests.withLock {
        if (nextPage.value != cursor) return@withLock
        readPage(cursor, append = true)
    }

    private suspend fun readPage(cursor: PageCursor, append: Boolean) {
        val page = withIO { source.catalog.rows(DataType.AUDIO, cursor.query, pageSize, cursor.offset, cursor.sort) }
        val tracks = page.filterIsInstance<Audio>()
        items.value = if (append) (items.value + tracks).distinctBy { it.id } else tracks
        nextPage.value = if (page.size == pageSize) cursor.copy(offset = cursor.offset + page.size) else null
    }

    internal fun toggle(mediaId: String) {
        val ids = selected.value
        selected.value = if (mediaId in ids) ids - mediaId else ids + mediaId
    }

    internal suspend fun save(playlistId: String) = withIO {
        val original = existing.value
        val updated = selected.value
        source.playlists.addPlaylistMediaIds(playlistId, updated - original)
        source.playlists.removePlaylistItems(playlistId, original - updated)
    }
}
