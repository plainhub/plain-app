package com.ismartcoding.plain.ui.media

import com.ismartcoding.plain.platform.files.writeBytesToPath
import com.ismartcoding.plain.platform.system.AppFeatureType
import kotlinx.cinterop.ExperimentalForeignApi
import platform.Foundation.NSTemporaryDirectory
import platform.Foundation.NSUUID
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalForeignApi::class)
class PhotoSettingsReturnTest {
    @Test
    fun restoresEitherPageOnceAfterFullAccess() {
        for (feature in listOf(AppFeatureType.IMAGES, AppFeatureType.VIDEOS)) {
            val path = savePage(feature)
            assertEquals(feature, takePhotoSettingsPage(path) { true })
            assertNull(takePhotoSettingsPage(path) { true })
        }
    }

    @Test
    fun discardsTheRequestIfFullAccessWasNotGranted() {
        val path = savePage(AppFeatureType.IMAGES)
        assertNull(takePhotoSettingsPage(path) { false })
        assertNull(takePhotoSettingsPage(path) { true })
    }

    private fun savePage(feature: AppFeatureType): String {
        val path = NSTemporaryDirectory() + NSUUID().UUIDString
        assertTrue(writeBytesToPath(path, feature.name.encodeToByteArray()))
        return path
    }
}
