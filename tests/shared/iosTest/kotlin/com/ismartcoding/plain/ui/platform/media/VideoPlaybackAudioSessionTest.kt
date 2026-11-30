@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package com.ismartcoding.plain.ui.platform.media

import platform.AVFAudio.AVAudioSession
import platform.AVFAudio.AVAudioSessionCategoryPlayback
import platform.AVFAudio.AVAudioSessionCategorySoloAmbient
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class VideoPlaybackAudioSessionTest {
    @Test
    fun previewRequestsMediaPlaybackFromTheSystem() {
        withDefaultCategory { session ->
            AVPlayerVideoController(claimAudioSession = true).requestAudioFocus()

            assertEquals(AVAudioSessionCategoryPlayback, session.category)
        }
    }

    @Test
    fun rawPlayerDoesNotChangeTheAppsAudioSession() {
        withDefaultCategory { session ->
            AVPlayerVideoController(claimAudioSession = false).requestAudioFocus()

            assertEquals(AVAudioSessionCategorySoloAmbient, session.category)
        }
    }

    private fun withDefaultCategory(test: (AVAudioSession) -> Unit) {
        val session = AVAudioSession.sharedInstance()
        val category = session.category
        val mode = session.mode
        val options = session.categoryOptions
        assertTrue(session.setCategory(AVAudioSessionCategorySoloAmbient, null))
        try {
            test(session)
        } finally {
            assertTrue(session.setCategory(category, mode, options, null))
        }
    }
}
