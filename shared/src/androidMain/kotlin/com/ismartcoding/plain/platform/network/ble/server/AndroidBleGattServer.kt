package com.ismartcoding.plain.platform.network.ble.server

import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattDescriptor
import android.bluetooth.BluetoothGattServer
import android.bluetooth.BluetoothGattServerCallback
import android.bluetooth.BluetoothGattService
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.bluetooth.BluetoothStatusCodes
import android.bluetooth.BluetoothServerSocket
import android.bluetooth.BluetoothSocket
import android.bluetooth.le.AdvertiseCallback
import android.bluetooth.le.AdvertiseData
import android.bluetooth.le.AdvertiseSettings
import android.bluetooth.le.BluetoothLeAdvertiser
import android.content.Context
import android.os.Build
import android.os.ParcelUuid
import androidx.annotation.RequiresApi
import com.ismartcoding.plain.appContext
import com.ismartcoding.plain.lib.logcat.LogCat
import com.ismartcoding.plain.platform.network.ble.BleUuids
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.yield
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.IOException
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

@SuppressLint("MissingPermission")
class AndroidBleGattServer : BleGattServer {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val protocol = BleServerProtocol()
    private val bluetoothManager get() =
        appContext.getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager

    private val advertisingLock = Any()
    @Volatile private var closed = false
    private var advertisingRevision = 0L
    private var advertiseCallback: AdvertiseCallback? = null
    private var advertiser: BluetoothLeAdvertiser? = null
    private var gattServer: BluetoothGattServer? = null
    private var serviceUuid: String? = null
    private var listener: BluetoothServerSocket? = null
    private var psmValue = ByteArray(0)
    private val psmUuid = UUID.fromString(BleUuids.PSM_CHAR_UUID)
    private val links = ConcurrentHashMap<String, Link>()
    private val fragments = ConcurrentHashMap<String, FragmentPeer>()
    private val notifying = Mutex()
    private val pendingNotificationAcks = ConcurrentHashMap<String, CompletableDeferred<Boolean>>()
    private val negotiatedMtu = ConcurrentHashMap<String, Int>()

    private class Link(val socket: BluetoothSocket, val session: BleServerSession)
    private class FragmentPeer(val device: BluetoothDevice, val session: BleFragmentSession) {
        val sending = Mutex()
    }

    override fun start(serviceUuid: String, revision: Long) {
        synchronized(advertisingLock) {
            check(!closed && revision > advertisingRevision) { "BLE advertiser closed or stale" }
            advertisingRevision = revision
            val adapter = checkNotNull(bluetoothManager.adapter) { "Bluetooth unavailable" }
            advertiser = checkNotNull(adapter.bluetoothLeAdvertiser) { "BLE advertising unavailable" }
            this.serviceUuid = serviceUuid
            if (Build.VERSION.SDK_INT >= 29) {
                try {
                    listen(adapter)
                } catch (error: IOException) {
                    LogCat.w("BLE L2CAP listener unavailable: ${error.message}; using GATT")
                }
            }
            openGattServer()
            startAdvertising(serviceUuid)
        }
    }

    @RequiresApi(29)
    private fun listen(adapter: android.bluetooth.BluetoothAdapter) {
        val serverSocket = adapter.listenUsingInsecureL2capChannel()
        listener = serverSocket
        val psm = serverSocket.psm
        psmValue = byteArrayOf((psm and 0xff).toByte(), ((psm shr 8) and 0xff).toByte())
        scope.launch { acceptLoop(serverSocket) }
    }

    override fun stop() {
        synchronized(advertisingLock) {
            closed = true
            try { advertiseCallback?.let { advertiser?.stopAdvertising(it) } }
            catch (error: Exception) { LogCat.e("BLE advertising stop", error) }
            advertiser = null
            advertiseCallback = null
            try { listener?.close() } catch (error: Exception) { LogCat.e("BLE L2CAP close", error) }
            listener = null
            try { gattServer?.close() }
            catch (error: Exception) { LogCat.e("BLE GATT close", error) }
            gattServer = null
        }
        links.values.forEach {
            runCatching { it.socket.close() }.onFailure { LogCat.e("BLE L2CAP close", it) }
        }
        links.clear()
        fragments.values.forEach { it.session.close() }
        fragments.clear()
        pendingNotificationAcks.values.forEach { it.complete(false) }
        pendingNotificationAcks.clear()
    }

    override fun sendNearby(mac: String, body: ByteArray): Boolean {
        if (closed) return false
        links[mac]?.let { link ->
            link.session.nearbyNotification(body)?.let { return write(link.socket, it) }
        }
        val peer = fragments[mac] ?: return false
        val message = peer.session.nearbyNotification(body) ?: return false
        val characteristic = nearbyCharacteristic() ?: return false
        sendFragments(peer, characteristic, message)
        return true
    }

    private fun write(socket: BluetoothSocket, bytes: ByteArray): Boolean = try {
        synchronized(socket) {
            socket.outputStream.write(bytes)
            socket.outputStream.flush()
        }
        true
    } catch (error: Exception) {
        LogCat.e("BLE L2CAP write failed: ${error.message}")
        false
    }

    private suspend fun acceptLoop(serverSocket: BluetoothServerSocket) {
        while (!closed) {
            val socket = try {
                serverSocket.accept()
            } catch (error: IOException) {
                if (!closed) LogCat.e("BLE L2CAP accept failed: ${error.message}")
                break
            }
            serve(socket)
        }
    }

    private fun serve(socket: BluetoothSocket) {
        val mac = socket.remoteDevice.address
        val link = Link(socket, BleServerSession(protocol, mac))
        links.put(mac, link)?.socket?.close()
        scope.launch {
            val buffer = ByteArray(4096)
            try {
                while (!closed && links[mac] === link) {
                    val size = socket.inputStream.read(buffer)
                    if (size < 0) break
                    if (size == 0) continue
                    val replies = link.session.push(buffer.copyOf(size))
                    for (reply in replies) {
                        if (!write(socket, reply)) break
                    }
                }
            } catch (canceled: CancellationException) {
                throw canceled
            } catch (error: Exception) {
                LogCat.e("BLE exchange failed: ${error.message}")
            } finally {
                links.remove(mac, link)
                link.session.close()
                try { socket.close() } catch (_: Exception) {}
            }
        }
    }

    private fun startAdvertising(serviceUuid: String) {
        val target = checkNotNull(advertiser) { "BLE advertising unavailable" }
        val settings = AdvertiseSettings.Builder()
            .setAdvertiseMode(AdvertiseSettings.ADVERTISE_MODE_LOW_LATENCY)
            .setConnectable(true).setTimeout(0).build()
        val uuid = ParcelUuid(UUID.fromString(serviceUuid))
        val data = AdvertiseData.Builder().setIncludeDeviceName(false).addServiceUuid(uuid).build()
        val callback = object : AdvertiseCallback() {
            override fun onStartSuccess(settingsInEffect: AdvertiseSettings) {
                synchronized(advertisingLock) {
                    if (advertiseCallback === this) LogCat.d("GATT advertising started")
                }
            }
            override fun onStartFailure(errorCode: Int) {
                synchronized(advertisingLock) {
                    if (advertiseCallback === this) {
                        advertiseCallback = null
                        LogCat.e("GATT advertising failed: $errorCode")
                    }
                }
            }
        }
        advertiseCallback = callback
        target.startAdvertising(settings, data, callback)
    }

    private fun openGattServer() {
        val server = try {
            bluetoothManager.openGattServer(appContext, gattCallback)
        } catch (e: Exception) {
            LogCat.e("GATT server open error: ${e.message}")
            null
        } ?: error("BLE GATT server unavailable")
        gattServer = server
        val service = BluetoothGattService(
            UUID.fromString(serviceUuid),
            BluetoothGattService.SERVICE_TYPE_PRIMARY,
        )
        if (psmValue.isNotEmpty()) {
            service.addCharacteristic(
                BluetoothGattCharacteristic(
                    psmUuid,
                    BluetoothGattCharacteristic.PROPERTY_READ,
                    BluetoothGattCharacteristic.PERMISSION_READ,
                ),
            )
        }
        listOf(BleUuids.NEARBY_CHAR_UUID, BleUuids.HTTP_CHAR_UUID).forEach { uuid ->
            val characteristic = BluetoothGattCharacteristic(
                UUID.fromString(uuid),
                BluetoothGattCharacteristic.PROPERTY_WRITE or BluetoothGattCharacteristic.PROPERTY_NOTIFY,
                BluetoothGattCharacteristic.PERMISSION_WRITE,
            )
            characteristic.addDescriptor(
                BluetoothGattDescriptor(
                    UUID.fromString(BleUuids.CCC_DESCRIPTOR_UUID),
                    BluetoothGattDescriptor.PERMISSION_READ or BluetoothGattDescriptor.PERMISSION_WRITE,
                ),
            )
            service.addCharacteristic(characteristic)
        }
        check(server.addService(service)) { "BLE service registration failed" }
    }

    private fun writeLimit(mac: String): Int = minOf((negotiatedMtu[mac] ?: 23) - 3, 512)

    private fun nearbyCharacteristic(): BluetoothGattCharacteristic? =
        gattServer?.getService(UUID.fromString(serviceUuid))
            ?.getCharacteristic(UUID.fromString(BleUuids.NEARBY_CHAR_UUID))

    private fun sendFragments(
        peer: FragmentPeer,
        characteristic: BluetoothGattCharacteristic,
        message: BleFragmentSession.Message,
        respond: Boolean = false,
    ) {
        val mac = peer.device.address
        scope.launch(start = CoroutineStart.UNDISPATCHED) {
            try {
                peer.sending.withLock {
                    if (closed || fragments[mac] !== peer) return@withLock
                    // Queue in callback order, but dispatch application work off the Bluetooth callback.
                    yield()
                    val reply = if (respond) peer.session.respond(message) else message
                    check(BleFragmentSession.send(reply, writeLimit(mac)) { notify(peer, characteristic, it) }) {
                        "BLE GATT notification failed"
                    }
                }
            } catch (canceled: CancellationException) {
                throw canceled
            } catch (error: Exception) {
                LogCat.e("BLE GATT exchange failed: ${error.message}")
            }
        }
    }

    @Suppress("DEPRECATION")
    private suspend fun notify(
        peer: FragmentPeer,
        characteristic: BluetoothGattCharacteristic,
        value: ByteArray,
    ): Boolean = notifying.withLock {
        val mac = peer.device.address
        if (closed || fragments[mac] !== peer) return@withLock false
        val server = gattServer ?: return@withLock false
        val ack = CompletableDeferred<Boolean>()
        pendingNotificationAcks[mac] = ack
        try {
            val queued = if (Build.VERSION.SDK_INT >= 33) {
                server.notifyCharacteristicChanged(peer.device, characteristic, false, value) == BluetoothStatusCodes.SUCCESS
            } else {
                characteristic.value = value
                server.notifyCharacteristicChanged(peer.device, characteristic, false)
            }
            queued && withTimeoutOrNull(10_000L) { ack.await() } == true
        } finally {
            pendingNotificationAcks.remove(mac, ack)
        }
    }

    private val gattCallback = object : BluetoothGattServerCallback() {
        override fun onConnectionStateChange(device: BluetoothDevice, status: Int, newState: Int) {
            if (closed) return
            LogCat.d("[GATT] onConnectionStateChange mac=${device.address} status=$status newState=$newState")
            if (newState == BluetoothProfile.STATE_DISCONNECTED) {
                links.remove(device.address)?.socket?.close()
                fragments.remove(device.address)?.session?.close()
                negotiatedMtu.remove(device.address)
                pendingNotificationAcks.remove(device.address)?.complete(false)
            }
        }

        override fun onMtuChanged(device: BluetoothDevice, mtu: Int) {
            negotiatedMtu[device.address] = mtu
        }

        override fun onNotificationSent(device: BluetoothDevice, status: Int) {
            pendingNotificationAcks[device.address]?.complete(status == BluetoothGatt.GATT_SUCCESS)
        }

        override fun onDescriptorWriteRequest(
            device: BluetoothDevice,
            requestId: Int,
            descriptor: BluetoothGattDescriptor,
            preparedWrite: Boolean,
            responseNeeded: Boolean,
            offset: Int,
            value: ByteArray,
        ) {
            if (responseNeeded) {
                gattServer?.sendResponse(device, requestId, BluetoothGatt.GATT_SUCCESS, offset, value)
            }
        }

        override fun onCharacteristicWriteRequest(
            device: BluetoothDevice,
            requestId: Int,
            characteristic: BluetoothGattCharacteristic,
            preparedWrite: Boolean,
            responseNeeded: Boolean,
            offset: Int,
            value: ByteArray,
        ) {
            val channel = BleUuids.channelName(characteristic.uuid.toString())
            if (closed || channel == null || preparedWrite || offset != 0) {
                if (responseNeeded) gattServer?.sendResponse(device, requestId, BluetoothGatt.GATT_FAILURE, offset, null)
                return
            }
            val peer = fragments.computeIfAbsent(device.address) {
                FragmentPeer(device, BleFragmentSession(protocol, device.address))
            }
            val message = try {
                peer.session.assemble(channel, value)
            } catch (error: Exception) {
                if (responseNeeded) gattServer?.sendResponse(device, requestId, BluetoothGatt.GATT_FAILURE, offset, null)
                LogCat.e("BLE GATT fragment failed: ${error.message}")
                return
            }
            if (responseNeeded) gattServer?.sendResponse(device, requestId, BluetoothGatt.GATT_SUCCESS, offset, null)
            if (message != null) sendFragments(peer, characteristic, message, respond = true)
        }

        override fun onCharacteristicReadRequest(
            device: BluetoothDevice,
            requestId: Int,
            offset: Int,
            characteristic: BluetoothGattCharacteristic,
        ) {
            if (closed) return
            val value = if (characteristic.uuid == psmUuid && offset <= psmValue.size) {
                psmValue.copyOfRange(offset, psmValue.size)
            } else {
                gattServer?.sendResponse(device, requestId, BluetoothGatt.GATT_FAILURE, offset, null)
                return
            }
            gattServer?.sendResponse(device, requestId, BluetoothGatt.GATT_SUCCESS, offset, value)
        }
    }
}
