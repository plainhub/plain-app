package com.ismartcoding.plain.ui.search

import androidx.compose.ui.geometry.Size
import com.ismartcoding.plain.models.Image
import com.ismartcoding.plain.models.Video
import com.ismartcoding.plain.ui.media.MediaPreviewData
import com.ismartcoding.plain.ui.media.viewer.previewer.TransformItemState
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Instant

class GlobalSearchMediaPreviewTest {
    private val time = Instant.fromEpochMilliseconds(0)
    private val photo = Image("photo", "Photo", "ph://test-photo/L0/001", 0, "", time, time, null,
        width = 4000, height = 3000)
    private val video = Video("video", "Video", "ph://test-video/L0/001", 2000, 0, "", time, time, null,
        width = 1920, height = 1080, rotation = 90)

    @Test
    fun photoPreviewKeepsCatalogDimensionsWithoutOpeningThePhotoUriAsAFile() = runTest {
        val hit = GlobalSearchHit("photo", "Photo", source = GlobalSearchSource.Image(photo),
            action = GlobalSearchAction.Navigate("unused"))
        val item = checkNotNull(hit.previewItem())
        val transform = TransformItemState(scope = this)
        MediaPreviewData.setDataAsync(transform, listOf(item), item)
        assertEquals(Size(4000f, 3000f), transform.intrinsicSize)
    }

    @Test
    fun videoPreviewKeepsRotatedCatalogDimensionsWithoutOpeningThePhotoUriAsAFile() = runTest {
        val hit = GlobalSearchHit("video", "Video", source = GlobalSearchSource.Video(video),
            action = GlobalSearchAction.Navigate("unused"))
        val item = checkNotNull(hit.previewItem())
        val transform = TransformItemState(scope = this)
        MediaPreviewData.setDataAsync(transform, listOf(item), item)
        assertEquals(Size(1080f, 1920f), transform.intrinsicSize)
    }
}
