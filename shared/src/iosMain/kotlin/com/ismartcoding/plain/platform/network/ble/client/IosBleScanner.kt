package com.ismartcoding.plain.platform.network.ble.client

import com.ismartcoding.plain.features.nearby.RustBleAdvertisement
import com.ismartcoding.plain.lib.logcat.LogCat
import com.ismartcoding.plain.platform.system.IosBluetoothMonitor
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.withTimeoutOrNull
import platform.CoreBluetooth.CBCentralManager
import platform.CoreBluetooth.CBCentralManagerDelegateProtocol
import platform.CoreBluetooth.CBManager
import platform.CoreBluetooth.CBManagerStatePoweredOn
import platform.CoreBluetooth.CBPeripheral
import platform.CoreBluetooth.CBUUID
import platform.Foundation.NSError
import platform.Foundation.NSLock
import platform.Foundation.NSNumber
import platform.darwin.NSObject
import kotlin.time.Duration.Companion.milliseconds
import kotlin.concurrent.Volatile
import platform.CoreBluetooth.CBAdvertisementDataOverflowServiceUUIDsKey
import platform.CoreBluetooth.CBAdvertisementDataServiceUUIDsKey

object IosBleScanner : BleScanner {

    private var centralManager: CBCentralManager? = null
    private val delegate = CentralDelegate()
    internal val monitor = IosBluetoothMonitor(CBManager.authorization) { ensureCentralManager() }

    private val allDevices = mutableMapOf<String, IosBleGattClient>()
    private val pendingConnections = mutableMapOf<String, CompletableDeferred<Boolean>>()
    private class Scan(val clientId: String?, val emit: (IosBleGattClient) -> Unit)
    private val scans = mutableSetOf<Scan>()
    private var stateChangeCallback: (() -> Unit)? = null

    // Scan lifecycle state, guarded by [scanLock]. The lock serializes the
    // scan flow's setup/teardown against pauseScan/resumeScan calls coming
    // from GATT users on other coroutines, so a resume can never restart the
    // radio after the flow has closed (and vice versa).
    private val scanLock = NSLock()
    private var activeFilter: Set<String>? = null
    private var pauseCount = 0

    private inline fun <T> withScanLock(block: () -> T): T {
        scanLock.lock()
        try {
            return block()
        } finally {
            scanLock.unlock()
        }
    }

    @Volatile
    var isScanning = false
        private set

    private fun ensureCentralManager(): CBCentralManager {
        return centralManager ?: CBCentralManager(delegate, null).also { centralManager = it }
    }

    override fun isReadyToUse(): Boolean {
        return ensureCentralManager().state == CBManagerStatePoweredOn
    }

    override fun isAdvertiseReady(): Boolean = isReadyToUse()

    override suspend fun ensurePermission(): Boolean {
        val manager = ensureCentralManager()
        if (manager.state == CBManagerStatePoweredOn) return true
        val deferred = CompletableDeferred<Boolean>()
        stateChangeCallback = {
            val state = manager.state
            if (state == CBManagerStatePoweredOn) {
                deferred.complete(true)
            } else if (state != 0L && state != 1L) {
                deferred.complete(false)
            }
        }
        // Long enough for the user to answer the one-time system prompt.
        return withTimeoutOrNull(60_000L.milliseconds) { deferred.await() } ?: false
    }

    override fun scan(clientId: String?): Flow<BleGattClient> = callbackFlow<BleGattClient> {
        if (!isReadyToUse()) {
            close()
            return@callbackFlow
        }
        val scan = Scan(clientId) { trySend(it) }
        withScanLock {
            scans.add(scan)
            updateRadio()
        }
        awaitClose {
            withScanLock {
                scans.remove(scan)
                updateRadio()
            }
        }
    }.flowOn(Dispatchers.Main)

    private fun updateRadio() {
        if (scans.isEmpty() || pauseCount > 0) {
            if (isScanning) ensureCentralManager().stopScan()
            isScanning = false
            activeFilter = null
            return
        }
        val filter = if (scans.any { it.clientId == null }) null else scans.mapNotNull { it.clientId }.toSet()
        if (isScanning && filter == activeFilter) return
        ensureCentralManager().scanForPeripheralsWithServices(filter?.map { CBUUID.UUIDWithString(it) }, null)
        activeFilter = filter
        isScanning = true
    }

    override fun pauseScan() = withScanLock {
        pauseCount++
        updateRadio()
    }

    override fun resumeScan() = withScanLock {
        if (pauseCount > 0) pauseCount--
        updateRadio()
    }

    override fun isScanPaused(): Boolean = withScanLock { pauseCount > 0 }

    private fun serviceUuids(advertisementData: Map<Any?, *>): List<String> =
        listOf(CBAdvertisementDataServiceUUIDsKey, CBAdvertisementDataOverflowServiceUUIDsKey)
            .flatMap { (advertisementData[it] as? List<*>).orEmpty() }
            .mapNotNull { (it as? CBUUID)?.UUIDString }

    override fun createClient(clientId: String): BleGattClient? = withScanLock { allDevices[clientId] }

    suspend fun connectPeripheral(client: IosBleGattClient): Boolean {
        if (client.isConnected()) return true
        val manager = ensureCentralManager()
        val deferred = CompletableDeferred<Boolean>()
        // The peripheral UUID is the connection key on iOS — keep using it for
        // pendingConnections (which the CentralDelegate keys off of).
        val connectionKey = client.peripheral.identifier.UUIDString
        pendingConnections[connectionKey] = deferred
        manager.connectPeripheral(client.peripheral, null)
        val result = withTimeoutOrNull(10_000L.milliseconds) { deferred.await() }
        pendingConnections.remove(connectionKey)
        return result == true
    }

    override fun teardownConnection(device: BleGattClient) {
        if (device is IosBleGattClient) {
            ensureCentralManager().cancelPeripheralConnection(device.peripheral)
        }
    }

    internal fun onStateChanged() {
        stateChangeCallback?.invoke()
    }

    internal fun onPeripheralDiscovered(
        peripheral: CBPeripheral,
        rssi: NSNumber,
        advertisementData: Map<Any?, *>,
    ) {
        val id = RustBleAdvertisement.decode(serviceUuids(advertisementData)) ?: return
        val (client, subscribers) = withScanLock {
            if (pauseCount > 0) return
            val interested = scans.filter { it.clientId == null || it.clientId == id }
            if (interested.isEmpty()) return
            val existing = allDevices[id]
            val client = if (existing?.peripheral === peripheral) existing else {
                IosBleGattClient(peripheral = peripheral, rssi = rssi.intValue, id = id).also { allDevices[id] = it }
            }
            client.rssi = rssi.intValue
            client to interested
        }
        subscribers.forEach { it.emit(client) }
    }

    internal fun onPeripheralConnected(peripheral: CBPeripheral) {
        val id = peripheral.identifier.UUIDString
        pendingConnections[id]?.complete(true)
    }

    internal fun onPeripheralDisconnected(peripheral: CBPeripheral) {
        val id = peripheral.identifier.UUIDString
        pendingConnections[id]?.complete(false)
        val disconnected = withScanLock { allDevices.values.filter { it.peripheral.identifier.UUIDString == id } }
        disconnected.forEach { it.onDisconnected() }
    }
}

private class CentralDelegate : NSObject(), CBCentralManagerDelegateProtocol {
    override fun centralManagerDidUpdateState(central: CBCentralManager) {
        LogCat.d("BLE central manager state: ${central.state}")
        IosBleScanner.monitor.update(central.state)
        IosBleScanner.onStateChanged()
    }

    override fun centralManager(
        central: CBCentralManager,
        didDiscoverPeripheral: CBPeripheral,
        advertisementData: Map<Any?, *>,
        RSSI: NSNumber,
    ) {
        IosBleScanner.onPeripheralDiscovered(didDiscoverPeripheral, RSSI, advertisementData)
    }

    override fun centralManager(
        central: CBCentralManager,
        didConnectPeripheral: CBPeripheral,
    ) {
        LogCat.d("BLE peripheral connected: ${didConnectPeripheral.identifier.UUIDString}")
        IosBleScanner.onPeripheralConnected(didConnectPeripheral)
    }

    override fun centralManager(
        central: CBCentralManager,
        didDisconnectPeripheral: CBPeripheral,
        error: NSError?,
    ) {
        LogCat.d("BLE peripheral disconnected: ${didDisconnectPeripheral.identifier.UUIDString}")
        IosBleScanner.onPeripheralDisconnected(didDisconnectPeripheral)
    }
}
