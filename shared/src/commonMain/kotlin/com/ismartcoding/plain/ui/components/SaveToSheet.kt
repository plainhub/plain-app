@file:OptIn(ExperimentalMaterial3Api::class)

package com.ismartcoding.plain.ui.components

import com.ismartcoding.plain.features.files.FileLocationClient

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.unit.dp
import com.ismartcoding.plain.i18n.Res
import com.ismartcoding.plain.ui.resources.download as ui_drawable_download
import com.ismartcoding.plain.ui.resources.folder as ui_drawable_folder
import com.ismartcoding.plain.ui.resources.folders as ui_drawable_folders
import org.jetbrains.compose.resources.DrawableResource
import com.ismartcoding.plain.i18n.download_to_downloads
import com.ismartcoding.plain.i18n.download_zip
import com.ismartcoding.plain.i18n.pick_directory
import com.ismartcoding.plain.platform.media.getDownloadsDirPath
import com.ismartcoding.plain.platform.files.systemStorageDirectories
import com.ismartcoding.plain.platform.files.systemStorageRoot
import com.ismartcoding.plain.platform.permissions.pickStorageDirectory
import com.ismartcoding.plain.ui.base.BottomSpace
import com.ismartcoding.plain.ui.base.PBottomSheetTopAppBar
import com.ismartcoding.plain.ui.base.PListItem
import com.ismartcoding.plain.ui.base.PModalBottomSheet
import com.ismartcoding.plain.ui.base.PSheetActionCard
import com.ismartcoding.plain.ui.base.PSheetActionRow
import com.ismartcoding.plain.ui.base.VerticalSpace
import com.ismartcoding.plain.ui.state.launchSafe
import org.jetbrains.compose.resources.stringResource
import com.ismartcoding.plain.ui.resources.Res as UiRes
import com.ismartcoding.plain.i18n.download
import com.ismartcoding.plain.i18n.folders
import com.ismartcoding.plain.i18n.folder

/**
 * Reusable "save to this device" bottom sheet for any feature that writes
 * files locally. Offers the public Downloads dir, up to five recently used
 * custom folders (recent folders via Rust, recorded here), the
 * folder picker, and — when [onZip] is set — a ZIP download. Pages only
 * supply the entry [title] and destination callbacks; the transfer itself
 * stays page-side.
 *
 * [downloadsAvailable] hides the Downloads row on platforms without one
 * (iOS); when it is false the callbacks still receive picked directories.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SaveToSheet(
    title: String,
    onDismiss: () -> Unit,
    onDownloads: () -> Unit,
    onDirectory: (dirPath: String) -> Unit,
    onZip: ((dirPath: String) -> Unit)? = null,
    source: com.ismartcoding.plain.rust.graphql.ContentSource = com.ismartcoding.plain.ui.navigation.LocalContentSource.current,
    downloadsAvailable: Boolean = (if (source is com.ismartcoding.plain.rust.graphql.ContentSource.Remote) source.info.downloadsDir else getDownloadsDirPath()).isNotEmpty(),
) {
    val scope = rememberCoroutineScope()
    var recentDirs by remember { mutableStateOf<List<String>>(emptyList()) }
    LaunchedEffect(source) {
        launchSafe {
            val dirs = source.locations.recentSaveDirs()
            recentDirs = if (source.usesSystemDirectoryPicker) {
                val roots = systemStorageDirectories().keys
                dirs.filter { systemStorageRoot(it, roots) != null }
            } else dirs
        }.join()
    }
    var showFolderPick by remember { mutableStateOf(false) }
    var choosingFolder by remember(source) { mutableStateOf(false) }

    fun useDirectory(dir: String, save: (String) -> Unit = onDirectory) {
        scope.launchSafe {
            source.locations.recordSaveDir(dir)
            save(dir)
            onDismiss()
        }
    }
    fun chooseSystemDirectory(save: (String) -> Unit) {
        if (choosingFolder) return
        choosingFolder = true
        scope.launchSafe {
            try {
                pickStorageDirectory()?.let { useDirectory(it, save) }
            } finally {
                choosingFolder = false
            }
        }
    }

    PModalBottomSheet(onDismissRequest = onDismiss, modifier = Modifier.fillMaxWidth()) {
        Column {
            PBottomSheetTopAppBar(
                title = title,
            )
            if (!source.usesSystemDirectoryPicker || recentDirs.isNotEmpty()) {
                PSheetActionCard {
                    if (downloadsAvailable) {
                        PSheetActionRow(UiRes.drawable.ui_drawable_download, stringResource(Res.string.download_to_downloads)) {
                            onDismiss()
                            onDownloads()
                        }
                    }
                    recentDirs.forEach { dir ->
                        PListItem(
                            modifier = Modifier.clip(RoundedCornerShape(12.dp)).clickable { useDirectory(dir) },
                            title = dir.substringAfterLast('/'),
                            subtitle = dir,
                            icon = UiRes.drawable.ui_drawable_folder,
                        )
                    }
                }
                VerticalSpace(16.dp)
            }
            PSheetActionCard {
                PSheetActionRow(UiRes.drawable.ui_drawable_folders, stringResource(Res.string.pick_directory)) {
                    if (source.usesSystemDirectoryPicker) chooseSystemDirectory(onDirectory) else showFolderPick = true
                }
                if (onZip != null) {
                    PSheetActionRow(UiRes.drawable.ui_drawable_download, stringResource(Res.string.download_zip)) {
                        if (source.usesSystemDirectoryPicker) chooseSystemDirectory(onZip)
                        else {
                            onDismiss()
                            onZip("")
                        }
                    }
                }
            }
            BottomSpace()
        }
    }

    if (showFolderPick) {
        FolderPickSheet(
            source = source,
            onDismiss = { showFolderPick = false },
            onConfirm = { dir ->
                showFolderPick = false
                useDirectory(dir)
            },
        )
    }
}
