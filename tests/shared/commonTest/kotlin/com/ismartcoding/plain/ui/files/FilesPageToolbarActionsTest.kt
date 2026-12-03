package com.ismartcoding.plain.ui.files

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class FilesPageToolbarActionsTest {
    @Test
    fun waitingForAFolderShowsTheCapsule() {
        val actions = FilesPageToolbarActions(showTrash = false, selectMode = false, needsFolderSelection = true)

        assertTrue(actions.showCapsule)
        assertFalse(actions.showSearch)
    }

    @Test
    fun browsingAFolderShowsSearchAndTheCapsule() {
        val actions = FilesPageToolbarActions(showTrash = false, selectMode = false, needsFolderSelection = false)

        assertTrue(actions.showCapsule)
        assertTrue(actions.showSearch)
    }

    @Test
    fun trashAndSelectionKeepTheirExistingToolbarActions() {
        assertFalse(FilesPageToolbarActions(showTrash = true, selectMode = false, needsFolderSelection = false).showCapsule)
        assertFalse(FilesPageToolbarActions(showTrash = false, selectMode = true, needsFolderSelection = false).showCapsule)
    }
}
