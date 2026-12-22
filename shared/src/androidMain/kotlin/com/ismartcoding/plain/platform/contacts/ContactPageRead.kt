package com.ismartcoding.plain.platform.contacts

import com.ismartcoding.plain.rust.host.provider.ContactFacts
import com.ismartcoding.plain.rust.host.provider.ContactDataFacts
import com.ismartcoding.plain.rust.host.provider.ContactGroupFacts
import com.ismartcoding.plain.rust.host.provider.ContactPageFacts

// Keep below the 999 bind-parameter limit on older SQLite implementations.
internal const val CONTACT_QUERY_BATCH_SIZE = 900

internal fun readContactPage(
    readRows: () -> List<ContactFacts>,
    readSources: (List<String>) -> Map<String, String>,
    readDetails: (List<String>) -> List<ContactDataFacts>,
    readGroups: () -> List<ContactGroupFacts>,
): ContactPageFacts {
    val rows = readRows()
    if (rows.isEmpty()) return ContactPageFacts()
    val ids = rows.map { it.id }
    val sources = readSources(ids)
    return ContactPageFacts(rows.map { it.copy(source = sources[it.id].orEmpty()) }, readDetails(ids), readGroups())
}
