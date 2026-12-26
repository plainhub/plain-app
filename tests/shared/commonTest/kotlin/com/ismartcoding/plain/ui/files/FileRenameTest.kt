package com.ismartcoding.plain.ui.files

import com.ismartcoding.plain.models.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertSame
import kotlin.time.Instant

class FileRenameTest {
    @Test
    fun renamePublishesANewSnapshotEvenWhenOnlyThePathAndNameChange() {
        for (directory in listOf(false, true)) {
            val original = File(name = "empty", path = "/source/empty", createdAt = null,
                updatedAt = Instant.fromEpochMilliseconds(123), size = 0, isDir = directory, childCount = 0)
            val neighbor = original.copy(path = "/target/empty")
            val before = listOf(original, neighbor)
            val after = before.withRenamedEntry(original.path, "/source/renamed-中文")

            assertNotEquals(before, after)
            assertEquals("/source/empty", original.path)
            assertEquals("empty", original.name)
            assertEquals(original.copy(path = "/source/renamed-中文", name = "renamed-中文"), after.first())
            assertSame(neighbor, after.last())
        }
    }
}
