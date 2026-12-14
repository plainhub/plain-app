package com.ismartcoding.plain.ui.web

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.navigation.NavHostController
import com.ismartcoding.plain.Prefs
import com.ismartcoding.plain.platform.system.Capability
import com.ismartcoding.plain.platform.system.getDeviceCapabilities
import com.ismartcoding.plain.features.web.AccessFeature
import com.ismartcoding.plain.i18n.*
import com.ismartcoding.plain.ui.base.BottomSpace
import com.ismartcoding.plain.ui.base.PCard
import com.ismartcoding.plain.ui.base.PListItem
import com.ismartcoding.plain.ui.base.PScaffold
import com.ismartcoding.plain.ui.base.PTopAppBar
import com.ismartcoding.plain.ui.base.TopSpace
import com.ismartcoding.plain.ui.components.PSwitch
import com.ismartcoding.plain.ui.media.extensions.collectAsStateValue
import com.ismartcoding.plain.ui.state.launchSafe
import com.ismartcoding.plain.ui.theme.PlainTheme
import org.jetbrains.compose.resources.stringResource

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun HardwareSharingSettingsPage(navController: NavHostController) {
    val state = remember { AccessSettingsState() }
    val scope = rememberCoroutineScope()
    val access = Prefs.apiAccessFeatures.collectAsStateValue()
    val capabilities = getDeviceCapabilities()

    PScaffold(topBar = {
        PTopAppBar(
            onNavigateBack = { navController.navigateUp() },
            title = stringResource(Res.string.hardware_sharing),
        )
    }) { paddingValues ->
        LazyColumn(modifier = Modifier.padding(top = paddingValues.calculateTopPadding())) {
            item {
                TopSpace()
                PCard(modifier = Modifier.padding(horizontal = PlainTheme.PAGE_HORIZONTAL_MARGIN)) {
                    for (feature in AccessFeature.hardware) {
                        if (Capability.valueOf(feature.name) !in capabilities) continue
                        val enabled = feature in access
                        val toggle = { scope.launchSafe { state.setEnabled(setOf(feature), !enabled) }; Unit }
                        val description = when (feature) {
                            AccessFeature.HARDWARE_MICROPHONE -> Res.string.hardware_microphone_description
                            AccessFeature.HARDWARE_CAMERA -> Res.string.hardware_camera_description
                            else -> Res.string.hardware_speaker_access_description
                        }
                        PListItem(
                            modifier = Modifier.clickable(enabled = !state.busy, onClick = toggle),
                            title = feature.getText(),
                            subtitle = stringResource(description),
                            showMore = false,
                        ) {
                            PSwitch(checked = enabled, enabled = !state.busy, onCheckedChange = { toggle() })
                        }
                    }
                }
            }
            item { BottomSpace(paddingValues) }
        }
    }
}
