package com.ismartcoding.plain.ui.home

import com.ismartcoding.plain.models.MediaBucket
import com.ismartcoding.plain.models.MediaBucketCover
import com.ismartcoding.plain.platform.system.DataType
import kotlin.time.Instant
import com.ismartcoding.plain.ui.components.sidebarBucketCovers
import com.ismartcoding.plain.ui.media.OnceOnOpenLoader
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class OnceOnOpenLoaderTest {
    @Test
    fun loadedDrawersRetainFolderCoversAcrossCloseAndReopen() {
        for ((dataType, extension) in listOf(DataType.IMAGE to "jpg", DataType.VIDEO to "mp4", DataType.AUDIO to "mp3")) {
            val covers = (1..4).map { MediaBucketCover("/fixture/$it.$extension", Instant.fromEpochMilliseconds(0), null) }
            val bucket = MediaBucket("fixture", "Fixture", covers.size, covers)
            val loader = OnceOnOpenLoader()
            val coversAcrossToggles = listOf(false, true, false, true).map { isOpen ->
                loader.shouldLoad(isOpen)
                sidebarBucketCovers(bucket, dataType, coversEnabled = loader.hasOpened)
            }
            assertEquals(listOf(emptyList(), covers, covers, covers), coversAcrossToggles, dataType.name)
        }
        val doc = MediaBucketCover("/fixture/one.txt", Instant.fromEpochMilliseconds(0), null)
        val docs = MediaBucket("fixture", "Fixture", 1, listOf(doc))
        assertEquals(emptyList(), sidebarBucketCovers(docs, DataType.DOC, coversEnabled = true))
    }

    @Test
    fun closedDrawerNeverFires() {
        val loader = OnceOnOpenLoader()
        assertFalse(loader.shouldLoad(isOpen = false))
        assertFalse(loader.shouldLoad(isOpen = false))
    }

    @Test
    fun firstOpenFiresExactlyOnce() {
        val loader = OnceOnOpenLoader()
        assertTrue(loader.shouldLoad(isOpen = true))
        assertFalse(loader.shouldLoad(isOpen = true))
    }

    @Test
    fun reopenAfterCloseDoesNotRefire() {
        val loader = OnceOnOpenLoader()
        assertFalse(loader.shouldLoad(isOpen = false))
        assertTrue(loader.shouldLoad(isOpen = true))
        assertFalse(loader.shouldLoad(isOpen = false))
        assertFalse(loader.shouldLoad(isOpen = true))
    }

    @Test
    fun closedObservationsBeforeFirstOpenDoNotConsumeTheSingleFire() {
        val loader = OnceOnOpenLoader()
        loader.shouldLoad(isOpen = false)
        loader.shouldLoad(isOpen = false)
        assertTrue(loader.shouldLoad(isOpen = true))
    }
}
