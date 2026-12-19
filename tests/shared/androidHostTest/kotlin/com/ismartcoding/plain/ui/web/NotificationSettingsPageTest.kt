package com.ismartcoding.plain.ui.web

import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.runtime.Composable
import com.ismartcoding.plain.models.Package
import com.ismartcoding.plain.platform.system.PackageType
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Instant

class NotificationSettingsPageTest {
    @Test
    fun selectedAppsAreSeparateLazyRowsKeyedByPackage() {
        val keys = mutableListOf<String>()
        val list = object : LazyListScope {
            override fun item(key: Any?, contentType: Any?, content: @Composable LazyItemScope.() -> Unit) = Unit

            override fun items(
                count: Int,
                key: ((Int) -> Any)?,
                contentType: (Int) -> Any?,
                itemContent: @Composable LazyItemScope.(Int) -> Unit,
            ) {
                val packageId = requireNotNull(key)
                repeat(count) { keys.add(packageId(it) as String) }
            }
        }
        val time = Instant.fromEpochMilliseconds(0)
        val apps = List(100) { Package("app.$it", "App", PackageType.USER, "", "", 0, installedAt = time, updatedAt = time) }
        list.notificationFilterApps(apps, "Add", {}, {})
        assertEquals(apps.map { it.id }, keys)
    }
}
