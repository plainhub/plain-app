@file:OptIn(ExperimentalMaterial3Api::class)

package com.ismartcoding.plain.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.ismartcoding.plain.features.files.BreadcrumbItem
import com.ismartcoding.plain.features.files.FileSortBy
import com.ismartcoding.plain.i18n.*
import com.ismartcoding.plain.lib.withIO
import com.ismartcoding.plain.models.ManagedStorageRoot
import com.ismartcoding.plain.platform.files.systemStorageDirectories
import com.ismartcoding.plain.platform.permissions.pickStorageDirectory
import com.ismartcoding.plain.rust.graphql.ContentSource
import com.ismartcoding.plain.ui.base.AlertType
import com.ismartcoding.plain.ui.base.BottomActionButtons
import com.ismartcoding.plain.ui.base.PAlert
import com.ismartcoding.plain.ui.base.PBottomSheetTopAppBar
import com.ismartcoding.plain.ui.base.PFilledButton
import com.ismartcoding.plain.ui.base.PFilterChip
import com.ismartcoding.plain.ui.base.PListItem
import com.ismartcoding.plain.ui.base.PModalBottomSheet
import com.ismartcoding.plain.ui.files.components.BreadcrumbView
import com.ismartcoding.plain.ui.navigation.LocalContentSource
import com.ismartcoding.plain.ui.resources.Res as UiRes
import com.ismartcoding.plain.ui.resources.arrow_left
import com.ismartcoding.plain.ui.resources.chevron_down
import com.ismartcoding.plain.ui.resources.hard_drive
import com.ismartcoding.plain.ui.resources.smartphone
import com.ismartcoding.plain.ui.resources.x
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource

@Composable
fun FolderPickSheet(
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
    source: ContentSource = LocalContentSource.current,
) = FolderPickSheet(onDismiss, source, onConfirm, shareConfirmation = null)

internal data class FolderPickerLocation(
    val root: ManagedStorageRoot,
    val folders: List<ManagedStorageRoot> = emptyList(),
) {
    val current: ManagedStorageRoot get() = folders.lastOrNull() ?: root

    fun open(entry: ManagedStorageRoot) = copy(folders = folders + entry)

    fun ancestor(depth: Int) = copy(folders = folders.take(depth))

    fun selection(loaded: Boolean, allowRoot: Boolean): ManagedStorageRoot? =
        current.takeIf { loaded && (allowRoot || folders.isNotEmpty()) }
}

internal fun defaultFolderPickerRoot(
    roots: List<ManagedStorageRoot>,
    preferredPath: String?,
    appPath: String,
): ManagedStorageRoot? = roots.firstOrNull { it.path == preferredPath }
    ?: roots.firstOrNull { it.path != appPath }
    ?: roots.firstOrNull()

@Composable
internal fun FolderPickSheet(
    onDismiss: () -> Unit,
    source: ContentSource,
    onConfirm: ((String) -> Unit)? = null,
    shareConfirmation: (@Composable ColumnScope.(FolderPickerLocation) -> Unit)?,
) {
    val allowRoot = shareConfirmation == null
    val internalPath = source.rootPath.takeIf { source === ContentSource.Local }
    val scope = rememberCoroutineScope()
    var location by remember(source) { mutableStateOf<FolderPickerLocation?>(null) }
    var choosingStorage by remember(source) { mutableStateOf(false) }
    var confirming by remember(source) { mutableStateOf(false) }
    var pickingSystemFolder by remember(source) { mutableStateOf(false) }
    var roots by remember(source) { mutableStateOf<Result<List<ManagedStorageRoot>>?>(null) }

    suspend fun loadRoots(grantedPath: String? = null) {
        val result = loadFolderPickerEntries {
            withIO {
                val grantedRoots = if (source.usesSystemDirectoryPicker) systemStorageDirectories().mapTo(mutableSetOf()) { it.path } else null
                source.files.roots()
                    .filter { it.path.isNotBlank() && (grantedRoots == null || it.path in grantedRoots) }
                    .distinctBy { it.path }
            }
        }
        roots = result
        val available = result.getOrNull().orEmpty()
        val preferred = if (grantedPath == null) defaultFolderPickerRoot(available, internalPath, source.appPath)
        else available.firstOrNull { it.path == grantedPath }
        preferred?.let {
            location = FolderPickerLocation(it)
            choosingStorage = false
        }
    }

    LaunchedEffect(source) { loadRoots() }

    val visible = location.takeUnless { choosingStorage }
    val path = visible?.current?.path
    var directories by remember(source, path) { mutableStateOf<Result<List<ManagedStorageRoot>>?>(null) }
    LaunchedEffect(source, path) {
        if (path != null) {
            directories = loadFolderPickerEntries {
                withIO {
                    source.files.list(path, showHidden = false, sortBy = FileSortBy.NAME_ASC)
                        .filter { it.isDir }
                        .map { ManagedStorageRoot(it.name, it.path) }
                }
            }
        }
    }

    fun back() {
        when {
            confirming -> confirming = false
            choosingStorage -> choosingStorage = false
            visible != null && visible.folders.isNotEmpty() -> location = visible.ancestor(visible.folders.lastIndex)
            visible != null -> choosingStorage = true
            else -> onDismiss()
        }
    }

    PModalBottomSheet(onDismissRequest = onDismiss, modifier = Modifier.fillMaxWidth()) {
        PBottomSheetTopAppBar(
            title = stringResource(
                when {
                    confirming -> Res.string.share_folder
                    visible == null -> Res.string.choose_storage_location
                    else -> Res.string.folder_picker_title
                },
            ),
            navigationIcon = if (location != null) ({
                PIconButton(UiRes.drawable.arrow_left, contentDescription = stringResource(Res.string.back), click = ::back)
            }) else null,
            actions = {
                PIconButton(UiRes.drawable.x, contentDescription = stringResource(Res.string.close), click = onDismiss)
            },
        )
        if (confirming && visible != null && shareConfirmation != null) {
            shareConfirmation(visible)
            return@PModalBottomSheet
        }

        if (visible != null) {
            FolderPickerPath(visible, internalPath, onChangeStorage = { choosingStorage = true }) {
                location = visible.ancestor(it)
            }
        }
        LazyColumn(
            modifier = Modifier.fillMaxWidth().weight(1f, fill = false),
            contentPadding = PaddingValues(start = 8.dp, end = 8.dp, bottom = 8.dp),
        ) {
            if (visible == null) {
                val rows = roots?.getOrNull().orEmpty()
                when {
                    roots?.isFailure == true -> item { FolderPickerStatus(Res.string.load_failed, error = true) }
                    roots == null -> item { FolderPickerStatus(Res.string.loading) }
                    rows.isEmpty() && !source.usesSystemDirectoryPicker -> item { FolderPickerStatus(Res.string.no_data) }
                }
                items(rows, key = { it.path }) { root ->
                    PListItem(
                        title = root.name.ifBlank { root.path },
                        icon = if (root.path == internalPath) UiRes.drawable.smartphone else UiRes.drawable.hard_drive,
                        showMore = true,
                        modifier = Modifier.fillMaxWidth().clickable {
                            location = FolderPickerLocation(root)
                            choosingStorage = false
                        },
                    )
                }
                if (source.usesSystemDirectoryPicker && roots != null) {
                    item {
                        PListItem(
                            title = stringResource(Res.string.add_folder),
                            icon = UiRes.drawable.hard_drive,
                            showMore = true,
                            modifier = Modifier.fillMaxWidth().clickable(enabled = !pickingSystemFolder) {
                                pickingSystemFolder = true
                                scope.launch {
                                    try {
                                        pickStorageDirectory()?.let { loadRoots(it) }
                                    } finally {
                                        pickingSystemFolder = false
                                    }
                                }
                            },
                        )
                    }
                }
            } else {
                when {
                    directories == null -> item { FolderPickerStatus(Res.string.loading) }
                    directories?.isFailure == true -> item { FolderPickerStatus(Res.string.load_failed, error = true) }
                    directories?.getOrNull()?.isEmpty() == true -> item {
                        FolderPickerStatus(
                            if (allowRoot || visible.folders.isNotEmpty()) Res.string.folder_picker_no_subfolders_selectable
                            else Res.string.folder_picker_no_subfolders,
                        )
                    }
                }
                items(directories?.getOrNull().orEmpty(), key = { it.path }) { entry ->
                    DirBrowserRow(name = entry.name, showMore = true, onClick = { location = visible.open(entry) })
                }
            }
        }
        if (visible != null) {
            val selected = visible.selection(loaded = directories?.isSuccess == true, allowRoot = allowRoot)
            BottomActionButtons {
                PFilledButton(
                    text = stringResource(Res.string.choose_this_folder),
                    onClick = {
                        selected?.let { if (allowRoot) onConfirm?.invoke(it.path) else confirming = true }
                    },
                    enabled = selected != null,
                    modifier = Modifier.weight(1f).padding(vertical = 8.dp),
                )
            }
        }
    }
}

@Composable
private fun FolderPickerPath(
    location: FolderPickerLocation,
    internalPath: String?,
    onChangeStorage: () -> Unit,
    onAncestor: (Int) -> Unit,
) {
    PFilterChip(
        selected = false,
        onClick = onChangeStorage,
        modifier = Modifier.padding(horizontal = 16.dp),
        label = {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    painterResource(if (location.root.path == internalPath) UiRes.drawable.smartphone else UiRes.drawable.hard_drive),
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                )
                Text(location.root.name.ifBlank { location.root.path }, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                Icon(painterResource(UiRes.drawable.chevron_down), contentDescription = null, modifier = Modifier.size(16.dp))
            }
        },
    )
    val breadcrumbs = listOf(BreadcrumbItem(stringResource(Res.string.folder_picker_root), location.root.path)) +
        location.folders.map { BreadcrumbItem(it.name, it.path) }
    BreadcrumbView(breadcrumbs, selectedIndex = breadcrumbs.lastIndex) { item ->
        val index = breadcrumbs.indexOf(item)
        if (index != breadcrumbs.lastIndex) onAncestor(index)
    }
}

@Composable
private fun FolderPickerStatus(message: org.jetbrains.compose.resources.StringResource, error: Boolean = false) {
    if (error) PAlert(stringResource(message), AlertType.ERROR, Modifier.padding(horizontal = 16.dp))
    else Text(
        stringResource(message),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(16.dp),
    )
}

internal suspend fun <T> loadFolderPickerEntries(load: suspend () -> T): Result<T> =
    try {
        Result.success(load())
    } catch (canceled: CancellationException) {
        throw canceled
    } catch (failure: Exception) {
        Result.failure(failure)
    }
