package com.ismartcoding.plain.ui.casting

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import com.ismartcoding.plain.ui.base.PCircularProgressIndicator
import com.ismartcoding.plain.lib.withIO
import com.ismartcoding.plain.i18n.*
import com.ismartcoding.plain.ui.platform.media.loadAudioCoverBitmap
import org.jetbrains.compose.resources.painterResource
import com.ismartcoding.plain.ui.resources.Res as UiRes
import com.ismartcoding.plain.ui.resources.music2 as ui_drawable_music2
import androidx.compose.ui.graphics.ImageBitmap

@Composable
fun AudioCoverArt(path: String, modifier: Modifier = Modifier) {
    val source = com.ismartcoding.plain.ui.navigation.LocalContentSource.current
    var coverBitmap by remember(source, path) { mutableStateOf<ImageBitmap?>(null) }
    var loaded by remember(source, path) { mutableStateOf(false) }

    LaunchedEffect(source, path) {
        coverBitmap = withIO { loadAudioCoverBitmap(path, source) }
        loaded = true
    }

    if (coverBitmap != null) {
        Image(
            bitmap = coverBitmap!!,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = modifier,
        )
    } else if (loaded) {
        Box(modifier = modifier.background(MaterialTheme.colorScheme.primaryContainer), contentAlignment = Alignment.Center) {
            Icon(
                painter = painterResource(UiRes.drawable.ui_drawable_music2),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(64.dp),
            )
        }
    } else {
        Box(modifier = modifier, contentAlignment = Alignment.Center) {
            PCircularProgressIndicator(modifier = Modifier.size(32.dp), strokeWidth = 3.dp)
        }
    }
}
