package com.ismartcoding.plain.ui.tools

import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.ismartcoding.plain.features.media.mediaSearchQuery
import com.ismartcoding.plain.features.permissions.allGranted
import com.ismartcoding.plain.i18n.Res
import com.ismartcoding.plain.i18n.images
import com.ismartcoding.plain.i18n.videos
import com.ismartcoding.plain.models.*
import com.ismartcoding.plain.platform.permissions.imageLibraryPermission
import com.ismartcoding.plain.platform.system.DataType
import com.ismartcoding.plain.rust.graphql.ContentSource
import com.ismartcoding.plain.ui.media.MediaThumbnailGrid
import com.ismartcoding.plain.ui.navigation.LocalContentSource
import com.ismartcoding.plain.ui.resources.Res as UiRes
import com.ismartcoding.plain.ui.resources.image
import com.ismartcoding.plain.ui.resources.video as videoIcon
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource

@Composable
internal fun CameraGalleryCover(video: Boolean, revision: Int, idle: Boolean) {
    val type = if (video) DataType.VIDEO else DataType.IMAGE
    val label = stringResource(if (video) Res.string.videos else Res.string.images)
    var cover by remember(type) { mutableStateOf<MediaBucketCover?>(null) }
    LaunchedEffect(type, revision) {
        val previous = cover
        // The system catalog can lag slightly behind a successful gallery write.
        for (wait in listOf(0L, 250L, 750L)) {
            delay(wait)
            if (!allGranted(imageLibraryPermission().permissions)) {
                cover = null
                return@LaunchedEffect
            }
            val item = try {
                ContentSource.Local.catalog.rows(type, mediaSearchQuery(), 1, 0,
                    if (video) VideoSortBy.UPDATED_AT_DESC else ImageSortBy.UPDATED_AT_DESC).firstOrNull() as? MediaItem
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                null
            }
            cover = item?.let { MediaBucketCover(it.path, it.updatedAt, null) }
            if (revision == 0 || (cover != null && cover != previous)) break
        }
    }
    CompositionLocalProvider(LocalContentSource provides ContentSource.Local) {
        MediaThumbnailGrid(
            items = listOfNotNull(cover), contentDescription = label, dataType = type,
            modifier = Modifier.size(44.dp).alpha(if (idle) 1f else .55f),
        ) {
            Icon(painterResource(if (video) UiRes.drawable.videoIcon else UiRes.drawable.image), null, tint = Color.White)
        }
    }
}
