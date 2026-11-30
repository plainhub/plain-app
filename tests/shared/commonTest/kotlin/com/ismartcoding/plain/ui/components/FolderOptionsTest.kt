package com.ismartcoding.plain.ui.components

import com.ismartcoding.plain.features.files.DriveType
import com.ismartcoding.plain.features.files.FilesType
import com.ismartcoding.plain.platform.files.StorageRoot
import com.ismartcoding.plain.ui.files.internalStorageLocations
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class FolderOptionsTest {
    @Test
    fun grantedDirectoriesSelectInternalStorageWithoutAddingDrawerVolumes() {
        val documents = "/plain-app/Documents"
        val granted = "/file-provider/File Provider Storage"
        val appData = "/plain-app/Library/Application Support"
        val options = localFolderOptions(
            roots = listOf(StorageRoot(documents, DriveType.INTERNAL_STORAGE)),
            grants = mapOf(granted to "File Provider Storage", documents to "Documents", appData to "App Data"),
            appPath = appData,
            favoriteFolders = emptyList(),
            selectedPath = "$granted/Child",
            filesType = FilesType.INTERNAL_STORAGE,
            recentsText = "Recent",
            internalStorageText = "Internal Storage",
            sdcardText = "SD Card",
            usbStorageText = "USB Storage",
            appDataText = "App Data",
        )

        assertEquals(listOf("", documents, appData), options.map { it.rootPath })
        val selected = options.single { it.isChecked }
        assertEquals(documents, selected.fullPath)
        assertEquals("Internal Storage", selected.title)
        assertTrue(options.none { it.isFavoriteFolder })
    }

    @Test
    fun internalStorageOpensTheAppFolderAndGrantsByTheirRealPaths() {
        val documents = "/plain-app/Documents"
        val appData = "/plain-app/Library/Application Support"
        val downloads = "/file-provider/Downloads"
        val systemRoot = "/file-provider/File Provider Storage"

        val locations = internalStorageLocations(
            documents, appData,
            mapOf(documents to "Documents", appData to "App Data", downloads to "Downloads", systemRoot to "File Provider Storage"),
            "PlainApp", "Folder",
        )

        assertEquals(listOf(documents, downloads, systemRoot), locations.keys.toList())
        assertEquals(listOf("PlainApp", "Downloads", "Folder"), locations.values.toList())
    }
}
