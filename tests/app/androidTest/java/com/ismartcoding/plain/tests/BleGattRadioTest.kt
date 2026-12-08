package com.ismartcoding.plain.tests

import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattDescriptor
import android.bluetooth.BluetoothProfile
import android.bluetooth.BluetoothStatusCodes
import android.os.Build
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.ismartcoding.plain.platform.network.ble.BleUuids
import com.ismartcoding.plain.platform.network.ble.RustBleWire
import com.ismartcoding.plain.platform.network.ble.client.AndroidBleGattClient
import com.ismartcoding.plain.platform.network.ble.client.AndroidBleScanner
import com.ismartcoding.plain.platform.network.ble.server.BleFragmentSession
import com.ismartcoding.plain.platform.network.ble.server.BleServerProtocol
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.util.UUID

@RunWith(AndroidJUnit4::class)
@SuppressLint("MissingPermission")
class BleGattRadioTest {
    // Run with the other device holding the opt-in BleRadioTest receiver.
    @Test
    fun fragmentedDiscoveryOverTheRadio() = runBlocking {
        assumeTrue(InstrumentationRegistry.getArguments().getString("plainBleRole") == "gatt")
        assumeTrue(Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU)
        val service = "706c6169-d284-8fff-8fff-f311a5c25e88"
        val peer = withTimeout(20_000L) { AndroidBleScanner.scan(service).first() } as AndroidBleGattClient
        val connected = CompletableDeferred<Boolean>()
        val discovered = CompletableDeferred<Int>()
        val subscribed = Channel<Int>(1)
        val writes = Channel<Int>(1)
        val frames = Channel<ByteArray>(64)
        val characteristics = setOf(UUID.fromString(BleUuids.NEARBY_CHAR_UUID), UUID.fromString(BleUuids.HTTP_CHAR_UUID))
        val callback = object : BluetoothGattCallback() {
            override fun onConnectionStateChange(gatt: BluetoothGatt, status: Int, newState: Int) {
                if (status != BluetoothGatt.GATT_SUCCESS || newState == BluetoothProfile.STATE_DISCONNECTED) {
                    connected.complete(false)
                    writes.close()
                    frames.close()
                } else if (newState == BluetoothProfile.STATE_CONNECTED) {
                    connected.complete(true)
                }
            }

            override fun onServicesDiscovered(gatt: BluetoothGatt, status: Int) {
                discovered.complete(status)
            }

            override fun onDescriptorWrite(gatt: BluetoothGatt, descriptor: BluetoothGattDescriptor, status: Int) {
                subscribed.trySend(status)
            }

            override fun onCharacteristicWrite(gatt: BluetoothGatt, characteristic: BluetoothGattCharacteristic, status: Int) {
                if (characteristic.uuid in characteristics) writes.trySend(status)
            }

            override fun onCharacteristicChanged(gatt: BluetoothGatt, characteristic: BluetoothGattCharacteristic, value: ByteArray) {
                if (characteristic.uuid in characteristics) frames.trySend(value.copyOf())
            }
        }
        val gatt = peer.device.connectGatt(
            InstrumentationRegistry.getInstrumentation().targetContext,
            false,
            callback,
            BluetoothDevice.TRANSPORT_LE,
        )
        val session = BleFragmentSession(BleServerProtocol(), peer.mac)
        try {
            withTimeout(15_000L) {
                assertTrue(connected.await())
                assertTrue(gatt.discoverServices())
                assertEquals(BluetoothGatt.GATT_SUCCESS, discovered.await())
                val gattService = checkNotNull(gatt.getService(UUID.fromString(service)))

                suspend fun exchange(channel: String, uuid: String, id: Int, request: ByteArray): ByteArray {
                    val characteristic = checkNotNull(gattService.getCharacteristic(UUID.fromString(uuid)))
                    val descriptor = checkNotNull(characteristic.getDescriptor(UUID.fromString(BleUuids.CCC_DESCRIPTOR_UUID)))
                    assertTrue(gatt.setCharacteristicNotification(characteristic, true))
                    assertEquals(BluetoothStatusCodes.SUCCESS, gatt.writeDescriptor(descriptor, BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE))
                    assertEquals(BluetoothGatt.GATT_SUCCESS, subscribed.receive())

                    var sent = 0
                    assertTrue(BleFragmentSession.send(BleFragmentSession.Message(channel, id, request), 20) { frame ->
                        sent++
                        gatt.writeCharacteristic(characteristic, frame, BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT) == BluetoothStatusCodes.SUCCESS &&
                            writes.receive() == BluetoothGatt.GATT_SUCCESS
                    })
                    if (request.size > 20) assertTrue("Expected a multi-fragment request", sent > 1)
                    var reply: BleFragmentSession.Message? = null
                    while (reply == null) reply = session.assemble(channel, frames.receive())
                    assertEquals(id, reply.id)
                    return reply.payload
                }

                val discovery = RustBleWire.nearby("DISCOVER:".encodeToByteArray())
                val nearby = RustBleWire.nearbyBody(exchange("nearby", BleUuids.NEARBY_CHAR_UUID, 37, discovery))
                val json = Json.parseToJsonElement(nearby.decodeToString()).jsonObject
                assertTrue(checkNotNull(json["id"]).jsonPrimitive.content.startsWith("706c6169"))

                // Force the original fragment size even when Android negotiates a larger MTU.
                val http = byteArrayOf(0, 1, '/'.code.toByte(), 0) + ByteArray(1024) { it.toByte() }
                assertArrayEquals(byteArrayOf(0x94.toByte(), 0x01, 0), exchange("http", BleUuids.HTTP_CHAR_UUID, 38, http))
            }
        } finally {
            session.close()
            gatt.disconnect()
            gatt.close()
        }
    }
}
