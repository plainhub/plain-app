package com.ismartcoding.plain.ui.files

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.ismartcoding.plain.features.chat.ShareSendClient
import com.ismartcoding.plain.ui.components.ButtonSize
import com.ismartcoding.plain.features.shares.ShareExpiry
import com.ismartcoding.plain.ui.navigation.LocalContentSource
import com.ismartcoding.plain.models.Share
import com.ismartcoding.plain.i18n.Res
import com.ismartcoding.plain.i18n.cancel
import com.ismartcoding.plain.i18n.close
import com.ismartcoding.plain.i18n.create
import com.ismartcoding.plain.i18n.create_share_link
import com.ismartcoding.plain.i18n.name
import com.ismartcoding.plain.i18n.sent
import com.ismartcoding.plain.i18n.share_created
import com.ismartcoding.plain.i18n.share_expiry
import com.ismartcoding.plain.i18n.share_expiry_1d
import com.ismartcoding.plain.i18n.share_expiry_1h
import com.ismartcoding.plain.i18n.share_expiry_30d
import com.ismartcoding.plain.i18n.share_expiry_7d
import com.ismartcoding.plain.i18n.share_expiry_never
import com.ismartcoding.plain.i18n.share_link
import com.ismartcoding.plain.i18n.share_link_desc
import com.ismartcoding.plain.i18n.share_name_placeholder
import com.ismartcoding.plain.lib.TimeHelper
import com.ismartcoding.plain.lib.extensions.getFilenameFromPath
import com.ismartcoding.plain.lib.extensions.toBreakableUrl
import com.ismartcoding.plain.lib.withIO
import com.ismartcoding.plain.platform.system.shareText
import com.ismartcoding.plain.ui.components.ActionButtons
import com.ismartcoding.plain.ui.base.BottomActionButtons
import com.ismartcoding.plain.ui.components.ClipboardTextField
import com.ismartcoding.plain.ui.components.CornerCopyCard
import com.ismartcoding.plain.ui.components.IconTextForwardButton
import com.ismartcoding.plain.ui.components.IconTextQrCodeButton
import com.ismartcoding.plain.ui.components.IconTextShareButton
import com.ismartcoding.plain.ui.base.PFilledButton
import com.ismartcoding.plain.ui.base.PFilterChip
import com.ismartcoding.plain.ui.base.PTextButton
import com.ismartcoding.plain.ui.base.VerticalSpace
import com.ismartcoding.plain.ui.web.components.WebAddressBarQrDialog
import com.ismartcoding.plain.ui.components.DialogHelper
import com.ismartcoding.plain.ui.chat.components.ForwardTargetDialog
import com.ismartcoding.plain.ui.resources.close as ui_drawable_close
import com.ismartcoding.plain.ui.theme.dialogSheetBackground
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

/**
 * Dialog to create a share link for the selected [paths]. First collects the
 * name / expiry options, then shows the generated link with copy, QR code and
 * system-share actions. Shares are always read-only.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CreateShareDialog(
    items: List<com.ismartcoding.plain.models.File>,
    onDismiss: () -> Unit,
    onCreated: (Share) -> Unit = {},
) {
    val source = LocalContentSource.current
    val scope = rememberCoroutineScope()
    val defaultName = remember(items) { if (items.size == 1) items[0].name else "" }
    var name by remember { mutableStateOf(defaultName) }
    var expiry by remember { mutableStateOf(ShareExpiry.NEVER) }
    var isLoading by remember { mutableStateOf(false) }
    var share by remember { mutableStateOf<Share?>(null) }
    var link by remember { mutableStateOf("") }
    var showQr by remember { mutableStateOf(false) }
    var showForwardDialog by remember { mutableStateOf(false) }

    if (showQr) {
        WebAddressBarQrDialog(url = link, onClose = { showQr = false })
        return
    }

    if (showForwardDialog) {
        ForwardTargetDialog(
            onDismiss = { showForwardDialog = false },
            onTargetsSelected = { targets ->
                showForwardDialog = false
                onDismiss()
                scope.launch {
                    source.chatSender.sendExistingShare(targets, share!!.id)
                    DialogHelper.showSuccess(Res.string.sent)
                }
            },
        )
        return
    }

    if (share != null) {
        AlertDialog(
            containerColor = MaterialTheme.colorScheme.dialogSheetBackground,
            onDismissRequest = onDismiss,
            title = { Text(stringResource(Res.string.share_created), style = MaterialTheme.typography.titleLarge) },
            text = {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = stringResource(Res.string.share_link_desc),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    VerticalSpace(8.dp)
                    CornerCopyCard(label = stringResource(Res.string.share_link), text = link.toBreakableUrl())
                    VerticalSpace(8.dp)
                    ActionButtons {
                        IconTextQrCodeButton { showQr = true }
                        IconTextShareButton { shareText(link) }
                        IconTextForwardButton { showForwardDialog = true }
                    }
                }
            },
            confirmButton = {
                PTextButton(text = stringResource(Res.string.close), buttonSize = ButtonSize.MEDIUM, onClick = onDismiss)
            },
        )
        return
    }

    AlertDialog(
        containerColor = MaterialTheme.colorScheme.dialogSheetBackground,
        onDismissRequest = onDismiss,
        title = { Text(stringResource(Res.string.create_share_link), style = MaterialTheme.typography.titleLarge) },
        text = {
            Column(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = stringResource(Res.string.share_link_desc),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                VerticalSpace(8.dp)
                ClipboardTextField(
                    value = name,
                    label = stringResource(Res.string.name),
                    placeholder = stringResource(Res.string.share_name_placeholder),
                    onValueChange = { name = it },
                )
                VerticalSpace(16.dp)
                Text(stringResource(Res.string.share_expiry), style = MaterialTheme.typography.titleSmall)
                VerticalSpace(8.dp)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ShareExpiry.entries.forEach { e ->
                        PFilterChip(
                            selected = expiry == e,
                            onClick = { expiry = e },
                            label = { Text(stringResource(e.label)) },
                            modifier = Modifier.padding(bottom = 8.dp),
                        )
                    }
                }
            }
        },
        confirmButton = {
            PFilledButton(
                text = stringResource(Res.string.create),
                buttonSize = ButtonSize.MEDIUM,
                isLoading = isLoading,
                onClick = {
                    scope.launch {
                        isLoading = true
                        val created = withIO {
                            val s = source.shares.createShare(com.ismartcoding.plain.models.ShareInput(
                                name = name.ifBlank { defaultName }, password = "", readOnly = true,
                                expiresAt = expiry.expiresAt(TimeHelper.now()),
                                data = items.map { com.ismartcoding.plain.models.SharePath("/" + it.name, it.path, it.isDir) },
                            ))
                            link = s.url
                            s
                        }
                        isLoading = false
                        share = created
                        onCreated(created)
                    }
                },
            )
        },
        dismissButton = {
            PTextButton(text = stringResource(Res.string.cancel), onClick = onDismiss)
        },
    )
}

internal val ShareExpiry.label: StringResource
    get() = when (this) {
        ShareExpiry.NEVER -> Res.string.share_expiry_never
        ShareExpiry.HOUR_1 -> Res.string.share_expiry_1h
        ShareExpiry.DAY_1 -> Res.string.share_expiry_1d
        ShareExpiry.DAY_7 -> Res.string.share_expiry_7d
        ShareExpiry.DAY_30 -> Res.string.share_expiry_30d
    }
