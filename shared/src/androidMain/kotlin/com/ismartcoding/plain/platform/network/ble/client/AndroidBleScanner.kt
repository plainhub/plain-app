package com.ismartcoding.plain.platform.network.ble.client

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothManager
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanFilter
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import android.os.ParcelUuid
import java.util.concurrent.CopyOnWriteArrayList
import com.ismartcoding.plain.appContext
import com.ismartcoding.plain.platform.network.ble.BleUuids
import com.ismartcoding.plain.features.nearby.RustBleAdvertisement
import com.ismartcoding.plain.features.bluetooth.client.BluetoothPermission
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.mapNotNull
import com.ismartcoding.plain.lib.extensions.hasPermission
import com.ismartcoding.plain.platform.isSPlus
import com.ismartcoding.plain.lib.logcat.LogCat
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.channels.awaitClose
import android.bluetooth.BluetoothDevice

object AndroidBleScanner : BleScanner {

    // Mutated from BLE scan callbacks, which the system can invoke on different
    // background threads concurrently, so a plain mutableListOf (ArrayList) is
    // not safe here.
    private val allDevices = CopyOnWriteArrayList<AndroidBleGattClient>()

    private val scans = mutableMapOf<ScanCallback, ScanFilter>()
    private var pauseCount = 0

    fun getBluetoothAdapter(): BluetoothAdapter {
        val manager = appContext.getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager
        return manager.adapter
    }

    override fun isReadyToUse(): Boolean {
        if (isSPlus()) {
            return appContext.hasPermission(Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT)
        }
        return getBluetoothAdapter().isEnabled && appContext.hasPermission(Manifest.permission.ACCESS_FINE_LOCATION)
    }

    override fun isAdvertiseReady(): Boolean {
        if (!isReadyToUse()) return false
        if (isSPlus() && !appContext.hasPermission(Manifest.permission.BLUETOOTH_ADVERTISE)) return false
        return true
    }

    fun isBlePermissionGranted(): Boolean {
        if (isSPlus()) {
            return appContext.hasPermission(
                Manifest.permission.BLUETOOTH_SCAN,
                Manifest.permission.BLUETOOTH_CONNECT,
                Manifest.permission.BLUETOOTH_ADVERTISE,
            )
        }
        return appContext.hasPermission(Manifest.permission.ACCESS_FINE_LOCATION)
    }

    override suspend fun ensurePermission(): Boolean = BluetoothPermission.ensurePermissionAsync()

    @SuppressLint("MissingPermission")
    override fun scan(clientId: String?): Flow<BleGattClient> {
        return androidScanResults(start = { beginScan(clientId, it) }, stop = ::endScan).mapNotNull { result ->
            val uuids = result.scanRecord?.serviceUuids.orEmpty().map { it.toString() }
            val id = RustBleAdvertisement.decode(uuids) ?: return@mapNotNull null
            currentCoroutineContext().ensureActive()
            addDevice(result.device, result.rssi, id)
        }
    }

    @SuppressLint("MissingPermission")
    @Synchronized
    private fun beginScan(clientId: String?, callback: ScanCallback) {
        val filter = ScanFilter.Builder()
        if (clientId == null) {
            filter.setServiceUuid(ParcelUuid.fromString(BleUuids.DISCOVERY_UUID), ParcelUuid.fromString(BleUuids.DISCOVERY_UUID_MASK))
        } else {
            filter.setServiceUuid(ParcelUuid.fromString(clientId))
        }
        val service = filter.build()
        if (pauseCount == 0) startRadio(callback, service)
        scans[callback] = service
    }

    @SuppressLint("MissingPermission")
    @Synchronized
    private fun endScan(callback: ScanCallback) {
        if (scans.remove(callback) != null && pauseCount == 0) {
            getBluetoothAdapter().bluetoothLeScanner?.stopScan(callback)
        }
    }

    @SuppressLint("MissingPermission")
    private fun startRadio(callback: ScanCallback, filter: ScanFilter) {
        val scanner = getBluetoothAdapter().bluetoothLeScanner
        if (scanner == null) {
            callback.onScanFailed(ScanCallback.SCAN_FAILED_INTERNAL_ERROR)
            return
        }
        scanner.startScan(listOf(filter), ScanSettings.Builder().build(), callback)
    }

    @SuppressLint("MissingPermission")
    @Synchronized
    override fun pauseScan() {
        if (pauseCount++ == 0) {
            val scanner = getBluetoothAdapter().bluetoothLeScanner
            scans.keys.forEach { scanner?.stopScan(it) }
        }
    }

    @Synchronized
    override fun resumeScan() {
        if (pauseCount > 0 && --pauseCount == 0) scans.forEach { (callback, filter) -> startRadio(callback, filter) }
    }

    @Synchronized
    override fun isScanPaused(): Boolean = pauseCount > 0



    override fun createClient(clientId: String): BleGattClient? = allDevices.find { it.id == clientId }

    @SuppressLint("MissingPermission")
    private fun addDevice(device: BluetoothDevice, rssi: Int, clientId: String): AndroidBleGattClient {
        val current = allDevices.find { it.id == clientId && it.device.address == device.address }
        if (current != null) {
            current.rssi = rssi
            return current
        }
        allDevices.removeAll { it.id == clientId }
        return AndroidBleGattClient(
            device = device,
            context = appContext,
            logger = { level, message ->
                when (level) {
                    "D" -> LogCat.d(message)
                    "W" -> LogCat.w(message)
                    else -> LogCat.e(message)
                }
            },
            onDisconnected = ::teardown,
            rssi = rssi,
            id = clientId,
        ).also { allDevices.add(it) }
    }

    override fun teardownConnection(device: BleGattClient) {
        if (device is AndroidBleGattClient && device.isConnected()) {
            device.disconnect()
        }
    }

    fun teardown(device: AndroidBleGattClient) {
        if (device.isConnected()) {
            device.disconnect()
        }
    }
}

internal fun androidScanResults(start: (ScanCallback) -> Unit, stop: (ScanCallback) -> Unit): Flow<ScanResult> =
    callbackFlow {
        val callback = object : ScanCallback() {
            override fun onScanResult(callbackType: Int, result: ScanResult) {
                trySend(result)
            }

            override fun onScanFailed(errorCode: Int) {
                close(IllegalStateException("Bluetooth LE scan failed (Android error $errorCode)"))
            }
        }
        start(callback)
        awaitClose { stop(callback) }
    }
