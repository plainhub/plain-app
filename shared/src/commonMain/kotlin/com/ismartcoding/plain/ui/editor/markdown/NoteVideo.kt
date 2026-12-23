package com.ismartcoding.plain.ui.editor.markdown

import com.ismartcoding.plain.ui.markdown.utils.mediaHtml
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.ismartcoding.plain.features.chat.peer.ResourceSize
import com.ismartcoding.plain.features.files.FilePaths
import com.ismartcoding.plain.features.media.MediaType
import com.ismartcoding.plain.i18n.Res
import com.ismartcoding.plain.i18n.play
import com.ismartcoding.plain.lib.extensions.isUrl
import com.ismartcoding.plain.lib.extensions.isVideoFast
import com.ismartcoding.plain.rust.graphql.ContentSource
import com.ismartcoding.plain.ui.extensions.rememberImageResource
import com.ismartcoding.plain.ui.media.MediaPreviewData
import com.ismartcoding.plain.ui.media.viewer.PreviewItem
import com.ismartcoding.plain.ui.media.viewer.previewer.MediaPreviewerState
import com.ismartcoding.plain.ui.navigation.LocalContentSource
import com.ismartcoding.plain.ui.resources.Res as UiRes
import com.ismartcoding.plain.ui.resources.play_arrow
import com.ismartcoding.plain.ui.state.launchSafe
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource

internal val LocalNotePreviewer = staticCompositionLocalOf<MediaPreviewerState?> { null }

internal fun videoMarkdown(url: String): String =
    "\n\n" + mediaHtml(url.trim().replace(" ", "%20"), video = true) + "\n\n"

internal fun imageMarkup(url: String, alt: String, width: String): String {
    val link = url.trim().replace(" ", "%20")
    if (width.isNotBlank()) return mediaHtml(link, false, width.trim(), alt)
    val label = alt.replace("\\", "\\\\").replace("[", "\\[").replace("]", "\\]")
    return "![$label](${link.replace("(", "%28").replace(")", "%29")})"
}

internal fun isNoteVideo(link: String, alt: String?): Boolean =
    (link.startsWith("fid:") && alt == "video") ||
        ((link.startsWith("fid:") || link.startsWith("app://") || link.isUrl()) &&
            link.substringBefore('?').substringBefore('#').isVideoFast())

@Composable
internal fun NoteVideo(link: String, previewer: MediaPreviewerState) {
    val source = LocalContentSource.current
    val scope = rememberCoroutineScope()
    Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f).background(Color.Black), contentAlignment = Alignment.Center) {
        // Avoid downloading a complete external movie just to show a poster.
        if (link.startsWith("fid:") || link.startsWith("app://")) {
            AsyncImage(
                model = rememberImageResource(link, source, ResourceSize.LG),
                contentDescription = null,
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxSize(),
            )
        }
        IconButton(
            modifier = Modifier.size(52.dp).background(Color.Black.copy(alpha = 0.55f), CircleShape),
            onClick = {
                scope.launchSafe {
                    val path = if (source is ContentSource.Local) FilePaths.resolve(link) else link
                    MediaPreviewData.items = listOf(PreviewItem(link, path, source = source, pickedMediaType = MediaType.VIDEO))
                    previewer.open(index = 0)
                }
            },
        ) {
            Icon(painterResource(UiRes.drawable.play_arrow), stringResource(Res.string.play), tint = Color.White)
        }
    }
}
