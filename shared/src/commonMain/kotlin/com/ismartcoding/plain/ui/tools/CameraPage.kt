package com.ismartcoding.plain.ui.tools

import androidx.compose.foundation.background
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import com.ismartcoding.plain.ui.navigation.Routing
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.navigation.NavHostController
import com.ismartcoding.plain.features.web.AccessFeature
import com.ismartcoding.plain.features.web.CameraControls
import com.ismartcoding.plain.i18n.*
import com.ismartcoding.plain.models.AccessErrorCode
import com.ismartcoding.plain.models.BusinessException
import com.ismartcoding.plain.platform.permissions.FeaturePermission
import com.ismartcoding.plain.platform.permissions.Permission
import com.ismartcoding.plain.rust.graphql.ContentSource
import com.ismartcoding.plain.ui.base.AnimatedIconContainer
import com.ismartcoding.plain.ui.base.PFilledButton
import com.ismartcoding.plain.ui.base.PScaffold
import com.ismartcoding.plain.ui.base.PTopAppBar
import com.ismartcoding.plain.ui.components.ButtonSize
import com.ismartcoding.plain.ui.components.NoDataView
import com.ismartcoding.plain.ui.components.NeedPermissionColumn
import com.ismartcoding.plain.ui.components.ToastManager
import com.ismartcoding.plain.ui.permissions.RemotePermissionEffects
import com.ismartcoding.plain.ui.platform.system.*
import com.ismartcoding.plain.ui.resources.Res as UiRes
import com.ismartcoding.plain.ui.resources.camera
import com.ismartcoding.plain.ui.resources.refresh_ccw
import org.jetbrains.compose.resources.painterResource
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.conflate
import org.jetbrains.compose.resources.stringResource
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun CameraPage(navController: NavHostController, remote: ContentSource.Remote) {
    val lifecycle by LocalLifecycleOwner.current.lifecycle.currentStateFlow.collectAsState()
    val feature = AccessFeature.HARDWARE_CAMERA
    val granted = remember(remote) { mutableStateOf(feature in remote.info.access) }
    RemotePermissionEffects(remote, feature, granted)
    val api = remember(remote) { CameraApi(remote.api) }
    var attempt by remember(remote) { mutableIntStateOf(0) }
    var failed by remember(api, granted.value, attempt) { mutableStateOf(false) }
    var video by rememberSaveable { mutableStateOf(false) }
    val close = { navController.navigateUp(); Unit }
    if (!granted.value || failed) {
        PScaffold(topBar = {
            PTopAppBar(title = stringResource(Res.string.hardware_camera), subtitle = remote.info.deviceName, onNavigateBack = close)
        }) { padding ->
            Box(Modifier.padding(padding).fillMaxSize(), contentAlignment = Alignment.Center) {
                if (!granted.value) {
                    NeedPermissionColumn(
                        UiRes.drawable.camera,
                        FeaturePermission(setOf(Permission.CAMERA), Permission.CAMERA),
                        feature = feature,
                    )
                } else {
                    NoDataView(
                        modifier = Modifier.widthIn(max = 440.dp).verticalScroll(rememberScrollState()),
                        illustration = { AnimatedIconContainer(UiRes.drawable.camera, animationEnabled = false) },
                        title = stringResource(Res.string.camera_unavailable),
                        message = stringResource(Res.string.camera_retry_hint, remote.info.deviceName),
                        action = {
                            PFilledButton(
                                text = stringResource(Res.string.retry),
                                icon = painterResource(UiRes.drawable.refresh_ccw),
                                buttonSize = ButtonSize.LARGE,
                                modifier = Modifier.widthIn(min = 168.dp),
                                onClick = { attempt++ },
                            )
                        },
                    )
                }
            }
        }
        return
    }
    Box(Modifier.fillMaxSize().background(Color.Black)) {
        if (lifecycle == Lifecycle.State.RESUMED) key(api, attempt) {
            CameraViewfinder(
                remote, api, close, video, { video = it },
                openGallery = { navController.navigate(Routing.CameraGallery(video)) },
            ) { error ->
                if ((error as? BusinessException)?.code == AccessErrorCode.NO_PERMISSION.wire) {
                    granted.value = false
                } else failed = true
            }
        }
    }
}

@Composable
private fun CameraViewfinder(
    remote: ContentSource.Remote, api: CameraApi, close: () -> Unit,
    video: Boolean, selectVideo: (Boolean) -> Unit, openGallery: () -> Unit,
    fail: (Exception) -> Unit,
) {
    setImmersiveFullscreen()
    DisposableEffect(Unit) {
        keepScreenOn(true)
        onDispose {
            keepScreenOn(false)
            exitImmersiveFullscreen()
        }
    }
    var sessionId by remember { mutableStateOf<String?>(null) }
    var controls by remember { mutableStateOf<CameraControls?>(null) }
    var zoom by remember { mutableIntStateOf(100) }
    var torch by remember { mutableStateOf(false) }
    var switching by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val saved = stringResource(Res.string.saved)
    val saveFailed = stringResource(Res.string.camera_save_failed)
    val controlFailed = stringResource(Res.string.camera_control_failed)
    var galleryRevision by remember { mutableIntStateOf(0) }
    val capture = remember {
        CameraCapture { ok ->
            if (ok) {
                galleryRevision++
                ToastManager.showSuccessToast(saved)
            } else ToastManager.showErrorToast(saveFailed)
        }
    }
    val stage by capture.stage.collectAsState()
    val current = sessionId
    fun applyLens(state: CameraControls) {
        controls = state
        zoom = state.zoomPercent
        torch = state.torch
    }
    LaunchedEffect(current, controls?.facing, switching) {
        if (current == null || switching) return@LaunchedEffect
        var applied = controls ?: return@LaunchedEffect
        snapshotFlow { zoom to torch }.conflate().collect { (ratio, light) ->
            if (switching || controls?.facing != applied.facing) return@collect
            if (ratio == applied.zoomPercent && light == applied.torch) return@collect
            try {
                if (ratio != applied.zoomPercent) applied = api.setZoom(current, ratio)
                if (switching || controls?.facing != applied.facing) return@collect
                if (light != applied.torch) applied = api.setTorch(current, light)
                if (switching || controls?.facing != applied.facing) return@collect
                controls = applied
                if (zoom == ratio) zoom = applied.zoomPercent
                if (torch == light) torch = applied.torch
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                zoom = applied.zoomPercent
                torch = applied.torch
                ToastManager.showErrorToast(controlFailed)
            }
        }
    }
    val minZoom = controls?.minZoomPercent ?: 100
    val maxZoom = controls?.maxZoomPercent ?: 100
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        CameraPreview(remote.client.peerId, api, capture, { id, state ->
            sessionId = id
            applyLens(state)
        }, fail)
        if (switching) CircularProgressIndicator(color = Color.White)
        if (!switching && maxZoom > minZoom) Box(Modifier.matchParentSize().pointerInput(minZoom, maxZoom) {
            detectTransformGestures { _, _, scale, _ ->
                zoom = (zoom * scale).roundToInt().coerceIn(minZoom, maxZoom)
            }
        })
        CameraOverlay(
            video = video, selectVideo = selectVideo, openGallery = openGallery, galleryRevision = galleryRevision,
            name = remote.info.deviceName, stage = stage, ready = current != null && !switching,
            zoom = zoom, minZoom = minZoom, maxZoom = maxZoom, onZoom = { zoom = it },
            torch = torch, canLight = controls?.torchAvailable == true, toggleLight = { torch = !torch },
            canSwitch = controls?.otherFacing != null, close = close,
            switch = {
                val next = controls?.otherFacing
                if (!switching && current != null && next != null) {
                    switching = true
                    scope.launch {
                        try {
                            applyLens(api.switch(current, next))
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            fail(e)
                        } finally {
                            switching = false
                        }
                    }
                }
            },
            shutter = {
                if (current != null && !switching && capture.shutter(video)) scope.launch {
                    try {
                        api.requestKeyFrame(current)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        // The next periodic key frame can still start this capture.
                    }
                }
            },
        )
    }
}
