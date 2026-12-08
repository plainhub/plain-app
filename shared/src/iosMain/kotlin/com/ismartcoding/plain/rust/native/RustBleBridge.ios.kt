package com.ismartcoding.plain.rust.native

import com.ismartcoding.plain.rustprefs.*
import kotlinx.cinterop.ByteVar
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.readBytes
import kotlinx.cinterop.reinterpret
import kotlinx.cinterop.useContents
import kotlinx.cinterop.usePinned

@OptIn(ExperimentalForeignApi::class)
internal actual object RustBleBridge {
    actual fun call(action: Int, data: ByteArray): ByteArray? = data.usePinned { pinned ->
        val buffer = plain_ble_call(
            action,
            if (data.isEmpty()) null else pinned.addressOf(0).reinterpret(),
            data.size.toULong(),
        )
        try {
            buffer.useContents {
                if (status == 0) return@useContents null
                val value = this.data?.reinterpret<ByteVar>()?.readBytes(len.toInt()) ?: ByteArray(0)
                check(status > 0) { value.decodeToString() }
                value
            }
        } finally {
            plain_ble_buffer_free(buffer)
        }
    }

    actual fun encoder(data: ByteArray, requestId: Int, limit: Int): Long = data.usePinned { pinned ->
        val handle = plain_ble_encoder(
            requestId.toUInt(),
            limit.toUInt(),
            if (data.isEmpty()) null else pinned.addressOf(0).reinterpret(),
            data.size.toULong(),
        ).toLong()
        check(handle != 0L) { "Invalid BLE encoder parameters" }
        handle
    }

    actual fun create(stream: Boolean): Long = plain_ble_new(stream).toLong()
    actual fun free(handle: Long) = plain_ble_free(handle.toULong())
    actual fun info(handle: Long): Long = plain_ble_info(handle.toULong()).toLong()

    actual fun fragment(action: Int, handle: Long, data: ByteArray): ByteArray? = data.usePinned { pinned ->
        val buffer = plain_ble_fragment(
            action,
            handle.toULong(),
            if (data.isEmpty()) null else pinned.addressOf(0).reinterpret(),
            data.size.toULong(),
        )
        try {
            buffer.useContents {
                if (status == 0) return@useContents null
                val value = this.data?.reinterpret<ByteVar>()?.readBytes(len.toInt()) ?: ByteArray(0)
                check(status > 0) { value.decodeToString() }
                value
            }
        } finally {
            plain_ble_buffer_free(buffer)
        }
    }
}
