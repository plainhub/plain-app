package com.ismartcoding.plain.rust.native

internal actual object RustBleBridge {
    init { System.loadLibrary("plain_rust") }
    private external fun callNative(action: Int, data: ByteArray): ByteArray?
    private external fun encoderNative(data: ByteArray, requestId: Int, limit: Int): Long
    private external fun newNative(stream: Boolean): Long
    private external fun freeNative(handle: Long)
    private external fun infoNative(handle: Long): Long
    private external fun fragmentNative(action: Int, handle: Long, data: ByteArray): ByteArray?
    actual fun call(action: Int, data: ByteArray): ByteArray? = callNative(action, data)
    actual fun encoder(data: ByteArray, requestId: Int, limit: Int): Long = encoderNative(data, requestId, limit)
    actual fun create(stream: Boolean): Long = newNative(stream)
    actual fun free(handle: Long) = freeNative(handle)
    actual fun info(handle: Long): Long = infoNative(handle)
    actual fun fragment(action: Int, handle: Long, data: ByteArray): ByteArray? = fragmentNative(action, handle, data)
}
