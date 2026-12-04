package com.ismartcoding.plain.ui.chat.components

import org.jetbrains.compose.resources.DrawableResource
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource
import androidx.compose.ui.unit.dp
import com.ismartcoding.plain.i18n.Res
import com.ismartcoding.plain.i18n.pair_full_control
import com.ismartcoding.plain.ui.base.PDropdownMenu
import com.ismartcoding.plain.ui.base.PDropdownMenuItem
import com.ismartcoding.plain.ui.components.DialogHelper
import com.ismartcoding.plain.ui.resources.Res as UiRes
import com.ismartcoding.plain.ui.resources.key_rounded
import com.ismartcoding.plain.ui.theme.cardBackgroundNormal
import com.ismartcoding.plain.ui.theme.greenDot

@Composable
internal fun PeerIconWithStatus(
    icon: DrawableResource,
    online: Boolean?,
    fullControl: Boolean = false,
) {
    val colors = MaterialTheme.colorScheme
    val surface = colors.cardBackgroundNormal
    val ring = Modifier.drawBehind {
        drawCircle(surface, radius = size.minDimension / 2 + 2.dp.toPx())
    }
    Box(
        modifier = Modifier
            .size(24.dp),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            painter = painterResource(icon),
            contentDescription = null,
            modifier = Modifier.size(24.dp),
            tint = colors.primary
        )
        if (fullControl) {
            Box(
                modifier = Modifier
                    .size(12.dp)
                    .align(Alignment.TopEnd)
                    .offset(x = 4.dp, y = (-4).dp)
                    .then(ring)
                    .background(colors.primary, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    painter = painterResource(UiRes.drawable.key_rounded),
                    contentDescription = stringResource(Res.string.pair_full_control),
                    modifier = Modifier.size(8.dp),
                    tint = colors.onPrimary,
                )
            }
        }
        if (online == true) {
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .align(Alignment.BottomEnd)
                    .offset(x = 4.dp, y = 4.dp)
                    .then(ring)
                    .background(colors.greenDot, CircleShape),
            )
        }
    }
}

@Composable
internal fun PeerContextMenu(
    peerId: String,
    showContextMenu: MutableState<Boolean>,
    deleteDeviceText: String,
    deleteText: String,
    deleteWarningText: String,
    cancelText: String,
    onDelete: (String) -> Unit,
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(top = 32.dp)
            .wrapContentSize(Alignment.Center),
    ) {
        PDropdownMenu(
            expanded = showContextMenu.value,
            onDismissRequest = { showContextMenu.value = false },
        ) {
            PDropdownMenuItem(
                text = { Text(deleteDeviceText) },
                onClick = {
                    showContextMenu.value = false
                    DialogHelper.showConfirmDialog(
                        title = deleteDeviceText,
                        message = deleteWarningText,
                        confirmButton = Pair(deleteText) { onDelete(peerId) },
                        dismissButton = Pair(cancelText) {}
                    )
                },
            )
        }
    }
}
