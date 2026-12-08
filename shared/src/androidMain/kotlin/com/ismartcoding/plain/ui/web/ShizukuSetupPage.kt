package com.ismartcoding.plain.ui.web

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.intl.Locale
import androidx.compose.ui.unit.dp
import androidx.navigation.NavHostController
import com.ismartcoding.plain.i18n.*
import com.ismartcoding.plain.platform.system.ShizukuHelper
import com.ismartcoding.plain.rust.host.terminal.AndroidTerminalHost
import com.ismartcoding.plain.rust.host.terminal.TerminalAccess
import com.ismartcoding.plain.ui.base.*
import com.ismartcoding.plain.ui.components.DialogHelper
import com.ismartcoding.plain.ui.components.PSwitch
import com.ismartcoding.plain.ui.resources.Res as UiRes
import com.ismartcoding.plain.ui.resources.cast
import com.ismartcoding.plain.ui.resources.message_circle
import com.ismartcoding.plain.ui.theme.PlainTheme
import com.ismartcoding.plain.ui.theme.listItemSubtitle
import com.ismartcoding.plain.ui.theme.listItemTitle
import org.jetbrains.compose.resources.stringResource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ShizukuSetupPage(navController: NavHostController) {
    val step = rememberShizukuStep()
    val browser = LocalUriHandler.current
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
                DialogHelper.showMessage(error)
            } finally {
                pending = false
            }
        }
    }
    val terminalAccess = if (rootGranted || step == ShizukuStep.Ready) AndroidTerminalHost.access(rootGranted) else null
    val offerRoot = !terminalEnabled && !rootGranted && AndroidTerminalHost.su != null
    val actionModifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 16.dp)
    PScaffold(topBar = {
        PTopAppBar(title = stringResource(Res.string.debugging_and_terminal), onNavigateBack = { navController.navigateUp() })
    }) { padding ->
        val margin = Modifier.padding(horizontal = PlainTheme.PAGE_HORIZONTAL_MARGIN)
        Column(Modifier.padding(padding).verticalScroll(rememberScrollState()).padding(vertical = 16.dp)) {
            PSectionTitle(stringResource(Res.string.remote_terminal_section))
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
            VerticalSpace(24.dp)
            PSectionTitle(stringResource(Res.string.shizuku_features_section))
            PCard(modifier = margin) {
                PListItem(title = stringResource(Res.string.shizuku_control_title), subtitle = stringResource(Res.string.shizuku_control_hint), icon = UiRes.drawable.cast)
                PListItem(title = stringResource(Res.string.shizuku_sms_title), subtitle = stringResource(Res.string.shizuku_sms_hint), icon = UiRes.drawable.message_circle)
                if (step == ShizukuStep.Ready) {
                    PListItem(
                        title = { Text(stringResource(step.title), style = MaterialTheme.typography.listItemTitle()) },
                        subtitle = { ShizukuAccessHint(stringResource(step.hint)) },
                    )
                } else {
                    PListItem(title = stringResource(step.title), subtitle = stringResource(step.hint))
                }
                if (step.action != null) PFilledButton(text = stringResource(step.action), modifier = actionModifier, onClick = {
                    try {
                        when (step) {
                            ShizukuStep.Install -> browser.openUri(if (Locale.current.language == "zh")
                                "https://shizuku.rikka.app/zh-hans/download/" else "https://shizuku.rikka.app/download/")
                            ShizukuStep.Start, ShizukuStep.Manage -> openShizuku()
                            ShizukuStep.Authorize -> ShizukuHelper.requestPermission()
                            ShizukuStep.Ready -> Unit
                        }
                    } catch (error: Exception) {
                        DialogHelper.showMessage(error)
                    }
                })
            }
        }
    }
}

@Composable
private fun ShizukuAccessHint(hint: String) {
    val name = "Shizuku"
    val link = LinkAnnotation.Clickable(
        tag = name,
        styles = TextLinkStyles(SpanStyle(color = MaterialTheme.colorScheme.primary, textDecoration = TextDecoration.Underline)),
    ) { openShizuku() }
    Text(
        text = buildAnnotatedString {
            append(hint)
            val start = hint.indexOf(name)
            if (start >= 0) addLink(link, start, start + name.length)
        },
        style = MaterialTheme.typography.listItemSubtitle(),
    )
}
