@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.ismartcoding.plain.ui.media

import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.TopAppBarScrollBehavior
import androidx.compose.foundation.layout.Box
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.ImageComposeScene
import com.ismartcoding.plain.ui.base.PTopAppBar
import com.ismartcoding.plain.ui.audio.AudioViewModel
import com.ismartcoding.plain.ui.files.documents.DocsViewModel
import com.ismartcoding.plain.ui.videos.VideosViewModel
import androidx.compose.ui.use
import com.ismartcoding.plain.ui.images.ImagesViewModel
import kotlin.test.*

class MediaSidebarTest {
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
