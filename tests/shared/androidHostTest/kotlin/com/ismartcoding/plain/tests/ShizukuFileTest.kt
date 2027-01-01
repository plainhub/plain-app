package com.ismartcoding.plain.tests

import com.ismartcoding.plain.platform.files.isSystemFolderPath
import com.ismartcoding.plain.rust.host.files.checkedFolderPath
import kotlin.test.Test
import kotlin.test.assertFails
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ShizukuFileTest {
    @Test fun limitsSystemFolderActionsToExactStoragePaths() {
        val root = "/storage/emulated/0/Android/data"
        assertTrue(root.isSystemFolderPath())
        assertTrue("/storage/ABCD-0123/Android/obb/test".isSystemFolderPath())
        assertFalse("/storage/emulated/0/Android/media".isSystemFolderPath())
        assertFalse("${root}base/name".isSystemFolderPath())
        assertFails { checkedFolderPath(root, root, true) }
        assertFails { checkedFolderPath(root, "$root/../media/test", false) }
        assertFails { checkedFolderPath(root, "/storage/emulated/10/Android/data/app", false) }
        assertFails { checkedFolderPath("/data/data", "/data/data/app", false) }
    }
}
