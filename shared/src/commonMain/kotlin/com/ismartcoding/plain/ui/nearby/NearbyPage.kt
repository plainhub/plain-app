package com.ismartcoding.plain.ui.nearby

import com.ismartcoding.plain.platform.system.Capability
import com.ismartcoding.plain.platform.system.getDeviceCapabilities

import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue

import com.ismartcoding.plain.models.NearbyDevice
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Icon
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.navigation.NavHostController
import com.ismartcoding.plain.i18n.*
import com.ismartcoding.plain.lib.extensions.toSortName
import com.ismartcoding.plain.platform.network.BleAvailability
import com.ismartcoding.plain.platform.network.bleAvailabilityFlow
import com.ismartcoding.plain.platform.network.localNetworkPermission
import com.ismartcoding.plain.ui.permissions.rememberNetworkPermission
import com.ismartcoding.plain.platform.system.openAppSettings
import com.ismartcoding.plain.ui.base.PTextButton
import com.ismartcoding.plain.ui.components.ButtonSize
import org.jetbrains.compose.resources.painterResource
import com.ismartcoding.plain.ui.base.BottomSpace
import com.ismartcoding.plain.ui.base.HorizontalSpace
import com.ismartcoding.plain.ui.components.NavigationBackIcon
import com.ismartcoding.plain.ui.base.PScaffold
import com.ismartcoding.plain.ui.base.PTopAppBar
import com.ismartcoding.plain.ui.base.VerticalSpace
import com.ismartcoding.plain.ui.chat.PeerViewModel
import com.ismartcoding.plain.ui.chat.components.NearbyDeviceItem
import com.ismartcoding.plain.ui.chat.components.NearbyPairedDeviceItem
import com.ismartcoding.plain.ui.chat.components.CurrentDeviceIcon
import com.ismartcoding.plain.Prefs
import com.ismartcoding.plain.platform.system.getDeviceName
import com.ismartcoding.plain.platform.system.getDeviceType
import com.ismartcoding.plain.ui.app.MainViewModel
import com.ismartcoding.plain.ui.base.PListItem
import com.ismartcoding.plain.ui.chat.components.PeerIconWithStatus
import com.ismartcoding.plain.ui.platform.system.getIcon
import com.ismartcoding.plain.ui.theme.PlainTheme
import com.ismartcoding.plain.ui.base.PSectionTitle
import org.jetbrains.compose.resources.stringResource
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import com.ismartcoding.plain.rust.native.PairingQr
import com.ismartcoding.plain.rust.native.RustNativeApi
import com.ismartcoding.plain.ui.components.PIconButton
import com.ismartcoding.plain.ui.resources.Res as UiRes
import com.ismartcoding.plain.ui.resources.add as ui_drawable_add
import com.ismartcoding.plain.ui.resources.qr_code as ui_drawable_qr_code
import com.ismartcoding.plain.ui.components.DialogHelper
import com.ismartcoding.plain.ui.web.components.WebAddressBarQrDialog
import kotlinx.coroutines.launch
import com.ismartcoding.plain.features.nearby.BleScanDriver
import com.ismartcoding.plain.features.nearby.PairingMode
import com.ismartcoding.plain.features.nearby.RustNearbyDevices
import com.ismartcoding.plain.lib.logcat.LogCat
import com.ismartcoding.plain.platform.network.canRequestBluetoothAccess
import kotlinx.coroutines.CancellationException

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NearbyPage(
    navController: NavHostController,
    peerVM: PeerViewModel,
    observeDiscovery: suspend (Boolean) -> Unit = RustNearbyDevices::observeDiscovery,
) {
    val nearbyDevices by NearbyViewModel.nearbyDevices.collectAsState()
    val isDiscovering by NearbyViewModel.isDiscovering
    var isBleScanning by remember { mutableStateOf(false) }
    val bleAvailability by bleAvailabilityFlow.collectAsState()
    val lanPermission = remember { localNetworkPermission() }
    val lanGranted = lanPermission?.let { rememberNetworkPermission(it) }
    val lanAllowed = lanGranted?.value != false
    val isSearching = (lanAllowed && isDiscovering) || isBleScanning
    val peersMap by peerVM.peersMap.collectAsState()
    val peers = peersMap.values.filter { it.isPaired() }.sortedBy { it.name.toSortName() }
    val pairingViews = NearbyViewModel.pairingViews.values
    val pendingDevices = pairingViews.mapNotNull { it.attempt?.device }
    val visibleDevices = (nearbyDevices + pendingDevices).distinctBy { it.id }
    val newDevices = visibleDevices.filter { device -> peers.none { it.id == device.id } }
    val scope = rememberCoroutineScope()
    var chooseMode by remember { mutableStateOf<NearbyDevice?>(null) }
    chooseMode?.let { device ->
        NearbyPairModeDialog(device.name, onDismiss = { chooseMode = null }) { mode ->
            chooseMode = null
            NearbyViewModel.startPairing(device, mode)
        }
    }
    for (view in pairingViews) {
        val attempt = view.attempt ?: continue
        key(attempt) { NearbyPairChallenge(attempt, view) }
    }
    var upgradePeer by remember { mutableStateOf<NearbyDevice?>(null) }
    upgradePeer?.let { device ->
        PairPeerDialog(device, initialMode = PairingMode.MANAGE) { upgradePeer = null }
    }
    var pairingCode by remember { mutableStateOf<PairingQr?>(null) }
    pairingCode?.let { code ->
        WebAddressBarQrDialog(code.payload, pairing = true) { pairingCode = null }
    }
    var connectByAddressOpen by remember { mutableStateOf(false) }
    if (connectByAddressOpen) {
        PeerAddressDialog(
            title = stringResource(Res.string.connect_by_address),
            confirmText = stringResource(Res.string.pair),
            onDismiss = { connectByAddressOpen = false },
            onConfirm = { host, port ->
                connectByAddressOpen = false
                NearbyViewModel.startAddressPairing(host, port)
            },
        )
    }
    LaunchedEffect(peerVM) { peerVM.observe() }

    LaunchedEffect(lanAllowed) {
        try { observeDiscovery(lanAllowed) }
        catch (canceled: CancellationException) { throw canceled }
        catch (error: Exception) { LogCat.e("Nearby discovery failed", error) }
    }
    LaunchedEffect(bleAvailability) {
        if (bleAvailability == BleAvailability.READY) {
            isBleScanning = true
            try { BleScanDriver.scan() }
            finally { isBleScanning = false }
        }
    }

    PScaffold(
        topBar = {
            PTopAppBar(
                navigationIcon = {
                    NavigationBackIcon { navController.navigateUp() }
                },
                title = stringResource(Res.string.nearby_devices),
                actions = {
                    PIconButton(
                        icon = UiRes.drawable.ui_drawable_add,
                        contentDescription = stringResource(Res.string.connect_by_address),
                        click = { connectByAddressOpen = true },
                    )
                    PIconButton(
                        icon = UiRes.drawable.ui_drawable_qr_code,
                        contentDescription = stringResource(Res.string.show_qr_code),
                        click = {
                            scope.launch {
                                try { pairingCode = RustNativeApi.pairingCode() }
                                catch (canceled: CancellationException) { throw canceled }
                                catch (error: Exception) { DialogHelper.showErrorDialog(error.message.orEmpty()) }
                            }
                        },
                    )
                },
            )
        }
    ) { paddingValues ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(top = paddingValues.calculateTopPadding())
        ) {
            val bluetoothUnavailable = Capability.BLE in getDeviceCapabilities() &&
                bleAvailability != BleAvailability.READY && bleAvailability != BleAvailability.UNSUPPORTED
            if (bluetoothUnavailable) {
                item { NearbySearchStatus(bleAvailability, lanAllowed) }
            }
            if (lanGranted?.value == false) {
                item { NearbyLocalNetworkNotice(lanPermission) }
            }
            item(key = "local") {
                LocalDeviceItem()
                VerticalSpace(8.dp)
            }
            if (peers.isNotEmpty()) {
                item { PSectionTitle(stringResource(Res.string.paired_devices)) }
            }
            items(peers, key = { "paired:${it.id}" }) { peer ->
                NearbyPairedDeviceItem(peer, nearbyDevices.find { it.id == peer.id }) {
                    upgradePeer = it
                }
                VerticalSpace(8.dp)
            }
            if (isSearching && !bluetoothUnavailable) {
                item { NearbySearchStatus(null, lanAllowed) }
            }
            nearbyDeviceListItems(newDevices) { device ->
                if (device.remoteAccess == true) chooseMode = device
                else NearbyViewModel.startPairing(device, PairingMode.CHAT)
            }
            if (newDevices.isEmpty() && !isSearching) {
                item {
                    Box(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 48.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(
                                text = stringResource(Res.string.make_sure_devices_same_network),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.8f),
                                textAlign = TextAlign.Center,
                                modifier = Modifier.padding(horizontal = 32.dp)
                            )
                        }
                    }
                }
            }
            item {
                BottomSpace(paddingValues)
            }
        }
    }
}

@Composable
private fun LocalDeviceItem() {
    val localName by Prefs.deviceName.collectAsState()
    val isCurrent = MainViewModel.selectedDevice.value == null
    PListItem(
        modifier = PlainTheme.getCardModifier(),
        title = localName.ifEmpty { getDeviceName() },
        subtitle = stringResource(Res.string.this_device),
        start = { PeerIconWithStatus(getDeviceType().getIcon(), null) },
        titleSuffix = if (isCurrent) { { CurrentDeviceIcon() } } else null,
        action = {
            if (!isCurrent) PIconButton(
                Res.drawable.arrow_left_right,
                contentDescription = stringResource(Res.string.nearby_switch_device),
                click = { MainViewModel.requestDeviceSwitch(null) },
            )
        },
    )
}

@Composable
private fun NearbySearchStatus(unavailable: BleAvailability?, lanAllowed: Boolean) {
    val openSettings = unavailable == BleAvailability.PERMISSION_DENIED && !canRequestBluetoothAccess()
    val label = when {
        unavailable == null -> Res.string.searching_nearby_devices
        lanAllowed -> Res.string.nearby_search_lan_only
        unavailable == BleAvailability.BLUETOOTH_OFF -> Res.string.bluetooth_off
        else -> Res.string.nearby_bluetooth_unavailable
    }
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 32.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val color = MaterialTheme.colorScheme.onSurfaceVariant
        Icon(painterResource(Res.drawable.radar), contentDescription = null, modifier = Modifier.size(16.dp), tint = color)
        HorizontalSpace(8.dp)
        Text(stringResource(label), modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, color = color)
        if (unavailable != null && (canRequestBluetoothAccess() || openSettings)) {
            PTextButton(
                text = stringResource(if (openSettings) Res.string.open_settings else Res.string.nearby_bluetooth_enable),
                buttonSize = ButtonSize.SMALL,
                onClick = { if (openSettings) openAppSettings() else NearbyViewModel.requestBlePermission() },
            )
        }
    }
}

internal fun LazyListScope.nearbyDeviceListItems(
    nearbyDevices: List<NearbyDevice>,
    onPair: (NearbyDevice) -> Unit,
) {
    val sortedDevices = nearbyDevices.sortedBy { it.name.toSortName() }
    items(sortedDevices, key = { it.id }) { item ->
        NearbyDeviceItem(
            item = item,
            onPair = { onPair(item) },
        )
        VerticalSpace(8.dp)
    }
}
