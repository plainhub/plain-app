package com.ismartcoding.plain.ui.navigation

import androidx.navigation.NavType
import com.ismartcoding.plain.ui.search.GlobalSearchDomain
import kotlin.reflect.typeOf
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull

class SearchRouteArgumentsTest {
    @Test
    fun searchDomainUsesAnExplicitStringCodec() {
        @Suppress("UNCHECKED_CAST")
        val codec = assertNotNull(searchRouteTypeMap[typeOf<GlobalSearchDomain>()]) as NavType<GlobalSearchDomain>
        assertEquals("IMAGES", codec.serializeAsValue(GlobalSearchDomain.IMAGES))
        assertEquals(GlobalSearchDomain.AUDIO, codec.parseValue("AUDIO"))
        for (domain in GlobalSearchDomain.entries) {
            assertEquals(domain, codec.parseValue(codec.serializeAsValue(domain)))
        }
    }
}
