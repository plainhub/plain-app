package com.ismartcoding.plain.platform.network.ble

import com.ismartcoding.plain.platform.system.PlatformLock
import kotlin.time.TimeSource

interface BleFragmentIo {
    val writeLimit: Int
    suspend fun setNotify(channel: Int, enable: Boolean): Boolean
    suspend fun write(channel: Int, frame: ByteArray): Boolean
    suspend fun wait(channel: Int, timeoutMs: Long): ByteArray?
}

class BleFragmentLink(private val io: BleFragmentIo) : BleTransportLink {
    private val lock = PlatformLock()
    private var requestId = 0
    private val assembler = RustBleAssembler()
    private var notifying = 0

    override suspend fun send(channel: Int, payload: ByteArray) {
        if (notifying != channel) {
            if (notifying != 0) io.setNotify(notifying, false)
            check(io.setNotify(channel, true)) { "BLE notification setup failed" }
            notifying = channel
            requestId = lock.withLock {
                requestId = requestId % 255 + 1
                requestId
            }
        }
        val encoder = RustBleEncoder(payload, requestId, io.writeLimit)
        try {
            while (true) {
                val frame = encoder.next() ?: break
                check(io.write(channel, frame)) { "BLE fragment write failed" }
            }
        } finally {
            encoder.close()
        }
    }

    override suspend fun receive(channel: Int, timeoutMs: Long): ByteArray? {
        val started = TimeSource.Monotonic.markNow()
        while (true) {
            val remaining = timeoutMs - started.elapsedNow().inWholeMilliseconds
            if (remaining <= 0) return null
            val frame = io.wait(channel, remaining) ?: return null
            val message = assembler.push(frame)
            check(assembler.requestId == requestId) { "Unexpected BLE response" }
            if (message != null) return message
        }
    }

    override fun close() {
        assembler.close()
    }
}
