package com.ismartcoding.plain.lib.screenmirror

/**
 * Binary video frame protocol — wraps raw AVC/HEVC/Opus NAL data with metadata
 * needed for loss detection, error recovery, and A/V sync.
 *
 * Wire format (14-byte header + payload, big-endian):
 *   offset  size  field
 *   0       1     magic     0x56 ('V')
 *   1       1     flags     bit0: isKeyFrame
 *                           bit1: isConfig (SPS/PPS)
 *                           bit2: isAudio
 *                           bits3–4: clockwise quarter turns
 *                           bit5: HEVC (negotiated camera only)
 *   2       4     frameId   uint32, monotonic per-stream
 *   6       8     timestamp int64, PTS in microseconds
 *   14      N     data      NAL / Opus bytes
 *
 * Lives in commonMain so unit tests run on JVM without Android deps.
 */
object VideoPacket {
    const val MAGIC: Byte = 0x56
    const val HEADER_SIZE = 14

    const val FLAG_KEY_FRAME: Byte = 0x01
    const val FLAG_CONFIG: Byte = 0x02
    const val FLAG_HEVC: Byte = 0x20
    const val FLAG_AUDIO: Byte = 0x04

    class VideoStream {
        @kotlin.concurrent.Volatile
        private var frameId = 0

        fun packet(
            timestamp: Long,
            key: Boolean,
            data: ByteArray,
            rotation: Int = 0,
            config: ByteArray? = null,
            hevc: Boolean = false,
        ): ByteArray {
            require(rotation in 0..270 && rotation % 90 == 0)
            val flags = (rotation / 90 shl 3) or (if (key) FLAG_KEY_FRAME.toInt() else 0) or
                (if (hevc) FLAG_HEVC.toInt() else 0)
            return encode(frameId++, timestamp, flags.toByte(), data, if (key) config else null)
        }
    }

    fun encode(
        frameId: Int,
        timestamp: Long,
        flags: Byte,
        data: ByteArray,
        prefix: ByteArray? = null,
    ): ByteArray {
        val offset = HEADER_SIZE + (prefix?.size ?: 0)
        val out = ByteArray(offset + data.size)
        out[0] = MAGIC
        out[1] = flags
        out[2] = ((frameId ushr 24) and 0xFF).toByte()
        out[3] = ((frameId ushr 16) and 0xFF).toByte()
        out[4] = ((frameId ushr 8) and 0xFF).toByte()
        out[5] = (frameId and 0xFF).toByte()
        var ts = timestamp
        for (i in 7 downTo 0) {
            out[6 + i] = (ts and 0xFF).toByte()
            ts = ts ushr 8
        }
        prefix?.copyInto(out, HEADER_SIZE)
        data.copyInto(out, offset)
        return out
    }
}
