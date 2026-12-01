package com.ismartcoding.plain.ui.chat.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.ui.Alignment
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.ismartcoding.plain.features.nearby.DiscoveryMethod
import com.ismartcoding.plain.ui.resources.Res as UiRes
import com.ismartcoding.plain.ui.resources.bluetooth as bluetoothIcon
import com.ismartcoding.plain.ui.resources.wifi as wifiIcon
import org.jetbrains.compose.resources.painterResource
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import com.ismartcoding.plain.i18n.*
import com.ismartcoding.plain.models.NearbyDevice
import com.ismartcoding.plain.ui.base.PListItem
import com.ismartcoding.plain.ui.base.POutlinedButton
import com.ismartcoding.plain.ui.components.ButtonSize
import com.ismartcoding.plain.ui.nearby.NearbyItemStatus
import com.ismartcoding.plain.ui.nearby.NearbyViewModel
import com.ismartcoding.plain.ui.nearby.PairingStep
import com.ismartcoding.plain.ui.nearby.messageResource
import com.ismartcoding.plain.ui.platform.system.getIcon
import com.ismartcoding.plain.ui.theme.PlainTheme
import org.jetbrains.compose.resources.stringResource

@Composable
fun NearbyDeviceItem(item: NearbyDevice, enabled: Boolean, onPair: () -> Unit) {
    val pairing = NearbyViewModel.pairingViews[item.id]
    val pending = pairing?.active == true
    val isUnpairing = NearbyViewModel.itemStatus[item.id] == NearbyItemStatus.UNPAIRING
    PListItem(
        modifier = PlainTheme.getCardModifier().testTag("nearby-device:${item.id}"),
        title = {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(item.name, Modifier.weight(1f, fill = false), maxLines = 1, overflow = TextOverflow.Ellipsis)
                DiscoveryIcons(item.discoveryMethods)
            }
        },
        subtitle = if (item.bestIp.isNotEmpty()) ({ Text(item.bestIp) }) else null,
        description = if (pairing?.step == PairingStep.FAILED) ({
            Text(
                stringResource(pairing.error.messageResource()),
                color = MaterialTheme.colorScheme.error,
            )
        }) else null,
        start = { PeerIconWithStatus(item.deviceType.getIcon(), null) },
        action = {
            POutlinedButton(
                text = stringResource(when {
                    pending -> Res.string.pending
                    item.remoteAccess == true -> Res.string.pair
                    else -> Res.string.pair_chat_only
                }),
                buttonSize = ButtonSize.SMALL,
                enabled = enabled && !isUnpairing,
                onClick = { if (pending) NearbyViewModel.cancelPairing(item.id) else onPair() },
            )
        },
    )
}

@Composable
internal fun DiscoveryIcons(methods: List<DiscoveryMethod>) {
    if (DiscoveryMethod.BLE in methods) {
        Icon(painterResource(UiRes.drawable.bluetoothIcon), stringResource(Res.string.bluetooth),
            Modifier.size(16.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    if (DiscoveryMethod.LAN in methods) {
        Icon(painterResource(UiRes.drawable.wifiIcon), "Wi-Fi",
            Modifier.size(16.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
