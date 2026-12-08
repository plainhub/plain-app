@file:OptIn(ExperimentalForeignApi::class)

package com.ismartcoding.plain.platform.network.ble.client

import com.ismartcoding.plain.platform.network.ble.BleFragmentIo
import com.ismartcoding.plain.platform.network.ble.BleFragmentLink
import com.ismartcoding.plain.platform.network.ble.BleTransportLink
import com.ismartcoding.plain.platform.network.ble.BleUuids
import com.ismartcoding.plain.platform.network.ble.IosL2capLink
import com.ismartcoding.plain.lib.toByteArray
import com.ismartcoding.plain.lib.toNSData
import com.ismartcoding.plain.lib.logcat.LogCat
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.ObjCSignatureOverride
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import platform.CoreBluetooth.CBCharacteristic
import platform.CoreBluetooth.CBCharacteristicWriteWithResponse
import platform.CoreBluetooth.CBL2CAPChannel
import platform.CoreBluetooth.CBPeripheral
import platform.CoreBluetooth.CBPeripheralDelegateProtocol
import platform.CoreBluetooth.CBPeripheralStateConnected
import platform.CoreBluetooth.CBPeripheralStateDisconnected
import platform.CoreBluetooth.CBService
import platform.CoreBluetooth.CBUUID
import platform.Foundation.NSError
import platform.darwin.NSObject
import kotlin.time.Duration.Companion.milliseconds

class IosBleGattClient(
    val peripheral: CBPeripheral,
    override var rssi: Int = 0,
    override val id: String,
) : BleGattClient {

    override val name: String? get() = peripheral.name

    private val delegate = PeripheralDelegate(this)
    private var servicesDiscovered = false
    private var serviceDiscoveryDeferred: CompletableDeferred<Boolean>? = null
    private var charDiscoveryDeferred: CompletableDeferred<Boolean>? = null
    private var readDeferred: CompletableDeferred<ByteArray?>? = null
    private var writeDeferred: CompletableDeferred<Boolean>? = null
    private var notifyDeferred: CompletableDeferred<Boolean>? = null
    private val notifications = mutableMapOf<String, Channel<ByteArray>>()
    private var channelDeferred: CompletableDeferred<CBL2CAPChannel?>? = null
    private var link: IosL2capLink? = null
    private var disconnecting: CompletableDeferred<Unit>? = null
    private val characteristics = mutableMapOf<String, CBCharacteristic>()

    init {
        peripheral.delegate = delegate
    }

    override fun isConnected(): Boolean = peripheral.state == CBPeripheralStateConnected

    override suspend fun ensureConnected(retries: Int): Boolean {
        val pendingDisconnect = disconnecting
        if (pendingDisconnect != null &&
            withTimeoutOrNull(5_000L.milliseconds) { pendingDisconnect.await() } == null
        ) return false
        if (isConnected() && servicesDiscovered) return true
        for (attempt in 0..retries) {
            LogCat.d("ensureConnected: attempt $attempt for $id")
            val connected = IosBleScanner.connectPeripheral(this)
            if (connected && discoverServicesAndCharacteristics()) {
                servicesDiscovered = true
                return true
            }
        }
        return false
    }

    override suspend fun openTransport(): BleTransportLink {
        link?.close()
        link = null
        val bytes = readPsm()
        val psm = bytes?.takeIf { it.size >= 2 }?.let {
            ((it[0].toInt() and 0xff) or ((it[1].toInt() and 0xff) shl 8)).toUShort()
        }
        if (psm != null && psm != 0.toUShort()) {
            val opened = try {
                openChannel(psm)
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                null
            }
            if (opened != null) return opened
            LogCat.w("BLE L2CAP open failed for $id, using GATT fragments")
        }
        return BleFragmentLink(FragmentIo())
    }

    private suspend fun openChannel(psm: UShort): BleTransportLink? {
        val opened = CompletableDeferred<CBL2CAPChannel?>()
        channelDeferred = opened
        val live = try {
            withContext(Dispatchers.Main) { peripheral.openL2CAPChannel(psm) }
            withTimeoutOrNull(5_000L.milliseconds) { opened.await() }
        } finally {
            channelDeferred = null
        } ?: return null
        val created = withContext(Dispatchers.Main) {
            val input = live.inputStream ?: return@withContext null
            val output = live.outputStream ?: return@withContext null
            IosL2capLink.open(input, output)
        } ?: return null
        link = created
        return created
    }

    private inner class FragmentIo : BleFragmentIo {
        override val writeLimit: Int
            get() = peripheral.maximumWriteValueLengthForType(CBCharacteristicWriteWithResponse).toInt().coerceIn(8, 512)

        override suspend fun setNotify(channel: Int, enable: Boolean): Boolean {
            val uuid = BleUuids.charUuid(channel).lowercase()
            val char = characteristics[uuid] ?: return false
            if (enable) notifications[uuid] = Channel(64) else notifications.remove(uuid)?.close()
            val done = CompletableDeferred<Boolean>()
            notifyDeferred = done
            withContext(Dispatchers.Main) { peripheral.setNotifyValue(enable, char) }
            val ok = withTimeoutOrNull(5_000L.milliseconds) { done.await() } == true
            notifyDeferred = null
            return ok
        }

        override suspend fun write(channel: Int, frame: ByteArray): Boolean {
            val char = characteristics[BleUuids.charUuid(channel).lowercase()] ?: return false
            val done = CompletableDeferred<Boolean>()
            writeDeferred = done
            withContext(Dispatchers.Main) {
                peripheral.writeValue(frame.toNSData(), char, CBCharacteristicWriteWithResponse)
            }
            val ok = withTimeoutOrNull(5_000L.milliseconds) { done.await() } == true
            writeDeferred = null
            return ok
        }

        override suspend fun wait(channel: Int, timeoutMs: Long): ByteArray? {
            val queue = notifications[BleUuids.charUuid(channel).lowercase()] ?: return null
            return withTimeoutOrNull(timeoutMs.milliseconds) { queue.receive() }
        }
    }

    override fun disconnect() {
        if (peripheral.state == CBPeripheralStateDisconnected || disconnecting != null) {
            clearConnectionState()
            return
        }
        disconnecting = CompletableDeferred()
        clearConnectionState()
        IosBleScanner.teardownConnection(this)
    }

    internal fun onDisconnected() {
        clearConnectionState()
        disconnecting?.complete(Unit)
        disconnecting = null
    }

    private fun clearConnectionState() {
        servicesDiscovered = false
        characteristics.clear()
        link?.close()
        link = null
        readDeferred?.complete(null)
        channelDeferred?.complete(null)
    }

    private suspend fun discoverServicesAndCharacteristics(): Boolean {
        val serviceDeferred = CompletableDeferred<Boolean>()
        serviceDiscoveryDeferred = serviceDeferred
        peripheral.discoverServices(listOf(CBUUID.UUIDWithString(id)))
        val serviceOk = withTimeoutOrNull(10_000L.milliseconds) { serviceDeferred.await() } == true
        serviceDiscoveryDeferred = null
        if (!serviceOk) return false

        val service = peripheral.services?.firstOrNull {
            (it as CBService).UUID.UUIDString.equals(id, ignoreCase = true)
        } as? CBService ?: return false

        val charDeferred = CompletableDeferred<Boolean>()
        charDiscoveryDeferred = charDeferred
        peripheral.discoverCharacteristics(
            listOf(
                CBUUID.UUIDWithString(BleUuids.PSM_CHAR_UUID),
                CBUUID.UUIDWithString(BleUuids.NEARBY_CHAR_UUID),
                CBUUID.UUIDWithString(BleUuids.HTTP_CHAR_UUID),
            ),
            forService = service,
        )
        val charOk = withTimeoutOrNull(10_000L.milliseconds) { charDeferred.await() } == true
        charDiscoveryDeferred = null
        return charOk
    }

    private suspend fun readPsm(): ByteArray? {
        val char = characteristics[BleUuids.PSM_CHAR_UUID.lowercase()] ?: return null
        val deferred = CompletableDeferred<ByteArray?>()
        readDeferred = deferred
        peripheral.readValueForCharacteristic(char)
        val result = withTimeoutOrNull(10_000L.milliseconds) { deferred.await() }
        readDeferred = null
        return result
    }

    internal fun onServicesDiscovered(error: NSError?) {
        serviceDiscoveryDeferred?.complete(error == null)
    }

    internal fun onCharacteristicsDiscovered(error: NSError?) {
        peripheral.services?.forEach { svc ->
            val service = svc as CBService
            service.characteristics?.forEach { ch ->
                val char = ch as CBCharacteristic
                characteristics[char.UUID.UUIDString.lowercase()] = char
            }
        }
        charDiscoveryDeferred?.complete(error == null)
    }

    internal fun onCharacteristicUpdated(char: CBCharacteristic, error: NSError?) {
        val uuid = char.UUID.UUIDString.lowercase()
        val pending = readDeferred
        if (pending != null && pending.isActive && uuid == BleUuids.PSM_CHAR_UUID.lowercase()) {
            pending.complete(if (error == null) char.value?.toByteArray() else null)
            return
        }
        if (error == null) notifications[uuid]?.trySend(char.value?.toByteArray() ?: return)
    }

    internal fun onCharacteristicWritten(error: NSError?) {
        writeDeferred?.complete(error == null)
    }

    internal fun onNotificationState(error: NSError?) {
        notifyDeferred?.complete(error == null)
    }

    internal fun onChannelOpened(channel: CBL2CAPChannel?, error: NSError?) {
        channelDeferred?.complete(if (error == null) channel else null)
    }
}

private class PeripheralDelegate(private val client: IosBleGattClient) : NSObject(),
    CBPeripheralDelegateProtocol {
    override fun peripheral(peripheral: CBPeripheral, didDiscoverServices: NSError?) {
        client.onServicesDiscovered(didDiscoverServices)
    }

    override fun peripheral(
        peripheral: CBPeripheral,
        didDiscoverCharacteristicsForService: CBService,
        error: NSError?,
    ) {
        client.onCharacteristicsDiscovered(error)
    }

    @ObjCSignatureOverride
    override fun peripheral(
        peripheral: CBPeripheral,
        didUpdateValueForCharacteristic: CBCharacteristic,
        error: NSError?,
    ) {
        client.onCharacteristicUpdated(didUpdateValueForCharacteristic, error)
    }

    @ObjCSignatureOverride
    override fun peripheral(
        peripheral: CBPeripheral,
        didWriteValueForCharacteristic: CBCharacteristic,
        error: NSError?,
    ) {
        client.onCharacteristicWritten(error)
    }

    @ObjCSignatureOverride
    override fun peripheral(
        peripheral: CBPeripheral,
        didUpdateNotificationStateForCharacteristic: CBCharacteristic,
        error: NSError?,
    ) {
        client.onNotificationState(error)
    }

    @ObjCSignatureOverride
    override fun peripheral(
        peripheral: CBPeripheral,
        didOpenL2CAPChannel: CBL2CAPChannel?,
        error: NSError?,
    ) {
        client.onChannelOpened(didOpenL2CAPChannel, error)
    }
}
