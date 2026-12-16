package com.ismartcoding.plain.ui.tools

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.navigation.NavHostController
import com.ismartcoding.plain.features.screenmirror.ScreenMirrorControlAction.*
import com.ismartcoding.plain.features.screenmirror.ScreenMirrorMode
import com.ismartcoding.plain.i18n.*
import com.ismartcoding.plain.lib.logcat.LogCat
import com.ismartcoding.plain.rust.graphql.ContentSource
import com.ismartcoding.plain.ui.base.*
import com.ismartcoding.plain.ui.components.*
import com.ismartcoding.plain.ui.navigation.PBackHandler
import com.ismartcoding.plain.ui.resources.Res as UiRes
import com.ismartcoding.plain.ui.resources.arrow_left
import com.ismartcoding.plain.ui.resources.cast
import com.ismartcoding.plain.ui.resources.circle
import com.ismartcoding.plain.ui.resources.fullscreen
import com.ismartcoding.plain.ui.resources.fullscreen_exit
import com.ismartcoding.plain.ui.resources.circle_x
import com.ismartcoding.plain.ui.platform.system.setImmersiveFullscreen
import com.ismartcoding.plain.ui.platform.system.exitImmersiveFullscreen
import com.ismartcoding.plain.ui.resources.mouse_pointer
import com.ismartcoding.plain.ui.resources.screen_hd
import com.ismartcoding.plain.ui.resources.screen_smooth
import com.ismartcoding.plain.ui.resources.square
import com.ismartcoding.plain.ui.resources.volume_2
import com.ismartcoding.plain.ui.resources.volume_x
import com.ismartcoding.plain.ui.state.launchSafe
import kotlinx.coroutines.*
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ScreenMirrorPage(nav: NavHostController, remote: ContentSource.Remote) {
    val lifecycle by LocalLifecycleOwner.current.lifecycle.currentStateFlow.collectAsState()
    if (lifecycle != Lifecycle.State.RESUMED) return
    val name = remote.info.deviceName
    var session by remember(remote) { mutableStateOf<ScreenMirrorSession?>(null) }
    var failed by remember(remote) { mutableStateOf(false) }
    val current = session
    val leave = { nav.navigateUp(); Unit }
    key(current) {
        var full by remember { mutableStateOf(false) }
        var ready by remember { mutableStateOf(false) }
        val scope = rememberCoroutineScope()
        var checking by remember { mutableStateOf(false) }
        val permission = stringResource(Res.string.mirror_control_permission, name)
        val fallback = stringResource(Res.string.mirror_accessibility)
        val viewOnly = stringResource(Res.string.mirror_view_only)
        val unavailable = stringResource(Res.string.mirror_unavailable)
        val control: () -> Unit = {
            if (current != null && !checking) scope.launchSafe(onDone = { checking = false }) {
                checking = !current.controlling
                if (!current.toggleControl() && checking) {
                    DialogHelper.showConfirmDialog(unavailable, permission, Pair(fallback) {
                        scope.launchSafe {
                            current.useAccessibility()
                            current.toggleControl()
                        }
                    }, Pair(viewOnly) {})
                }
            }
        }
        val failure: (Exception) -> Unit = {
            LogCat.e("Screen mirror failed", it)
            if (session === current) {
                session = null
                failed = true
            }
        }
        if (current != null) {
            LaunchedEffect(current) {
                try {
                    current.watch()
                } catch (e: Exception) {
                    currentCoroutineContext().ensureActive()
                    failure(e)
                }
            }
            PBackHandler { if (full) full = false else session = null }
        }
        if (full) {
            setImmersiveFullscreen()
            DisposableEffect(Unit) { onDispose { exitImmersiveFullscreen() } }
        }
        PScaffold(
            topBar = {
                if (!full) {
                    if (current == null) {
                        PTopAppBar(title = stringResource(Res.string.screen_mirror), onNavigateBack = leave)
                    } else {
                        PTopAppBar(
                            title = name,
                            subtitle = stringResource(when {
                                !current.active -> Res.string.waiting_for_confirmation
                                !ready -> Res.string.connecting
                                checking -> Res.string.mirror_checking
                                current.requestingAudio -> Res.string.waiting_for_confirmation
                                current.controlling -> Res.string.mirror_controlling
                                else -> Res.string.mirror_view_only
                            }),
                            actions = {
                                PTextButton(text = stringResource(Res.string.stop),
                                    contentColor = MaterialTheme.colorScheme.error, onClick = { session = null })
                            },
                        )
                    }
                }
            },
            bottomBar = {
                if (current != null && ready && !full) MirrorToolbar(current, control) { full = true }
            },
        ) { padding ->
            Box(Modifier.fillMaxSize().padding(if (full) PaddingValues(0.dp) else padding), contentAlignment = Alignment.Center) {
                if (current?.active == true) {
                    VideoPreview(
                        modifier = Modifier.background(MaterialTheme.colorScheme.surfaceContainer),
                        onError = failure,
                        input = if (!ready) null else if (current.controlling) Modifier.mirrorTouches(current) else Modifier.clickable(onClick = control),
                    ) { decoder ->
                        current.play(remote.client.peerId, decoder) { ready = true }
                    }
                    if (full) PIconButton(
                        UiRes.drawable.fullscreen_exit, contentDescription = stringResource(Res.string.exit_fullscreen),
                        modifier = Modifier.align(Alignment.TopEnd).padding(8.dp).background(MaterialTheme.colorScheme.surface, MaterialTheme.shapes.large),
                    ) { full = false }
                }
                if (!ready) {
                    NeedPermissionColumn(
                        icon = UiRes.drawable.cast,
                        title = stringResource(Res.string.mirror_title, name),
                        waiting = current != null && !current.active,
                        message = when {
                            failed -> stringResource(Res.string.mirror_failed, name)
                            current == null -> stringResource(Res.string.mirror_intro)
                            current.active -> stringResource(Res.string.connecting)
                            else -> stringResource(Res.string.mirror_wait, name)
                        },
                        buttonText = if (current == null) stringResource(if (failed) Res.string.retry else Res.string.mirror_view) else null,
                    ) {
                        failed = false
                        session = ScreenMirrorSession(remote.api, remote.capabilities, remote.client::subscribe)
                    }
                }
            }
        }
    }
}

@Composable
private fun MirrorToolbar(session: ScreenMirrorSession, control: () -> Unit, expand: () -> Unit) {
    val scope = rememberCoroutineScope()
    var quality by remember { mutableStateOf(false) }
    val hd = stringResource(Res.string.mirror_hd)
    val smooth = stringResource(Res.string.mirror_smooth)
    if (quality) RadioDialog(
        title = stringResource(Res.string.mirror_quality),
        options = ScreenMirrorMode.entries.map { mode ->
            RadioDialogOption(if (mode == ScreenMirrorMode.HD) hd else smooth, mode == session.mode) {
                scope.launchSafe { session.setMode(mode) }
            }
        },
        onDismissRequest = { quality = false },
    )
    Column(Modifier.navigationBarsPadding()) {
        if (session.controlling) Row(
            Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.secondaryContainer),
            horizontalArrangement = Arrangement.SpaceEvenly,
        ) {
            PIconButton(UiRes.drawable.arrow_left, contentDescription = stringResource(Res.string.back)) { session.navigate(BACK) }
            PIconButton(UiRes.drawable.circle, contentDescription = stringResource(Res.string.home)) { session.navigate(HOME) }
            PIconButton(UiRes.drawable.square, contentDescription = stringResource(Res.string.recents)) { session.navigate(RECENTS) }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
            PIconButton(
                if (session.controlling) UiRes.drawable.circle_x else UiRes.drawable.mouse_pointer,
                contentDescription = stringResource(if (session.controlling) Res.string.mirror_stop_control else Res.string.mirror_control),
                click = control,
            )
            PIconButton(
                if (session.sound) UiRes.drawable.volume_2 else UiRes.drawable.volume_x,
                contentDescription = stringResource(if (session.sound) Res.string.mute else Res.string.unmute),
                enabled = session.audioSupported && !session.requestingAudio,
            ) { scope.launchSafe { session.toggleSound() } }
            val highDefinition = session.mode == ScreenMirrorMode.HD
            PIconButton(
                if (highDefinition) UiRes.drawable.screen_hd else UiRes.drawable.screen_smooth,
                contentDescription = if (highDefinition) hd else smooth,
            ) { quality = true }
            PIconButton(UiRes.drawable.fullscreen, contentDescription = stringResource(Res.string.fullscreen), click = expand)
        }
    }
}

private fun Modifier.mirrorTouches(session: ScreenMirrorSession) = pointerInput(session) {
    awaitEachGesture {
        val down = awaitFirstDown()
        var pointer = down
        fun send(action: Int) {
            session.send(touchFrame(action, down.id.value.toInt(), pointer.position.x / size.width, pointer.position.y / size.height))
        }
        try {
            send(0)
            down.consume()
            while (true) {
                pointer = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                pointer.consume()
                if (!pointer.pressed) break
                if (pointer.position != pointer.previousPosition) send(1)
            }
        } finally {
            send(if (pointer.pressed) 3 else 2)
        }
    }
}
