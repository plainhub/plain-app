package com.ismartcoding.plain.ui.chat.components

import com.ismartcoding.plain.i18n.*
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.IconToggleButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.Role
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.text.style.TextOverflow
import coil3.compose.AsyncImage
import coil3.compose.LocalPlatformContext
import coil3.compose.rememberAsyncImagePainter
import coil3.request.ImageRequest
import com.ismartcoding.plain.features.chat.ChatDraftAttachment
import com.ismartcoding.plain.features.media.MediaType
import com.ismartcoding.plain.lib.extensions.getFilenameExtension
import com.ismartcoding.plain.platform.files.fileUriPath
import com.ismartcoding.plain.platform.media.applyForceVideoDecoder
import com.ismartcoding.plain.ui.media.MediaPreviewData
import com.ismartcoding.plain.ui.media.fileIconData
import com.ismartcoding.plain.ui.media.viewer.PreviewItem
import com.ismartcoding.plain.ui.media.viewer.previewer.MediaPreviewerState
import com.ismartcoding.plain.ui.base.PIcon
import com.ismartcoding.plain.ui.base.PTextField
import com.ismartcoding.plain.ui.theme.cardBackgroundNormal
import com.ismartcoding.plain.ui.resources.x as ui_drawable_x
import com.ismartcoding.plain.features.files.PickFileTag
import com.ismartcoding.plain.features.files.PickFileType
import com.ismartcoding.plain.events.PickFileEvent
import com.ismartcoding.plain.lib.sendEvent
import com.ismartcoding.plain.ui.components.PIconButton
import com.ismartcoding.plain.ui.resources.Res as UiRes
import com.ismartcoding.plain.ui.resources.folder as ui_drawable_folder
import com.ismartcoding.plain.ui.resources.folders as ui_drawable_folders
import com.ismartcoding.plain.ui.resources.image as ui_drawable_image
import com.ismartcoding.plain.ui.resources.markdown as ui_drawable_markdown
import com.ismartcoding.plain.ui.resources.send as ui_drawable_send
import kotlinx.coroutines.launch

@Composable
fun ChatInput(
    value: String,
    previewerState: MediaPreviewerState,
    hint: String = "",
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    onSend: () -> Unit = {},
    onValueChange: (String) -> Unit = {},
    onShareFolder: () -> Unit = {},
    filesAllowed: Boolean = true,
    onRequestFilePermission: () -> Unit = {},
    attachments: Map<String, ChatDraftAttachment> = emptyMap(),
    markdown: Boolean = false,
    sending: Boolean = false,
    onRemoveAttachment: (String) -> Unit = {},
    onChangeFormat: () -> Unit = {},
) {
    var hasFocus by remember { mutableStateOf(false) }
    Column(modifier = Modifier.fillMaxWidth()) {
        Column(
            Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                .fillMaxWidth()
                .clip(MaterialTheme.shapes.medium)
                .background(MaterialTheme.colorScheme.cardBackgroundNormal)
                .border(1.dp, MaterialTheme.colorScheme.primary, MaterialTheme.shapes.medium),
        ) {
            if (attachments.isNotEmpty()) {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    items(attachments.entries.toList(), key = { it.key }) { (uri, attachment) ->
                        Box {
                            Box(
                                modifier = Modifier.padding(top = 16.dp, end = 24.dp)
                                    .clip(MaterialTheme.shapes.small)
                                    .background(MaterialTheme.colorScheme.surfaceVariant),
                            ) {
                                DraftAttachmentPreview(uri, attachment, previewerState)
                            }
                            IconButton(
                                modifier = Modifier.align(Alignment.TopEnd),
                                enabled = !sending,
                                onClick = { onRemoveAttachment(uri) },
                            ) {
                                PIcon(
                                    icon = painterResource(UiRes.drawable.ui_drawable_x),
                                    contentDescription = stringResource(Res.string.remove),
                                    tint = MaterialTheme.colorScheme.inverseOnSurface,
                                    modifier = Modifier.size(24.dp)
                                        .background(MaterialTheme.colorScheme.inverseSurface, CircleShape)
                                        .padding(4.dp),
                                )
                            }
                        }
                    }
                }
            }
            PTextField(
                readOnly = false,
                value = value,
                enabled = !sending,
                singleLine = false,
                showPasteAction = false,
                onValueChange = onValueChange,
                keyboardOptions = keyboardOptions,
                placeholder = hint,
                modifier = Modifier.onFocusChanged { hasFocus = it.hasFocus }.heightIn(max = 200.dp),
            )
        }
        if (hasFocus || attachments.isNotEmpty() || markdown) {
            Row(
                modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(start = 16.dp, end = 16.dp, bottom = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                if (!filesAllowed) {
                    com.ismartcoding.plain.ui.base.PTextButton(text = stringResource(Res.string.request_permission), onClick = onRequestFilePermission)
                } else {
                    PIconButton(
                        icon = UiRes.drawable.ui_drawable_image,
                        contentDescription = stringResource(Res.string.images),
                        tint = MaterialTheme.colorScheme.primary,
                    ) {
                        if (!sending) sendEvent(PickFileEvent(PickFileTag.SEND_MESSAGE, PickFileType.IMAGE_VIDEO, multiple = true))
                    }
                    PIconButton(
                        icon = UiRes.drawable.ui_drawable_folder,
                        contentDescription = stringResource(Res.string.files),
                        tint = MaterialTheme.colorScheme.primary,
                    ) {
                        if (!sending) sendEvent(PickFileEvent(PickFileTag.SEND_MESSAGE, PickFileType.FILE, multiple = true))
                    }
                    PIconButton(
                        icon = UiRes.drawable.ui_drawable_folders,
                        contentDescription = stringResource(Res.string.share_folder),
                        tint = MaterialTheme.colorScheme.primary,
                    ) {
                        if (!sending) onShareFolder()
                    }
                }
                IconToggleButton(
                    checked = markdown,
                    enabled = !sending,
                    onCheckedChange = { onChangeFormat() },
                    colors = IconButtonDefaults.iconToggleButtonColors(
                        checkedContainerColor = MaterialTheme.colorScheme.secondaryContainer,
                        checkedContentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                    ),
                ) {
                    PIcon(
                        icon = painterResource(UiRes.drawable.ui_drawable_markdown),
                        contentDescription = stringResource(Res.string.chat_markdown),
                    )
                }
                Spacer(modifier = Modifier.weight(1f))
                PIconButton(
                    icon = UiRes.drawable.ui_drawable_send,
                    contentDescription = stringResource(Res.string.send_message),
                    tint = MaterialTheme.colorScheme.primary,
                ) {
                    if (!sending) onSend()
                }
            }
        } else {
            Spacer(modifier = Modifier.navigationBarsPadding())
        }
    }
}

private val attachmentPreviewSize = 56.dp

@Composable
private fun DraftAttachmentPreview(uri: String, attachment: ChatDraftAttachment, previewerState: MediaPreviewerState) {
    val name = attachment.name
    val icon = remember(name) { fileIconData(name.getFilenameExtension()) }
    val mediaType = attachment.mediaType
    if (mediaType == null) {
        Row(
            modifier = Modifier.heightIn(min = attachmentPreviewSize).padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            AsyncImage(model = icon, contentDescription = null, modifier = Modifier.size(32.dp))
            Text(
                name,
                modifier = Modifier.widthIn(max = 96.dp),
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        return
    }
    val context = LocalPlatformContext.current
    val request = remember(context, uri, mediaType) {
        ImageRequest.Builder(context).data(uri).applyForceVideoDecoder(mediaType == MediaType.VIDEO).build()
    }
    val iconPainter = rememberAsyncImagePainter(icon)
    val scope = rememberCoroutineScope()
    val keyboard = LocalSoftwareKeyboardController.current
    AsyncImage(
        model = request,
        contentDescription = name,
        placeholder = iconPainter,
        error = iconPainter,
        contentScale = ContentScale.Crop,
        modifier = Modifier.size(attachmentPreviewSize)
            .clickable(role = Role.Button, onClickLabel = stringResource(Res.string.preview)) {
                if (previewerState.visible || previewerState.animating) return@clickable
                keyboard?.hide()
                scope.launch {
                    val path = if (uri.startsWith("file://")) fileUriPath(uri) else uri
                    MediaPreviewData.items = listOf(PreviewItem(id = uri, path = path, pickedMediaType = mediaType))
                    previewerState.open()
                }
            },
    )
}
