package com.ismartcoding.plain.tests

import android.Manifest
import android.content.ContentProviderOperation
import android.content.ContentUris
import android.content.pm.PackageManager
import android.os.SystemClock
import android.provider.ContactsContract
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.ismartcoding.plain.appContext
import com.ismartcoding.plain.features.contacts.ContactsClient
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class ContactPageProviderTest {
    @Test
    fun pagesReadOnlyMatchingContactsInOrderWithAccountAndDetails() = runBlocking {
        for (permission in listOf(Manifest.permission.READ_CONTACTS, Manifest.permission.WRITE_CONTACTS)) {
            assertEquals("Grant $permission to the debug app before running this test", PackageManager.PERMISSION_GRANTED, appContext.checkSelfPermission(permission))
        }
        val count = InstrumentationRegistry.getArguments().getString("contactFixtureCount")?.toInt() ?: 902
        require(count >= 902)
        val marker = "FixtureContact${UUID.randomUUID().toString().replace("-", "")}"
        val resolver = appContext.contentResolver
        val ids = mutableListOf<String>()
        val data = ContactsContract.Data.CONTENT_URI
        val raw = ContactsContract.RawContacts.CONTENT_URI
        val nameMime = ContactsContract.CommonDataKinds.StructuredName.CONTENT_ITEM_TYPE
        val noteMime = ContactsContract.CommonDataKinds.Note.CONTENT_ITEM_TYPE
        fun name(index: Int) = marker + index.toString().padStart(6, '0')
        try {
            (0 until count).chunked(100).forEach { batch ->
                val operations = arrayListOf<ContentProviderOperation>()
                batch.forEach { index ->
                    val reference = operations.size
                    operations.add(ContentProviderOperation.newInsert(raw)
                        .withValue(ContactsContract.RawContacts.ACCOUNT_NAME, null)
                        .withValue(ContactsContract.RawContacts.ACCOUNT_TYPE, null)
                        .withValue(ContactsContract.RawContacts.AGGREGATION_MODE, ContactsContract.RawContacts.AGGREGATION_MODE_DISABLED)
                        .build())
                    operations.add(ContentProviderOperation.newInsert(data)
                        .withValueBackReference(ContactsContract.Data.RAW_CONTACT_ID, reference)
                        .withValue(ContactsContract.Data.MIMETYPE, nameMime)
                        .withValue(ContactsContract.CommonDataKinds.StructuredName.GIVEN_NAME, name(index)).build())
                    operations.add(ContentProviderOperation.newInsert(data)
                        .withValueBackReference(ContactsContract.Data.RAW_CONTACT_ID, reference)
                        .withValue(ContactsContract.Data.MIMETYPE, noteMime)
                        .withValue(ContactsContract.CommonDataKinds.Note.NOTE, "note-$index").build())
                }
                val results = resolver.applyBatch(ContactsContract.AUTHORITY, operations)
                batch.indices.forEach { ids.add(ContentUris.parseId(checkNotNull(results[it * 3].uri)).toString()) }
            }
            val sources = mutableMapOf<String, String>()
            ids.chunked(128).forEach { selected ->
                val placeholders = selected.joinToString(",") { "?" }
                checkNotNull(resolver.query(raw,
                    arrayOf(ContactsContract.RawContacts._ID, ContactsContract.RawContacts.ACCOUNT_NAME),
                    "${ContactsContract.RawContacts._ID} IN ($placeholders)", selected.toTypedArray(), null)).use { cursor ->
                    while (cursor.moveToNext()) sources[cursor.getString(0)] = cursor.getString(1).orEmpty()
                }
            }
            assertEquals(count, sources.size)
            val query = "text:$marker"
            suspend fun assertPage(limit: Int, offset: Int) {
                val page = ContactsClient.search(query, limit, offset)
                val expected = (offset until minOf(count, offset + limit)).toList()
                assertEquals(expected.map { ids[it] }, page.map { it.id })
                assertEquals(expected.map { name(it) }, page.map { it.firstName })
                assertEquals(expected.map { "note-$it" }, page.map { it.notes })
                assertEquals(expected.map { sources.getValue(ids[it]) }, page.map { it.source })
            }
            assertPage(0, 0)
            assertPage(1, count)
            assertPage(1, 1)
            assertPage(128, 1)
            assertPage(129, 1)
            assertPage(900, 1)
            assertPage(901, 1)
            assertPage(128, count - 1)
            for (limit in listOf(50, 128, 129, 1000, 10000).filter { it <= count || it == 10000 }) {
                repeat(2) { assertPage(limit, 0) }
                val times = List(7) {
                    val start = SystemClock.elapsedRealtimeNanos()
                    val page = ContactsClient.search(query, limit, 0)
                    val elapsed = (SystemClock.elapsedRealtimeNanos() - start) / 1_000_000.0
                    assertEquals(minOf(count, limit), page.size)
                    elapsed
                }.sorted()
                InstrumentationRegistry.getInstrumentation().sendStatus(0, android.os.Bundle().apply {
                    putString("contactPageTiming", "count=$count limit=$limit medianMs=${times[3]} samplesMs=$times")
                })
            }
        } finally {
            ids.chunked(100).forEach { batch ->
                resolver.applyBatch(ContactsContract.AUTHORITY, ArrayList(batch.map { id ->
                    ContentProviderOperation.newDelete(ContentUris.withAppendedId(raw, id.toLong())).build()
                }))
            }
        }
    }
}
