package com.ismartcoding.plain.ui.files

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import com.ismartcoding.plain.i18n.Res
import com.ismartcoding.plain.i18n.add_folder
import com.ismartcoding.plain.i18n.files_local_storage
import com.ismartcoding.plain.lib.withIO
import com.ismartcoding.plain.platform.files.grantedDirectoryTitle
import com.ismartcoding.plain.platform.files.grantedStorageDirectories
import com.ismartcoding.plain.platform.files.getInternalStoragePath
import com.ismartcoding.plain.platform.system.appDir
import com.ismartcoding.plain.platform.files.systemStorageDirectories
import com.ismartcoding.plain.ui.base.NoDataColumn
import com.ismartcoding.plain.ui.base.PListItem
import com.ismartcoding.plain.ui.resources.Res as UiRes
import com.ismartcoding.plain.ui.resources.folder as ui_drawable_folder
import com.ismartcoding.plain.ui.resources.folder_plus as ui_drawable_folder_plus
import org.jetbrains.compose.resources.stringResource

internal fun internalStorageLocations(
    folderName: String,
    documentsPath: String = getInternalStoragePath(),
    appDataPath: String = appDir(),
    grants: Map<String, String> = grantedStorageDirectories(),
): Map<String, String> = systemStorageDirectories(grants, documentsPath, appDataPath).mapValues { (_, name) ->
    grantedDirectoryTitle(name) { folderName }
}

@Composable
internal fun InternalStorageLocations(choosingFolder: Boolean, onChooseFolder: () -> Unit, onOpen: (String) -> Unit) {
    val folderName = stringResource(Res.string.files_local_storage)
    val locations by produceState<Map<String, String>?>(null, folderName) {
        value = withIO {
            internalStorageLocations(folderName)
        }
    }
    val rows = locations
    if (rows == null) {
        NoDataColumn(loading = true)
        return
    }
    if (rows.isEmpty()) {
        FilesFolderAccessPrompt(choosingFolder, onChooseFolder)
        return
    }
    LazyColumn(Modifier.fillMaxSize()) {
        items(rows.entries.toList(), key = { it.key }) { (path, title) ->
            PListItem(
                title = title,
                icon = UiRes.drawable.ui_drawable_folder,
                modifier = Modifier.fillMaxWidth().clickable { onOpen(path) },
            )
        }
        item {
            PListItem(
                title = stringResource(Res.string.add_folder),
                icon = UiRes.drawable.ui_drawable_folder_plus,
                modifier = Modifier.fillMaxWidth().clickable(
                    enabled = !choosingFolder,
                    role = Role.Button,
                    onClick = onChooseFolder,
                ),
            )
        }
    }
}
