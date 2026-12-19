package com.ismartcoding.plain.ui.web

import com.ismartcoding.plain.features.notifications.NotificationFilterMode
import com.ismartcoding.plain.i18n.*
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavHostController
import coil3.compose.AsyncImage
import com.ismartcoding.plain.models.Package as AppPackage
import com.ismartcoding.plain.platform.system.getApplicationIcon
import com.ismartcoding.plain.ui.components.ActionButtonMoreWithMenu
import com.ismartcoding.plain.ui.components.PIconButton
import com.ismartcoding.plain.ui.base.AlertType
import com.ismartcoding.plain.ui.base.BottomSpace
import com.ismartcoding.plain.ui.base.PAlert
import com.ismartcoding.plain.ui.base.PCard
import com.ismartcoding.plain.ui.base.PDropdownMenuItem
import com.ismartcoding.plain.ui.base.PListItem
import com.ismartcoding.plain.ui.base.PScaffold
import com.ismartcoding.plain.ui.base.PTextButton
import com.ismartcoding.plain.ui.base.PTopAppBar
import com.ismartcoding.plain.ui.base.TopSpace
import com.ismartcoding.plain.ui.base.VerticalSpace
import com.ismartcoding.plain.ui.settings.NotificationSettingsViewModel
import com.ismartcoding.plain.ui.theme.PlainTheme
import com.ismartcoding.plain.platform.system.AppFeatureType
import com.ismartcoding.plain.platform.system.has
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import com.ismartcoding.plain.ui.resources.Res as UiRes
import com.ismartcoding.plain.ui.resources.close as ui_drawable_close
import com.ismartcoding.plain.ui.resources.delete_forever as ui_drawable_delete_forever
import com.ismartcoding.plain.ui.resources.plus as ui_drawable_plus

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NotificationSettingsPage(
    navController: NavHostController,
) {
    if (!AppFeatureType.NOTIFICATIONS.has()) return
    val vm = viewModel { NotificationSettingsViewModel() }
    val scope = rememberCoroutineScope()
    val selectedAppsState by vm.selectedAppsFlow.collectAsState()
    val mode = vm.filterData.value.mode
    val setMode: (NotificationFilterMode) -> Unit = { target ->
        if (mode != target) scope.launch(Dispatchers.Default) { vm.toggleModeAsync() }
    }

    PScaffold(
        topBar = {
            PTopAppBar(
                onNavigateBack = { navController.navigateUp() },
                title = stringResource(Res.string.notification_filter_settings),
                actions = {
                    if (selectedAppsState.isNotEmpty()) {
                        ActionButtonMoreWithMenu { dismiss ->
                            PDropdownMenuItem(
                                leadingIcon = {
                                    Icon(painter = painterResource(UiRes.drawable.ui_drawable_delete_forever),
                                        tint = MaterialTheme.colorScheme.error,
                                        contentDescription = stringResource(Res.string.clear_all))
                                },
                                onClick = { dismiss(); scope.launch(Dispatchers.Default) { vm.clearAllAsync() } },
                                text = { Text(text = stringResource(Res.string.clear_all)) }
                            )
                        }
                    }
                }
            )
        }
    ) { paddingValues ->
        LazyColumn(modifier = Modifier.padding(top = paddingValues.calculateTopPadding())) {
            item {
                TopSpace()
                PCard(modifier = Modifier.padding(horizontal = PlainTheme.PAGE_HORIZONTAL_MARGIN).selectableGroup()) {
                    Column {
                        val blacklist = mode == NotificationFilterMode.BLACKLIST
                        PListItem(
                            modifier = Modifier.selectable(
                                selected = blacklist,
                                role = Role.RadioButton,
                                onClick = { setMode(NotificationFilterMode.BLACKLIST) },
                            ),
                            title = stringResource(Res.string.notification_filter_all_apps),
                            start = { RadioButton(selected = blacklist, onClick = null) },
                        )
                        if (blacklist && !vm.isLoading.value) {
                            NotificationFilterApps(
                                apps = selectedAppsState,
                                addLabel = stringResource(Res.string.exclude_app),
                                onAdd = { vm.showAppSelectorDialog() },
                                onRemove = { scope.launch(Dispatchers.Default) { vm.removeAppAsync(it) } },
                            )
                        }

                        PListItem(
                            modifier = Modifier.selectable(
                                selected = !blacklist,
                                role = Role.RadioButton,
                                onClick = { setMode(NotificationFilterMode.ALLOWLIST) },
                            ),
                            title = stringResource(Res.string.notification_filter_selected_apps),
                            start = { RadioButton(selected = !blacklist, onClick = null) },
                        )
                        if (!blacklist && !vm.isLoading.value) {
                            NotificationFilterApps(
                                apps = selectedAppsState,
                                addLabel = stringResource(Res.string.add_app),
                                onAdd = { vm.showAppSelectorDialog() },
                                onRemove = { scope.launch(Dispatchers.Default) { vm.removeAppAsync(it) } },
                                emptyWarning = stringResource(Res.string.notification_filter_empty_allowlist),
                            )
                        }
                    }
                }
            }

            item { BottomSpace(paddingValues) }
        }
    }

    if (vm.showAppSelector.value) {
        AppSelectorBottomSheet(
            vm = vm,
            onDismiss = { vm.showAppSelector.value = false },
            onAppsSelected = { packageNames ->
                scope.launch(Dispatchers.Default) { vm.addAppsAsync(packageNames) }
                vm.showAppSelector.value = false
            }
        )
    }
}

@Composable
private fun NotificationFilterApps(
    apps: List<AppPackage>,
    addLabel: String,
    onAdd: () -> Unit,
    onRemove: (String) -> Unit,
    emptyWarning: String? = null,
) {
    Column(modifier = Modifier.padding(start = 40.dp, end = 4.dp)) {
        if (apps.isEmpty() && emptyWarning != null) {
            PAlert(
                description = emptyWarning,
                type = AlertType.WARNING,
                modifier = Modifier.padding(end = 8.dp, top = 4.dp, bottom = 4.dp),
            )
        }
        apps.forEach { app ->
            PListItem(
                title = app.name,
                subtitle = app.id,
                start = {
                    val appIcon = remember(app.id) { getApplicationIcon(app.id) }
                    AsyncImage(
                        model = appIcon,
                        contentDescription = null,
                        modifier = Modifier.size(40.dp).clip(MaterialTheme.shapes.extraSmall),
                    )
                },
                action = {
                    PIconButton(
                        icon = UiRes.drawable.ui_drawable_close,
                        iconSize = 20.dp,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        contentDescription = stringResource(Res.string.remove),
                        click = { onRemove(app.id) },
                    )
                },
            )
        }
        PTextButton(
            text = addLabel,
            icon = painterResource(UiRes.drawable.ui_drawable_plus),
            onClick = onAdd,
        )
        VerticalSpace(dp = 4.dp)
    }
}
