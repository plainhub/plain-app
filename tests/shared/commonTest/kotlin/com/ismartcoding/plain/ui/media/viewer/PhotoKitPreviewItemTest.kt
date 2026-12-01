package com.ismartcoding.plain.ui.media.viewer

import com.ismartcoding.plain.models.Image
import com.ismartcoding.plain.models.Video
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Instant

class PhotoKitPreviewItemTest {
    @Test
    fun photoKit_details_show_the_format_from_the_original_filename() {
        val id = "photos:fixture/L0/001"
        val path = "ph://fixture/L0/001"
        val stamp = Instant.fromEpochMilliseconds(0)
        val photo = Image(id, "Fixture.HEIC", path, 10, "photos", stamp, stamp, null)
        val video = Video(id, "Fixture.MOV", path, 10, 10, "photos", stamp, stamp, null)
        assertEquals("image/heic", PreviewItem(id, path, data = photo).getMimeType())
        assertEquals("video/quicktime", PreviewItem(id, path, data = video).getMimeType())
    }
}
