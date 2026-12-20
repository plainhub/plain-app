package com.ismartcoding.plain.ui.files

import androidx.compose.runtime.*
import com.ismartcoding.plain.i18n.*
import com.ismartcoding.plain.ui.base.BottomActionButtons
import com.ismartcoding.plain.ui.base.PBottomAppBar
import com.ismartcoding.plain.ui.base.PIconTextSmallButton
import com.ismartcoding.plain.ui.components.confirmActionAsync
import com.ismartcoding.plain.ui.resources.Res as UiRes
import com.ismartcoding.plain.ui.resources.archive_restore
import com.ismartcoding.plain.ui.resources.delete_forever
import com.ismartcoding.plain.ui.state.launchSafe
import org.jetbrains.compose.resources.stringResource

@Composable
internal fun FilesTrashActions(filesVM: FilesViewModel, selected: Set<String>) {
    val scope = rememberCoroutineScope()
    PBottomAppBar {
        BottomActionButtons {
            PIconTextSmallButton(UiRes.drawable.archive_restore, stringResource(Res.string.restore)) {
                filesVM.applyTrashAction(selected, Removal.RESTORE)
            }
            PIconTextSmallButton(UiRes.drawable.delete_forever, stringResource(Res.string.delete)) {
                scope.launchSafe {
                    confirmActionAsync(Res.string.delete, Res.string.confirm_to_delete,
                        callback = { filesVM.applyTrashAction(selected, Removal.DELETE) }, danger = true)
                }
            }
        }
    }
}
