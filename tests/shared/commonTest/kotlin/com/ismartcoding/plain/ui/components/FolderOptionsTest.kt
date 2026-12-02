package com.ismartcoding.plain.ui.components

import com.ismartcoding.plain.features.files.DriveType
import com.ismartcoding.plain.features.files.FilesType
import com.ismartcoding.plain.features.files.FolderOption
import com.ismartcoding.plain.platform.files.StorageRoot
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class FolderOptionsTest {
    private val documents = "/plain-app/Documents"
    private val appData = "/plain-app/Library/Application Support"

    @Test
    fun directoryPickerShowsNoStorageFolderBeforeASelection() {
        val options = options(selectedPath = documents)

        assertEquals(listOf("", appData), options.map { it.fullPath })
        assertTrue(options.none { it.isChecked })
    }

    @Test
    fun directoryPickerShowsEachGrantedFolderAndSelectsTheClosestRoot() {
        val downloads = "/file-provider/Downloads"
        val projects = "$downloads/Projects"
        val systemRoot = "/file-provider/File Provider Storage"

        val options = options(
            selectedPath = "$projects/Child",
            grants = mapOf(
                documents to "Documents",
                "$documents/downloads" to "Private Downloads",
                appData to "App Data",
                downloads to "Downloads",
                projects to "Projects",
                systemRoot to "File Provider Storage",
            ),
        )

        val folders = options.filter { it.type == FilesType.INTERNAL_STORAGE }
        assertEquals(listOf(downloads, projects, systemRoot), folders.map { it.rootPath })
        assertEquals(folders.map { it.rootPath }, folders.map { it.fullPath })
        assertEquals(listOf("Downloads", "Projects", "Local Files"), folders.map { it.title })
        assertEquals(projects, options.single { it.isChecked }.fullPath)
        assertTrue(folders.none { it.isFavoriteFolder })
    }

    @Test
    fun directoryPickerDoesNotSelectAFolderWithOnlyAMatchingPathPrefix() {
        val downloads = "/file-provider/Downloads"
        val options = options(selectedPath = "$downloads-old/Child", grants = mapOf(downloads to "Downloads"))

        assertTrue(options.none { it.isChecked })
    }

    @Test
    fun volumeBrowsingStillShowsInternalStorage() {
        val options = options(selectedPath = "$documents/Downloads", usesSystemDirectoryPicker = false)

        assertEquals(listOf("", documents, appData), options.map { it.fullPath })
        val selected = options.single { it.isChecked }
        assertEquals(documents, selected.fullPath)
        assertEquals("Internal Storage", selected.title)
    }

    private fun options(
        selectedPath: String,
        grants: Map<String, String> = emptyMap(),
        usesSystemDirectoryPicker: Boolean = true,
    ): List<FolderOption> = localFolderOptions(
        roots = listOf(StorageRoot(documents, DriveType.INTERNAL_STORAGE)),
        grants = grants,
        appPath = appData,
        favoriteFolders = emptyList(),
        selectedPath = selectedPath,
        filesType = FilesType.INTERNAL_STORAGE,
        usesSystemDirectoryPicker = usesSystemDirectoryPicker,
        recentsText = "Recent",
        internalStorageText = "Internal Storage",
        sdcardText = "SD Card",
        usbStorageText = "USB Storage",
        appDataText = "App Data",
        localStorageText = "Local Files",
    )
}
