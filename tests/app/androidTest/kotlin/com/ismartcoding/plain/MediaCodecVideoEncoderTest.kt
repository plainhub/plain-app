package com.ismartcoding.plain

import android.media.MediaFormat
import android.os.Build
import com.ismartcoding.plain.services.screenmirror.MediaCodecVideoEncoder
import org.junit.Assert.assertEquals
import org.junit.Test

class MediaCodecVideoEncoderTest {
    @Test
    fun surfaceInputIsLimitedToConfiguredFrameRate() {
        for (rate in listOf(60, 30)) {
            val format = MediaCodecVideoEncoder(720, 1280, rate).createFormat(MediaFormat.MIMETYPE_VIDEO_AVC)
            assertEquals(rate, format.getInteger(MediaFormat.KEY_FRAME_RATE))
            if (Build.VERSION.SDK_INT >= 29) {
                assertEquals(rate.toFloat(), format.getFloat(MediaFormat.KEY_MAX_FPS_TO_ENCODER), 0f)
            }
        }
    }
}
