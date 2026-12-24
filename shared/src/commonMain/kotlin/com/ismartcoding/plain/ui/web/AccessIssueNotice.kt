package com.ismartcoding.plain.ui.web

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.ismartcoding.plain.i18n.*
import com.ismartcoding.plain.platform.permissions.AccessAction
import com.ismartcoding.plain.platform.system.openAppSettings
import com.ismartcoding.plain.ui.base.POutlinedButton
import com.ismartcoding.plain.ui.components.ButtonSize
import org.jetbrains.compose.resources.stringResource

@Composable
internal fun AccessIssueNotice(
    item: AccessItem, enabled: Boolean, denied: Boolean, busy: Boolean, onRequest: () -> Unit,
    onWirelessDebugging: () -> Unit = {},
) {
    item.issues.forEach { issue ->
        val action = issue.actionFor(denied)
        Column(Modifier.padding(start = 16.dp, end = 16.dp, bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            val description = when {
                action == AccessAction.WIRELESS_DEBUGGING -> issue.description
                action == AccessAction.REQUEST && enabled -> Res.string.access_permission_unavailable
                denied -> Res.string.access_permission_denied
                else -> issue.description
            }
            Text(
                stringResource(description), style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                color = if (denied || enabled && issue.isError || action == AccessAction.WIRELESS_DEBUGGING) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (action == AccessAction.WIRELESS_DEBUGGING) {
                POutlinedButton(stringResource(checkNotNull(issue.actionText)), onClick = onWirelessDebugging, buttonSize = ButtonSize.SMALL)
            } else if (action == AccessAction.SETTINGS) {
                POutlinedButton(stringResource(Res.string.access_go_to_settings), onClick = { openAppSettings() }, buttonSize = ButtonSize.SMALL)
            } else if (action == AccessAction.FOLDER || action == AccessAction.REQUEST) {
                POutlinedButton(
                    stringResource(checkNotNull(issue.actionText)), onClick = onRequest,
                    buttonSize = ButtonSize.SMALL, enabled = !busy,
                )
            }
        }
    }
}
