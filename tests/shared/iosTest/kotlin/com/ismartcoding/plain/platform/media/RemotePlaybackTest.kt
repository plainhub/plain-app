@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class, kotlinx.coroutines.ExperimentalCoroutinesApi::class)

package com.ismartcoding.plain.platform.media

import androidx.compose.foundation.pager.PagerState
import androidx.navigation.NavHostController
import com.ismartcoding.plain.features.audio.AudioCommands
import com.ismartcoding.plain.features.chat.peer.ManagedThumbnailResourcesTest.Fixture
import com.ismartcoding.plain.models.AudioItem
import com.ismartcoding.plain.models.File
import com.ismartcoding.plain.rust.graphql.ContentSource
import com.ismartcoding.plain.ui.components.DialogHelper
import com.ismartcoding.plain.ui.files.components.openFile
import com.ismartcoding.plain.ui.media.viewer.previewer.MediaPreviewerState
import com.ismartcoding.plain.ui.media.viewer.previewer.TransformItemState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import platform.AVFoundation.*
import platform.MediaPlayer.MPMediaItemPropertyArtist
import platform.MediaPlayer.MPMediaItemPropertyTitle
import platform.MediaPlayer.nowPlayingInfo
import kotlin.test.*
import kotlin.time.Instant

class RemotePlaybackTest {
    @Test
    fun remoteAudioLoadsANetworkAssetWithAPinnedLoader() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        val source = ContentSource.Remote(Fixture().client())
        val audio = AudioItem(title = "Track", artist = "Artist", path = "/fixtures/track.mp3", durationMs = 60000)
        val resource = source.client.resource(audio.path)
        try {
            AudioCommands.bindRemoteOutput(source, audio, resource)
            createAudioPlayer().load(audio.copy(path = resource.url), 0, 1f, 1)
            val item = assertNotNull(AVPlayerAudioPlayer.player?.currentItem)
            assertEquals(audio.title, item.nowPlayingInfo?.get(MPMediaItemPropertyTitle))
            assertEquals(audio.artist, item.nowPlayingInfo?.get(MPMediaItemPropertyArtist))
            val asset = item.asset as AVURLAsset
            assertFalse(asset.URL.isFileURL())
            assertNotNull(asset.resourceLoader.delegate)
            createAudioPlayer().clear()
            assertNull(asset.resourceLoader.delegate)
        } finally {
            createAudioPlayer().clear()
            AudioCommands.useLocalSource()
            Dispatchers.resetMain()
        }
    }

    @Test
    fun remoteFileVideoOpensWithoutGlobalLoading() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        var loadingDuringMetadata: Boolean? = null
        val source = ContentSource.Remote(Fixture().client { query ->
            if ("fileInfo(" in query) {
                loadingDuringMetadata = DialogHelper.loading.value
                throw kotlinx.coroutines.CancellationException()
            }
        })
        val file = File(name = "clip.mp4", path = "/fixtures/clip.mp4", permission = "r", createdAt = null,
            updatedAt = Instant.fromEpochMilliseconds(0), size = 1000000, isDir = false, childCount = 0)
        val state = MediaPreviewerState(this, PagerState { 1 })
        try {
            val thumbnail = TransformItemState()
            openFile(listOf(file), file, NavHostController(), state, thumbnail, source = source)
            testScheduler.runCurrent()
            assertFalse(DialogHelper.loading.value)
            assertEquals(false, loadingDuringMetadata)
        } finally {
            state.close()
            Dispatchers.resetMain()
        }
    }
}
