package com.ismartcoding.plain.rust.native

internal expect object RustBleBridge {
    fun encoder(data: ByteArray, requestId: Int, limit: Int): Long
    fun create(): Long
    fun free(handle: Long)
    fun info(handle: Long): Long
    fun call(action: Int, handle: Long, requestId: Int, sequence: Int, limit: Int, data: ByteArray): ByteArray?
}
