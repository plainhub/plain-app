package com.ismartcoding.plain.platform.contacts

import com.ismartcoding.plain.rust.host.provider.ContactFacts
import com.ismartcoding.plain.rust.host.provider.ContactDataFacts
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.fail

class ContactPageReadTest {
    @Test
    fun emptyProviderPageDoesNotReadDetailsOrGroups() {
        val page = readContactPage({ emptyList() }, { fail("empty page read sources") }, { fail("empty page read details") }, { fail("empty page read groups") })
        assertEquals(emptyList(), page.rows)
    }

    @Test
    fun providerBatchReadsOnlyTheCurrentPageOnceAndInOrder() {
        val calls = mutableListOf<String>()
        val rows = listOf("b", "a").map { ContactFacts(it, "", "", "", "", "", "", "", false, "", "", "", "") }
        val detail = ContactDataFacts("a", "vnd.android.cursor.item/note", "text", "", "", "", "", "")
        val page = readContactPage(
            { calls.add("page"); rows },
            { ids -> calls.add("sources"); assertEquals(listOf("b", "a"), ids); mapOf("a" to "Account A", "b" to "Account B") },
            { ids -> calls.add("details"); assertEquals(listOf("b", "a"), ids); listOf(detail) },
            { calls.add("groups"); emptyList() },
        )
        assertEquals(listOf("page", "sources", "details", "groups"), calls)
        assertEquals(rows.mapIndexed { i, row -> row.copy(source = listOf("Account B", "Account A")[i]) }, page.rows)
        assertEquals(listOf(detail), page.details)
    }
}
