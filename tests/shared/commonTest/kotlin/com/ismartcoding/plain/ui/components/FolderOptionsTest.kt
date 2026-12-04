package com.ismartcoding.plain.ui.components

import com.ismartcoding.plain.features.files.DriveType
import com.ismartcoding.plain.features.files.FilesType
import com.ismartcoding.plain.features.files.FolderOption
import com.ismartcoding.plain.models.Volume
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
            volumes = listOf(
                Volume("app", "App Data", appData, DriveType.APP, isAvailable = true),
                volume(downloads, "Downloads"),
                volume(projects, "Projects"),
                volume(systemRoot, "Local Files"),
            ),
        )

        val folders = options.filter { it.type == FilesType.INTERNAL_STORAGE }
        assertEquals(listOf(downloads, projects, systemRoot), folders.map { it.rootPath })
        assertEquals(folders.map { it.rootPath }, folders.map { it.fullPath })
        assertEquals(listOf("Downloads", "Projects", "Local Files"), folders.map { it.title })
        assertEquals(projects, options.single { it.isChecked }.fullPath)
        assertTrue(folders.none { it.isFavoriteFolder })
        assertTrue(folders.all { it.isGrantedDirectory })
        assertEquals(listOf("volume:$downloads", "volume:$projects", "volume:$systemRoot"), folders.map { it.grantedVolumeId })
    }

    @Test
    fun directoryPickerDoesNotSelectAFolderWithOnlyAMatchingPathPrefix() {
        val downloads = "/file-provider/Downloads"
        val options = options(selectedPath = "$downloads-old/Child", volumes = listOf(volume(downloads, "Downloads")))

        assertTrue(options.none { it.isChecked })
    }

    @Test
    fun selectingAndRenamingKeepTheOrderOfGrantedDirectories() {
        val reports = volume("/file-provider/Reports", "Reports")
        val archives = volume("/file-provider/Archives", "Archives")
        val before = options(selectedPath = reports.path, volumes = listOf(reports, archives))
        val after = options(
            selectedPath = archives.path,
            volumes = listOf(reports, archives.copy(name = "Prior years")),
        )
        val beforeFolders = before.filter { it.isGrantedDirectory }
        val afterFolders = after.filter { it.isGrantedDirectory }

        assertEquals(listOf(reports.path, archives.path), beforeFolders.map { it.fullPath })
        assertEquals(beforeFolders.map { it.fullPath }, afterFolders.map { it.fullPath })
        assertEquals(beforeFolders.map { it.grantedVolumeId }, afterFolders.map { it.grantedVolumeId })
        assertEquals(listOf("Reports", "Prior years"), afterFolders.map { it.title })
        assertEquals(archives.path, after.single { it.isChecked }.fullPath)
    }

    @Test
    fun directorySizesUseTheMountSnapshotWithoutChangingDiskLabels() {
        val rows = options(selectedPath = documents, volumes = listOf(
            volume(documents, "Documents"),
            volume("/empty", "Empty").copy(usedBytes = 0),
            volume("/disk", "Disk").copy(totalBytes = 100, usedBytes = 40),
            Volume("app", "App Data", appData, DriveType.APP, usedBytes = 1500000, isAvailable = true),
        ))
        assertEquals(listOf(null, "Calculating…", "0 B", null, "1.5 MB"), rows.map { it.subtitle })
    }

    @Test
    fun volumeBrowsingStillShowsInternalStorage() {
        val options = options(
            selectedPath = "$documents/Downloads",
            volumes = listOf(volume(documents, "Internal Storage")),
            usesSystemDirectoryPicker = false,
        )

        assertEquals(listOf("", documents, appData), options.map { it.fullPath })
        val selected = options.single { it.isChecked }
        assertEquals(documents, selected.fullPath)
        assertEquals("Internal Storage", selected.title)
        assertEquals(null, selected.grantedVolumeId)
    }

    private fun options(
        selectedPath: String,
        volumes: List<Volume> = emptyList(),
        usesSystemDirectoryPicker: Boolean = true,
    ): List<FolderOption> = buildFolderOptions(
        volumes = volumes,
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

    private fun volume(path: String, name: String) =
        Volume("volume:$path", name, path, DriveType.INTERNAL_STORAGE, isAvailable = true)
}
