package com.ismartcoding.plain.ui.files


import com.ismartcoding.plain.preferences.*
import com.ismartcoding.plain.i18n.*

import androidx.compose.runtime.Composable
import com.ismartcoding.plain.Prefs
import org.jetbrains.compose.resources.stringResource
import com.ismartcoding.plain.ui.components.FileNameDialog
import com.ismartcoding.plain.ui.components.FileSortDialog
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

@Composable
internal fun FilesPageDialogs(
    filesVM: FilesViewModel, scope: CoroutineScope,
) {
    if (filesVM.showSortDialog.value) {
        FileSortDialog(filesVM.sortBy, onSelected = {
            scope.launch(Dispatchers.Default) { Prefs.set(PrefKeys.FILE_SORT_BY, it.name); filesVM.sortBy.value = it; filesVM.loadAsync() }
        }, onDismiss = { filesVM.showSortDialog.value = false })
    }

    if (filesVM.showCreateFolderDialog.value || filesVM.showCreateFileDialog.value) {
        val folder = filesVM.showCreateFolderDialog.value
        val dialog = if (folder) filesVM.showCreateFolderDialog else filesVM.showCreateFileDialog
        FileNameDialog(
            title = stringResource(if (folder) Res.string.create_folder else Res.string.create_file),
            showLoading = true,
            onDismiss = { dialog.value = false },
            submit = { name ->
                val path = filesVM.selectedPath + "/" + name
                if (folder) filesVM.source.files.createDirectory(path) else filesVM.source.files.createFile(path)
            },
            onSuccess = { filesVM.loadAsync() },
        )
    }

    if (filesVM.showCreateShareDialog.value) {
        CreateShareDialog(
            items = filesVM.shareItems.toList(),
            onDismiss = { filesVM.showCreateShareDialog.value = false },
            onCreated = { filesVM.sharesVersion.value++ },
        )
    }
}
