package com.ismartcoding.plain.ui.web

import androidx.compose.foundation.clickable
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import com.ismartcoding.plain.Prefs
import com.ismartcoding.plain.i18n.Res
import com.ismartcoding.plain.i18n.tailscale_desc
import com.ismartcoding.plain.i18n.tailscale_title
import com.ismartcoding.plain.platform.network.NetworkEvents
import com.ismartcoding.plain.preferences.PrefKeys
import com.ismartcoding.plain.ui.base.PListItem
import com.ismartcoding.plain.ui.components.PSwitch
import com.ismartcoding.plain.ui.media.extensions.collectAsStateValue
import com.ismartcoding.plain.ui.state.launchSafe
import org.jetbrains.compose.resources.stringResource

@Composable
internal fun TailscaleAccessSettings() {
    val enabled = Prefs.tailscaleEnabled.collectAsStateValue()
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val toggle: (Boolean) -> Unit = { value ->
        if (!busy) scope.launchSafe {
            busy = true
            try {
                if (Prefs.set(PrefKeys.TAILSCALE_ENABLED, value)) {
                    NetworkEvents.refresh()
                }
            } finally {
                busy = false
            }
        }
    }
    PListItem(
        title = stringResource(Res.string.tailscale_title),
        subtitle = stringResource(Res.string.tailscale_desc),
        modifier = Modifier.clickable(enabled = !busy) { toggle(!enabled) },
    ) {
        PSwitch(checked = enabled, enabled = !busy, onCheckedChange = toggle)
    }
}
