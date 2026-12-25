package com.ismartcoding.plain.platform.network.ble

import com.ismartcoding.plain.platform.system.PlatformLock
import com.ismartcoding.plain.rust.native.RustBleBridge

object BleStream {
    fun encode(channel: Int, payload: ByteArray): ByteArray {
        require(channel == BleUuids.NEARBY || channel == BleUuids.HTTP)
        val value = ByteArray(1 + payload.size)
        value[0] = channel.toByte()
        payload.copyInto(value, 1)
        return checkNotNull(RustBleBridge.call(10, value))
    }

    fun name(channel: Int): String = when (channel) {
        BleUuids.NEARBY -> "nearby"
        BleUuids.HTTP -> "http"
        else -> error("Invalid BLE channel")
    }

    sealed interface Frame {
        data class Legacy(val channel: Int, val payload: ByteArray) : Frame
        data class Duplex(val response: Boolean, val id: Int, val payload: ByteArray) : Frame
    }

    const val STREAM_VERSION = 2
    private const val DUPLEX_MARKER = 0x82

    class Decoder {
        private val lock = PlatformLock()
        private var handle = 0L

        private fun requireHandle(): Long {
            check(handle != -1L) { "BLE stream closed" }
            if (handle == 0L) handle = RustBleBridge.create(stream = true)
            return handle
        }

        fun pushFrames(bytes: ByteArray): List<Frame> = lock.withLock {
            val stream = requireHandle()
            buildList {
                var message = RustBleBridge.fragment(5, stream, bytes)
                while (message != null) {
                    val kind = message[0].toInt() and 0xff
                    if (kind == DUPLEX_MARKER) {
                        check(message.size >= 7)
                        add(Frame.Duplex(message[1].toInt() == 1, readId(message, 2), message.copyOfRange(6, message.size)))
                    } else add(Frame.Legacy(kind, message.copyOfRange(1, message.size)))
                    message = RustBleBridge.fragment(5, stream, EMPTY)
                }
            }
        }

        fun push(bytes: ByteArray): List<Pair<Int, ByteArray>> = pushFrames(bytes).map {
            check(it is Frame.Legacy) { "Unexpected duplex frame in a legacy exchange" }
            it.channel to it.payload
        }

        fun request(payload: ByteArray): Pair<Int, ByteArray> = lock.withLock {
            val value = checkNotNull(RustBleBridge.fragment(6, requireHandle(), payload))
            readId(value, 0) to value.copyOfRange(4, value.size)
        }

        fun reply(id: Int, payload: ByteArray): ByteArray = lock.withLock {
            checkNotNull(RustBleBridge.fragment(7, requireHandle(), idBytes(id) + payload))
        }

        fun cancel(id: Int) = lock.withLock {
            if (handle > 0) RustBleBridge.fragment(8, handle, idBytes(id))
        }

        fun expectPeer(id: String) = lock.withLock {
            checkNotNull(RustBleBridge.fragment(9, requireHandle(), id.encodeToByteArray()))
            Unit
        }

        fun bindPeer(verified: String) = lock.withLock {
            checkNotNull(RustBleBridge.fragment(10, requireHandle(), verified.encodeToByteArray()))
            Unit
        }

        fun canRequest(payload: ByteArray): Boolean = lock.withLock {
            RustBleBridge.fragment(12, requireHandle(), payload)?.firstOrNull() == 1.toByte()
        }

        fun close() = lock.withLock {
            if (handle > 0L) RustBleBridge.free(handle)
            handle = -1L
        }
    }

    private fun readId(bytes: ByteArray, offset: Int): Int {
        check(bytes.size >= offset + 4)
        return (0..3).fold(0) { id, index -> id or ((bytes[offset + index].toInt() and 255) shl (index * 8)) }
    }

    private fun idBytes(id: Int): ByteArray = ByteArray(4) { (id ushr (it * 8)).toByte() }

    private val EMPTY = ByteArray(0)
}

internal class BleInbox {
    private val messages = ArrayDeque<Pair<Int, ByteArray>>()

    fun add(messages: List<Pair<Int, ByteArray>>) = this.messages.addAll(messages)

    fun take(channel: Int): ByteArray? {
        val index = messages.indexOfFirst { it.first == channel }
        return if (index == -1) null else messages.removeAt(index).second
    }
}
