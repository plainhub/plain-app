package com.ismartcoding.plain.ui.chat.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import coil3.compose.AsyncImage
import com.ismartcoding.plain.features.chat.models.LinkPreview
import com.ismartcoding.plain.graphql.Mutation
import com.ismartcoding.plain.i18n.*
import com.ismartcoding.plain.platform.system.launchUrl
import com.ismartcoding.plain.ui.base.PDropdownMenu
import com.ismartcoding.plain.ui.base.PDropdownMenuItem
import com.ismartcoding.plain.ui.components.DialogHelper
import com.ismartcoding.plain.ui.extensions.rememberImageResource
import com.ismartcoding.plain.ui.navigation.LocalContentSource
import com.ismartcoding.plain.ui.resources.Res as UiRes
import com.ismartcoding.plain.ui.resources.close as closeIcon
import com.ismartcoding.plain.ui.resources.eye
import com.ismartcoding.plain.ui.resources.more_horiz
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource

@Composable
internal fun ChatLinkPreview(url: String, preview: LinkPreview?, selecting: Boolean, onSelect: () -> Unit) {
    var expanded by remember(url, selecting) { mutableStateOf(false) }
    var saving by remember(url) { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val api = LocalContentSource.current.api
    Box(contentAlignment = Alignment.Center) {
        IconButton(onClick = { if (selecting) onSelect() else expanded = !expanded }) {
            Box(
                modifier = if (expanded) Modifier.size(24.dp).background(MaterialTheme.colorScheme.primaryContainer, CircleShape) else Modifier,
                contentAlignment = Alignment.Center,
            ) {
                Icon(painterResource(UiRes.drawable.eye), stringResource(Res.string.preview), Modifier.size(16.dp), tint = MaterialTheme.colorScheme.primary)
            }
        }
        if (!expanded) return@Box
        Popup(
            popupPositionProvider = PreviewPosition,
            onDismissRequest = { expanded = false },
            properties = PopupProperties(focusable = true),
        ) {
            Surface(
                modifier = Modifier.padding(16.dp).width(352.dp),
                shape = MaterialTheme.shapes.medium,
                color = MaterialTheme.colorScheme.surfaceContainerLowest,
                shadowElevation = 8.dp,
            ) {
                Column(Modifier.verticalScroll(rememberScrollState()).padding(vertical = 8.dp)) {
                    PreviewContent(url, preview, saving, onClose = { expanded = false }) {
                        saving = true
                        scope.launch {
                            try {
                                api.execute(Mutation.addBookmarks(listOf(url)))
                            } catch (e: CancellationException) {
                                throw e
                            } catch (e: Exception) {
                                DialogHelper.showErrorMessage(e.message ?: e.toString())
                            } finally {
                                saving = false
                            }
                        }
                    }
                }
            }
        }
    }
}

private object PreviewPosition : PopupPositionProvider {
    override fun calculatePosition(anchorBounds: IntRect, windowSize: IntSize, layoutDirection: LayoutDirection, popupContentSize: IntSize): IntOffset {
        val left = if (layoutDirection == LayoutDirection.Ltr) anchorBounds.right - popupContentSize.width else anchorBounds.left
        val above = anchorBounds.top - popupContentSize.height
        val below = windowSize.height - anchorBounds.bottom
        val top = if (below >= popupContentSize.height || below >= anchorBounds.top) anchorBounds.bottom else above
        return IntOffset(
            left.coerceIn(0, (windowSize.width - popupContentSize.width).coerceAtLeast(0)),
            top.coerceIn(0, (windowSize.height - popupContentSize.height).coerceAtLeast(0)),
        )
    }
}

@Composable
private fun PreviewContent(url: String, preview: LinkPreview?, saving: Boolean, onClose: () -> Unit, onBookmark: () -> Unit) {
    var more by remember { mutableStateOf(false) }
    val image = preview?.imageReference
    val large = preview != null && preview.imageWidth >= 200 && preview.imageHeight >= 200
    Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        if (image != null && !large) {
            AsyncImage(rememberImageResource(image), null, Modifier.size(16.dp))
        } else {
            Icon(painterResource(Res.drawable.globe), null, Modifier.size(16.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.width(8.dp))
        Text(preview?.domain?.takeIf { it.isNotBlank() } ?: url.substringAfter("://").substringBefore('/'),
            Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Box {
            IconButton(onClick = { more = true }, enabled = !saving) {
                Icon(painterResource(UiRes.drawable.more_horiz), stringResource(Res.string.more))
            }
            PDropdownMenu(more, { more = false }) {
                PDropdownMenuItem(text = { Text(stringResource(Res.string.add_to_bookmarks)) }, onClick = {
                    more = false
                    onBookmark()
                })
            }
        }
        IconButton(onClick = onClose) {
            Icon(painterResource(UiRes.drawable.closeIcon), stringResource(Res.string.close))
        }
    }
    Column(Modifier.fillMaxWidth().clickable { launchUrl(url) }.padding(horizontal = 16.dp, vertical = 8.dp)) {
        if (image != null && large) {
            AsyncImage(rememberImageResource(image), stringResource(Res.string.link_preview_image),
                Modifier.fillMaxWidth().height(88.dp).clip(MaterialTheme.shapes.small), contentScale = ContentScale.Crop)
            Spacer(Modifier.height(16.dp))
        }
        Text(preview?.title?.takeIf { it.isNotBlank() } ?: url, style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
        if (!preview?.description.isNullOrBlank()) {
            Spacer(Modifier.height(4.dp))
            Text(preview.description, style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
    }
}
