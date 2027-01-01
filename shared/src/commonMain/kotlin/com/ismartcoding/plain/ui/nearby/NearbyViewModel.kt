package com.ismartcoding.plain.ui.nearby

import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import com.ismartcoding.plain.features.chat.peer.PeerManager
import com.ismartcoding.plain.features.nearby.DiscoveryMethod
import com.ismartcoding.plain.features.nearby.PairingMode
import com.ismartcoding.plain.features.nearby.PeerStatus
import com.ismartcoding.plain.features.nearby.RustPairingRuntime
import com.ismartcoding.plain.platform.system.DeviceType
import kotlin.time.Instant
import com.ismartcoding.plain.i18n.Res
import com.ismartcoding.plain.i18n.nearby_bluetooth_full_control_title
import com.ismartcoding.plain.i18n.nearby_bluetooth_full_control_message
import com.ismartcoding.plain.i18n.ok
import com.ismartcoding.plain.i18n.pair_chat_only
import com.ismartcoding.plain.lib.logcat.LogCat
import com.ismartcoding.plain.models.NearbyDevice
import com.ismartcoding.plain.models.PairingProgressNotice
import com.ismartcoding.plain.platform.network.ensureBlePermissionAsync
import com.ismartcoding.plain.ui.app.MainViewModel
import com.ismartcoding.plain.ui.components.DialogHelper
import com.ismartcoding.plain.ui.state.launchSafe
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.withContext
import org.jetbrains.compose.resources.getString

object NearbyViewModel {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    val nearbyDevices = MutableStateFlow<List<NearbyDevice>>(emptyList())
    var isDiscovering = mutableStateOf(false)
    internal val pairingViews = mutableStateMapOf<String, PairingView>()
    val itemStatus = mutableStateMapOf<String, NearbyItemStatus>()

    private var blePermissionJob: Job? = null

    fun requestBlePermission() {
        if (blePermissionJob?.isActive == true) return
        blePermissionJob = scope.launchSafe(
            onError = {
                LogCat.e("BLE permission error: ${it.message}", it)
            },
            block = {
                ensureBlePermissionAsync()
            }
        )
    }

    internal fun startPairing(
        device: NearbyDevice,
        mode: PairingMode,
        start: suspend (NearbyDevice, PairingMode) -> Boolean = RustPairingRuntime::start,
    ) {
        if (pairingViews[device.id]?.active == true) return
        if (mode == PairingMode.MANAGE) {
            val current = nearbyDevices.value.firstOrNull { it.id == device.id } ?: device
            if (current.discoveryMethods.singleOrNull() == DiscoveryMethod.BLE) {
                scope.launchSafe {
                    DialogHelper.showConfirmDialog(
                        title = getString(Res.string.nearby_bluetooth_full_control_title),
                        message = getString(Res.string.nearby_bluetooth_full_control_message, getString(Res.string.pair_chat_only)),
                        confirmButton = getString(Res.string.ok) to {},
                    )
                }
                return
            }
        }
        val attempt = NearbyPairingAttempt(device, mode)
        PairingProjection.starting(device.id, attempt)
        submitPairing(attempt) { start(device, mode) }
    }

    internal fun startAddressPairing(
        rawHost: String,
        port: Int,
        start: suspend (String, Int, String?) -> Boolean = RustPairingRuntime::startByAddress,
    ) {
        val host = rawHost.trim().trimStart('[').trimEnd(']')
        if (host.isEmpty() || port !in 1..65535) return
        val key = "address:$host:$port"
        if (pairingViews[key]?.active == true) return
        val display = if (':' in host) "[$host]:$port" else "$host:$port"
        val device = NearbyDevice(
            id = key,
            name = display,
            signaturePublicKey = "",
            ips = listOf(host),
            port = port,
            remoteAccess = true,
            deviceType = DeviceType.OTHER,
            version = "",
            platform = "",
            lastSeen = Instant.fromEpochMilliseconds(0),
            discoveryMethods = listOf(DiscoveryMethod.LAN),
            bestIp = host,
            status = PeerStatus.UNPAIRED,
        )
        val attempt = NearbyPairingAttempt(device, PairingMode.MANAGE, AddressPairingTarget(host, port))
        PairingProjection.starting(key, attempt)
        submitPairing(attempt) { start(host, port, null) }
    }

    internal fun closePairingCode(view: PairingView) {
        if (pairingViews[view.peerId] === view) {
            pairingViews[view.peerId] = view.copy(verificationCode = null)
        }
    }

    internal fun confirmPairing(attempt: NearbyPairingAttempt) {
        val peerId = attempt.device.id
        val view = pairingViews[peerId] ?: return
        if (view.attempt !== attempt || view.step != PairingStep.TRUST_REQUIRED) return
        PairingProjection.trustAccepted(peerId)
        submitPairing(attempt) { RustPairingRuntime.respond(peerId, true) }
    }

    internal fun retryPairing(attempt: NearbyPairingAttempt, password: String) {
        val peerId = attempt.device.id
        val view = pairingViews[peerId] ?: return
        if (view.attempt !== attempt || view.step != PairingStep.PASSWORD_REQUIRED) return
        PairingProjection.starting(peerId, attempt)
        val addressTarget = attempt.addressTarget
        if (addressTarget != null) {
            submitPairing(attempt) { RustPairingRuntime.startByAddress(addressTarget.host, addressTarget.port, password) }
        } else {
            submitPairing(attempt) { RustPairingRuntime.submit(peerId, attempt.mode, password) }
        }
    }

    private fun submitPairing(attempt: NearbyPairingAttempt, send: suspend () -> Boolean) {
        val device = attempt.device
        val notice = PairingProgressNotice(device.id, device.name)
        val previous = attempt.command
        fun stillPending() = pairingViews[device.id]?.attempt === attempt
        attempt.command = scope.launchSafe(onError = { if (stillPending()) PairingProjection.failed(notice, it) }) {
            previous?.join()
            if (!stillPending()) return@launchSafe
            val started = send()
            if (!stillPending()) return@launchSafe
            if (!started) PairingProjection.failed(notice)
            else if (itemStatus[device.id] == NearbyItemStatus.STARTING) itemStatus[device.id] = NearbyItemStatus.PAIRING
        }
    }

    fun unpairPeer(deviceId: String) {
        val current = itemStatus[deviceId]
        if (current == NearbyItemStatus.UNPAIRING || current == NearbyItemStatus.PAIRING) return
        itemStatus[deviceId] = NearbyItemStatus.UNPAIRING
        scope.launchSafe(onDone = {
            itemStatus.remove(deviceId)
        }) {
            val removed = PeerManager.markUnpaired(deviceId)
            if (removed) withContext(Dispatchers.Main) { MainViewModel.forgetUnpairedDevice(deviceId) }
        }
    }

    internal fun cancelPairing(deviceId: String, cancel: suspend (String) -> Boolean = RustPairingRuntime::cancel) {
        val attempt = pairingViews[deviceId]?.attempt
        if (attempt == null) {
            itemStatus.remove(deviceId)
            scope.launchSafe { cancel(deviceId) }
            return
        }
        val previous = attempt.command
        attempt.command = scope.launchSafe {
            previous?.join()
            if (pairingViews[deviceId]?.attempt !== attempt) return@launchSafe
            if (cancel(deviceId) && pairingViews[deviceId]?.attempt === attempt) {
                pairingViews.remove(deviceId)
                itemStatus.remove(deviceId)
            }
        }
    }

    fun handlePairingSuccess(deviceId: String) {
        itemStatus[deviceId] = NearbyItemStatus.PAIRED
    }
}

internal data class AddressPairingTarget(val host: String, val port: Int)

internal class NearbyPairingAttempt(
    val device: NearbyDevice,
    val mode: PairingMode,
    val addressTarget: AddressPairingTarget? = null,
) {
    var command: Job? = null
}
