package com.ismartcoding.plain.ui.components

import com.ismartcoding.plain.features.files.DriveType
import com.ismartcoding.plain.features.files.FilesType
import com.ismartcoding.plain.features.files.FolderOption
import com.ismartcoding.plain.platform.files.GrantedDirectory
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
            grants = listOf(
                GrantedDirectory(documents, "Documents"),
                GrantedDirectory("$documents/downloads", "Private Downloads"),
                GrantedDirectory(appData, "App Data"),
                GrantedDirectory(downloads, "Downloads"),
                GrantedDirectory(projects, "Projects"),
                GrantedDirectory(systemRoot, "File Provider Storage"),
            ),
        )

        val folders = options.filter { it.type == FilesType.INTERNAL_STORAGE }
        assertEquals(listOf(downloads, projects, systemRoot), folders.map { it.rootPath })
        assertEquals(folders.map { it.rootPath }, folders.map { it.fullPath })
        assertEquals(listOf("Downloads", "Projects", "Local Files"), folders.map { it.title })
        assertEquals(projects, options.single { it.isChecked }.fullPath)
        assertTrue(folders.none { it.isFavoriteFolder })
        assertTrue(folders.all { it.isGrantedDirectory })
    }

    @Test
    fun directoryPickerDoesNotSelectAFolderWithOnlyAMatchingPathPrefix() {
        val downloads = "/file-provider/Downloads"
        val options = options(selectedPath = "$downloads-old/Child", grants = listOf(GrantedDirectory(downloads, "Downloads")))

        assertTrue(options.none { it.isChecked })
    }

    @Test
    fun selectingAndRenamingKeepTheOrderOfGrantedDirectories() {
        val reports = GrantedDirectory("/file-provider/Reports", "Reports")
        val archives = GrantedDirectory("/file-provider/Archives", "Archives")
        val before = options(selectedPath = reports.path, grants = listOf(reports, archives))
        val after = options(
            selectedPath = archives.path,
            grants = listOf(reports, archives.copy(alias = "Prior years")),
        )
        val beforeFolders = before.filter { it.isGrantedDirectory }
        val afterFolders = after.filter { it.isGrantedDirectory }

        assertEquals(listOf(reports.path, archives.path), beforeFolders.map { it.fullPath })
        assertEquals(beforeFolders.map { it.fullPath }, afterFolders.map { it.fullPath })
        assertEquals(listOf("Reports", "Prior years"), afterFolders.map { it.title })
        assertEquals(archives.path, after.single { it.isChecked }.fullPath)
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
        grants: List<GrantedDirectory> = emptyList(),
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
