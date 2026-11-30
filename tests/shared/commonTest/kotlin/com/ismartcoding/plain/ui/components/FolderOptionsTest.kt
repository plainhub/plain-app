package com.ismartcoding.plain.ui.components

import com.ismartcoding.plain.features.files.DriveType
import com.ismartcoding.plain.features.files.FilesType
import com.ismartcoding.plain.platform.files.StorageRoot
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class FolderOptionsTest {
    @Test
    fun grantedDirectoriesAreBrowseableAlongsideTheAppDocuments() {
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
            folderText = "Folder",
        )

        assertEquals(listOf("", documents, granted, appData), options.map { it.rootPath })
        val selected = options.single { it.isChecked }
        assertEquals(granted, selected.fullPath)
        assertEquals("Folder", selected.title)
        assertTrue(options.none { it.isFavoriteFolder })
    }
}
