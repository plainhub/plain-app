@file:OptIn(ExperimentalForeignApi::class)

package com.ismartcoding.plain.platform.network.ble.server

import com.ismartcoding.plain.platform.network.ble.BleUuids
import com.ismartcoding.plain.platform.network.ble.IosL2capLink
import com.ismartcoding.plain.lib.toByteArray
import com.ismartcoding.plain.lib.toNSData
import com.ismartcoding.plain.lib.logcat.LogCat
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.ObjCSignatureOverride
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import platform.CoreBluetooth.CBATTErrorSuccess
import platform.CoreBluetooth.CBATTRequest
import platform.CoreBluetooth.CBCentral
import platform.CoreBluetooth.CBCharacteristic
import platform.CoreBluetooth.CBAttributePermissionsReadable
import platform.CoreBluetooth.CBAttributePermissionsWriteable
import platform.CoreBluetooth.CBCharacteristicPropertyNotify
import platform.CoreBluetooth.CBCharacteristicPropertyRead
import platform.CoreBluetooth.CBCharacteristicPropertyWrite
import platform.CoreBluetooth.CBL2CAPChannel
import platform.CoreBluetooth.CBMutableCharacteristic
import platform.CoreBluetooth.CBMutableService
import platform.CoreBluetooth.CBPeripheralManager
import platform.CoreBluetooth.CBPeripheralManagerDelegateProtocol
import platform.CoreBluetooth.CBManagerStatePoweredOn
import platform.CoreBluetooth.CBUUID
import platform.CoreBluetooth.CBService
import platform.Foundation.NSError
import platform.darwin.NSObject
import com.ismartcoding.plain.platform.system.PlatformLock
import platform.CoreBluetooth.CBAdvertisementDataServiceUUIDsKey

class IosBleGattServer(
    private val createManager: (CBPeripheralManagerDelegateProtocol) -> CBPeripheralManager = { CBPeripheralManager(it, null) },
) : BleGattServer {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val protocol = BleServerProtocol()
    private var peripheralManager: CBPeripheralManager? = null
    private var delegate: PeripheralManagerDelegate? = null
    private var serviceAdded = false
    private var advertising = false
    private var servicePending = false
    private var publishing = false
    private var publishFailed = false
    private var pendingService: CBMutableService? = null
    private var publishedPsm: UShort? = null
    private var nearbyCharacteristic: CBMutableCharacteristic? = null
    private var httpCharacteristic: CBMutableCharacteristic? = null
    private class FragmentPeer(val central: CBCentral, val session: BleFragmentSession) {
        val sending = Mutex()
    }
    private val fragments = mutableMapOf<String, FragmentPeer>()
    private val notifying = Mutex()
    internal var pendingReady: CompletableDeferred<Unit>? = null
    private data class Advertising(val revision: Long = 0, val serviceUuid: String? = null, val closed: Boolean = false)
    private val desired = MutableStateFlow(Advertising())
    private val linkLock = PlatformLock()
    private class Holder(val session: BleServerSession, val link: IosL2capLink)
    private val links = mutableMapOf<String, Holder>()

    override fun start(serviceUuid: String, revision: Long) {
        var next: Advertising
        while (true) {
            val previous = desired.value
            check(!previous.closed && revision > previous.revision) { "BLE advertiser closed or stale" }
            next = Advertising(revision, serviceUuid)
            if (desired.compareAndSet(previous, next)) break
        }
        val command = next
        scope.launch(Dispatchers.Main.immediate) {
            if (desired.value !== command) return@launch
            val manager = peripheralManager
            if (manager == null) {
                val created = PeripheralManagerDelegate(this@IosBleGattServer)
                delegate = created
                peripheralManager = createManager(created)
            } else if (manager.state == CBManagerStatePoweredOn) {
                onManagerReady(manager)
            }
        }
    }

    override fun stop() {
        while (true) {
            val previous = desired.value
            if (previous.closed || desired.compareAndSet(previous, previous.copy(serviceUuid = null, closed = true))) break
        }
        closeLinks()
        scope.launch(Dispatchers.Main.immediate) {
            pendingReady?.complete(Unit)
            val manager = peripheralManager
            peripheralManager = null
            delegate = null
            advertising = false
            serviceAdded = false
            servicePending = false
            publishing = false
            publishFailed = false
            pendingService = null
            nearbyCharacteristic = null
            httpCharacteristic = null
            val psm = publishedPsm
            publishedPsm = null
            manager?.stopAdvertising()
            if (psm != null) manager?.unpublishL2CAPChannel(psm)
            manager?.removeAllServices()
        }
    }

    override fun sendNearby(mac: String, body: ByteArray): Boolean {
        if (desired.value.closed) return false
        linkLock.withLock { links[mac] }?.let { holder ->
            holder.session.nearbyNotification(body)?.let { return holder.link.sendRaw(it) }
        }
        val peer = linkLock.withLock { fragments[mac] } ?: return false
        val message = peer.session.nearbyNotification(body) ?: return false
        sendFragments(mac, peer, message)
        return true
    }

    private fun dataCharacteristic(uuid: String): CBMutableCharacteristic =
        CBMutableCharacteristic(
            CBUUID.UUIDWithString(uuid),
            CBCharacteristicPropertyWrite or CBCharacteristicPropertyNotify,
            null,
            CBAttributePermissionsWriteable,
        )

    private fun setupService(manager: CBPeripheralManager) {
        val service = CBMutableService(CBUUID.UUIDWithString(checkNotNull(desired.value.serviceUuid)), true)
        val characteristics = mutableListOf<CBMutableCharacteristic>()
        publishedPsm?.let { psm ->
            val value = byteArrayOf((psm.toInt() and 0xff).toByte(), ((psm.toInt() shr 8) and 0xff).toByte())
            characteristics += CBMutableCharacteristic(
                CBUUID.UUIDWithString(BleUuids.PSM_CHAR_UUID),
                CBCharacteristicPropertyRead,
                value.toNSData(),
                CBAttributePermissionsReadable,
            )
        }
        nearbyCharacteristic = dataCharacteristic(BleUuids.NEARBY_CHAR_UUID)
        httpCharacteristic = dataCharacteristic(BleUuids.HTTP_CHAR_UUID)
        characteristics += nearbyCharacteristic!!
        characteristics += httpCharacteristic!!
        service.setCharacteristics(characteristics)
        pendingService = service
        manager.addService(service)
    }

    private fun startAdvertising(manager: CBPeripheralManager) {
        val command = desired.value
        if (command.closed || peripheralManager != manager) return
        val serviceUuid = command.serviceUuid ?: return
        manager.startAdvertising(mapOf<Any?, Any?>(
            CBAdvertisementDataServiceUUIDsKey to listOf(CBUUID.UUIDWithString(serviceUuid)),
        ))
        advertising = true
    }

    internal fun onManagerReady(manager: CBPeripheralManager) {
        if (desired.value.closed || peripheralManager != manager) return
        if (manager.state != CBManagerStatePoweredOn) {
            serviceAdded = false
            servicePending = false
            advertising = false
            publishing = false
            publishFailed = false
            pendingService = null
            nearbyCharacteristic = null
            httpCharacteristic = null
            val psm = publishedPsm
            publishedPsm = null
            if (psm != null) manager.unpublishL2CAPChannel(psm)
            pendingReady?.complete(Unit)
            closeLinks()
            return
        }
        when {
            publishedPsm == null && !publishing && !publishFailed -> {
                publishing = true
                manager.publishL2CAPChannelWithEncryption(false)
            }
            (publishedPsm != null || publishFailed) && !serviceAdded && !servicePending -> {
                servicePending = true
                setupService(manager)
            }
            serviceAdded && !advertising -> startAdvertising(manager)
        }
    }

    internal fun onPublished(manager: CBPeripheralManager, psm: UShort, error: NSError?) {
        publishing = false
        if (desired.value.closed || peripheralManager != manager) {
            if (error == null) manager.unpublishL2CAPChannel(psm)
            return
        }
        if (error != null) {
            LogCat.e("BLE L2CAP publish failed: ${error.localizedDescription}")
            publishFailed = true
            if (!serviceAdded && !servicePending) {
                servicePending = true
                setupService(manager)
            }
            return
        }
        publishedPsm = psm
        if (!serviceAdded && !servicePending) {
            servicePending = true
            setupService(manager)
        }
    }

    internal fun onServiceAdded(manager: CBPeripheralManager, service: CBService, error: NSError?) {
        if (desired.value.closed || peripheralManager != manager || pendingService != service) return
        pendingService = null
        servicePending = false
        if (error != null) {
            LogCat.e("BLE GATT server add service failed: ${error.localizedDescription}")
            return
        }
        serviceAdded = true
        if (!advertising) startAdvertising(manager)
    }

    internal fun onAdvertisingStarted(manager: CBPeripheralManager, error: NSError?) {
        if (desired.value.closed || peripheralManager != manager) {
            manager.stopAdvertising()
            return
        }
        if (error != null) LogCat.e("BLE advertising failed: ${error.localizedDescription}")
        else LogCat.d("BLE advertising started successfully")
    }

    internal fun onChannelOpened(channel: CBL2CAPChannel?, error: NSError?) {
        if (desired.value.closed || error != null || channel == null) {
            LogCat.e("BLE L2CAP open failed: ${error?.localizedDescription}")
            return
        }
        val address = channel.peer?.identifier?.UUIDString
        if (address.isNullOrEmpty()) {
            LogCat.e("BLE L2CAP channel has no peer")
            return
        }
        val link = IosL2capLink.open(channel)
        if (link == null) {
            LogCat.e("BLE L2CAP channel has no streams")
            return
        }
        val session = BleServerSession(protocol, address)
        val holder = Holder(session, link)
        linkLock.withLock { links.put(address, holder)?.link?.close() }
        scope.launch {
            try {
                while (true) {
                    val chunk = link.readChunk() ?: break
                    val replies = try {
                        session.push(chunk)
                    } catch (canceled: CancellationException) {
                        throw canceled
                    } catch (failure: Exception) {
                        LogCat.e("BLE exchange failed: ${failure.message}")
                        break
                    }
                    for (reply in replies) {
                        if (!link.sendRaw(reply)) break
                    }
                }
            } finally {
                link.close()
                session.close()
                linkLock.withLock { if (links[address] === holder) links.remove(address) }
            }
        }
    }

    internal fun onWriteRequests(manager: CBPeripheralManager, requests: List<CBATTRequest>) {
        if (desired.value.closed || peripheralManager != manager) return
        for (request in requests) {
            val channel = BleUuids.channelName(request.characteristic.UUID.UUIDString)
            val central = request.central
            val address = central.identifier.UUIDString
            val value = request.value?.toByteArray()
            if (channel == null || value == null || request.offset.toInt() != 0) {
                manager.respondToRequest(request, 6L)
                continue
            }
            val peer = linkLock.withLock {
                fragments.getOrPut(address) { FragmentPeer(central, BleFragmentSession(protocol, address)) }
            }
            val message = try {
                peer.session.assemble(channel, value)
            } catch (error: Exception) {
                manager.respondToRequest(request, 6L)
                LogCat.e("BLE GATT fragment failed: ${error.message}")
                continue
            }
            manager.respondToRequest(request, CBATTErrorSuccess)
            if (message != null) sendFragments(address, peer, message, respond = true)
        }
    }

    private fun sendFragments(
        address: String,
        peer: FragmentPeer,
        message: BleFragmentSession.Message,
        respond: Boolean = false,
    ) {
        scope.launch(Dispatchers.Main.immediate) {
            try {
                peer.sending.withLock {
                    val manager = peripheralManager ?: return@withLock
                    val characteristic = if (message.channel == "nearby") nearbyCharacteristic else httpCharacteristic
                    if (characteristic == null || !isCurrent(address, peer, manager)) return@withLock
                    val reply = if (respond) peer.session.respond(message) else message
                    val limit = peer.central.maximumUpdateValueLength.toInt()
                    notifying.withLock {
                        check(BleFragmentSession.send(reply, limit) { frame ->
                            notify(address, peer, manager, characteristic, frame)
                        }) { "BLE GATT notification failed" }
                    }
                }
            } catch (canceled: CancellationException) {
                throw canceled
            } catch (error: Exception) {
                LogCat.e("BLE GATT exchange failed: ${error.message}")
            }
        }
    }

    private fun isCurrent(address: String, peer: FragmentPeer, manager: CBPeripheralManager): Boolean =
        !desired.value.closed && peripheralManager == manager && linkLock.withLock { fragments[address] === peer }

    private suspend fun notify(
        address: String,
        peer: FragmentPeer,
        manager: CBPeripheralManager,
        characteristic: CBMutableCharacteristic,
        frame: ByteArray,
    ): Boolean = withTimeoutOrNull(10_000L) {
        val data = frame.toNSData()
        while (isCurrent(address, peer, manager)) {
            val ready = CompletableDeferred<Unit>()
            pendingReady = ready
            try {
                if (manager.updateValue(data, characteristic, listOf(peer.central))) return@withTimeoutOrNull true
                ready.await()
            } finally {
                pendingReady = null
            }
        }
        false
    } ?: false

    internal fun onReadyToUpdateSubscribers(manager: CBPeripheralManager) {
        if (peripheralManager == manager) pendingReady?.complete(Unit)
    }

    internal fun onUnsubscribe(manager: CBPeripheralManager, central: CBCentral) {
        if (peripheralManager != manager) return
        linkLock.withLock { fragments.remove(central.identifier.UUIDString) }?.session?.close()
        pendingReady?.complete(Unit)
    }

    private fun closeLinks() {
        val open = linkLock.withLock { links.values.toList().also { links.clear() } }
        open.forEach { it.link.close() }
        linkLock.withLock { fragments.values.toList().also { fragments.clear() } }.forEach { it.session.close() }
    }
}

private class PeripheralManagerDelegate(
    private val server: IosBleGattServer,
) : NSObject(), CBPeripheralManagerDelegateProtocol {
    override fun peripheralManagerDidUpdateState(peripheral: CBPeripheralManager) {
        LogCat.d("BLE peripheral manager state: ${peripheral.state}")
        server.onManagerReady(peripheral)
    }

    override fun peripheralManagerDidStartAdvertising(peripheral: CBPeripheralManager, error: NSError?) {
        server.onAdvertisingStarted(peripheral, error)
    }

    override fun peripheralManager(
        peripheral: CBPeripheralManager,
        didAddService: CBService,
        error: NSError?,
    ) {
        server.onServiceAdded(peripheral, didAddService, error)
    }

    @ObjCSignatureOverride
    override fun peripheralManager(
        peripheral: CBPeripheralManager,
        didPublishL2CAPChannel: UShort,
        error: NSError?,
    ) {
        server.onPublished(peripheral, didPublishL2CAPChannel, error)
    }

    @ObjCSignatureOverride
    override fun peripheralManager(
        peripheral: CBPeripheralManager,
        didOpenL2CAPChannel: CBL2CAPChannel?,
        error: NSError?,
    ) {
        server.onChannelOpened(didOpenL2CAPChannel, error)
    }

    override fun peripheralManager(
        peripheral: CBPeripheralManager,
        central: CBCentral,
        didUnsubscribeFromCharacteristic: CBCharacteristic,
    ) {
        server.onUnsubscribe(peripheral, central)
    }

    override fun peripheralManagerIsReadyToUpdateSubscribers(peripheral: CBPeripheralManager) {
        server.onReadyToUpdateSubscribers(peripheral)
    }

    override fun peripheralManager(
        peripheral: CBPeripheralManager,
        didReceiveWriteRequests: List<*>,
    ) {
        @Suppress("UNCHECKED_CAST")
        server.onWriteRequests(peripheral, didReceiveWriteRequests as List<CBATTRequest>)
    }
}
