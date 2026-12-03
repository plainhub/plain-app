package com.ismartcoding.plain.tests

import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

internal object BleBinaryFixture {
    fun peer(clientId: String, body: ByteArray): ByteArray = message(metadata(1, clientId, ""), body)
    fun file(clientId: String, fileId: String, offset: Long, length: Int): ByteArray {
        val prefix = metadata(2, clientId, fileId)
        return message(ByteBuffer.allocate(prefix.size + 12).order(ByteOrder.LITTLE_ENDIAN).put(prefix).putLong(offset).putInt(length).array(), ByteArray(0))
    }
    fun response(bytes: ByteArray): Pair<Int, ByteArray> {
        val buffer = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        check(buffer.readLength() == 2)
        val length = buffer.readLength()
        val status = buffer.short.toInt() and 0xffff
        check(buffer.remaining() == length)
        return status to ByteArray(length).also { buffer.get(it) }
    }
    private fun metadata(operation: Int, first: String, second: String): ByteArray {
        val a = first.encodeToByteArray()
        val b = second.encodeToByteArray()
        return ByteBuffer.allocate(5 + a.size + b.size).order(ByteOrder.LITTLE_ENDIAN)
            .put(operation.toByte()).putShort(a.size.toShort()).put(a).putShort(b.size.toShort()).put(b).array()
    }
    private fun message(metadata: ByteArray, body: ByteArray): ByteArray =
        ByteArrayOutputStream().apply {
            writeLength(metadata.size)
            writeLength(body.size)
            write(metadata)
            write(body)
        }.toByteArray()

    private fun ByteArrayOutputStream.writeLength(length: Int) {
        var remaining = length
        while (remaining >= 0x80) {
            write((remaining and 0x7f) or 0x80)
            remaining = remaining ushr 7
        }
        write(remaining)
    }

    private fun ByteBuffer.readLength(): Int {
        var length = 0
        for (shift in 0..28 step 7) {
            val byte = get().toInt() and 0xff
            length = length or ((byte and 0x7f) shl shift)
            if (byte and 0x80 == 0) return length
        }
        error("Invalid BLE fixture length")
    }
}
