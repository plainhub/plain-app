@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class, kotlinx.coroutines.ExperimentalCoroutinesApi::class)

package com.ismartcoding.plain.platform.media

import com.ismartcoding.plain.models.AudioItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import platform.AVFoundation.currentItem
import platform.MediaPlayer.MPMediaItemPropertyArtist
import platform.MediaPlayer.MPMediaItemPropertyTitle
import platform.MediaPlayer.nowPlayingInfo
import kotlin.test.*

class NowPlayingTest {
    @Test
    fun localPlaybackKeepsMetadataOnPauseAndReplacesItOnTrackChange() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        val player = createAudioPlayer()
        val track = AudioItem(title = "First", artist = "Artist", path = "/fixtures/first.mp3", durationMs = 60000)
        try {
            player.load(track, 0, 1f, 1)
            val source = assertNotNull(AVPlayerAudioPlayer.player)
            val session = assertNotNull(AVPlayerAudioPlayer.nowPlayingSession)
            assertTrue(session.automaticallyPublishesNowPlayingInfo)
            assertEquals(source, session.players.single())
            player.pause()
            assertEquals(track.title, source.currentItem?.nowPlayingInfo?.get(MPMediaItemPropertyTitle))
            player.play()
            player.load(track.copy(title = "Second", artist = "", path = "/fixtures/second.mp3"), 0, 1f, 2)
            assertEquals(session, AVPlayerAudioPlayer.nowPlayingSession)
            assertEquals("Second", source.currentItem?.nowPlayingInfo?.get(MPMediaItemPropertyTitle))
            assertEquals("", source.currentItem?.nowPlayingInfo?.get(MPMediaItemPropertyArtist))
            player.clear()
            assertNull(source.currentItem)
            assertNull(AVPlayerAudioPlayer.nowPlayingSession)
        } finally {
            player.clear()
            Dispatchers.resetMain()
        }
    }
}
