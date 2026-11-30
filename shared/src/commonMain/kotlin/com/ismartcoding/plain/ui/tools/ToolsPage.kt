package com.ismartcoding.plain.ui.tools

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.lifecycle.viewmodel.compose.viewModel
import com.ismartcoding.plain.ui.navigation.LocalContentSource
import com.ismartcoding.plain.ui.casting.CastViewModel
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.rememberCoroutineScope
import com.ismartcoding.plain.ui.state.launchSafe
import com.ismartcoding.plain.ui.base.pullrefresh.PullToRefresh
import com.ismartcoding.plain.ui.base.pullrefresh.RefreshContentState
import com.ismartcoding.plain.ui.base.pullrefresh.rememberRefreshLayoutState
import com.ismartcoding.plain.ui.base.pullrefresh.setRefreshState
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.unit.dp
import androidx.navigation.NavHostController
import com.ismartcoding.plain.platform.system.AppFeatureType
import com.ismartcoding.plain.platform.system.has
import com.ismartcoding.plain.i18n.Res
import com.ismartcoding.plain.i18n.casting
import com.ismartcoding.plain.i18n.casting_to
import com.ismartcoding.plain.i18n.customize_features
import com.ismartcoding.plain.i18n.launcher_shortcuts
import com.ismartcoding.plain.ui.components.ActionButtonMoreWithMenu
import com.ismartcoding.plain.ui.components.ToastManager
import com.ismartcoding.plain.ui.components.dismissKeyboardOnRelease
import com.ismartcoding.plain.ui.components.rememberDismissKeyboard
import com.ismartcoding.plain.ui.base.PDropdownMenuItem
import com.ismartcoding.plain.ui.navigation.DeviceTopAppBar
import com.ismartcoding.plain.ui.base.StatusIndicator
import com.ismartcoding.plain.ui.base.VerticalSpace
import com.ismartcoding.plain.ui.notes.components.QuickNoteCard
import com.ismartcoding.plain.ui.navigation.Routing
import com.ismartcoding.plain.ui.navigation.MainNavScaffold
import com.ismartcoding.plain.ui.resources.Res as UiRes
import com.ismartcoding.plain.ui.resources.tune as ui_drawable_tune
import com.ismartcoding.plain.ui.resources.square_arrow_out_up_right as ui_drawable_square_arrow_out_up_right
import com.ismartcoding.plain.ui.resources.more_horiz as ui_drawable_more_horiz
import com.ismartcoding.plain.ui.theme.PlainTheme
import com.ismartcoding.plain.ui.theme.greenText
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ToolsPage(
    navController: NavHostController,
    onTabSelected: (Int) -> Unit,
) {
    val source = LocalContentSource.current
    val tools = rememberToolsViewModel()
    val enabledFeatures by tools.enabledFeatures.collectAsState()
    val scope = rememberCoroutineScope()
    val refresh = rememberRefreshLayoutState {
        val state = this
        scope.launchSafe(onError = {
            state.setRefreshState(RefreshContentState.Failed)
            ToastManager.showErrorToast(it.message ?: it.toString())
        }) {
            tools.load()
            state.setRefreshState(RefreshContentState.Finished)
        }
    }
    val cast = viewModel(key = "tools-cast:${source.key}") { CastViewModel(source) }
    val currentUri by cast.currentUri.collectAsState()
    val notesEnabled = AppFeatureType.NOTES.name in enabledFeatures
    var noteFocused by remember { mutableStateOf(false) }
    var noteEditor by remember { mutableStateOf<LayoutCoordinates?>(null) }
    var toolsContent by remember { mutableStateOf<LayoutCoordinates?>(null) }
    val dismissKeyboard = rememberDismissKeyboard()

    MainNavScaffold(
        selectedIndex = 2,
        onTabSelected = onTabSelected,
        topBar = {
            DeviceTopAppBar(
                navController = navController,
                actions = {
                    if (source is com.ismartcoding.plain.rust.graphql.ContentSource.Local) ActionButtonMoreWithMenu(
                        icon = UiRes.drawable.ui_drawable_more_horiz,
                    ) { dismiss ->
                        PDropdownMenuItem(
                            text = { Text(stringResource(Res.string.customize_features)) },
                            leadingIcon = {
                                Icon(
                                    painter = painterResource(UiRes.drawable.ui_drawable_tune),
                                    contentDescription = null,
                                )
                            },
                            onClick = {
                                dismiss()
                                navController.navigate(Routing.CustomFeatures)
                            },
                        )
                        PDropdownMenuItem(
                            text = { Text(stringResource(Res.string.launcher_shortcuts)) },
                            leadingIcon = {
                                Icon(
                                    painter = painterResource(UiRes.drawable.ui_drawable_square_arrow_out_up_right),
                                    contentDescription = null,
                                )
                            },
                            onClick = {
                                dismiss()
                                navController.navigate(Routing.LauncherShortcuts)
                            },
                        )
                    }
                },
            )
        },
    ) { paddingValues ->
        PullToRefresh(
            refreshLayoutState = refresh,
            modifier = Modifier
                .fillMaxSize()
                .padding(top = paddingValues.calculateTopPadding())
                .onGloballyPositioned { toolsContent = it }
                .then(
                    if (notesEnabled && noteFocused) {
                        Modifier.dismissKeyboardOnRelease(dismissKeyboard, tapsOnly = true) { position ->
                            val outer = toolsContent?.takeIf { it.isAttached }
                            val input = noteEditor?.takeIf { it.isAttached }
                            if (outer == null || input == null) {
                                false
                            } else {
                                val point = input.localPositionOf(outer, position)
                                point.x < 0f || point.x >= input.size.width ||
                                    point.y < 0f || point.y >= input.size.height
                            }
                        }
                    } else {
                        Modifier
                    },
                ),
        ) {
            HomeFeatureItemsGrid(
                navController = navController,
                viewModel = tools,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(
                    start = PlainTheme.PAGE_HORIZONTAL_MARGIN,
                    end = PlainTheme.PAGE_HORIZONTAL_MARGIN,
                    top = 8.dp,
                    bottom = 40.dp + paddingValues.calculateBottomPadding(),
                ),
                header = {
                    Column(Modifier.fillMaxWidth().padding(bottom = 8.dp)) {
                        if (currentUri.isNotEmpty() && source.cast.currentDevice != null) {
                            val deviceName = source.cast.currentDevice?.getDeviceName() ?: ""
                            StatusIndicator(
                                text = if (deviceName.isNotEmpty()) stringResource(Res.string.casting_to, deviceName) else stringResource(Res.string.casting),
                                onClick = { navController.navigate(Routing.CastSession) },
                                pillColor = Color.Transparent,
                                dotColor = MaterialTheme.colorScheme.greenText,
                                textColor = MaterialTheme.colorScheme.greenText,
                                contentPaddingHorizontal = 0.dp,
                                contentPaddingVertical = 8.dp,
                                textStartPadding = 8.dp,
                            )
                            VerticalSpace(8.dp)
                        }
                        if (notesEnabled) {
                            QuickNoteCard(
                                onOpenNote = { id -> navController.navigate(Routing.NoteDetail(id)) },
                                onEmptyExpand = { navController.navigate(Routing.NotesCreate("")) },
                                onEditorFocused = { noteFocused = it },
                                onEditorPositioned = { noteEditor = it },
                            )
                        }
                    }
                },
            )
        }
    }
}
