package com.ismartcoding.plain.ui.home

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.ismartcoding.plain.features.settings.ServiceState
import com.ismartcoding.plain.i18n.*
import com.ismartcoding.plain.ui.base.AlertType
import com.ismartcoding.plain.ui.base.PAlert
import com.ismartcoding.plain.ui.base.PAlertTextButton
import com.ismartcoding.plain.ui.base.PExpandableSection
import com.ismartcoding.plain.ui.base.PFilledButton
import com.ismartcoding.plain.ui.base.PListItem
import com.ismartcoding.plain.ui.base.POutlinedButton
import com.ismartcoding.plain.ui.base.VerticalSpace
import com.ismartcoding.plain.ui.components.ButtonSize
import com.ismartcoding.plain.ui.components.ButtonType
import com.ismartcoding.plain.ui.theme.greenDot
import com.ismartcoding.plain.ui.theme.tipsText
import org.jetbrains.compose.resources.stringResource

@Composable
internal fun HttpServiceSection(
    state: ServiceState,
    errorMessage: String,
    onRetry: (() -> Unit)?,
    onChange: () -> Unit,
) {
    val running = state == ServiceState.STARTED
    val title = when (state) {
        ServiceState.STARTED -> Res.string.http_server_state_on
        ServiceState.STOPPED -> Res.string.http_server_state_off
        ServiceState.STARTING -> Res.string.http_server_state_starting
        ServiceState.STOPPING -> Res.string.http_server_state_stopping
        ServiceState.ERROR -> Res.string.http_server_state_error
    }
    PListItem(
        title = stringResource(title),
        subtitle = stringResource(if (running || state.isProcessing()) Res.string.http_service_features else Res.string.http_service_features_off),
        start = {
            val color = if (running) MaterialTheme.colorScheme.greenDot else MaterialTheme.colorScheme.outline
            Box(Modifier.size(8.dp).background(color, CircleShape))
        },
    ) {
        if (running || state == ServiceState.STOPPING) {
            POutlinedButton(
                text = stringResource(Res.string.stop_service),
                type = ButtonType.DANGER,
                buttonSize = ButtonSize.SMALL,
                enabled = running,
                onClick = onChange,
            )
        } else {
            PFilledButton(
                text = stringResource(Res.string.start_service),
                buttonSize = ButtonSize.SMALL,
                enabled = !state.isProcessing(),
                onClick = onChange,
            )
        }
    }
    if (errorMessage.isNotEmpty()) {
        PAlert(description = errorMessage, type = AlertType.ERROR, modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 8.dp)) {
            if (onRetry != null) {
                PAlertTextButton(
                    text = stringResource(Res.string.retry),
                    contentColor = MaterialTheme.colorScheme.onErrorContainer,
                    onClick = onRetry,
                )
            }
        }
    }
}

@Composable
fun PlainAppServiceSection(
    supportsBackgroundService: Boolean,
    onStayOnline: () -> Unit,
) {
    Column {
        val stayOnlineContent: @Composable () -> Unit = {
            Column(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 8.dp)) {
                Text(
                    text = stringResource(if (supportsBackgroundService) Res.string.connection_keeps_dropping_help else Res.string.stay_online_foreground_desc),
                    style = MaterialTheme.typography.tipsText(),
                )
                VerticalSpace(16.dp)
                PFilledButton(
                    type = ButtonType.TONAL,
                    modifier = Modifier.fillMaxWidth(),
                    text = stringResource(Res.string.stay_online),
                    onClick = onStayOnline,
                )
            }
        }
        if (supportsBackgroundService) {
            var expanded by rememberSaveable { mutableStateOf(false) }
            PExpandableSection(
                text = stringResource(Res.string.connection_keeps_dropping),
                expanded = expanded,
                stateDescription = stringResource(if (expanded) Res.string.expanded else Res.string.collapsed),
                onClick = { expanded = !expanded },
                fadeContent = true,
                content = stayOnlineContent,
            )
        } else {
            VerticalSpace(16.dp)
            stayOnlineContent()
        }
    }
}
