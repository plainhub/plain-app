package com.ismartcoding.plain.platform.contacts

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.fail

class ContactDataHelperTest {
    @Test
    fun emptyPageDoesNotQueryDetails() {
        assertEquals(emptyList(), ContactDataHelper.rows(emptyList()) { _, _, _ -> fail("empty detail query") })
    }

    @Test
    fun largePageQueriesOnlyDistinctRawIdsInBoundedBatches() {
        val ids = (1..10000).map(Int::toString)
        val batches = mutableListOf<List<String>>()
        ContactDataHelper.rows(ids + ids.take(129)) { projection, selection, args ->
            assertEquals(listOf("raw_contact_id", "mimetype", "data1", "data2", "data3", "data4", "data5", "data6"), projection.toList())
            assertEquals("raw_contact_id IN (${List(args.size) { "?" }.joinToString(",")})", selection)
            batches.add(args.toList())
            null
        }
        assertEquals(12, batches.size)
        assertEquals(List(11) { 900 } + 100, batches.map { it.size })
        assertEquals(ids, batches.flatten())
    }
}
