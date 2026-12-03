package com.ismartcoding.plain.ui.components

import com.ismartcoding.plain.features.files.DriveType
import com.ismartcoding.plain.features.files.FilesType
import com.ismartcoding.plain.features.files.FolderOption
import com.ismartcoding.plain.models.StorageMount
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
            mounts = listOf(
                StorageMount("app", "App Data", appData, DriveType.APP),
                mount(downloads, "Downloads"),
                mount(projects, "Projects"),
                mount(systemRoot, "Local Files"),
            ),
        )

        val folders = options.filter { it.type == FilesType.INTERNAL_STORAGE }
        assertEquals(listOf(downloads, projects, systemRoot), folders.map { it.rootPath })
        assertEquals(folders.map { it.rootPath }, folders.map { it.fullPath })
        assertEquals(listOf("Downloads", "Projects", "Local Files"), folders.map { it.title })
        assertEquals(projects, options.single { it.isChecked }.fullPath)
        assertTrue(folders.none { it.isFavoriteFolder })
        assertTrue(folders.all { it.isGrantedDirectory })
        assertEquals(listOf("mount:$downloads", "mount:$projects", "mount:$systemRoot"), folders.map { it.grantedMountId })
    }

    @Test
    fun directoryPickerDoesNotSelectAFolderWithOnlyAMatchingPathPrefix() {
        val downloads = "/file-provider/Downloads"
        val options = options(selectedPath = "$downloads-old/Child", mounts = listOf(mount(downloads, "Downloads")))

        assertTrue(options.none { it.isChecked })
    }

    @Test
    fun selectingAndRenamingKeepTheOrderOfGrantedDirectories() {
        val reports = mount("/file-provider/Reports", "Reports")
        val archives = mount("/file-provider/Archives", "Archives")
        val before = options(selectedPath = reports.path, mounts = listOf(reports, archives))
        val after = options(
            selectedPath = archives.path,
            mounts = listOf(reports, archives.copy(name = "Prior years")),
        )
        val beforeFolders = before.filter { it.isGrantedDirectory }
        val afterFolders = after.filter { it.isGrantedDirectory }

        assertEquals(listOf(reports.path, archives.path), beforeFolders.map { it.fullPath })
        assertEquals(beforeFolders.map { it.fullPath }, afterFolders.map { it.fullPath })
        assertEquals(beforeFolders.map { it.grantedMountId }, afterFolders.map { it.grantedMountId })
        assertEquals(listOf("Reports", "Prior years"), afterFolders.map { it.title })
        assertEquals(archives.path, after.single { it.isChecked }.fullPath)
    }

    @Test
    fun directorySizesUseTheMountSnapshotWithoutChangingDiskLabels() {
        val rows = options(selectedPath = documents, mounts = listOf(
            mount(documents, "Documents"),
            mount("/empty", "Empty").copy(usedBytes = 0),
            mount("/disk", "Disk").copy(totalBytes = 100, usedBytes = 40),
            StorageMount("app", "App Data", appData, DriveType.APP, usedBytes = 1500000),
        ))
        assertEquals(listOf(null, "Calculating…", "0 B", null, "1.5 MB"), rows.map { it.subtitle })
    }

    @Test
    fun volumeBrowsingStillShowsInternalStorage() {
        val options = options(
            selectedPath = "$documents/Downloads",
            mounts = listOf(mount(documents, "Internal Storage")),
            usesSystemDirectoryPicker = false,
        )

        assertEquals(listOf("", documents, appData), options.map { it.fullPath })
        val selected = options.single { it.isChecked }
        assertEquals(documents, selected.fullPath)
        assertEquals("Internal Storage", selected.title)
        assertEquals(null, selected.grantedMountId)
    }

    private fun options(
        selectedPath: String,
        mounts: List<StorageMount> = emptyList(),
        usesSystemDirectoryPicker: Boolean = true,
    ): List<FolderOption> = buildFolderOptions(
        mounts = mounts,
        appPath = appData,
        favoriteFolders = emptyList(),
        selectedPath = selectedPath,
        filesType = FilesType.INTERNAL_STORAGE,
        usesSystemDirectoryPicker = usesSystemDirectoryPicker,
        isLocal = true,
        recentsText = "Recent",
        calculatingText = "Calculating…",
        appDataText = "App Data",
    )

    private fun mount(path: String, name: String) =
        StorageMount("mount:$path", name, path, DriveType.INTERNAL_STORAGE)
}
