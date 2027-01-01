package com.ismartcoding.plain.ui.files

import com.ismartcoding.plain.platform.files.isSystemFolderPath
import com.ismartcoding.plain.rust.graphql.ContentSource


import com.ismartcoding.plain.features.files.BreadcrumbItem

import com.ismartcoding.plain.ui.state.ISearchableViewModel
import com.ismartcoding.plain.ui.state.ISelectableViewModel
import com.ismartcoding.plain.ui.state.launchSafe

import com.ismartcoding.plain.models.File as FileEntry

import com.ismartcoding.plain.Prefs

import com.ismartcoding.plain.i18n.*

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ismartcoding.plain.features.files.FilePathData
import com.ismartcoding.plain.platform.system.AppFeatureType
import com.ismartcoding.plain.features.files.FilesType
import com.ismartcoding.plain.platform.system.hasPermission
import com.ismartcoding.plain.features.files.FileSortBy
import com.ismartcoding.plain.features.files.ZipBrowserHelper
import com.ismartcoding.plain.lib.withIO
import com.ismartcoding.plain.models.Volume
import com.ismartcoding.plain.ui.i18n.LocaleHelper
import com.ismartcoding.plain.platform.files.getInternalStorageName
import com.ismartcoding.plain.platform.files.isInStorageDirectory
import com.ismartcoding.plain.platform.files.systemStorageDirectories
import com.ismartcoding.plain.platform.files.systemStorageRoot
import com.ismartcoding.plain.ui.state.exitSelectMode
import com.ismartcoding.plain.ui.components.confirmActionAsync
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

class FilesViewModel internal constructor(val source: ContentSource = ContentSource.Local) : ISearchableViewModel<FileEntry>, ISelectableViewModel<FileEntry>, ViewModel() {
    var rootPath = source.rootPath
    private var _selectedPath by mutableStateOf(rootPath)
    var selectedPath: String
        get() = _selectedPath
        set(value) {
            val isChanged = _selectedPath != value
            _selectedPath = value
            if (isChanged) {
                selectedPathVersion.value++
                val fullPath = breadcrumbs.lastOrNull()?.path ?: value
                val savedPath = FilePathData(rootPath = rootPath, fullPath = fullPath, selectedPath = value)
                viewModelScope.launchSafe { source.locations.saveLastPath(savedPath) }
            }
        }

    /** Bumped whenever the selected path changes, so observers (e.g. the drawer folder list) can refresh. */
    val selectedPathVersion = mutableIntStateOf(0)

    val breadcrumbs = mutableStateListOf<BreadcrumbItem>()
    val selectedBreadcrumbIndex = mutableIntStateOf(0)
    var cutFiles = mutableListOf<FileEntry>()
    var copyFiles = mutableListOf<FileEntry>()
    var type by mutableStateOf(FilesType.INTERNAL_STORAGE)
    internal var volumes by mutableStateOf<List<Volume>>(emptyList())
        private set
    val hasPermission = mutableStateOf(when (source) {
        ContentSource.Local -> AppFeatureType.FILES.hasPermission()
        is ContentSource.Remote -> com.ismartcoding.plain.features.web.AccessFeature.FILES in source.info.access
    })
    var offset = 0
    var limit: Int = 1000
    var total: Int = 0
    internal val navigationHistoryInternal = mutableStateListOf<String>()

    init { breadcrumbs.add(BreadcrumbItem(getRootDisplayName(), rootPath)) }

    val selectedFile = mutableStateOf<FileEntry?>(null)
    override val showSearchBar = mutableStateOf(false)
    override val searchActive = mutableStateOf(false)
    override val queryText = mutableStateOf("")
    override val selectMode = mutableStateOf(false)
    override val selectedIds = mutableStateListOf<String>()
    private val _itemsFlow = MutableStateFlow<List<FileEntry>>(emptyList())
    override val itemsFlow: StateFlow<List<FileEntry>> = _itemsFlow.asStateFlow()
    val sortBy = mutableStateOf(FileSortBy.NAME_ASC)
    val showSortDialog = mutableStateOf(false)
    val isLoading = mutableStateOf(true)
    val showPasteBar = mutableStateOf(false)
    val showCreateFolderDialog = mutableStateOf(false)
    val showCreateFileDialog = mutableStateOf(false)
    val showCreateShareDialog = mutableStateOf(false)
    val shareItems = mutableStateListOf<com.ismartcoding.plain.models.File>()
    val isDeleting = mutableStateOf(false)

    /** Bumped whenever the share list changes, so the drawer share section can refresh. */
    val sharesVersion = mutableIntStateOf(0)

    /**
     * Title override for the folder picked from the drawer, stored as
     * (fullPath to title) — e.g. a favorite folder's alias. Applies only
     * while the selected path matches, so navigating away reverts the title.
     */
    val drawerFolderTitle = mutableStateOf<Pair<String, String>?>(null)

    fun currentFolderTitleOverride(): String? = drawerFolderTitle.value?.takeIf { it.first == selectedPath }?.second

    internal fun applyRename(oldPath: String, newPath: String) {
        _itemsFlow.update { it.withRenamedEntry(oldPath, newPath) }
    }

    internal fun updateItemsInternal(items: List<FileEntry>) { _itemsFlow.value = items }

    fun navigateToDirectory(newPath: String) {
        if (selectedPath != newPath) {
            navigationHistoryInternal.add(selectedPath)
            rebuildBreadcrumbs(newPath)
            selectedPath = newPath
            viewModelScope.launchSafe {
                isLoading.value = true
                updateItemsInternal(emptyList())
                loadAsync()
            }
        }
    }

    fun navigateBack(): Boolean {
        return if (navigationHistoryInternal.isNotEmpty()) {
            val prevPath = navigationHistoryInternal.removeLastOrNull() ?: selectedPath
            rebuildBreadcrumbs(prevPath)
            selectedPath = prevPath
            true
        } else false
    }

    suspend fun loadLastPathAsync() = withIO {
        val version = selectedPathVersion.intValue
        val data = source.locations.lastPath()
        val savedRoot = if (source.usesSystemDirectoryPicker) storageRootForPath(data.selectedPath) else data.rootPath
        val exists = savedRoot != null && data.selectedPath.isNotEmpty() && source.exists(data.selectedPath)
        if (version != selectedPathVersion.intValue) return@withIO
        if (exists && savedRoot != null) {
            type = inferFileTypeFromRoot(savedRoot)
            initSelectedPath(savedRoot, type, data.selectedPath, data.selectedPath)
        } else {
            type = inferFileTypeFromRoot(rootPath)
            updateRootBreadcrumb()
        }
    }

    internal fun storageRootForPath(path: String): String? = if (source.usesSystemDirectoryPicker) {
        val appData = source.appPath
        if (path.isInStorageDirectory(appData)) appData else systemStorageRoot(path)
    } else {
        val appData = source.appPath
        if (path.startsWith(appData)) appData else source.rootPath
    }

    internal suspend fun observeVolumes() {
        source.volumeChanged().collect { snapshot ->
            currentCoroutineContext().ensureActive()
            volumes = snapshot.filter { it.isAvailable }
            if (type != FilesType.RECENTS) {
                type = inferFileTypeFromRoot(rootPath)
                updateRootBreadcrumb()
            }
        }
    }

    private fun inferFileTypeFromRoot(rootPath: String): FilesType = when {
        rootPath == source.appPath -> FilesType.APP
        source is ContentSource.Local -> volumes.firstOrNull { it.path == rootPath }?.filesType ?: FilesType.INTERNAL_STORAGE
        else -> FilesType.INTERNAL_STORAGE
    }

    fun rebuildBreadcrumbs(targetPath: String) {
        breadcrumbs.clear()
        breadcrumbs.add(BreadcrumbItem(getRootDisplayName(), rootPath))
        if (targetPath == rootPath) {
            selectedBreadcrumbIndex.value = 0
            return
        }
        if (ZipBrowserHelper.isZipPath(targetPath)) {
            // Build filesystem breadcrumbs up to the zip file
            val zipFilePath = ZipBrowserHelper.getZipFilePath(targetPath)
            val relativeToRoot = zipFilePath.removePrefix(rootPath).trimStart('/')
            if (relativeToRoot.isNotEmpty()) {
                var currentPath = rootPath
                relativeToRoot.split("/").forEach { segment ->
                    if (segment.isNotEmpty()) {
                        currentPath += "/$segment"
                        // Zip file breadcrumb navigates to the zip root
                        val bcPath = if (currentPath == zipFilePath) {
                            ZipBrowserHelper.joinPath(zipFilePath, "")
                        } else {
                            currentPath
                        }
                        breadcrumbs.add(BreadcrumbItem(segment, bcPath))
                    }
                }
            }
            // Build breadcrumbs for each internal directory component
            val internalPath = ZipBrowserHelper.getInternalPath(targetPath)
            val segments = internalPath.trimEnd('/').split("/").filter { it.isNotEmpty() }
            var currentInternalPath = ZipBrowserHelper.joinPath(zipFilePath, "")
            segments.forEach { segment ->
                val prevInternal = ZipBrowserHelper.getInternalPath(currentInternalPath)
                val newInternal = if (prevInternal.isEmpty()) "$segment/" else "$prevInternal$segment/"
                currentInternalPath = ZipBrowserHelper.joinPath(zipFilePath, newInternal)
                breadcrumbs.add(BreadcrumbItem(segment, currentInternalPath))
            }
        } else {
            val (items, _) = buildRegularBreadcrumbs(rootPath, getRootDisplayName(), targetPath)
            breadcrumbs.clear()
            breadcrumbs.addAll(items)
        }
        selectedBreadcrumbIndex.value = breadcrumbs.size - 1
    }

    fun initSelectedPath(rootPath: String, type: FilesType, fullPath: String, selectedPath: String) {
        this.rootPath = rootPath
        this.type = type
        rebuildBreadcrumbs(fullPath)
        this.selectedPath = selectedPath
        selectedBreadcrumbIndex.value = breadcrumbs.indexOfFirst { it.path == selectedPath }
        if (selectedBreadcrumbIndex.value == -1) selectedBreadcrumbIndex.value = breadcrumbs.size - 1
        navigationHistoryInternal.clear()
    }

    fun canNavigateBack(): Boolean = navigationHistoryInternal.isNotEmpty()

    private fun getRootDisplayName(): String = when (type) {
        FilesType.APP -> LocaleHelper.getString(Res.string.app_data)
        FilesType.RECENTS -> LocaleHelper.getString(Res.string.recents)
        else -> volumes.firstOrNull { it.path == rootPath }?.name ?: when (type) {
            FilesType.SDCARD -> LocaleHelper.getString(Res.string.sdcard)
            FilesType.USB_STORAGE -> LocaleHelper.getString(Res.string.usb_storage)
            else -> if (source.usesSystemDirectoryPicker) LocaleHelper.getString(Res.string.internal_storage) else getInternalStorageName()
        }
    }

    private fun updateRootBreadcrumb() { if (breadcrumbs.isNotEmpty()) breadcrumbs[0] = BreadcrumbItem(getRootDisplayName(), rootPath) }
    fun getQuery(): String = queryText.value.trim()

    suspend fun loadAsync() {
        val showHiddenFiles = Prefs.showHiddenFiles.value
        withIO {
            isLoading.value = true
            try {
                val version = selectedPathVersion.intValue
                val path = selectedPath
                val query = getQuery()
                val files = when {
                    source.usesSystemDirectoryPicker && type == FilesType.INTERNAL_STORAGE && storageRootForPath(path) == null -> emptyList()
                    ZipBrowserHelper.isZipPath(path) -> source.files.list(path, true, sortBy.value)
                    showSearchBar.value && query.isNotEmpty() -> source.files.searchName(query, path, showHiddenFiles, sortBy.value)
                    type == FilesType.RECENTS -> if (source.usesSystemDirectoryPicker && systemStorageDirectories().isEmpty()) {
                        emptyList()
                    } else source.files.recent()
                    else -> source.files.list(path, showHiddenFiles, sortBy.value)
                }
                if (version == selectedPathVersion.intValue) _itemsFlow.value = files
            } finally { isLoading.value = false }
        }
    }

    internal val removals = RemovalState(viewModelScope)
    val deletesPermanently get() = type == FilesType.APP || (source is ContentSource.Local && selectedPath.isSystemFolderPath())

    fun requestRemoval(paths: Set<String>, onAccepted: () -> Unit) {
        if (deletesPermanently) {
            viewModelScope.launchSafe {
                confirmActionAsync(Res.string.permanently_delete_file, Res.string.confirm_to_delete, callback = {
                    onAccepted()
                    applyRemoval(paths, Removal.DELETE)
                }, danger = true)
            }
        } else {
            onAccepted()
            applyRemoval(paths, Removal.TRASH)
        }
    }

    internal fun applyTrashAction(paths: Set<String>, action: Removal) {
        exitSelectMode()
        applyRemoval(paths, action, fromTrash = true)
    }

    private fun applyRemoval(paths: Set<String>, action: Removal, fromTrash: Boolean = false) {
        removals.submit(action, paths, execute = { ids ->
            when (action) {
                Removal.DELETE -> source.files.deleteMany(ids.toList())
                Removal.TRASH -> source.files.trash(ids)
                Removal.RESTORE -> source.files.restore(ids)
            }
        }, remaining = { ids ->
            if (fromTrash) source.files.trashed().mapTo(mutableSetOf()) { it.path }
            else withIO { ids.filterTo(mutableSetOf()) { source.exists(it) } }
        }) { removed ->
            // Trash rows follow the existing file-task subscription.
            if (!fromTrash) _itemsFlow.update { rows -> rows.filterNot { it.path in removed } }
            if (action == Removal.RESTORE) viewModelScope.launchSafe { loadAsync() }
        }
    }

    internal companion object {
        /**
         * Builds breadcrumb items for a regular (non-zip) directory [targetPath] under [rootPath].
         * Returns the breadcrumb list (root first) and the index of the deepest segment.
         */
        fun buildRegularBreadcrumbs(rootPath: String, rootName: String, targetPath: String): Pair<List<BreadcrumbItem>, Int> {
            val items = mutableListOf(BreadcrumbItem(rootName, rootPath))
            if (targetPath == rootPath) return items to 0
            val relativePath = targetPath.removePrefix(rootPath).trimStart('/')
            if (relativePath.isNotEmpty()) {
                var currentPath = rootPath
                relativePath.split("/").forEach { segment ->
                    if (segment.isNotEmpty()) {
                        currentPath += "/$segment"
                        items.add(BreadcrumbItem(segment, currentPath))
                    }
                }
            }
            return items to (items.size - 1)
        }
    }
}

internal fun List<FileEntry>.withRenamedEntry(oldPath: String, newPath: String): List<FileEntry> =
    map { if (it.path == oldPath) it.copy(path = newPath, name = newPath.substringAfterLast('/')) else it }
