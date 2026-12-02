@file:OptIn(ExperimentalMaterial3Api::class)

package com.ismartcoding.plain.ui.shares.browser

import androidx.compose.runtime.Composable
import com.ismartcoding.plain.i18n.*
import com.ismartcoding.plain.ui.components.NavigationCloseIcon
import com.ismartcoding.plain.ui.components.PCapsuleMoreClose
import com.ismartcoding.plain.ui.base.PSheetActionRow
import com.ismartcoding.plain.ui.base.PTextButton
import com.ismartcoding.plain.ui.base.PTopAppBar
import com.ismartcoding.plain.ui.components.DialogHelper
import com.ismartcoding.plain.platform.system.launchUrl
import com.ismartcoding.plain.platform.setClipboardText
import org.jetbrains.compose.resources.stringResource
import com.ismartcoding.plain.ui.resources.Res as UiRes
import com.ismartcoding.plain.ui.resources.chrome as ui_drawable_chrome
import com.ismartcoding.plain.ui.resources.copy as ui_drawable_copy
import androidx.compose.material3.ExperimentalMaterial3Api

@Composable
internal fun SharedFolderTopBar(
    state: SharedFolderState,
    onClose: () -> Unit,
) {
    PTopAppBar(
        title = if (state.selectMode) {
            stringResource(Res.string.x_selected, state.selected.size)
        } else {
            state.crumbs.lastOrNull()?.name ?: state.shareMsg?.name ?: ""
        },
        navigationIcon = if (state.selectMode) {
            { NavigationCloseIcon { state.clearSelection() } }
        } else {
            null
        },
        actions = {
            if (state.selectMode) {
                PTextButton(
                    text = stringResource(
                        if (state.selected.containsAll(state.entries)) Res.string.unselect_all else Res.string.select_all,
                    ),
                    onClick = { state.toggleSelectAll() },
                )
            } else {
                PCapsuleMoreClose(
                    onClose = onClose,
                ) { dismiss ->
                    PSheetActionRow(UiRes.drawable.ui_drawable_chrome, stringResource(Res.string.open_in_browser)) {
                        dismiss()
                        state.withBrowserUrl { launchUrl(it) }
                    }
                    PSheetActionRow(UiRes.drawable.ui_drawable_copy, stringResource(Res.string.copy_link)) {
                        dismiss()
                        state.withBrowserUrl {
                            setClipboardText("", it)
                            DialogHelper.showSuccess(Res.string.copied)
                        }
                    }
                }
            }
        },
    )
}
