package com.ismartcoding.plain.platform.network.ble.client

import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattDescriptor
import android.bluetooth.BluetoothProfile
import android.bluetooth.BluetoothGatt.GATT_SUCCESS
import android.bluetooth.BluetoothSocket
import android.os.Build
import android.os.Handler
import android.os.Looper
import androidx.annotation.RequiresApi
import android.content.Context
import com.ismartcoding.plain.platform.network.ble.BleFragmentIo
import com.ismartcoding.plain.platform.network.ble.BleFragmentLink
import com.ismartcoding.plain.platform.network.ble.BleTransportLink
import com.ismartcoding.plain.platform.network.ble.BleUuids
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import java.util.UUID
import kotlin.time.Duration.Companion.milliseconds
import kotlin.coroutines.EmptyCoroutineContext
import kotlin.coroutines.resume

@SuppressLint("MissingPermission")
class AndroidBleGattClient(
    val device: BluetoothDevice,
    private val context: Context,
    private val logger: (String, String) -> Unit = { _, _ -> },
    private val onDisconnected: (AndroidBleGattClient) -> Unit = {},
    override var rssi: Int = 0,
    override val id: String,
) : BleGattClient {

    /**
     * The current BLE MAC of this device, used internally for Android GATT
     * connections (logging, debugging). Randomized by Android every ~15 min,
     * so never persist this or use it as a peer id.
     */
    val mac: String = device.address

    private fun debug(message: String) = logger("D", message)
    private fun warning(message: String) = logger("W", message)
    private fun error(message: String) = logger("E", message)

    private val nameCache = mutableMapOf<String, String>()

    override val name: String?
        get() {
            val n = device.name
            if (n != null) {
                nameCache[id] = n
                return n
            }
            return nameCache[id]
        }

    var bluetoothGatt: BluetoothGatt? = null
        private set

    @Volatile private var negotiatedMtu = 23
    private val notifications = ConcurrentHashMap<UUID, Channel<ByteArray>>()
    override var l2capLink: AndroidL2capLink? = null
        private set
    private val channels = mutableMapOf<ActionType, Channel<ActionResult>>()

    // Per-connection operation queue. This MUST be an instance member (not
    // static): Android allows concurrent operations across independent GATT
    // connections, so a slow connect on one device must never block reads on
    // another. All access is serialized by the @Synchronized queue methods below.
    private val operationQueue = ArrayDeque<Operation>()
    private var pendingOperation: Operation? = null

    override fun isConnected(): Boolean = bluetoothGatt != null

    private val gattCallback = object : BluetoothGattCallback() {
        override fun onCharacteristicRead(
            gatt: BluetoothGatt,
            characteristic: BluetoothGattCharacteristic,
            value: ByteArray,
            status: Int,
        ) {
            val uuid = characteristic.uuid
            when (status) {
                GATT_SUCCESS -> publish(ActionType.READ, ActionResult(uuid, value.copyOf(), true))
                else -> {
                    error("Characteristic read failed for $uuid, error: $status")
                    publish(ActionType.READ, ActionResult(uuid, null, false))
                }
            }
            signalEndOfOperation()
        }

        override fun onCharacteristicChanged(gatt: BluetoothGatt, characteristic: BluetoothGattCharacteristic) {
            onCharacteristicChanged(gatt, characteristic, characteristic.value ?: ByteArray(0))
        }

        @Suppress("DEPRECATION")
        override fun onCharacteristicWrite(gatt: BluetoothGatt, characteristic: BluetoothGattCharacteristic, status: Int) {
            val uuid = characteristic.uuid
            publish(ActionType.WRITE, ActionResult(uuid, null, status == GATT_SUCCESS))
            signalEndOfOperation()
        }

        @Suppress("DEPRECATION")
        override fun onDescriptorWrite(gatt: BluetoothGatt, descriptor: BluetoothGattDescriptor, status: Int) {
            val uuid = descriptor.characteristic.uuid
            publish(ActionType.NOTIFY, ActionResult(uuid, null, status == GATT_SUCCESS))
            signalEndOfOperation()
        }

        override fun onCharacteristicChanged(gatt: BluetoothGatt, characteristic: BluetoothGattCharacteristic, value: ByteArray) {
            if (gatt !== bluetoothGatt) return
            notifications[characteristic.uuid]?.trySend(value.copyOf())
        }

        @Suppress("DEPRECATION")
        override fun onCharacteristicRead(gatt: BluetoothGatt, characteristic: BluetoothGattCharacteristic, status: Int) {
            onCharacteristicRead(gatt, characteristic, characteristic.value ?: ByteArray(0), status)
        }

        override fun onConnectionStateChange(
            gatt: BluetoothGatt,
            status: Int,
            newState: Int,
        ) {
            debug("[BLE] onConnectionStateChange ${mac} status=$status newState=$newState")
            if (status == GATT_SUCCESS) {
                when (newState) {
                    BluetoothProfile.STATE_DISCONNECTED -> {
                        debug("[BLE] Disconnected from ${mac}")
                        disconnect()
                        onDisconnected(this@AndroidBleGattClient)
                    }
                    BluetoothProfile.STATE_CONNECTED -> {
                        debug("[BLE] Connected to ${mac}")
                        // Bind bluetoothGatt BEFORE publishing the CONNECTION
                        // result so ensureConnected() only observes success once
                        // isConnected() is true (avoids a race where the channel
                        // handoff resumes ahead of the field assignment).
                        bluetoothGatt = gatt
                        Handler(Looper.getMainLooper()).post {
                            gatt.discoverServices()
                        }
                    }
                }
                publish(ActionType.CONNECTION, ActionResult(null, newState.toString(), true))
            } else {
                error("[BLE] ${mac} gatt failed $status, $newState")
                publish(ActionType.CONNECTION, ActionResult(null, newState.toString(), false))
                gatt.close()
                bluetoothGatt = null
                signalEndOfOperation()
            }
        }

        override fun onServicesDiscovered(
            gatt: BluetoothGatt,
            status: Int,
        ) {
            if (status == GATT_SUCCESS) {
                val serviceCount = gatt.services?.size ?: 0
                debug("[BLE] onServicesDiscovered ${mac}: $serviceCount services")
                gatt.requestMtu(517)
            } else {
                error("[BLE] onServicesDiscovered ${mac}: FAILED status=$status")
                onDisconnected(this@AndroidBleGattClient)
                signalEndOfOperation()
            }
        }

        override fun onMtuChanged(
            gatt: BluetoothGatt,
            mtu: Int,
            status: Int,
        ) {
            debug("[BLE] onMtuChanged ${mac} mtu=$mtu status=$status")
            if (status == GATT_SUCCESS && gatt === bluetoothGatt) negotiatedMtu = mtu
            else warning("[BLE] onMtuChanged ${mac}: MTU negotiation failed status=$status")
            publish(ActionType.MTU, ActionResult(null, null, true))
            signalEndOfOperation()
        }
    }

    override fun disconnect() {
        l2capLink?.close()
        l2capLink = null
        notifications.values.forEach { it.close() }
        notifications.clear()
        negotiatedMtu = 23
        debug("Disconnect ${mac} gatt=${bluetoothGatt != null}")
        bluetoothGatt?.close()
        bluetoothGatt = null
        signalEndOfOperation()
    }

    fun failOperation(type: ActionType, uuid: UUID?) {
        publish(type, ActionResult(uuid, null, false))
        signalEndOfOperation()
    }

    override suspend fun ensureConnected(retries: Int): Boolean {
        if (isConnected()) {
            debug("ensureConnected ${mac}: already connected")
            return true
        }
        for (attempt in 0..retries) {
            debug("ensureConnected ${mac}: attempt $attempt/$retries, gatt=${bluetoothGatt != null}")
            val operation = Operation.Connect(this)
            enqueueOperation(operation)
            val result = waitForResult(ActionType.CONNECTION, timeoutMs = 10_000L)
            debug("ensureConnected ${mac}: attempt $attempt connection result=$result gatt=${bluetoothGatt != null}")
            if (result?.success == true && result.value == BluetoothProfile.STATE_CONNECTED.toString()) {
                val mtuResult = waitForResult(ActionType.MTU, timeoutMs = 5_000L)
                debug("ensureConnected ${mac}: attempt $attempt mtu result=$mtuResult")
                if (mtuResult?.success == true && bluetoothGatt != null) return true
            }
        }
        error("ensureConnected ${mac}: all $retries retries exhausted, gatt=${bluetoothGatt != null}")
        return false
    }

    override suspend fun openTransport(): BleTransportLink {
        if (Build.VERSION.SDK_INT >= 29) {
            val value = readCharacteristic(BleUuids.PSM_CHAR_UUID)
            val psm = value?.takeIf { it.size >= 2 }?.let {
                (it[0].toInt() and 0xff) or ((it[1].toInt() and 0xff) shl 8)
            } ?: 0
            if (psm != 0) {
                val socket = withTimeoutOrNull(5_000L) { openChannel(psm) }
                if (socket != null) {
                    l2capLink?.close()
                    return AndroidL2capLink(socket).also { l2capLink = it }
                }
                warning("[BLE] L2CAP connect failed for $mac, using GATT fragments")
            }
        }
        return BleFragmentLink(FragmentIo())
    }

    private inner class FragmentIo : BleFragmentIo {
        override val writeLimit: Int get() = minOf(negotiatedMtu - 3, 512)

        override suspend fun setNotify(channel: Int, enable: Boolean): Boolean {
            val gatt = bluetoothGatt ?: return false
            val uuid = UUID.fromString(BleUuids.charUuid(channel))
            val char = gatt.getService(UUID.fromString(id))?.getCharacteristic(uuid) ?: return false
            if (enable) notifications.put(uuid, Channel(64))?.close() else notifications.remove(uuid)?.close()
            if (!gatt.setCharacteristicNotification(char, enable)) return false
            val descriptor = char.descriptors.firstOrNull() ?: return false
            enqueueOperation(Operation.Notify(this@AndroidBleGattClient, descriptor, enable))
            return waitForResult(ActionType.NOTIFY, uuid, 5_000L)?.success == true
        }

        override suspend fun write(channel: Int, frame: ByteArray): Boolean {
            val gatt = bluetoothGatt ?: return false
            val uuid = UUID.fromString(BleUuids.charUuid(channel))
            val char = gatt.getService(UUID.fromString(id))?.getCharacteristic(uuid) ?: return false
            enqueueOperation(Operation.Write(this@AndroidBleGattClient, char, frame))
            return waitForResult(ActionType.WRITE, uuid, 5_000L)?.success == true
        }

        override suspend fun wait(channel: Int, timeoutMs: Long): ByteArray? {
            val queue = notifications[UUID.fromString(BleUuids.charUuid(channel))] ?: return null
            return withTimeoutOrNull(timeoutMs) { queue.receive() }
        }
    }

    @RequiresApi(29)
    private suspend fun openChannel(psm: Int): BluetoothSocket? = suspendCancellableCoroutine { result ->
        val socket = try {
            device.createInsecureL2capChannel(psm)
        } catch (_: Exception) {
            result.resume(null)
            return@suspendCancellableCoroutine
        }
        result.invokeOnCancellation { runCatching { socket.close() } }
        Dispatchers.IO.dispatch(EmptyCoroutineContext, Runnable {
            try {
                socket.connect()
                result.resume(socket)
            } catch (_: Exception) {
                runCatching { socket.close() }
                result.resume(null)
            }
        })
    }

    private suspend fun readCharacteristic(charUuid: String): ByteArray? {
        val gatt = bluetoothGatt ?: run {
            error("[BLE] readCharacteristic ${mac}: FAIL bluetoothGatt is null")
            return null
        }
        val uuid = UUID.fromString(charUuid)
        val char = gatt.getService(UUID.fromString(id))?.getCharacteristic(uuid) ?: run {
            error("[BLE] readCharacteristic ${mac}: FAIL characteristic not found, services=${gatt.services?.size ?: 0}")
            return null
        }
        enqueueOperation(Operation.Read(this, char))
        val result = waitForResult(ActionType.READ, uuid, 10_000L)
        if (result?.success != true) {
            error("[BLE] readCharacteristic ${mac}: FAIL result=$result")
        }
        return if (result?.success == true) result.value as? ByteArray else null
    }

    private fun getChannel(type: ActionType): Channel<ActionResult> {
        return channels.getOrPut(type) { Channel(Channel.UNLIMITED) }
    }

    private fun publish(type: ActionType, result: ActionResult) {
        getChannel(type).trySend(result)
    }

    private suspend fun waitForResult(
        type: ActionType,
        uuid: UUID? = null,
        timeoutMs: Long = 5_000L,
    ): ActionResult? {
        val tag = "[BLE] waitForResult $type $mac"
        val result = withTimeoutOrNull(timeoutMs.milliseconds) {
            val channel = getChannel(type)
            var result = channel.receive()
            while (uuid != null && result.uuid != uuid) {
                error("$tag STALE: got uuid=${result.uuid} success=${result.success}, expecting $uuid (draining)")
                result = channel.receive()
            }
            result
        }
        if (result == null) {
            error("$tag TIMEOUT after ${timeoutMs}ms, expecting uuid=$uuid")
        }
        return result
    }

    @Synchronized
    private fun enqueueOperation(operation: Operation) {
        operationQueue.add(operation)
        if (pendingOperation == null) {
            doNextOperation()
        }
    }

    @Synchronized
    private fun signalEndOfOperation() {
        pendingOperation = null
        if (operationQueue.isNotEmpty()) {
            doNextOperation()
        }
    }

    @Synchronized
    private fun doNextOperation() {
        if (pendingOperation != null) return
        val operation = operationQueue.removeFirstOrNull() ?: return
        pendingOperation = operation
        if (operation is Operation.Connect) {
            operation.run()
            return
        }
        if (!operation.client.isConnected()) {
            signalEndOfOperation()
            return
        }
        operation.run()
    }

    enum class ActionType { READ, WRITE, NOTIFY, CONNECTION, MTU }

    data class ActionResult(
        val uuid: UUID?,
        val value: Any?,
        val success: Boolean,
    )

    sealed class Operation {
        abstract val client: AndroidBleGattClient

        class Connect(override val client: AndroidBleGattClient) : Operation() {
            override fun run() {
                client.device.connectGatt(client.context, false, client.gattCallback, BluetoothDevice.TRANSPORT_LE)
            }
        }

        class Write(
            override val client: AndroidBleGattClient,
            val char: BluetoothGattCharacteristic,
            val value: ByteArray,
        ) : Operation() {
            @Suppress("DEPRECATION")
            override fun run() {
                char.setValue(value)
                char.writeType = BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT
                if (client.bluetoothGatt?.writeCharacteristic(char) != true) {
                    client.failOperation(ActionType.WRITE, char.uuid)
                }
            }
        }

        class Notify(
            override val client: AndroidBleGattClient,
            val descriptor: BluetoothGattDescriptor,
            val enable: Boolean,
        ) : Operation() {
            @Suppress("DEPRECATION")
            override fun run() {
                descriptor.value = if (enable) {
                    BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
                } else {
                    BluetoothGattDescriptor.DISABLE_NOTIFICATION_VALUE
                }
                if (client.bluetoothGatt?.writeDescriptor(descriptor) != true) {
                    client.failOperation(ActionType.NOTIFY, descriptor.characteristic.uuid)
                }
            }
        }

        class Read(
            override val client: AndroidBleGattClient,
            val char: BluetoothGattCharacteristic,
        ) : Operation() {
            override fun run() {
                val ok = client.bluetoothGatt?.readCharacteristic(char) ?: false
                client.debug("[BLE] Read op ${client.mac} charUuid=${char.uuid} readCharacteristic=$ok")
                if (!ok) {
                    client.error("[BLE] Read op ${client.mac}: readCharacteristic returned false, failing operation")
                    client.failOperation(ActionType.READ, char.uuid)
                }
            }
        }

        abstract fun run()
    }
}
