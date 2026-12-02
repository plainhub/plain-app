package com.ismartcoding.plain.ui.chat.components

import com.ismartcoding.plain.models.ManagedStorageRoot
import com.ismartcoding.plain.ui.components.FolderPickerLocation
import com.ismartcoding.plain.ui.components.defaultFolderPickerRoot
import com.ismartcoding.plain.ui.components.loadFolderPickerEntries

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertFailsWith
import kotlin.test.assertSame
import kotlin.test.assertTrue

class FolderShareSheetTest {
    @Test
    fun listingFailureStaysInTheShareSheetInsteadOfEscapingToTheApplication() = runTest {
        val denied = IllegalStateException("Directory unavailable")
        val result = loadFolderPickerEntries { throw denied }
        assertSame(denied, result.exceptionOrNull())
        assertTrue(loadFolderPickerEntries { emptyList<ManagedStorageRoot>() }.isSuccess)
    }

    @Test
    fun dismissedShareSheetStillCancelsItsPendingListing() = runTest {
        assertFailsWith<CancellationException> {
            loadFolderPickerEntries { throw CancellationException("Share sheet closed") }
        }
    }

    @Test
    fun opensInternalStorageByDefaultAndUsesFirstAvailableDiskWhenItIsMissing() {
        val app = ManagedStorageRoot("App Data", "/app")
        val usb = ManagedStorageRoot("Archive", "/usb")
        val phone = ManagedStorageRoot("Internal storage", "/phone")
        val roots = listOf(app, usb, phone)
        assertEquals(phone, defaultFolderPickerRoot(roots, "/phone", app.path))
        assertEquals(usb, defaultFolderPickerRoot(roots, null, app.path))
        assertEquals(app, defaultFolderPickerRoot(listOf(app), null, app.path))
        assertNull(defaultFolderPickerRoot(emptyList(), "/phone", app.path))
    }

    @Test
    fun switchingDisksUsesTheNewPathAndSharingNeverSelectsTheDiskRoot() {
        val phone = ManagedStorageRoot("Internal storage", "/phone")
        val usb = ManagedStorageRoot("Archive", "/usb")
        val localPhotos = FolderPickerLocation(phone).open(ManagedStorageRoot("Photos", "/phone/Photos"))
        val usbPhotos = FolderPickerLocation(usb).open(ManagedStorageRoot("Photos", "/usb/Photos"))
        val trip = ManagedStorageRoot("Trip", "/usb/Photos/Trip")
        val nested = usbPhotos.open(trip)
        assertEquals(trip, nested.selection(loaded = true, allowRoot = false))
        assertEquals("/usb/Photos", nested.ancestor(1).selection(loaded = true, allowRoot = false)?.path)
        assertEquals("/phone/Photos", localPhotos.selection(loaded = true, allowRoot = false)?.path)
        assertNull(nested.selection(loaded = false, allowRoot = false))
        assertNull(nested.ancestor(0).selection(loaded = true, allowRoot = false))
        assertEquals(usb, nested.ancestor(0).selection(loaded = true, allowRoot = true))
    }
}
