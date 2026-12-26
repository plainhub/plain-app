package com.ismartcoding.plain.ui.home

import com.ismartcoding.plain.platform.permissions.Permission
import kotlin.test.Test
import kotlin.test.assertEquals

class HomeGuideTest {
    @Test
    fun requestsOnlyMissingPermissionsInOrder() {
        assertEquals(
            listOf(Permission.POST_NOTIFICATIONS, Permission.WRITE_EXTERNAL_STORAGE, Permission.ACCESS_LOCAL_NETWORK),
            missingStartPermissions(true, Permission.ACCESS_LOCAL_NETWORK) { false },
        )
        assertEquals(
            listOf(Permission.WRITE_EXTERNAL_STORAGE),
            missingStartPermissions(true, Permission.ACCESS_LOCAL_NETWORK) { it != Permission.WRITE_EXTERNAL_STORAGE },
        )
    }

    @Test
    fun olderAndroidAndIosDoNotRequestUnsupportedPermissions() {
        assertEquals(
            listOf(Permission.POST_NOTIFICATIONS, Permission.WRITE_EXTERNAL_STORAGE),
            missingStartPermissions(true, null) { false },
        )
        assertEquals(emptyList(), missingStartPermissions(false, Permission.ACCESS_LOCAL_NETWORK) { false })
        assertEquals(emptyList(), missingStartPermissions(true, Permission.ACCESS_LOCAL_NETWORK) { true })
    }
}
