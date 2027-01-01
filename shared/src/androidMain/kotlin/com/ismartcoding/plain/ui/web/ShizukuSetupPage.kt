package com.ismartcoding.plain.ui.web

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.intl.Locale
import androidx.compose.ui.unit.dp
import androidx.navigation.NavHostController
import com.ismartcoding.plain.i18n.*
import com.ismartcoding.plain.platform.system.ShizukuHelper
import com.ismartcoding.plain.platform.system.suPath
import com.ismartcoding.plain.rust.host.files.RootFiles
import com.ismartcoding.plain.ui.base.*
import com.ismartcoding.plain.ui.components.DialogHelper
import com.ismartcoding.plain.ui.resources.Res as UiRes
import com.ismartcoding.plain.ui.resources.cast
import com.ismartcoding.plain.ui.resources.circle_check
import com.ismartcoding.plain.ui.resources.folder
import com.ismartcoding.plain.ui.resources.message_circle
import com.ismartcoding.plain.ui.theme.PlainTheme
import com.ismartcoding.plain.ui.theme.greenText
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource

private val actionModifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 16.dp)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ShizukuSetupPage(navController: NavHostController) {
    val step = rememberShizukuStep()
    val access = rememberAdvancedAccess(step)
    PScaffold(topBar = {
        PTopAppBar(title = stringResource(Res.string.advanced_access), onNavigateBack = { navController.navigateUp() })
    }) { padding ->
        val margin = Modifier.padding(horizontal = PlainTheme.PAGE_HORIZONTAL_MARGIN)
        Column(Modifier.padding(padding).verticalScroll(rememberScrollState()).padding(vertical = 16.dp)) {
            PCard(modifier = margin) {
                when (access) {
                    AdvancedAccess.Shizuku -> AccessItem(
                        UiRes.drawable.circle_check, step.title, step.hint, MaterialTheme.colorScheme.greenText,
                    ) {
                        Text(
                            text = stringResource(Res.string.manage_access),
                            modifier = Modifier.clickable(role = Role.Button, onClick = ::openShizuku),
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                    AdvancedAccess.FilesOnly -> AccessItem(
                        UiRes.drawable.circle_check, Res.string.root_files_ready, Res.string.root_files_active, MaterialTheme.colorScheme.greenText,
                    )
                    AdvancedAccess.Setup -> ShizukuSetup(step)
                }
            }
            VerticalSpace(16.dp)
            PSectionTitle(stringResource(if (access == AdvancedAccess.Setup) Res.string.shizuku_features_section else Res.string.what_you_can_do))
            PCard(modifier = margin) {
                AccessItem(UiRes.drawable.folder, Res.string.shizuku_files_title, Res.string.shizuku_files_hint)
                if (access != AdvancedAccess.FilesOnly) BrowserFeatures()
            }
            if (access == AdvancedAccess.FilesOnly) {
                VerticalSpace(16.dp)
                PSectionTitle(stringResource(Res.string.optional_features))
                PCard(modifier = margin) {
                    BrowserFeatures()
                    AccessOption(Res.string.set_up_shizuku) { ShizukuSetup(step) }
                }
            } else if (access == AdvancedAccess.Setup && remember { suPath != null }) {
                VerticalSpace(16.dp)
                PCard(modifier = margin) {
                    AccessOption(Res.string.use_root_for_files) { RootSetup() }
                }
            }
        }
    }
}

@Composable
private fun AccessItem(
    icon: DrawableResource,
    title: StringResource,
    hint: StringResource,
    tint: Color = MaterialTheme.colorScheme.primary,
    action: (@Composable () -> Unit)? = null,
) {
    Row(Modifier.padding(start = 16.dp, top = 4.dp, bottom = 4.dp)) {
        Icon(painterResource(icon), contentDescription = null, modifier = Modifier.padding(top = 8.dp), tint = tint)
        PListItem(
            minHeight = 0.dp,
            title = { Text(stringResource(title)) },
            subtitle = {
                Text(stringResource(hint))
                if (action != null) {
                    VerticalSpace(4.dp)
                    action()
                }
            },
        )
    }
}

@Composable
private fun BrowserFeatures() {
    AccessItem(UiRes.drawable.cast, Res.string.shizuku_control_title, Res.string.shizuku_control_hint)
    AccessItem(UiRes.drawable.message_circle, Res.string.shizuku_sms_title, Res.string.shizuku_sms_hint)
}

@Composable
private fun AccessOption(title: StringResource, content: @Composable () -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    PExpandableSection(
        text = stringResource(title),
        expanded = expanded,
        stateDescription = stringResource(if (expanded) Res.string.expanded else Res.string.collapsed),
        onClick = { expanded = !expanded },
        content = content,
    )
}

@Composable
private fun ShizukuSetup(step: ShizukuStep) {
    val browser = LocalUriHandler.current
    PListItem(title = stringResource(step.title), subtitle = stringResource(step.hint))
    PFilledButton(text = stringResource(requireNotNull(step.action)), modifier = actionModifier, onClick = {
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

@Composable
private fun RootSetup() {
    val scope = rememberCoroutineScope()
    var pending by remember { mutableStateOf(false) }
    PListItem(title = stringResource(Res.string.root_files_hint))
    PFilledButton(text = stringResource(Res.string.check_root_access), modifier = actionModifier, isLoading = pending, onClick = {
        pending = true
        scope.launch {
            try {
                if (!RootFiles.authorize()) DialogHelper.showMessage(Res.string.root_access_not_granted)
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                DialogHelper.showMessage(error)
            } finally {
                pending = false
            }
        }
    })
}
