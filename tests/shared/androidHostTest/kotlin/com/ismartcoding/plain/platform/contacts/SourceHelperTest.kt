package com.ismartcoding.plain.platform.contacts

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.fail

class SourceHelperTest {
    @Test
    fun emptyPageDoesNotQueryRawContacts() {
        assertEquals(emptyMap(), SourceHelper.namesByRawIds(emptyList()) { _, _, _ -> fail("empty source query") })
    }

    @Test
    fun largePageQueriesOnlyDistinctRawIdsInBoundedBatches() {
        val ids = (1..10000).map(Int::toString)
        val batches = mutableListOf<List<String>>()
        SourceHelper.namesByRawIds(ids + ids.take(129)) { projection, selection, args ->
            assertEquals(listOf("_id", "account_name"), projection.toList())
            assertEquals("_id IN (${List(args.size) { "?" }.joinToString(",")})", selection)
            batches.add(args.toList())
            null
        }
        assertEquals(12, batches.size)
        assertEquals(List(11) { 900 } + 100, batches.map { it.size })
        assertEquals(ids, batches.flatten())
    }
}
