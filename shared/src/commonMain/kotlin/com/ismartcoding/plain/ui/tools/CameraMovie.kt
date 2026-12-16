package com.ismartcoding.plain.ui.tools

import com.ismartcoding.plain.lib.screenmirror.H264AnnexB
import okio.Buffer
import okio.FileSystem
import okio.Path
import okio.buffer
import okio.use

// One AVC track, one contiguous chunk. Stream the payload to disk and append
// its index on stop. No decoded frames or complete recordings are held in RAM.
internal class CameraMovie(val path: Path, private val turns: Int) : AutoCloseable {
    private val output = FileSystem.SYSTEM.sink(path, mustCreate = true).buffer()
    private val sample = ByteArray(CAMERA_FRAME_LIMIT * 2)
    private val sizes = Buffer()
    private val sync = Buffer()
    private val timing = Buffer()
    private var sps = byteArrayOf()
    private var pps = byteArrayOf()
    private var previous = 0L
    private var duration = 0L
    private var payload = 0L
    private var offset = 0L
    private var frames = 0
    val started get() = frames > 0

    fun append(bytes: ByteArray, size: Int, timeMs: Long) {
        var key = false
        val length = H264AnnexB.toAvcc(bytes, size, sample) { type, data ->
            if (type == 7) {
                require(!started || sps.contentEquals(data))
                sps = data
                key = true
            } else {
                require(!started || pps.contentEquals(data))
                pps = data
            }
        }
        if (length == 0 || (!started && !key)) return
        if (!started) {
            require(sps.size in 4..65535 && pps.size in 1..65535)
            val header = Buffer().apply {
                box("ftyp") { writeUtf8("isom"); writeInt(512); writeUtf8("isomiso2avc1mp41") }
                writeInt(1)
                writeUtf8("mdat")
                writeLong(0)
            }
            offset = header.size
            output.writeAll(header)
        } else {
            val delta = (timeMs - previous).coerceIn(1, 10_000)
            duration += delta
            timing.writeInt(1).writeInt(delta.toInt())
        }
        previous = timeMs
        output.write(sample, 0, length)
        payload += length
        sizes.writeInt(length)
        frames++
        if (key) sync.writeInt(frames)
    }

    fun finish() {
        check(started)
        timing.writeInt(1).writeInt(33)
        duration += 33
        val movie = Buffer()
        movie.box("moov") {
            box("mvhd") {
                zeros(12)
                writeInt(1000).writeInt(duration.toInt()).writeInt(65536).writeShort(256)
                zeros(10)
                matrix(0)
                zeros(24)
                writeInt(2)
            }
            box("trak") {
                box("tkhd") {
                    writeInt(7).zeros(8)
                    writeInt(1).writeInt(0).writeInt(duration.toInt()).zeros(16)
                    matrix(turns)
                    writeInt(CAMERA_WIDTH shl 16).writeInt(CAMERA_HEIGHT shl 16)
                }
                box("mdia") {
                    box("mdhd") { zeros(12); writeInt(1000).writeInt(duration.toInt()).writeShort(0x55c4).writeShort(0) }
                    box("hdlr") { zeros(8); writeUtf8("vide"); zeros(12); writeUtf8("VideoHandler").writeByte(0) }
                    box("minf") {
                        box("vmhd") { writeInt(1).zeros(8) }
                        box("dinf") { box("dref") { writeInt(0).writeInt(1); box("url ") { writeInt(1) } } }
                        box("stbl") { sampleTable() }
                    }
                }
            }
        }
        output.writeAll(movie)
        output.close()
        FileSystem.SYSTEM.openReadWrite(path, mustExist = true).use {
            it.write(offset - 8, Buffer().writeLong(payload + 16), 8L)
        }
    }

    private fun Buffer.sampleTable() {
        box("stsd") {
            writeInt(0).writeInt(1)
            box("avc1") {
                zeros(6)
                writeShort(1).zeros(16)
                writeShort(CAMERA_WIDTH).writeShort(CAMERA_HEIGHT)
                writeInt(72 shl 16).writeInt(72 shl 16).writeInt(0).writeShort(1)
                zeros(32)
                writeShort(24).writeShort(65535)
                box("avcC") {
                    writeByte(1).write(sps, 1, 3).writeByte(255).writeByte(225)
                    writeShort(sps.size).write(sps).writeByte(1).writeShort(pps.size).write(pps)
                }
            }
        }
        box("stts") { writeInt(0).writeInt(frames); writeAll(timing) }
        box("stss") { writeInt(0).writeInt((sync.size / 4).toInt()); writeAll(sync) }
        box("stsc") { writeInt(0).writeInt(1).writeInt(1).writeInt(frames).writeInt(1) }
        box("stsz") { writeInt(0).writeInt(0).writeInt(frames); writeAll(sizes) }
        box("stco") { writeInt(0).writeInt(1).writeInt(offset.toInt()) }
    }

    override fun close() = output.close()
}

private fun Buffer.box(type: String, body: Buffer.() -> Unit) {
    val content = Buffer().apply(body)
    writeInt(content.size.toInt() + 8).writeUtf8(type)
    writeAll(content)
}

private fun Buffer.zeros(count: Int) { write(ByteArray(count)) }

private fun Buffer.matrix(turns: Int) {
    val cos = intArrayOf(1, 0, -1, 0)[turns]
    val sin = intArrayOf(0, 1, 0, -1)[turns]
    writeInt(cos shl 16).writeInt(sin shl 16).writeInt(0)
    writeInt(-sin shl 16).writeInt(cos shl 16).writeInt(0)
    writeInt(when (turns) { 1 -> CAMERA_HEIGHT; 2 -> CAMERA_WIDTH; else -> 0 } shl 16)
    writeInt(when (turns) { 2 -> CAMERA_HEIGHT; 3 -> CAMERA_WIDTH; else -> 0 } shl 16)
    writeInt(1 shl 30)
}
