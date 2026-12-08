package com.ismartcoding.plain.tests

import java.io.ByteArrayOutputStream
import java.net.URLEncoder

internal object BleBinaryFixture {
    fun peer(clientId: String, body: ByteArray): ByteArray =
        request(1, "/peer_graphql", mapOf("c-id" to clientId), body)

    fun file(clientId: String, fileId: String): ByteArray {
        val id = URLEncoder.encode(fileId, "UTF-8")
        return request(0, "/fs?id=$id&action=DOWNLOAD", mapOf("c-id" to clientId, "range" to "bytes=0-8191"))
    }

    fun status(bytes: ByteArray): Int = (bytes[0].toInt() and 0xff) or ((bytes[1].toInt() and 0xff) shl 8)

    private fun request(
        method: Int,
        path: String,
        headers: Map<String, String>,
        body: ByteArray = ByteArray(0),
    ): ByteArray = ByteArrayOutputStream().apply {
        write(method)
        field(path)
        writeLength(headers.size)
        headers.forEach { (name, value) ->
            field(name)
            field(value)
        }
        write(body)
    }.toByteArray()

    private fun ByteArrayOutputStream.field(value: String) {
        val bytes = value.encodeToByteArray()
        writeLength(bytes.size)
        write(bytes)
    }

    private fun ByteArrayOutputStream.writeLength(length: Int) {
        var remaining = length
        while (remaining >= 0x80) {
            write((remaining and 0x7f) or 0x80)
            remaining = remaining ushr 7
        }
        write(remaining)
    }
}
