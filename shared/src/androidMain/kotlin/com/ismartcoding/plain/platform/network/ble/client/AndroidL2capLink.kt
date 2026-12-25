package com.ismartcoding.plain.platform.network.ble.client

import android.bluetooth.BluetoothSocket
import com.ismartcoding.plain.platform.network.ble.BleInbox
import com.ismartcoding.plain.platform.network.ble.BleStream
import com.ismartcoding.plain.platform.network.ble.BleL2capRawLink
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.concurrent.thread
import kotlin.time.TimeSource
import kotlinx.coroutines.runBlocking

class AndroidL2capLink(private val socket: BluetoothSocket) : BleL2capRawLink {
    private val incoming = Channel<ByteArray>(64)
    private val decoder = BleStream.Decoder()
    private val inbox = BleInbox()
    private val reader = thread(name = "ble-l2cap", isDaemon = true) {
        val buffer = ByteArray(4096)
        try {
            while (true) {
                val size = socket.inputStream.read(buffer)
                if (size < 0) break
                if (size > 0) runBlocking { incoming.send(buffer.copyOf(size)) }
            }
        } catch (_: Exception) {
        } finally {
            incoming.close()
        }
    }

    override val isOpen: Boolean get() = reader.isAlive && socket.isConnected
    override val remoteAddress: String get() = socket.remoteDevice.address

    override suspend fun readChunk(): ByteArray? = incoming.receiveCatching().getOrNull()

    override suspend fun send(channel: Int, payload: ByteArray) {
        check(writeRaw(BleStream.encode(channel, payload))) { "BLE link closed" }
    }

    override suspend fun writeRaw(bytes: ByteArray): Boolean = withContext(Dispatchers.IO) {
        try {
            synchronized(socket) {
                socket.outputStream.write(bytes)
                socket.outputStream.flush()
            }
            true
        } catch (_: java.io.IOException) {
            false
        }
    }

    override suspend fun receive(channel: Int, timeoutMs: Long): ByteArray? {
        val started = TimeSource.Monotonic.markNow()
        while (true) {
            inbox.take(channel)?.let { return it }
            val remaining = timeoutMs - started.elapsedNow().inWholeMilliseconds
            if (remaining <= 0) return null
            val result = withTimeoutOrNull(remaining) { incoming.receiveCatching() } ?: return null
            val chunk = result.getOrNull() ?: error("BLE link closed")
            inbox.add(decoder.push(chunk))
        }
    }

    override fun close() {
        incoming.cancel()
        decoder.close()
        try {
            socket.close()
        } catch (_: Exception) {
        }
        reader.interrupt()
    }
}
