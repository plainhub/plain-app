package com.ismartcoding.plain.platform.files

import com.ismartcoding.plain.events.PickFileEvent
import com.ismartcoding.plain.events.ExportFileEvent
import com.ismartcoding.plain.features.files.ExportFileType
import com.ismartcoding.plain.features.files.PickFileTag
import com.ismartcoding.plain.features.files.PickFileType
import com.ismartcoding.plain.lib.Channel
import com.ismartcoding.plain.platform.permissions.pickStorageDirectory
import com.ismartcoding.plain.platform.media.getDownloadsDirPath
import com.ismartcoding.plain.platform.system.IosFilePickerCallback
import com.ismartcoding.plain.platform.system.pickIosExportDestination
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue
import platform.Foundation.NSTemporaryDirectory
import platform.Foundation.NSUUID
import platform.Foundation.NSURL

@OptIn(ExperimentalCoroutinesApi::class)
class IosDirectoryPickerTest {
    @Test
    fun choosesOneDirectoryAndReturnsItsDecodedPathForNavigation() {
        verifySelection(listOf("file:///provider/Example%20Folder/")) {
            assertEquals("/provider/Example Folder", pickStorageDirectory())
        }
    }

    @Test
    fun completingWithoutASelectionDoesNotReturnAPath() {
        verifySelection(emptyList()) { assertEquals(null, pickStorageDirectory()) }
    }

    @Test
    fun exportWritesOnlyIntoTheSelectedFolderAndKeepsTheFileName() {
        verifySelection(listOf("file:///provider/Example%20Folder/")) {
            val result = checkNotNull(pickIosExportDestination(ExportFileEvent(ExportFileType.BACKUP, "test backup.zip")))
            assertEquals(ExportFileType.BACKUP, result.type)
            assertEquals("/provider/Example Folder/test backup.zip", result.uri)
        }
    }

    @Test
    fun cancellingExportDoesNotUseAnAppFolder() {
        verifySelection(emptyList()) {
            assertEquals(null, pickIosExportDestination(ExportFileEvent(ExportFileType.BACKUP, "test.zip")))
            assertEquals("", getDownloadsDirPath())
        }
    }

    @Test
    fun existingFileInChosenDirectoryIsNotAnExportDestination() {
        val directory = NSTemporaryDirectory().trimEnd('/')
        val name = NSUUID().UUIDString + ".zip"
        val existing = "$directory/$name"
        assertTrue(writeBytesToPath(existing, byteArrayOf(42)))
        try {
            val directoryUri = checkNotNull(NSURL.fileURLWithPath(directory).absoluteString)
            verifySelection(listOf(directoryUri)) {
                assertFailsWith<IllegalStateException> {
                    pickIosExportDestination(ExportFileEvent(ExportFileType.BACKUP, name))
                }
            }
        } finally {
            deleteFileAt(existing)
        }
    }

    private fun verifySelection(urls: List<String>, verify: suspend () -> Unit) = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        try {
            val reply = launch(start = CoroutineStart.UNDISPATCHED) {
                val request = Channel.sharedFlow.filterIsInstance<PickFileEvent>().first()
                assertEquals(PickFileTag.DIRECTORY_ACCESS, request.tag)
                assertEquals(PickFileType.FOLDER, request.type)
                assertFalse(request.multiple)
                IosFilePickerCallback.onPickResult(request.tag.name, request.type.name, urls)
            }
            verify()
            reply.join()
        } finally {
            Dispatchers.resetMain()
        }
    }
}
