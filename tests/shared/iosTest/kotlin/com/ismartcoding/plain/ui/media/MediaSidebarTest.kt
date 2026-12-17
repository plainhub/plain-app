@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.ismartcoding.plain.ui.media

import androidx.compose.foundation.layout.Box
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.TopAppBarScrollBehavior
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.use
import coil3.ColorImage
import coil3.compose.AsyncImagePreviewHandler
import coil3.compose.LocalAsyncImagePreviewHandler
import com.ismartcoding.plain.models.MediaBucket
import com.ismartcoding.plain.models.MediaBucketCover
import com.ismartcoding.plain.platform.system.DataType
import com.ismartcoding.plain.ui.audio.AudioViewModel
import com.ismartcoding.plain.ui.base.PTopAppBar
import com.ismartcoding.plain.ui.components.MediaSidebarBucketItem
import com.ismartcoding.plain.ui.files.documents.DocsViewModel
import com.ismartcoding.plain.ui.images.ImagesViewModel
import com.ismartcoding.plain.ui.videos.VideosViewModel
import kotlin.test.*
import kotlin.time.Instant
import kotlinx.coroutines.Dispatchers

class MediaSidebarTest {
    @OptIn(coil3.annotation.ExperimentalCoilApi::class)
    @Test
    fun folderRefreshKeepsUnchangedThumbnails() {
        val covers = (1..4).map { MediaBucketCover("/fixture/$it.jpg", Instant.fromEpochMilliseconds(0), null) }
        val bucket = MediaBucket("fixture", "Fixture", 4, covers)
        val requests = mutableListOf<Any>()
        val handler = AsyncImagePreviewHandler { request ->
            requests.add(request.data)
            ColorImage()
        }
        val revision = mutableIntStateOf(1)
        val current = mutableStateOf(bucket)
        ImageComposeScene(320, 80, coroutineContext = Dispatchers.Unconfined) {
            CompositionLocalProvider(LocalInspectionMode provides true, LocalAsyncImagePreviewHandler provides handler) {
                MediaSidebarBucketItem(current.value, DataType.IMAGE, coversEnabled = true, coverRevision = revision.intValue) {}
            }
        }.use { scene ->
            var frame = 0L
            fun render() = repeat(3) { scene.render(++frame * 16_000_000L).close() }
            render()
            assertEquals(4, requests.size)
            revision.intValue++
            render()
            assertEquals(4, requests.size, "An unchanged folder must keep its four painters")
            val updated = covers.first().copy(updatedAt = Instant.fromEpochMilliseconds(1))
            current.value = bucket.copy(coverItems = listOf(updated) + covers.drop(1))
            render()
            assertEquals(5, requests.size)
            assertEquals(updated.path, requests.last())
        }
    }

    @Test
    fun selectingFolderRevealsCollapsedBar() {
        lateinit var bar: TopAppBarScrollBehavior
        var height = 0
        ImageComposeScene(320, 160) {
            bar = TopAppBarDefaults.enterAlwaysScrollBehavior()
            Box {
                PTopAppBar(title = "Media", scrollBehavior = bar, modifier = Modifier.onSizeChanged { height = it.height })
            }
        }.use { scene ->
            var frame = 0L
            fun render() = scene.render(++frame * 16_000_000L).close()
            render()
            val expanded = height
            assertTrue(expanded > 0)
            for (page in listOf(ImagesViewModel(), VideosViewModel(), AudioViewModel(), DocsViewModel())) {
                bar.nestedScrollConnection.onPreScroll(Offset(0f, -200f), NestedScrollSource.UserInput)
                bar.nestedScrollConnection.onPostScroll(Offset(0f, -200f), Offset.Zero, NestedScrollSource.UserInput)
                render()
                assertTrue(height < expanded)
                page.selectSidebarFilter(bar, bucketId = "camera")
                render()
                assertEquals("camera", page.bucketId.value)
                assertEquals(expanded, height)
                assertEquals(0f, bar.state.contentOffset)
            }
        }
    }
}
