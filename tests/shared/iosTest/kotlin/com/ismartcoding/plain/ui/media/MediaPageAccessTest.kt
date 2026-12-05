package com.ismartcoding.plain.ui.media

import com.ismartcoding.plain.platform.files.GrantedDirectory
import com.ismartcoding.plain.platform.permissions.Permission
import com.ismartcoding.plain.platform.system.IosFilePicker
import com.ismartcoding.plain.platform.system.IosPermissionChecker
import com.ismartcoding.plain.platform.system.IosPlatformRegistry
import com.ismartcoding.plain.ui.audio.AudioViewModel
import com.ismartcoding.plain.ui.components.refreshStoragePermission
import com.ismartcoding.plain.ui.files.documents.DocsViewModel
import com.ismartcoding.plain.ui.images.ImagesViewModel
import com.ismartcoding.plain.ui.videos.VideosViewModel
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.test.assertNull

class MediaPageAccessTest {
    private var photos = false
    private var folders = emptyList<GrantedDirectory>()

    @BeforeTest
    fun installAdapters() {
        IosPlatformRegistry.setPermissionChecker(object : IosPermissionChecker {
            override fun isGranted(permission: String) = permission == Permission.READ_MEDIA_IMAGES.name && photos
            override fun requestPermission(permission: String) = error("Unexpected request")
            override fun openAppSettings() = error("Unexpected settings")
        })
        IosPlatformRegistry.setFilePicker(object : IosFilePicker {
            override fun grantedDirectories() = folders
            override fun hasUnavailableDirectories() = false
            override fun removeGrantedDirectory(path: String) = error("Unexpected removal")
            override fun pickFile(tag: String, type: String, multiple: Boolean) = error("Unexpected picker")
        })
    }

    @Test
    fun videosAndImagesRequestPhotosOnFirstEntry() {
        for (page in listOf(VideosViewModel(), ImagesViewModel())) {
            photos = false
            assertFalse(page.hasLocalMediaAccess())
            assertEquals(Permission.READ_MEDIA_IMAGES, page.mediaPermission?.permission)
            photos = true
            assertTrue(page.hasLocalMediaAccess())
        }
    }

    @Test
    fun grantedFolderKeepsBothVisualLibrariesAvailableWithoutPhotos() {
        folders = listOf(GrantedDirectory("/provider/pictures", "Pictures", "pictures"))
        assertTrue(ImagesViewModel().hasLocalMediaAccess())
        assertTrue(VideosViewModel().hasLocalMediaAccess())
    }

    @Test
    fun audioRequiresFolder() = checkFolderAccess(AudioViewModel())

    @Test
    fun documentsRequireFolder() = checkFolderAccess(DocsViewModel())

    private fun checkFolderAccess(page: BaseMediaViewModel<*>) {
        photos = true
        var loads = 0
        fun refresh() = refreshStoragePermission(page.hasPermission, page::hasLocalMediaAccess) { loads++ }
        refresh()
        assertFalse(page.hasPermission.value)
        assertNull(page.mediaPermission)
        assertEquals(0, loads)
        folders = listOf(GrantedDirectory("/provider/music", "Music", "music"))
        repeat(2) { refresh() }
        assertTrue(page.hasPermission.value)
        assertEquals(1, loads)
        folders = emptyList()
        refresh()
        assertFalse(page.hasPermission.value)
    }

    @Test
    fun localDrawerIsAvailableBeforeAccess() {
        for (page in listOf(ImagesViewModel(), VideosViewModel(), AudioViewModel(), DocsViewModel())) {
            assertFalse(page.hasPermission.value)
            assertTrue(page.canOpenMediaDrawer)
        }
    }

    @Test
    fun onlyFolderBasedMediaPagesOfferAddingFolders() {
        assertFalse(ImagesViewModel().canAddMediaFolder)
        assertFalse(VideosViewModel().canAddMediaFolder)
        assertTrue(AudioViewModel().canAddMediaFolder)
        assertTrue(DocsViewModel().canAddMediaFolder)
    }
}
