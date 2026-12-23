package com.ismartcoding.plain.ui.editor.markdown

import com.ismartcoding.plain.i18n.*
import com.ismartcoding.plain.ui.markdown.utils.validMediaWidth

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import com.ismartcoding.plain.ui.base.PTextButton
import com.ismartcoding.plain.ui.base.PTextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import org.jetbrains.compose.resources.stringResource
import androidx.compose.ui.unit.dp
import com.ismartcoding.plain.ui.components.ButtonSize
import com.ismartcoding.plain.features.files.PickFileTag
import com.ismartcoding.plain.features.files.PickFileType
import com.ismartcoding.plain.events.PickFileEvent
import com.ismartcoding.plain.lib.sendEvent
import com.ismartcoding.plain.ui.platform.media.PickNoteMediaEffect
import com.ismartcoding.plain.ui.base.PFilledButton
import com.ismartcoding.plain.ui.base.VerticalSpace
import com.ismartcoding.plain.ui.theme.dialogSheetBackground
import com.ismartcoding.plain.rust.graphql.ContentSource
import com.ismartcoding.plain.ui.navigation.LocalContentSource
import com.ismartcoding.plain.platform.permissions.Permission
import com.ismartcoding.plain.ui.permissions.RemotePermissionEffects
import com.ismartcoding.plain.ui.state.launchSafe
import com.ismartcoding.plain.graphql.Mutation
import com.ismartcoding.plain.ui.web.accessFeatureOf

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class, ExperimentalFoundationApi::class)
@Composable
fun MdEditorInsertMediaDialog(
    mdEditorVM: MdEditorViewModel,
    type: PickFileType,
) {
    val video = type == PickFileType.VIDEO
    val source = LocalContentSource.current
    val scope = rememberCoroutineScope()
    val permission = Permission.WRITE_EXTERNAL_STORAGE
    val canUpload = remember(source) { mutableStateOf(when (source) {
        ContentSource.Local -> true
        is ContentSource.Remote -> com.ismartcoding.plain.features.web.AccessFeature.FILES in source.client.currentInfo.access
    }) }
    if (source is ContentSource.Remote) RemotePermissionEffects(source, com.ismartcoding.plain.features.web.AccessFeature.FILES, canUpload)
    val mediaUrlState = remember { mutableStateOf("") }
    var mediaUrl by mediaUrlState
    var description by remember { mutableStateOf("") }
    var width by remember { mutableStateOf("") }

    val importing = remember { mutableStateOf(false) }
    PickNoteMediaEffect(mediaUrlState, importing)

    AlertDialog(
        containerColor = MaterialTheme.colorScheme.dialogSheetBackground,
        onDismissRequest = {
            mdEditorVM.insertMediaType.value = null
        },
        confirmButton = {
            PFilledButton(
                text = stringResource(Res.string.confirm),
                buttonSize = ButtonSize.MEDIUM,
                enabled = mediaUrl.isNotBlank() && !importing.value &&
                    (if (video) isNoteVideo(mediaUrl.trim(), "video") else width.isBlank() || validMediaWidth(width.trim())),
                onClick = {
                    val markup = if (video) videoMarkdown(mediaUrl) else "\n\n" + imageMarkup(mediaUrl, description, width) + "\n\n"
                    mdEditorVM.insertText(markup)
                    mdEditorVM.insertMediaType.value = null
                },
            )
        },
        dismissButton = {
            PTextButton(text = stringResource(Res.string.cancel), onClick = { mdEditorVM.insertMediaType.value = null })
        },
        title = {
            Text(
                text = stringResource(if (video) Res.string.video else Res.string.insert_image),
                style = MaterialTheme.typography.titleLarge
            )
        },
        text = {
            Column {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    PTextField(
                        readOnly = false,
                        modifier = Modifier.weight(1f),
                        value = mediaUrl,
                        onValueChange = { mediaUrl = it },
                        label = stringResource(if (video) Res.string.url else Res.string.image_url),
                        singleLine = false,
                        showPasteAction = false,
                    )
                    PFilledButton(
                        isLoading = importing.value,
                        enabled = !importing.value,
                        text = stringResource(if (canUpload.value) Res.string.browse else Res.string.request_permission),
                        buttonSize = ButtonSize.MEDIUM,
                        onClick = {
                            if (source is ContentSource.Remote && !canUpload.value) {
                                scope.launchSafe { com.ismartcoding.plain.ui.permissions.requestAccess(source.api, permission.accessFeatureOf()) }
                            } else sendEvent(PickFileEvent(PickFileTag.EDITOR, type, multiple = false))
                        },
                        modifier = Modifier
                            .padding(start = 8.dp)
                    )
                }
                if (video) return@Column
                VerticalSpace(dp = 8.dp)
                PTextField(
                    readOnly = false,
                    value = description,
                    onValueChange = { description = it },
                    label = stringResource(Res.string.image_description),
                    singleLine = false,
                    showPasteAction = false,
                )
                VerticalSpace(dp = 8.dp)
                PTextField(
                    readOnly = false,
                    value = width,
                    onValueChange = { width = it },
                    label = stringResource(Res.string.width),
                    singleLine = false,
                    showPasteAction = false,
                )
            }
        })
}
