package com.ismartcoding.plain.ui.casting

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.ismartcoding.plain.HttpServerManager
import com.ismartcoding.plain.features.settings.ServiceState
import com.ismartcoding.plain.i18n.*
import com.ismartcoding.plain.lib.coIO
import com.ismartcoding.plain.platform.media.audioPause
import com.ismartcoding.plain.rust.graphql.ContentSource
import com.ismartcoding.plain.ui.base.BottomSpace
import com.ismartcoding.plain.ui.base.PBottomSheetTopAppBar
import com.ismartcoding.plain.ui.base.PFilledButton
import com.ismartcoding.plain.ui.base.PModalBottomSheet
import com.ismartcoding.plain.ui.base.PTextButton
import com.ismartcoding.plain.ui.base.Tips
import com.ismartcoding.plain.ui.components.ButtonSize
import org.jetbrains.compose.resources.stringResource

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CastDialog(castVM: CastViewModel, onDeviceSelected: (() -> Unit)? = null) {
    if (!castVM.showCastDialog.value) return
    val service = if (castVM.source == ContentSource.Local) HttpServerManager.httpServerState.collectAsState().value else null
    val needsService = service != null && service != ServiceState.STARTED
    val devices by castVM.devices.collectAsState()
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val hasDevices = devices.isNotEmpty()
    val onDismiss = { castVM.showCastDialog.value = false }

    LaunchedEffect(sheetState) {
        sheetState.expand()
    }
    if (!needsService) {
        DisposableEffect(castVM) {
            castVM.startScan()
            onDispose { castVM.stopScan() }
        }
    }

    PModalBottomSheet(
        modifier = Modifier.defaultMinSize(minHeight = 360.dp),
        onDismissRequest = onDismiss,
        sheetState = sheetState,
    ) {
        if (needsService) {
            CastServicePrompt(service, onDismiss)
            return@PModalBottomSheet
        }
        Column(
            modifier = Modifier.fillMaxWidth().padding(bottom = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            PBottomSheetTopAppBar(
                title = stringResource(Res.string.cast_select_screen),
                subtitle = stringResource(if (hasDevices) Res.string.cast_dialog_hint else Res.string.cast_looking_for_devices),
            )
            Column(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                SearchingScreenAnimation(Modifier.fillMaxWidth().height(if (hasDevices) 104.dp else 156.dp))
            }
            if (hasDevices) {
                LazyColumn(
                    modifier = Modifier.fillMaxWidth().heightIn(max = 300.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    items(devices, key = { it.hostAddress }) { device ->
                        CastDeviceCard(
                            title = device.getDeviceName(),
                            subtitle = device.hostAddress,
                            onClick = {
                                castVM.selectDevice(device.hostAddress)
                                audioPause()
                                if (onDeviceSelected != null) {
                                    onDeviceSelected()
                                } else {
                                    castVM.enterCastMode()
                                }
                                onDismiss()
                            },
                        )
                    }
                }
            }
            Tips(stringResource(Res.string.cast_dialog_wireless_cast_tip))
            BottomSpace()
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CastServicePrompt(service: ServiceState, onDismiss: () -> Unit) {
    val error by HttpServerManager.httpServerError.collectAsState()
    Column(
        modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        BottomSheetDefaults.DragHandle()
        CastServiceIllustration(Modifier.fillMaxWidth().height(128.dp))
        Text(
            text = stringResource(Res.string.cast_service_title),
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center,
        )
        Text(
            text = error.ifEmpty { stringResource(Res.string.cast_service_description) },
            modifier = Modifier.padding(top = 10.dp, bottom = 24.dp),
            style = MaterialTheme.typography.bodyLarge,
            color = if (error.isEmpty()) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.error,
            textAlign = TextAlign.Center,
        )
        PFilledButton(
            text = stringResource(Res.string.cast_start_and_search),
            modifier = Modifier.fillMaxWidth(),
            buttonSize = ButtonSize.LARGE,
            isLoading = service.isProcessing(),
            onClick = { coIO { HttpServerManager.configure(true) } },
        )
        PTextButton(
            text = stringResource(Res.string.cancel),
            modifier = Modifier.padding(vertical = 8.dp),
            buttonSize = ButtonSize.LARGE,
            onClick = onDismiss,
        )
    }
}
