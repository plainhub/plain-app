package com.ismartcoding.plain.platform.network.ble

import com.ismartcoding.plain.platform.network.ble.client.BleDeviceApi
import com.ismartcoding.plain.platform.network.ble.client.BleGattClient
import com.ismartcoding.plain.platform.network.bleTransport
import com.ismartcoding.plain.lib.JsonHelper
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.*
import kotlinx.serialization.Serializable

internal class BlePairConnection(private val device: BleGattClient) {
    private val scanner = bleTransport().createScanner()
    private val api = BleDeviceApi(device)
    private val mutex = Mutex()
    private var job: Job? = null
    private var paused = false
    private var closed = false
    private var link: BleTransportLink? = null

    suspend fun connect(): Boolean {
        mutex.withLock {
            check(!closed) { "BLE handle closed" }
            job = currentCoroutineContext()[Job]
            scanner.pauseScan()
            paused = true
        }
        if (!api.ensureConnected() || !api.isConnected()) return false
        return try {
            link = device.openTransport()
            true
        } catch (canceled: CancellationException) {
            throw canceled
        } catch (_: Exception) {
            false
        }
    }

    suspend fun send(packet: ByteArray): Boolean {
        mutex.withLock {
            check(!closed) { "BLE handle closed" }
            job = currentCoroutineContext()[Job]
        }
        return try {
            checkNotNull(link).send(BleUuids.NEARBY, packet)
            true
        } catch (canceled: CancellationException) {
            throw canceled
        } catch (_: Exception) {
            false
        }
    }

    suspend fun wait(timeoutMs: Long): JsonObject {
        mutex.withLock {
            check(!closed) { "BLE handle closed" }
            job = currentCoroutineContext()[Job]
        }
        val notification = try {
            checkNotNull(link).receive(BleUuids.NEARBY, timeoutMs)?.let { payload ->
                RustBleWire.nearbyBody(payload).decodeToString(throwOnInvalidSequence = true)
            }
        } catch (canceled: CancellationException) {
            throw canceled
        } catch (_: Exception) {
            null
        }
        return JsonHelper.jsonEncodeToElement(PollFacts(api.isConnected(), notification)).jsonObject
    }

    @Serializable private data class PollFacts(val connected: Boolean, val notification: String?)

    suspend fun close() {
        val state = mutex.withLock {
            if (closed) return
            closed = true
            link?.close()
            link = null
            job to paused
        }
        if (state.first != currentCoroutineContext()[Job]) state.first?.cancel()
        withContext(NonCancellable) {
            try {
                if (state.first != currentCoroutineContext()[Job]) withTimeout(5_000) { state.first?.cancelAndJoin() }
            } catch (_: Exception) {
            } finally {
                if (state.second) {
                    try { scanner.resumeScan() } finally { scanner.teardownConnection(device) }
                }
            }
        }
    }
}
