package com.ismartcoding.plain.ui.web

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.navigation.NavHostController
import com.ismartcoding.plain.i18n.*
import com.ismartcoding.plain.platform.system.suPath
import com.ismartcoding.plain.rust.host.terminal.AndroidTerminalHost
import com.ismartcoding.plain.rust.host.terminal.TerminalAccess
import com.ismartcoding.plain.ui.base.*
import com.ismartcoding.plain.ui.components.DialogHelper
import com.ismartcoding.plain.ui.components.PSwitch
import com.ismartcoding.plain.ui.theme.PlainTheme
import org.jetbrains.compose.resources.stringResource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun TerminalSettingsPage(navController: NavHostController) {
    val step = rememberShizukuStep()
    val terminalEnabled by AndroidTerminalHost.enabled.collectAsState()
    val rootGranted by AndroidTerminalHost.rootGranted.collectAsState()
    val scope = rememberCoroutineScope()
    var pending by remember { mutableStateOf(false) }
    fun performTerminalAction(action: suspend () -> Unit) {
        if (pending) return
        pending = true
        scope.launch {
            try {
                action()
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                showTerminalAccessError(error)
            } finally {
                pending = false
            }
        }
    }
    val terminalAccess = if (rootGranted || step == ShizukuStep.Ready) AndroidTerminalHost.access(rootGranted) else null
    val offerRoot = !terminalEnabled && !rootGranted && suPath != null
    val actionModifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 16.dp)
    PScaffold(topBar = {
        PTopAppBar(title = stringResource(Res.string.terminal_title), onNavigateBack = { navController.navigateUp() })
    }) { padding ->
        val margin = Modifier.padding(horizontal = PlainTheme.PAGE_HORIZONTAL_MARGIN)
        Column(Modifier.padding(padding).verticalScroll(rememberScrollState()).padding(vertical = 16.dp)) {
            PCard(modifier = margin) {
                if (terminalEnabled || terminalAccess != null) {
                    PListItem(
                        title = stringResource(if (terminalAccess == TerminalAccess.ROOT) Res.string.root_terminal_switch_description else Res.string.terminal_switch_description),
                        action = {
                            PSwitch(
                                checked = terminalEnabled,
                                enabled = !pending,
                                onCheckedChange = { enabled ->
                                    performTerminalAction { AndroidTerminalHost.setEnabled(enabled) }
                                },
                            )
                        },
                    )
                }
                if (offerRoot) {
                    PListItem(title = stringResource(Res.string.root_terminal_access_hint))
                    PFilledButton(
                        text = stringResource(Res.string.check_root_access),
                        modifier = actionModifier,
                        enabled = !pending,
                        onClick = {
                            performTerminalAction {
                                if (!AndroidTerminalHost.checkRoot()) DialogHelper.showMessage(Res.string.root_access_not_granted)
                            }
                        },
                    )
                } else if (!terminalEnabled && terminalAccess == null) {
                    PListItem(title = stringResource(Res.string.terminal_setup_shizuku_hint))
                }
            }
        }
    }
}
