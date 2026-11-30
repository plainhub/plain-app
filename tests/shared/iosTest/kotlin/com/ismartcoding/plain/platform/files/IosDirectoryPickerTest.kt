package com.ismartcoding.plain.platform.files

import com.ismartcoding.plain.events.PickFileEvent
import com.ismartcoding.plain.features.files.PickFileTag
import com.ismartcoding.plain.features.files.PickFileType
import com.ismartcoding.plain.lib.Channel
import com.ismartcoding.plain.platform.permissions.pickStorageDirectory
import com.ismartcoding.plain.platform.system.IosFilePickerCallback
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

@OptIn(ExperimentalCoroutinesApi::class)
class IosDirectoryPickerTest {
    @Test
    fun choosesOneDirectoryAndReturnsItsDecodedPathForNavigation() {
        verifySelection(listOf("file:///provider/Example%20Folder/"), "/provider/Example Folder")
    }

    @Test
    fun completingWithoutASelectionDoesNotReturnAPath() {
        verifySelection(emptyList(), null)
    }

    private fun verifySelection(urls: List<String>, expectedPath: String?) = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        try {
            val reply = launch(start = CoroutineStart.UNDISPATCHED) {
                val request = Channel.sharedFlow.filterIsInstance<PickFileEvent>().first()
                assertEquals(PickFileTag.DIRECTORY_ACCESS, request.tag)
                assertEquals(PickFileType.FOLDER, request.type)
                assertFalse(request.multiple)
                IosFilePickerCallback.onPickResult(request.tag.name, request.type.name, urls)
            }
            assertEquals(expectedPath, pickStorageDirectory())
            reply.join()
        } finally {
            Dispatchers.resetMain()
        }
    }
}
