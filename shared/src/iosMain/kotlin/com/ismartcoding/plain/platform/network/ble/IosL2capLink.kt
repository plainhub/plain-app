@file:OptIn(ExperimentalForeignApi::class)

package com.ismartcoding.plain.platform.network.ble

import com.ismartcoding.plain.platform.system.PlatformLock
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.UByteVar
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.reinterpret
import kotlinx.cinterop.usePinned
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.withTimeoutOrNull
import platform.CoreBluetooth.CBL2CAPChannel
import platform.Foundation.NSDefaultRunLoopMode
import platform.Foundation.NSInputStream
import platform.Foundation.NSOutputStream
import platform.Foundation.NSRunLoop
import platform.Foundation.NSStream
import platform.Foundation.NSStreamDelegateProtocol
import platform.Foundation.NSStreamEvent
import platform.Foundation.NSStreamEventEndEncountered
import platform.Foundation.NSStreamEventErrorOccurred
import platform.Foundation.NSStreamEventHasBytesAvailable
import platform.Foundation.NSStreamEventHasSpaceAvailable
import platform.Foundation.NSThread
import platform.darwin.NSObject
import platform.darwin.dispatch_async
import platform.darwin.dispatch_get_main_queue
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.TimeSource

class IosL2capLink private constructor(
    // CoreBluetooth closes the connection when the channel is released, even if its streams survive.
    private val channel: CBL2CAPChannel,
    private val input: NSInputStream,
    private val output: NSOutputStream,
) : BleL2capRawLink {
    private val lock = PlatformLock()
    private val incoming = Channel<ByteArray>(Channel.UNLIMITED)
    private val decoder = BleStream.Decoder()
    private val inbox = BleInbox()
    private val queued = ArrayDeque<ByteArray>()
    private var outgoing: ByteArray? = null
    private var offset = 0
    private var closed = false
    private var delegate: Delegate? = null

    override val isOpen: Boolean get() = lock.withLock { !closed }
    override val remoteAddress: String get() = channel.peer?.identifier?.UUIDString.orEmpty()

    override suspend fun send(channel: Int, payload: ByteArray) {
        check(sendRaw(BleStream.encode(channel, payload))) { "BLE link closed" }
    }

    override suspend fun receive(channel: Int, timeoutMs: Long): ByteArray? {
        val started = TimeSource.Monotonic.markNow()
        while (true) {
            inbox.take(channel)?.let { return it }
            val remaining = timeoutMs.milliseconds - started.elapsedNow()
            if (remaining.isNegative() || remaining == 0.milliseconds) return null
            val result = withTimeoutOrNull(remaining) { incoming.receiveCatching() } ?: return null
            val chunk = result.getOrNull() ?: error("BLE link closed")
            inbox.add(decoder.push(chunk))
        }
    }

    override suspend fun readChunk(): ByteArray? = incoming.receiveCatching().getOrNull()

    override suspend fun writeRaw(bytes: ByteArray): Boolean = sendRaw(bytes)

    fun sendRaw(bytes: ByteArray): Boolean {
        val accepted = lock.withLock {
            if (closed) false else {
                queued.add(bytes)
                true
            }
        }
        if (accepted) requestFlush()
        return accepted
    }

    override fun close() {
        decoder.close()
        shutdown()
    }

    private fun shutdown() {
        val first = lock.withLock {
            if (closed) false else {
                closed = true
                true
            }
        }
        if (!first) return
        onMain {
            input.delegate = null
            output.delegate = null
            input.close()
            output.close()
            incoming.close()
        }
    }

    private fun activate() {
        val streamDelegate = Delegate(this)
        delegate = streamDelegate
        input.delegate = streamDelegate
        output.delegate = streamDelegate
        input.scheduleInRunLoop(NSRunLoop.mainRunLoop, NSDefaultRunLoopMode)
        output.scheduleInRunLoop(NSRunLoop.mainRunLoop, NSDefaultRunLoopMode)
        input.open()
        output.open()
    }

    private fun requestFlush() = onMain { flush() }

    private fun flush() {
        while (output.hasSpaceAvailable) {
            val slice = lock.withLock {
                if (outgoing == null || offset >= outgoing!!.size) {
                    outgoing = queued.removeFirstOrNull()
                    offset = 0
                }
                val data = outgoing ?: return@withLock null
                data to offset
            } ?: return
            val (data, start) = slice
            val wrote = data.usePinned { pinned ->
                output.write(pinned.addressOf(start).reinterpret(), (data.size - start).toULong()).toInt()
            }
            if (wrote < 0) shutdown()
            if (wrote <= 0) return
            lock.withLock { if (outgoing === data) offset += wrote }
        }
    }

    private fun readAvailable() {
        val scratch = ByteArray(4096)
        while (input.hasBytesAvailable) {
            val size = scratch.usePinned { pinned ->
                input.read(pinned.addressOf(0).reinterpret(), scratch.size.toULong()).toInt()
            }
            if (size > 0) incoming.trySend(scratch.copyOf(size))
            else {
                shutdown()
                return
            }
        }
    }

    private fun onMain(block: () -> Unit) {
        if (NSThread.isMainThread) block() else dispatch_async(dispatch_get_main_queue()) { block() }
    }

    private class Delegate(private val link: IosL2capLink) : NSObject(), NSStreamDelegateProtocol {
        override fun stream(aStream: NSStream, handleEvent: NSStreamEvent) {
            when (handleEvent) {
                NSStreamEventHasBytesAvailable -> if (aStream == link.input) link.readAvailable()
                NSStreamEventHasSpaceAvailable -> if (aStream == link.output) link.flush()
                NSStreamEventErrorOccurred, NSStreamEventEndEncountered -> link.shutdown()
            }
        }
    }

    companion object {
        fun open(channel: CBL2CAPChannel): IosL2capLink? {
            val input = channel.inputStream ?: return null
            val output = channel.outputStream ?: return null
            val link = IosL2capLink(channel, input, output)
            link.activate()
            return link
        }
    }
}
