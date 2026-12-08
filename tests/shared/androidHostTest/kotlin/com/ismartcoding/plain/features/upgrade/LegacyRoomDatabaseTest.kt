package com.ismartcoding.plain.features.upgrade

import okio.Path.Companion.toPath
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class LegacyRoomDatabaseTest {
    @get:Rule val temp = TemporaryFolder()

    @Test
    fun onlyTheOldRoomDatabaseMakesTheMigrationEntryAvailable() {
        val room = temp.newFolder("databases")
        val dir = room.absolutePath.toPath()
        val newCore = temp.newFolder("files")
        newCore.resolve("plain.db").writeText("current database")
        newCore.resolve("datastore").mkdir()
        newCore.resolve("datastore/settings.preferences_pb.bak").writeText("old settings")
        room.resolve("plain.db-wal").writeText("old sidecar")

        assertFalse(hasLegacyRoomDatabase(dir))
        val oldDatabase = room.resolve("plain.db")
        assertTrue(oldDatabase.mkdir())
        assertFalse(hasLegacyRoomDatabase(dir))
        assertTrue(oldDatabase.delete())
        oldDatabase.writeText("old database")
        assertTrue(hasLegacyRoomDatabase(dir))
        assertTrue(oldDatabase.delete())
        assertFalse(hasLegacyRoomDatabase(dir))
    }
}
