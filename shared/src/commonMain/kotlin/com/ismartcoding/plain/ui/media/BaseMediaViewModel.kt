package com.ismartcoding.plain.ui.media

import com.ismartcoding.plain.rust.graphql.ContentSource
import com.ismartcoding.plain.ui.tags.TagsViewModel
import com.ismartcoding.plain.ui.state.launchSafe

import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ismartcoding.plain.IData
import com.ismartcoding.plain.features.media.actions.MediaAction
import com.ismartcoding.plain.features.media.mediaSearchQuery
import com.ismartcoding.plain.platform.system.DataType
import com.ismartcoding.plain.models.mediaSortBy
import com.ismartcoding.plain.models.MediaSortBy
import com.ismartcoding.plain.models.Tag
import com.ismartcoding.plain.lib.withIO
import com.ismartcoding.plain.ui.components.DialogHelper
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update

abstract class BaseMediaViewModel<T : IData> internal constructor(
    val source: ContentSource = ContentSource.Local,
    val dataType: DataType,
    protected val pageSize: Int = 1000,
    private val initialPageSize: Int = pageSize,
) : ViewModel() {
    internal var onMediaChanged: (suspend () -> Unit)? = null
    internal var reloadResults: (suspend () -> Unit)? = null

    internal val _itemsFlow = MutableStateFlow<List<T>>(emptyList())
    val itemsFlow: StateFlow<List<T>> = _itemsFlow
    var tag = mutableStateOf<Tag?>(null)
    var trash = mutableStateOf(false)
    var bucketId = mutableStateOf("")
    var showLoading = mutableStateOf(true)
    val accessFeature: com.ismartcoding.plain.features.web.AccessFeature
        get() = when (dataType) {
            DataType.IMAGE -> com.ismartcoding.plain.features.web.AccessFeature.IMAGES
            DataType.VIDEO -> com.ismartcoding.plain.features.web.AccessFeature.VIDEOS
            DataType.AUDIO -> com.ismartcoding.plain.features.web.AccessFeature.AUDIO
            DataType.DOC -> com.ismartcoding.plain.features.web.AccessFeature.DOCS
            else -> error("Unsupported media type: $dataType")
        }
    var hasPermission = mutableStateOf(source is ContentSource.Remote && accessFeature in source.info.access)
    var total = mutableIntStateOf(0)
    var totalTrash = mutableIntStateOf(0)
    val noMore = mutableStateOf(false)
    val sortBy = mutableStateOf(mediaSortBy(dataType, "UPDATED_AT_DESC"))
    var selectedItem = mutableStateOf<T?>(null)
    val showRenameDialog = mutableStateOf(false)
    val showTagsDialog = mutableStateOf(false)
    val showSortAndBrowseDialog = mutableStateOf(false)

    /** When true, folders are displayed as a list instead of a grid (e.g. audio). */
    open val showFoldersAsList: Boolean = false

    internal open val fileExtension: String get() = ""

    internal fun getTotalQuery(): String = mediaSearchQuery(bucketId = bucketId.value)

    internal fun getTrashQuery(): String = mediaSearchQuery(trash = true, bucketId = bucketId.value)

    internal suspend fun getQuery(extension: String = fileExtension): String = mediaSearchQuery(
        trash = trash.value,
        bucketId = bucketId.value,
        ids = tag.value?.let { source.tags.keys(it.id) },
        fileExtension = extension,
    )

    internal fun loadFromPage(
        scope: CoroutineScope,
        tagsVM: TagsViewModel,
        loadFolders: suspend () -> Unit,
    ) = scope.launchSafe(onDone = { showLoading.value = false }) {
        loadAsync(tagsVM)
        loadFolders()
    }

    suspend fun moreAsync(tagsVM: TagsViewModel) = withIO {
        val items = searchMediaAsync(getQuery(), _itemsFlow.value.size)
        noMore.value = items.size < pageSize
        _itemsFlow.update { it + items }
        tagsVM.loadMoreAsync(items.map { it.id }.toSet())
        showLoading.value = false
    }

    open suspend fun loadAsync(tagsVM: TagsViewModel) = withIO {
        val query = getQuery()
        val sort = sortBy.value
        val items = searchMediaAsync(query, limit = initialPageSize, sort = sort)
        noMore.value = items.size < initialPageSize
        _itemsFlow.value = items
        onInitialRows(query, sort, items)
        tagsVM.loadAsync(items.map { it.id }.toSet())
        total.intValue = countMediaAsync(getTotalQuery())
        totalTrash.intValue = countMediaAsync(getTrashQuery())
        showLoading.value = false
    }

    protected open fun onInitialRows(query: String, sort: MediaSortBy, items: List<T>) = Unit

    fun share(ids: Collection<String>) {
        viewModelScope.launchSafe {
            com.ismartcoding.plain.platform.system.shareFiles(source.catalog.shareUris(dataType, ids))
        }
    }

    fun openFile(path: String) {
        viewModelScope.launchSafe {
            com.ismartcoding.plain.platform.system.openFileExternal(source.fileForOpen(path))
        }
    }

    fun trash(tagsVM: TagsViewModel, ids: Set<String>) {
        trashItems(tagsVM, ids)
    }

    fun restore(tagsVM: TagsViewModel, ids: Set<String>) {
        restoreItems(tagsVM, ids)
    }

    open fun delete(tagsVM: TagsViewModel, ids: Set<String>) {
        viewModelScope.launchSafe { applyMediaAction(tagsVM) { source.mediaActions.run(dataType, MediaAction.DELETE, ids) } }
    }

    fun trashItems(tagsVM: TagsViewModel, ids: Set<String>) {
        viewModelScope.launchSafe { applyMediaAction(tagsVM) { source.mediaActions.run(dataType, MediaAction.TRASH, ids) } }
    }

    fun restoreItems(tagsVM: TagsViewModel, ids: Set<String>) {
        viewModelScope.launchSafe { applyMediaAction(tagsVM) { source.mediaActions.run(dataType, MediaAction.RESTORE, ids) } }
    }

    internal suspend fun reloadAfterMediaChange(tagsVM: TagsViewModel) {
        reloadResults?.invoke() ?: loadAsync(tagsVM)
    }

    private suspend fun applyMediaAction(tagsVM: TagsViewModel, action: suspend () -> Unit) {
        DialogHelper.showLoading()
        try { action() }
        finally {
            try { reloadAfterMediaChange(tagsVM) }
            finally {
                DialogHelper.hideLoading()
                onMediaChanged?.invoke()
            }
        }
    }

    suspend fun countMediaAsync(
        query: String,
    ): Int = withIO {
        source.catalog.count(dataType, query)
    }

    @Suppress("UNCHECKED_CAST")
    suspend fun searchMediaAsync(
        query: String,
        offset: Int = 0,
        limit: Int = pageSize,
        sort: MediaSortBy = sortBy.value,
    ): List<T> = withIO {
        source.catalog.rows(dataType, query, limit, offset, sort) as List<T>
    }
}
