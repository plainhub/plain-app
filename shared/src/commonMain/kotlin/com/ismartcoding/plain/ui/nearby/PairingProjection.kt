package com.ismartcoding.plain.ui.nearby

import com.ismartcoding.plain.models.BusinessException
import com.ismartcoding.plain.models.PairingErrorCode

import com.ismartcoding.plain.features.chat.peer.PeerStatusClient
import com.ismartcoding.plain.features.chat.peer.RustPeerStore
import com.ismartcoding.plain.models.PairingRequestNotice
import com.ismartcoding.plain.models.PairingProgressNotice
import com.ismartcoding.plain.ui.app.MainViewModel

object PairingProjection {
    internal fun starting(peerId: String, attempt: NearbyPairingAttempt? = null) {
        NearbyViewModel.pairingViews[peerId] = PairingView(peerId, PairingStep.PAIRING, attempt = attempt)
        NearbyViewModel.itemStatus[peerId] = NearbyItemStatus.STARTING
    }
    fun started(notice: PairingProgressNotice) {
        val current = NearbyViewModel.pairingViews[notice.deviceId] ?: return
        if (current.step != PairingStep.PAIRING && current.step != PairingStep.WAITING_FOR_PEER) return
        NearbyViewModel.pairingViews[notice.deviceId] =
            PairingView(notice.deviceId, PairingStep.WAITING_FOR_PEER, verificationCode = notice.verificationCode, attempt = current.attempt)
        NearbyViewModel.itemStatus[notice.deviceId] = NearbyItemStatus.PAIRING
    }
    fun trustAccepted(peerId: String) {
        val current = NearbyViewModel.pairingViews[peerId] ?: return
        if (current.step != PairingStep.TRUST_REQUIRED) return
        NearbyViewModel.pairingViews[peerId] = PairingView(peerId, PairingStep.WAITING_FOR_PEER, attempt = current.attempt)
    }
    fun failed(notice: PairingProgressNotice, cause: Throwable? = null) {
        val error = notice.error ?: PairingErrorCode.fromWire((cause as? BusinessException)?.code)
        val step = when (error) {
            PairingErrorCode.PASSWORD_REQUIRED, PairingErrorCode.INVALID_PASSWORD -> PairingStep.PASSWORD_REQUIRED
            else -> PairingStep.FAILED
        }
        val existingAttempt = NearbyViewModel.pairingViews[notice.deviceId]?.attempt
        val attempt = if (step == PairingStep.PASSWORD_REQUIRED || (step == PairingStep.FAILED && existingAttempt?.addressTarget != null)) existingAttempt else null
        NearbyViewModel.pairingViews[notice.deviceId] = PairingView(notice.deviceId, step, error, attempt = attempt)
        NearbyViewModel.itemStatus.remove(notice.deviceId)
    }
    fun canceled(notice: PairingProgressNotice) {
        if (MainViewModel.pendingPairingRequest.value?.fromId == notice.deviceId) {
            MainViewModel.pendingPairingRequest.value = null
        }
        NearbyViewModel.pairingViews[notice.deviceId] = PairingView(notice.deviceId, PairingStep.CANCELED)
        NearbyViewModel.itemStatus.remove(notice.deviceId)
    }
    fun completed(notice: PairingProgressNotice) {
        NearbyViewModel.pairingViews[notice.deviceId] = PairingView(notice.deviceId, PairingStep.SUCCEEDED)
        NearbyViewModel.pairingViews.entries
            .filter { it.key.startsWith("address:") && it.value.active }
            .map { it.key }
            .forEach { key ->
                NearbyViewModel.pairingViews[key] = PairingView(key, PairingStep.SUCCEEDED)
                NearbyViewModel.itemStatus.remove(key)
            }
        NearbyViewModel.handlePairingSuccess(notice.deviceId)
    }
    fun request(notice: PairingRequestNotice) {
        val current = NearbyViewModel.pairingViews[notice.fromId]
        when (current?.step) {
            PairingStep.PAIRING -> NearbyViewModel.pairingViews[notice.fromId] = current.copy(
                step = PairingStep.TRUST_REQUIRED,
                verificationCode = notice.verificationCode,
                identityChanged = notice.identityChanged,
            )
            PairingStep.TRUST_REQUIRED, PairingStep.WAITING_FOR_PEER -> Unit
            else -> MainViewModel.pendingPairingRequest.value = notice
        }
    }
    internal suspend fun success(deviceId: String, key: String) {
        val peer = RustPeerStore.getById(deviceId) ?: return
        if (!peer.isPaired() || peer.key != key) return
        NearbyViewModel.handlePairingSuccess(peer.id)
        PeerStatusClient.reconnectNow("post_pairing")
    }
}
