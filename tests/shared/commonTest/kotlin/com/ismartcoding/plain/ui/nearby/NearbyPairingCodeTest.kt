package com.ismartcoding.plain.ui.nearby

import com.ismartcoding.plain.features.nearby.PairingMode
import com.ismartcoding.plain.features.nearby.PeerStatus
import com.ismartcoding.plain.models.NearbyDevice
import com.ismartcoding.plain.models.PairingProgressNotice
import com.ismartcoding.plain.platform.system.DeviceType
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.time.Instant

class NearbyPairingCodeTest {
    @Test
    fun closingTheCodeDialogKeepsTheRequestPendingUntilPeerApproval() = runTest {
        val device = NearbyDevice("peer", "Phone", "", port = 0, remoteAccess = true,
            deviceType = DeviceType.PHONE, version = "", platform = "", lastSeen = Instant.fromEpochMilliseconds(0),
            status = PeerStatus.UNPAIRED)
        val notice = PairingProgressNotice(device.id, device.name)
        for (mode in PairingMode.entries) {
            try {
                NearbyViewModel.startPairing(device, mode) { _, _ -> true }
                val attempt = requireNotNull(NearbyViewModel.pairingViews.getValue(device.id).attempt)
                attempt.command?.join()
                PairingProjection.started(notice.copy(verificationCode = "01234567"))
                val displayed = NearbyViewModel.pairingViews.getValue(device.id)
                assertEquals("01234567", displayed.comparisonCode(mode))
                NearbyViewModel.closePairingCode(displayed)
                val waiting = NearbyViewModel.pairingViews.getValue(device.id)
                assertNull(waiting.comparisonCode(mode))
                assertSame(attempt, waiting.attempt)
                assertEquals(PairingStep.WAITING_FOR_PEER, waiting.step)
                assertEquals(NearbyItemStatus.PAIRING, NearbyViewModel.itemStatus[device.id])
                PairingProjection.completed(notice)
                assertEquals(NearbyItemStatus.PAIRED, NearbyViewModel.itemStatus[device.id])
            } finally {
                NearbyViewModel.pairingViews.remove(device.id)
                NearbyViewModel.itemStatus.remove(device.id)
            }
        }
    }
}
