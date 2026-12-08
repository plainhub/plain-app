package com.ismartcoding.plain.rust.native

internal expect object RustBleBridge {
    fun call(action: Int, data: ByteArray): ByteArray?
    fun encoder(data: ByteArray, requestId: Int, limit: Int): Long
    fun create(stream: Boolean = false): Long
    fun free(handle: Long)
    fun info(handle: Long): Long
    fun fragment(action: Int, handle: Long, data: ByteArray): ByteArray?
}
