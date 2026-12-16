package com.ismartcoding.plain.platform.system



import com.ismartcoding.plain.platform.files.GrantedDirectory
import com.ismartcoding.plain.ui.platform.media.IosVideoFrameObserver
import com.ismartcoding.plain.ui.platform.media.IosVideoFrameObservation
import platform.AVFoundation.AVPlayerLayer
import com.ismartcoding.plain.lib.logcat.LogCat
import kotlin.concurrent.Volatile

interface IosNetworkInfoProvider {
    fun getNetworkType(): String
    fun isVpnActive(): Boolean
}

interface IosPermissionChecker {
    fun isGranted(permission: String): Boolean
    fun requestPermission(permission: String)
}

interface IosFilePicker {
    fun grantedDirectories(): List<GrantedDirectory>
    fun removeGrantedDirectory(path: String): String?
    fun hasUnavailableDirectories(): Boolean
    fun pickFile(tag: String, type: String, multiple: Boolean)
}

interface IosSystemUiController {
    fun setImmersive(enabled: Boolean)
}

data class IosLauncherShortcut(val type: String, val title: String, val symbol: String)

interface IosLauncherShortcutPublisher {
    fun publish(shortcuts: List<IosLauncherShortcut>)
}

interface IosSoundMeter {
    fun start(): Boolean
    fun stop()
    fun peakPower(): Float
}

object IosPlatformRegistry {
    @Volatile
    internal var cameraHost: com.ismartcoding.plain.rust.host.IosCameraHost? = null
        private set

    fun setCameraHost(host: com.ismartcoding.plain.rust.host.IosCameraHost) { cameraHost = host }

    private lateinit var launcherShortcutPublisher: IosLauncherShortcutPublisher

    fun setLauncherShortcutPublisher(publisher: IosLauncherShortcutPublisher) {
        launcherShortcutPublisher = publisher
    }

    internal fun publishLauncherShortcuts(shortcuts: List<IosLauncherShortcut>) {
        launcherShortcutPublisher.publish(shortcuts)
    }

    private lateinit var videoFrameObserver: IosVideoFrameObserver
    fun setVideoFrameObserver(observer: IosVideoFrameObserver) { videoFrameObserver = observer }
    fun observeVideoFrame(layer: AVPlayerLayer, onReady: () -> Unit): IosVideoFrameObservation =
        videoFrameObserver.observe(layer, onReady)
    fun networkType(): String = _networkInfoProvider?.getNetworkType() ?: "NONE"
    fun vpnActive(): Boolean = _networkInfoProvider?.isVpnActive() ?: false

    @Volatile
    private var _networkInfoProvider: IosNetworkInfoProvider? = null

    @Volatile
    private var _permissionChecker: IosPermissionChecker? = null

    @Volatile
    private var _filePicker: IosFilePicker? = null

    @Volatile
    private var _shareController: IosShareController? = null

    @Volatile
    private var _systemUiController: IosSystemUiController? = null

    @Volatile
    private var _soundMeter: IosSoundMeter? = null

    fun setNetworkInfoProvider(provider: IosNetworkInfoProvider) {
        _networkInfoProvider = provider
        LogCat.d("IosPlatformRegistry: network info provider registered")
    }

    fun setPermissionChecker(checker: IosPermissionChecker) {
        _permissionChecker = checker
        LogCat.d("IosPlatformRegistry: permission checker registered")
    }

    fun isPermissionGranted(permission: String): Boolean =
        _permissionChecker?.isGranted(permission) ?: true

    fun requestPermission(permission: String) {
        _permissionChecker?.requestPermission(permission)
    }

    fun setFilePicker(picker: IosFilePicker) {
        _filePicker = picker
        LogCat.d("IosPlatformRegistry: file picker registered")
    }

    fun filePicker(): IosFilePicker? = _filePicker

    fun setShareController(controller: IosShareController) {
        _shareController = controller
        LogCat.d("IosPlatformRegistry: share controller registered")
    }

    fun shareController(): IosShareController? = _shareController

    fun setSystemUiController(controller: IosSystemUiController) {
        _systemUiController = controller
        LogCat.d("IosPlatformRegistry: system UI controller registered")
    }

    fun setImmersive(enabled: Boolean) {
        _systemUiController?.setImmersive(enabled)
            ?: LogCat.w("IosPlatformRegistry: setImmersive($enabled) called before SystemUiController registered")
    }

    fun setSoundMeter(meter: IosSoundMeter) {
        _soundMeter = meter
        LogCat.d("IosPlatformRegistry: sound meter registered")
    }

    fun soundMeter(): IosSoundMeter? = _soundMeter
}
