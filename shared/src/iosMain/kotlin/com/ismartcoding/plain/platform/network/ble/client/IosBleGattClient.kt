@file:OptIn(ExperimentalForeignApi::class)

package com.ismartcoding.plain.platform.network.ble.client

import com.ismartcoding.plain.platform.network.ble.BleService
import com.ismartcoding.plain.platform.network.ble.BleUuids
import com.ismartcoding.plain.lib.toByteArray
import com.ismartcoding.plain.lib.toNSData
import com.ismartcoding.plain.lib.logcat.LogCat
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.ObjCSignatureOverride
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.withTimeoutOrNull
import platform.CoreBluetooth.CBCharacteristic
import platform.CoreBluetooth.CBPeripheral
import platform.CoreBluetooth.CBPeripheralDelegateProtocol
import platform.CoreBluetooth.CBPeripheralStateConnected
import platform.CoreBluetooth.CBPeripheralStateDisconnected
import platform.CoreBluetooth.CBService
import platform.CoreBluetooth.CBUUID
import platform.Foundation.NSError
import platform.darwin.NSObject
import kotlin.time.Duration.Companion.milliseconds
import com.ismartcoding.plain.platform.system.PlatformLock
import kotlinx.coroutines.channels.Channel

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

    private var writeDeferred: CompletableDeferred<Boolean>? = null
    private var readDeferred: CompletableDeferred<ByteArray?>? = null
    private var notifyStateDeferred: CompletableDeferred<Boolean>? = null
    private val notificationLock = PlatformLock()
    private var disconnecting: CompletableDeferred<Unit>? = null
    private val notifications = mutableMapOf<String, Channel<ByteArray>>()
    override val maximumWriteValueLength: Int get() = minOf(512, peripheral.maximumWriteValueLengthForType(0L).toInt())

    private val characteristics = mutableMapOf<String, CBCharacteristic>()

    init {
        peripheral.delegate = delegate
    }

    override fun isConnected(): Boolean = peripheral.state == CBPeripheralStateConnected

    override suspend fun ensureConnected(retries: Int): Boolean {
        val pendingDisconnect = notificationLock.withLock { disconnecting }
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
        val allCharUuids = listOf(
            BleUuids.NEARBY_CHAR_UUID,
            BleUuids.HTTP_CHAR_UUID,
        ).map { CBUUID.UUIDWithString(it) }
        peripheral.discoverCharacteristics(allCharUuids, forService = service)
        val charOk = withTimeoutOrNull(10_000L.milliseconds) { charDeferred.await() } == true
        charDiscoveryDeferred = null
        return charOk
    }

    private fun getCharacteristic(service: BleService): CBCharacteristic? {
        characteristics[service.charUuid]?.let { return it }
        val cbService = peripheral.services?.firstOrNull {
            (it as CBService).UUID.UUIDString.equals(id, ignoreCase = true)
        } as? CBService ?: return null
        val char = cbService.characteristics?.firstOrNull {
            (it as CBCharacteristic).UUID.UUIDString.equals(service.charUuid, ignoreCase = true)
        } as? CBCharacteristic
        if (char != null) {
            characteristics[service.charUuid] = char
        }
        return char
    }

    override suspend fun writeCharacteristic(service: BleService, value: ByteArray): Boolean {
        val char = getCharacteristic(service) ?: return false
        val data = value.toNSData()
        val deferred = CompletableDeferred<Boolean>()
        writeDeferred = deferred
        peripheral.writeValue(data, forCharacteristic = char, type = 0L)
        val result = withTimeoutOrNull(5_000L.milliseconds) { deferred.await() }
        writeDeferred = null
        return result == true
    }

    override suspend fun readCharacteristic(service: BleService): ByteArray? {
        val char = getCharacteristic(service) ?: return null
        val deferred = CompletableDeferred<ByteArray?>()
        readDeferred = deferred
        peripheral.readValueForCharacteristic(char)
        val result = withTimeoutOrNull(10_000L.milliseconds) { deferred.await() }
        readDeferred = null
        return result
    }

    override suspend fun setNotification(service: BleService, enable: Boolean): Boolean {
        val char = getCharacteristic(service) ?: return false
        val deferred = CompletableDeferred<Boolean>()
        notifyStateDeferred = deferred
        val key = service.charUuid.lowercase()
        notificationLock.withLock {
            if (enable) notifications.put(key, Channel(64))?.close()
            else notifications.remove(key)?.close()
        }
        peripheral.setNotifyValue(enable, char)
        val result = withTimeoutOrNull(5_000L.milliseconds) { deferred.await() }
        notifyStateDeferred = null
        return result == true
    }

    override suspend fun waitForNotification(service: BleService, timeoutMs: Long): ByteArray? {
        val queue = notificationLock.withLock { notifications[service.charUuid.lowercase()] } ?: return null
        return withTimeoutOrNull(timeoutMs) { queue.receive() }
    }

    override fun disconnect() {
        val disconnect = notificationLock.withLock {
            if (peripheral.state == CBPeripheralStateDisconnected || disconnecting != null) return@withLock false
            disconnecting = CompletableDeferred()
            true
        }
        clearConnectionState()
        if (disconnect) IosBleScanner.teardownConnection(this)
    }

    internal fun onDisconnected() {
        clearConnectionState()
        notificationLock.withLock {
            disconnecting?.complete(Unit)
            disconnecting = null
        }
    }

    private fun clearConnectionState() {
        servicesDiscovered = false
        characteristics.clear()
        notificationLock.withLock { notifications.values.forEach { it.close() }; notifications.clear() }
        writeDeferred?.complete(false)
        readDeferred?.complete(null)
        notifyStateDeferred?.complete(false)
    }

    internal fun onServicesDiscovered(error: NSError?) {
        serviceDiscoveryDeferred?.complete(error == null)
    }

    internal fun onCharacteristicsDiscovered(error: NSError?) {
        peripheral.services?.forEach { svc ->
            val service = svc as CBService
            service.characteristics?.forEach { ch ->
                val char = ch as CBCharacteristic
                characteristics[char.UUID.UUIDString] = char
            }
        }
        charDiscoveryDeferred?.complete(error == null)
    }

    internal fun onCharacteristicWrite(error: NSError?) {
        writeDeferred?.complete(error == null)
    }

    internal fun onCharacteristicUpdated(char: CBCharacteristic, error: NSError?) {
        val value = if (error == null) {
            char.value?.toByteArray()
        } else null

        val queue = notificationLock.withLock { notifications[char.UUID.UUIDString.lowercase()] }
        if (queue != null && char.isNotifying()) {
            if (value == null) queue.close(IllegalStateException("BLE notification failed"))
            else if (queue.trySend(value).isFailure) queue.close(IllegalStateException("BLE notification queue overflow"))
            return
        }

        val readDeferred = readDeferred
        if (readDeferred != null && readDeferred.isActive) {
            readDeferred.complete(value)
        }
    }

    internal fun onNotificationStateChanged(error: NSError?) {
        notifyStateDeferred?.complete(error == null)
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
        client.onCharacteristicWrite(error)
    }

    @ObjCSignatureOverride
    override fun peripheral(
        peripheral: CBPeripheral,
        didUpdateNotificationStateForCharacteristic: CBCharacteristic,
        error: NSError?,
    ) {
        client.onNotificationStateChanged(error)
    }
}
