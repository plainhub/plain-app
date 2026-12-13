package com.ismartcoding.plain.platform.network.ble

import com.ismartcoding.plain.lib.toNSData
import kotlinx.coroutines.runBlocking
import platform.CoreBluetooth.CBL2CAPChannel
import platform.Foundation.NSDate
import platform.Foundation.NSInputStream
import platform.Foundation.NSOutputStream
import platform.Foundation.NSRunLoop
import platform.Foundation.dateWithTimeIntervalSinceNow
import platform.Foundation.inputStreamWithData
import platform.Foundation.outputStreamToMemory
import platform.Foundation.runUntilDate
import kotlin.experimental.ExperimentalNativeApi
import kotlin.native.ref.WeakReference
import kotlin.native.runtime.GC
import kotlin.test.Test
import kotlin.test.assertNotNull
import kotlin.test.assertContentEquals

@OptIn(ExperimentalNativeApi::class, kotlin.native.runtime.NativeRuntimeApi::class)
class IosL2capLinkTest {
    private class Channel(reply: ByteArray) : CBL2CAPChannel() {
        private val source = checkNotNull(NSInputStream.inputStreamWithData(BleStream.encode(BleUuids.NEARBY, reply).toNSData()))
        private val sink = NSOutputStream.outputStreamToMemory()
        override fun inputStream() = source
        override fun outputStream() = sink
    }

    private fun connect(reply: ByteArray): Pair<IosL2capLink, WeakReference<Channel>> {
        val channel = Channel(reply)
        return checkNotNull(IosL2capLink.open(channel)) to WeakReference(channel)
    }

    @Test
    fun keepsChannelAliveDuringExchange() {
        val (link, channel) = connect(byteArrayOf(1))
        try {
            GC.collect()
            assertNotNull(channel.get())
        } finally {
            link.close()
        }
    }

    @Test
    fun receivesNearbyReplyFromStreamDelegate() {
        val reply = "peer".encodeToByteArray()
        val channel = Channel(reply)
        val link = checkNotNull(IosL2capLink.open(channel))
        try {
            NSRunLoop.mainRunLoop.runUntilDate(NSDate.dateWithTimeIntervalSinceNow(0.1))
            assertContentEquals(reply, runBlocking { link.receive(BleUuids.NEARBY, 100) })
        } finally {
            link.close()
        }
    }
}
