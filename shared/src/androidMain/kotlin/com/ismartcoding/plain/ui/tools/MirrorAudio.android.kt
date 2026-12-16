package com.ismartcoding.plain.ui.tools

import android.media.AudioFormat
import android.media.AudioTrack
import android.media.MediaCodec
import android.media.MediaFormat
import java.nio.ByteBuffer
import java.nio.ByteOrder

internal actual fun openMirrorAudio(): MirrorAudio = object : MirrorAudio {
    private val info = MediaCodec.BufferInfo()
    private val codec = MediaCodec.createDecoderByType(MediaFormat.MIMETYPE_AUDIO_OPUS)
    private val track: AudioTrack

    init {
        val format = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_OPUS, 48000, 2).apply {
            val head = ByteBuffer.allocate(19).order(ByteOrder.LITTLE_ENDIAN)
            head.put("OpusHead".toByteArray()).put(1).put(2).putShort(0).putInt(48000).putShort(0).put(0)
            head.rewind()
            setByteBuffer("csd-0", head)
            setByteBuffer("csd-1", ByteBuffer.allocate(8))
            setByteBuffer("csd-2", ByteBuffer.allocate(8))
        }
        try {
            codec.configure(format, null, null, 0)
            codec.start()
            val channels = AudioFormat.CHANNEL_OUT_STEREO
            val encoding = AudioFormat.ENCODING_PCM_16BIT
            track = AudioTrack.Builder().setAudioFormat(AudioFormat.Builder().setSampleRate(48000)
                .setChannelMask(channels).setEncoding(encoding).build())
                .setBufferSizeInBytes(AudioTrack.getMinBufferSize(48000, channels, encoding)).build()
            track.play()
        } catch (e: Exception) {
            codec.release()
            throw e
        }
    }

    override fun play(bytes: ByteArray) {
        val index = codec.dequeueInputBuffer(10000)
        if (index >= 0) {
            checkNotNull(codec.getInputBuffer(index)).put(bytes)
            codec.queueInputBuffer(index, 0, bytes.size, 0, 0)
        }
        while (true) {
            val output = codec.dequeueOutputBuffer(info, 0)
            if (output == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) continue
            if (output < 0) break
            val buffer = checkNotNull(codec.getOutputBuffer(output))
            check(track.write(buffer, info.size, AudioTrack.WRITE_BLOCKING) == info.size)
            codec.releaseOutputBuffer(output, false)
        }
    }

    override fun close() {
        track.release()
        codec.release()
    }
}
