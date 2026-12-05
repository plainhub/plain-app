package com.ismartcoding.plain.ui.nearby

import com.ismartcoding.plain.features.nearby.DiscoveryMethod
import com.ismartcoding.plain.features.nearby.PairingMode
import com.ismartcoding.plain.features.nearby.PeerStatus
import com.ismartcoding.plain.models.NearbyDevice
import com.ismartcoding.plain.models.PairingProgressNotice
import com.ismartcoding.plain.platform.system.DeviceType
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Instant

class NearbyPairingTest {
    @Test
    fun pendingChatOnlyRequestAllowsPairingAnotherDevice() = runBlocking {
        val chat = NearbyDevice("chat-phone", "Chat phone", "", port = 0, remoteAccess = false,
            deviceType = DeviceType.PHONE, version = "", platform = "", lastSeen = Instant.fromEpochMilliseconds(0),
            discoveryMethods = listOf(DiscoveryMethod.BLE), status = PeerStatus.UNPAIRED)
        val manage = chat.copy(id = "manage-phone", name = "Manage phone", remoteAccess = true,
            discoveryMethods = listOf(DiscoveryMethod.BLE, DiscoveryMethod.LAN))
        val requests = Channel<Pair<String, PairingMode>>(Channel.UNLIMITED)
        val canceled = CompletableDeferred<String>()
        val finishChatStart = CompletableDeferred<Unit>()
        val start: suspend (NearbyDevice, PairingMode) -> Boolean = { device, mode ->
            requests.send(device.id to mode)
            if (device.id == chat.id) finishChatStart.await()
            true
        }

        try {
            NearbyViewModel.startPairing(chat, PairingMode.CHAT, start)
            assertEquals(chat.id to PairingMode.CHAT, withTimeout(5_000) { requests.receive() })
            PairingProjection.started(PairingProgressNotice(chat.id, chat.name))
            assertEquals(PairingStep.WAITING_FOR_PEER, NearbyViewModel.pairingViews[chat.id]?.step)

            NearbyViewModel.startPairing(manage, PairingMode.MANAGE, start)
            assertTrue(NearbyViewModel.pairingViews[manage.id]?.active == true, "The second device must enter Pending")
            assertEquals(manage.id to PairingMode.MANAGE, withTimeout(5_000) { requests.receive() })

            NearbyViewModel.cancelPairing(manage.id) { peerId ->
                PairingProjection.canceled(PairingProgressNotice(peerId, manage.name))
                canceled.complete(peerId)
                true
            }
            assertEquals(manage.id, withTimeout(5_000) { canceled.await() })
            assertEquals(PairingStep.CANCELED, NearbyViewModel.pairingViews[manage.id]?.step)
            assertEquals(PairingStep.WAITING_FOR_PEER, NearbyViewModel.pairingViews[chat.id]?.step)
        } finally {
            for (device in listOf(chat, manage)) {
                PairingProjection.canceled(PairingProgressNotice(device.id, device.name))
                NearbyViewModel.pairingViews.remove(device.id)
            }
            finishChatStart.complete(Unit)
        }
    }
}
