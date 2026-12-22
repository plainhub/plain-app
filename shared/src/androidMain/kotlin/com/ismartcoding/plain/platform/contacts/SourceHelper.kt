package com.ismartcoding.plain.platform.contacts

import com.ismartcoding.plain.rust.host.provider.ContactSourceFacts
import com.ismartcoding.plain.appContext
import android.content.Context
import android.database.Cursor
import android.net.Uri
import android.provider.ContactsContract
import com.ismartcoding.plain.helpers.ContentWhere
import com.ismartcoding.plain.lib.extensions.forEach
import com.ismartcoding.plain.lib.extensions.getStringValue
import com.ismartcoding.plain.lib.extensions.queryCursor
internal object SourceHelper {
    // Android 17 rejects account columns on Data; they belong to RawContacts.
    fun namesByRawIds(context: Context, ids: List<String>): Map<String, String> =
        namesByRawIds(ids) { projection, selection, args ->
            context.contentResolver.queryCursor(ContactsContract.RawContacts.CONTENT_URI, projection, selection, args)
        }

    internal fun namesByRawIds(
        ids: List<String>,
        query: (Array<String>, String, Array<String>) -> Cursor?,
    ): Map<String, String> = buildMap {
        ids.distinct().chunked(CONTACT_QUERY_BATCH_SIZE).forEach { selected ->
            val where = ContentWhere().apply {
                addIn(ContactsContract.RawContacts._ID, selected)
            }
            query(
                arrayOf(ContactsContract.RawContacts._ID, ContactsContract.RawContacts.ACCOUNT_NAME),
                where.toSelection(), where.args.toTypedArray(),
            )?.forEach { cursor, cache ->
                put(cursor.getStringValue(ContactsContract.RawContacts._ID, cache),
                    cursor.getStringValue(ContactsContract.RawContacts.ACCOUNT_NAME, cache))
            }
        }
    }

    internal fun getAll(): List<ContactSourceFacts> {
        val context = appContext
        val sources = mutableListOf<ContactSourceFacts>()
        setOf(
            ContactsContract.Groups.CONTENT_URI,
            ContactsContract.Settings.CONTENT_URI,
            ContactsContract.RawContacts.CONTENT_URI,
        ).forEach {
            fillSourcesFromUri(context, it, sources)
        }

        return sources
    }

    private fun fillSourcesFromUri(
        context: Context,
        uri: Uri,
        sources: MutableList<ContactSourceFacts>,
    ) {
        context.contentResolver.queryCursor(
            uri,
            arrayOf(
                ContactsContract.RawContacts.ACCOUNT_NAME,
                ContactsContract.RawContacts.ACCOUNT_TYPE,
            ),
        )?.forEach { cursor, cache ->
            val name = cursor.getStringValue(ContactsContract.RawContacts.ACCOUNT_NAME, cache)
            val type = cursor.getStringValue(ContactsContract.RawContacts.ACCOUNT_TYPE, cache)
            sources.add(ContactSourceFacts(name, type))
        }
    }
}
