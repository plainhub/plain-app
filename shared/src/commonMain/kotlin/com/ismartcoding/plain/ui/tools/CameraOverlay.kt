package com.ismartcoding.plain.ui.tools

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ismartcoding.plain.i18n.*
import com.ismartcoding.plain.ui.resources.Res as UiRes
import com.ismartcoding.plain.ui.resources.camera_light
import com.ismartcoding.plain.ui.resources.refresh_ccw
import com.ismartcoding.plain.ui.resources.x
import kotlinx.coroutines.delay
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource
import kotlin.time.TimeSource

private val gold = Color(0xFFFFD452)
private val recordRed = Color(0xFFFF403C)
private val shade = Color.Black.copy(alpha = .58f)

@Composable
internal fun CameraOverlay(
    video: Boolean, selectVideo: (Boolean) -> Unit, openGallery: () -> Unit, galleryRevision: Int,
    name: String, stage: CaptureStage, ready: Boolean,
    zoom: Int, minZoom: Int, maxZoom: Int, onZoom: (Int) -> Unit,
    torch: Boolean, canLight: Boolean, toggleLight: () -> Unit,
    canSwitch: Boolean, close: () -> Unit, switch: () -> Unit, shutter: () -> Unit,
) {
    val recording = stage.showStop
    val idle = stage == CaptureStage.IDLE
    val label = stringResource(when {
        recording -> Res.string.stop
        video -> Res.string.camera_video
        else -> Res.string.camera_photo
    })
    BoxWithConstraints(Modifier.fillMaxSize().displayCutoutPadding()) {
        val wide = maxWidth > maxHeight
        Row(
            Modifier.fillMaxWidth().background(Color.Black).padding(horizontal = 8.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = close) {
                Icon(painterResource(UiRes.drawable.x), stringResource(Res.string.close), tint = Color.White)
            }
            Box(Modifier.size(48.dp)) {
                if (canLight) IconToggleButton(checked = torch, onCheckedChange = { toggleLight() }, enabled = ready) {
                    Icon(painterResource(UiRes.drawable.camera_light), stringResource(Res.string.flash),
                        tint = if (torch) gold else Color.White)
                }
            }
            Box(Modifier.weight(1f).padding(horizontal = 4.dp), contentAlignment = Alignment.Center) {
                if (recording) RecordingTimer(stage == CaptureStage.RECORDING)
                else Text(name, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Medium,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Spacer(Modifier.width(96.dp))
        }
        Column(
            modifier = if (wide) Modifier.align(Alignment.CenterEnd).padding(top = 64.dp).width(198.dp)
                .background(Brush.horizontalGradient(listOf(Color.Transparent, shade))).padding(vertical = 8.dp)
            else Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = .91f))))
                .padding(top = 24.dp, bottom = 22.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (maxZoom > minZoom) ZoomStops(zoom, minZoom, maxZoom, onZoom)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for (mode in listOf(false, true)) {
                    Text(
                        stringResource(if (mode) Res.string.camera_video else Res.string.camera_photo),
                        color = if (video == mode) gold else Color.White,
                        fontSize = 14.sp, fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.clip(CircleShape).background(if (video == mode) shade else Color.Transparent)
                            .clickable(enabled = idle) { selectVideo(mode) }.padding(horizontal = 14.dp, vertical = 9.dp),
                    )
                }
            }
            Row(
                Modifier.widthIn(max = 352.dp).fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = openGallery, enabled = idle, modifier = Modifier.background(shade, CircleShape)) {
                    key(video) {
                        CameraGalleryCover(video, galleryRevision, idle)
                    }
                }
                val enabled = ready && (idle || recording)
                val diameter by animateDpAsState(
                    when {
                        recording -> 30.dp
                        stage == CaptureStage.PHOTO -> 54.dp
                        else -> 62.dp
                    }, animationSpec = tween(90),
                )
                Box(
                    Modifier.size(78.dp).clip(CircleShape).border(3.dp, Color.White, CircleShape)
                        .semantics { contentDescription = label }.clickable(enabled = enabled, onClick = shutter),
                    contentAlignment = Alignment.Center,
                ) {
                    Box(Modifier.size(diameter).background(if (video) recordRed else Color.White,
                        if (recording) RoundedCornerShape(7.dp) else CircleShape))
                }
                Box(Modifier.size(48.dp)) {
                    if (canSwitch) IconButton(onClick = switch, enabled = ready && idle,
                        modifier = Modifier.background(shade, CircleShape)) {
                        Icon(painterResource(UiRes.drawable.refresh_ccw), stringResource(Res.string.camera_switch_lens),
                            tint = Color.White.copy(alpha = if (idle) 1f else .4f))
                    }
                }
            }
        }
    }
}

internal fun cameraZoomStops(minZoom: Int, maxZoom: Int): List<Int> = buildList {
    if (minZoom < 100) add(minZoom)
    add(100)
    for (stop in listOf(200, 300, 500)) if (stop <= maxZoom) add(stop)
    if (maxZoom in 101..199) add(maxZoom)
}

@Composable
private fun ZoomStops(zoom: Int, minZoom: Int, maxZoom: Int, setZoom: (Int) -> Unit) {
    val stops = cameraZoomStops(minZoom, maxZoom)
    val active = stops.last { it <= zoom }
    Row(Modifier.background(shade, CircleShape).padding(4.dp), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
        for (stop in stops) {
            val selected = active == stop
            val tenths = ((if (selected) zoom else stop) + 5) / 10
            val text = if (tenths % 10 == 0) "${tenths / 10}" else "${tenths / 10}.${tenths % 10}"
            Box(Modifier.size(if (stops.size > 4) 35.dp else 42.dp).clip(CircleShape).background(if (selected) Color.White.copy(.20f) else Color.Transparent)
                .clickable { setZoom(stop) }, contentAlignment = Alignment.Center) {
                Text(if (selected) "$text×" else text, color = if (selected) gold else Color.White,
                    fontSize = 13.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun RecordingTimer(running: Boolean) {
    var seconds by remember { mutableLongStateOf(0L) }
    LaunchedEffect(running) {
        if (!running) return@LaunchedEffect
        val start = TimeSource.Monotonic.markNow()
        while (true) {
            delay(250)
            seconds = start.elapsedNow().inWholeSeconds
        }
    }
    Text(
        "${(seconds / 60).toString().padStart(2, '0')}:${(seconds % 60).toString().padStart(2, '0')}",
        color = Color.White, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold,
        modifier = Modifier.background(recordRed, CircleShape).padding(horizontal = 12.dp, vertical = 4.dp),
    )
}
