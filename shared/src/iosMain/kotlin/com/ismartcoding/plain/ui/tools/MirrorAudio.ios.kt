@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package com.ismartcoding.plain.ui.tools

import com.ismartcoding.plain.platform.media.configureMediaPlaybackSession
import kotlinx.cinterop.*
import platform.AVFAudio.*
import platform.CoreAudioTypes.*
import platform.Foundation.NSError
import platform.posix.memcpy

internal actual fun openMirrorAudio(): MirrorAudio = object : MirrorAudio {
    private val engine = AVAudioEngine()
    private val player = AVAudioPlayerNode()
    private val pcm = AVAudioFormat(standardFormatWithSampleRate = 48000.0, channels = 2u)
    private val opus = memScoped {
        val format = alloc<AudioStreamBasicDescription>()
        format.mFormatID = kAudioFormatOpus
        format.mSampleRate = 48000.0
        format.mChannelsPerFrame = 2u
        format.mFramesPerPacket = 960u
        AVAudioFormat(format.ptr)
    }
    private val converter = AVAudioConverter(opus, pcm)
    private val packet = AVAudioCompressedBuffer(opus, 1u, 4096)

    init {
        configureMediaPlaybackSession()
        engine.attachNode(player)
        engine.connect(player, engine.mainMixerNode, pcm)
        memScoped {
            val error = alloc<ObjCObjectVar<NSError?>>()
            check(engine.startAndReturnError(error.ptr)) {
                error.value?.localizedDescription ?: "Could not start audio output"
            }
        }
        player.play()
    }

    override fun play(bytes: ByteArray) {
        val length = bytes.size
        require(length in 1..packet.maximumPacketSize)
        bytes.usePinned { memcpy(packet.data, it.addressOf(0), length.toULong()) }
        packet.byteLength = length.toUInt()
        packet.packetCount = 1u
        packet.packetDescriptions?.pointed?.apply {
            mStartOffset = 0
            mDataByteSize = length.toUInt()
            mVariableFramesInPacket = 960u
        }
        val output = AVAudioPCMBuffer(pcm, 960u)
        var available = true
        val result = converter.convertToBuffer(output, null) { _, status ->
            if (available) {
                available = false
                status?.pointed?.value = AVAudioConverterInputStatus_HaveData
                packet
            } else {
                status?.pointed?.value = AVAudioConverterInputStatus_NoDataNow
                null
            }
        }
        check(result != AVAudioConverterOutputStatus_Error)
        if (output.frameLength > 0u) player.scheduleBuffer(output, null)
    }

    override fun close() {
        player.stop()
        engine.stop()
    }
}
