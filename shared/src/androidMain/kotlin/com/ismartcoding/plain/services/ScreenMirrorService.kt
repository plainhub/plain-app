package com.ismartcoding.plain.services

import com.ismartcoding.plain.MainActivity
import com.ismartcoding.plain.app.AppHelper
import com.ismartcoding.plain.ui.components.ConfirmDialog
import com.ismartcoding.plain.ui.components.DialogHelper
import com.ismartcoding.plain.rust.native.RustHostReports
import com.ismartcoding.plain.lib.JsonHelper
import com.ismartcoding.plain.models.ScreenMirrorState
import com.ismartcoding.plain.lib.coIO
import com.ismartcoding.plain.ui.i18n.LocaleHelper
import com.ismartcoding.plain.i18n.*
import android.annotation.SuppressLint
import android.content.res.Configuration
import android.content.Intent
import android.content.pm.ServiceInfo
import androidx.core.app.ServiceCompat
import androidx.lifecycle.LifecycleService
import androidx.lifecycle.lifecycleScope
import android.media.projection.MediaProjection
import com.ismartcoding.plain.lib.extensions.parcelable
import com.ismartcoding.plain.lib.logcat.LogCat
import com.ismartcoding.plain.app.AppIntents
import com.ismartcoding.plain.ui.platform.notifications.NotificationHelper
import com.ismartcoding.plain.mediaProjectionManager
import com.ismartcoding.plain.services.screenmirror.ScreenMirrorOrientationState
import com.ismartcoding.plain.services.screenmirror.ShizukuMirrorConnection
import com.ismartcoding.plain.services.screenmirror.ScreenMirrorPipeline
import com.ismartcoding.plain.Prefs
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

internal fun reportMirrorRunning(running: Boolean) {
    coIO { RustHostReports.screenMirrorState(JsonHelper.jsonEncode(ScreenMirrorState(running))) }
}

class ScreenMirrorService : LifecycleService() {

    private lateinit var orientationState: ScreenMirrorOrientationState
    private var notificationId: Int = 0

    internal val shizukuInput = ShizukuMirrorConnection()
    @Volatile internal var useAccessibility = false
        private set
    private var controlRequest: ConfirmDialog? = null

    private var pipeline: ScreenMirrorPipeline? = null

    @Volatile
    private var running = false

    @SuppressLint("InlinedApi")
    override fun onCreate() {
        super.onCreate()
        instance = this
        NotificationHelper.ensureDefaultChannel()
        orientationState =
            ScreenMirrorOrientationState(currentConfigurationIsPortrait()) { isPortrait ->
                LogCat.d("screen mirror: configuration changed (portrait=$isPortrait)")
                PlainAccessibilityService.invalidateScreenSizeCache()
                pipeline?.onOrientationChanged()
            }
        lifecycleScope.launch {
            try {
                Prefs.screenMirrorQuality.collect { pipeline?.setQuality(it) }
            } catch (canceled: CancellationException) {
                throw canceled
            } catch (error: Exception) {
                LogCat.e("screen mirror: pipeline quality change failed: ${error.message}", error)
                stop()
            }
        }
    }

    private fun currentConfigurationIsPortrait(): Boolean {
        return when (resources.configuration.orientation) {
            Configuration.ORIENTATION_PORTRAIT -> true
            Configuration.ORIENTATION_LANDSCAPE -> false
            else -> resources.displayMetrics.widthPixels <= resources.displayMetrics.heightPixels
        }
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        orientationState.onConfigurationChanged(newConfig.orientation)
    }

    @SuppressLint("WrongConstant")
    override fun onStartCommand(
        intent: Intent?,
        flags: Int,
        startId: Int,
    ): Int {
        super.onStartCommand(intent, flags, startId)

        val resultCode = intent?.getIntExtra("code", -1) ?: -1
        val resultData: Intent? = intent?.parcelable("data")

        if (notificationId == 0) {
            notificationId = NotificationHelper.generateId()
        }
        val notification =
            NotificationHelper.createServiceNotification(
                this,
                title = LocaleHelper.getString(Res.string.screen_mirror_service_is_running),
                stopAction = AppIntents.ACTION_STOP_SCREEN_MIRROR,
            )

        // On AOSP/Pixel: the consent dialog already sets the project_media AppOp, so
        // startForeground succeeds immediately and we call getMediaProjection() after.
        // On Android 16 OEM devices (Honor/Oppo/Samsung/Xiaomi): the consent dialog does NOT set
        // the AppOp, so startForeground throws SecurityException. We recover by calling
        // getMediaProjection() first (which sets the AppOp) and then retrying startForeground.
        var mMediaProjection: MediaProjection? = null
        try {
            ServiceCompat.startForeground(this, notificationId, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION)
        } catch (se: SecurityException) {
            LogCat.e("screen mirror: startForeground failed (OEM AppOp fix): ${se.message}")
            if (resultCode == -1 && resultData != null) {
                mMediaProjection = runCatching { mediaProjectionManager.getMediaProjection(resultCode, resultData) }.getOrNull()
            }
            if (mMediaProjection == null) { stop(); return START_NOT_STICKY }
            try {
                ServiceCompat.startForeground(this, notificationId, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION)
            } catch (se2: SecurityException) {
                LogCat.e("screen mirror: startForeground still failed after AppOp fix: ${se2.message}")
                stop()
                return START_NOT_STICKY
            }
        }

        // AOSP/Pixel path: getMediaProjection must be called AFTER startForeground so the system
        // can bind it to the running FGS (making it the "current" projection for createVirtualDisplay).
        if (mMediaProjection == null && resultCode == -1 && resultData != null) {
            mMediaProjection = runCatching { mediaProjectionManager.getMediaProjection(resultCode, resultData) }.getOrElse {
                LogCat.e("screen mirror: getMediaProjection failed: ${it.message}")
                null
            }
        }

        if (mMediaProjection == null) {
            LogCat.e("MediaProjection is null — permission was denied or revoked by OS")
            stop()
            return START_NOT_STICKY
        }

        clearControlRequest()
        running = true

        val p = ScreenMirrorPipeline(
            context = this,
            projection = mMediaProjection,
            quality = Prefs.screenMirrorQuality.value,
            getIsPortrait = { orientationState.isPortrait },
        )
        pipeline = p
        try {
            p.start()
        } catch (e: Exception) {
            LogCat.e("screen mirror: pipeline start failed: ${e.message}", e)
            stop()
            return START_NOT_STICKY
        }
        reportMirrorRunning(true)
        if (com.ismartcoding.plain.platform.system.ShizukuHelper.isGranted()) {
            shizukuInput.connect()
        }

        return START_NOT_STICKY
    }

    internal fun requestAccessibilityControl(activity: MainActivity) {
        if (!AppHelper.foregrounded()) activity.openNew()
        val enabled = PlainAccessibilityService.isEnabled()
        val action = if (enabled) Res.string.mirror_allow_session else Res.string.mirror_agree_settings
        val dialog = ConfirmDialog(
            title = LocaleHelper.getString(Res.string.mirror_consent_title),
            message = LocaleHelper.getString(Res.string.mirror_consent_body),
            confirmButton = Pair(LocaleHelper.getString(action)) {
                if (instance === this && running) {
                    useAccessibility = true
                    if (!PlainAccessibilityService.isEnabled()) PlainAccessibilityService.openAccessibilitySettings(this)
                }
            },
            dismissButton = Pair(LocaleHelper.getString(Res.string.mirror_only)) { useAccessibility = false },
        )
        controlRequest = dialog
        DialogHelper.confirmation.value = dialog
    }

    private fun clearControlRequest() {
        useAccessibility = false
        if (controlRequest != null && DialogHelper.confirmation.value === controlRequest) {
            DialogHelper.confirmation.value = null
        }
        controlRequest = null
    }

    override fun onDestroy() {
        clearControlRequest()
        super.onDestroy()
        running = false
        try {
            shizukuInput.close()
        } catch (error: RuntimeException) {
            LogCat.e("Could not detach the Shizuku input service", error)
        }
        pipeline?.stop()
        pipeline = null
        instance = null
    }

    fun isRunning(): Boolean = running

    fun getPipeline(): ScreenMirrorPipeline? = pipeline

    fun stop() {
        if (!running) return
        running = false
        clearControlRequest()
        reportMirrorRunning(false)
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    companion object {
        @Volatile
        var instance: ScreenMirrorService? = null
    }
}
