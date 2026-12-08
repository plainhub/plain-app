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

    class Decoder {
        private val lock = PlatformLock()
        private var handle = 0L

        fun push(bytes: ByteArray): List<Pair<Int, ByteArray>> = lock.withLock {
            check(handle != -1L) { "BLE stream closed" }
            if (handle == 0L) handle = RustBleBridge.create(stream = true)
            buildList {
                var message = RustBleBridge.fragment(5, handle, bytes)
                while (message != null) {
                    add(message[0].toInt() to message.copyOfRange(1, message.size))
                    message = RustBleBridge.fragment(5, handle, EMPTY)
                }
            }
        }

        fun close() = lock.withLock {
            if (handle > 0L) RustBleBridge.free(handle)
            handle = -1L
        }
    }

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
