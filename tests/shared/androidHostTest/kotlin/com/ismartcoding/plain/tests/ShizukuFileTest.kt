package com.ismartcoding.plain.tests

import com.ismartcoding.plain.platform.files.isSystemFolderPath
import com.ismartcoding.plain.platform.files.localMediaPath
import com.ismartcoding.plain.rust.host.files.checkedFolderPath
import java.nio.file.Paths
import kotlin.test.Test
import kotlin.test.assertEquals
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

    @Test fun allowsReadingRootsButOnlyMutatingChildren() {
        for (root in listOf("/storage/emulated/10/Android/data", "/storage/A1B2-C3D4/Android/obb")) {
            val file = "$root/pkg/files/image #1.png"
            assertEquals(Paths.get(root), checkedFolderPath(root, root, false))
            assertEquals(Paths.get(file), checkedFolderPath(root, file, true))
            for (invalid in listOf("$root/", "${root}2/pkg", "$root/pkg/../other", "$root/./pkg")) {
                assertFails { checkedFolderPath(root, invalid, true) }
            }
        }
    }

    @Test fun leavesOrdinaryMediaAndExistingUrisUnchanged() {
        for (path in listOf(
            "/storage/emulated/0/Android/media/pkg/test.png",
            "/storage/emulated/0/Android/database/item.jpg",
            "/storage/A1B2-C3D4/Android/obb-backup/video.mp4",
            "content://media/external/images/media/42",
            "https://example.org/storage/emulated/0/Android/data/image.png",
        )) {
            assertFalse(path.isSystemFolderPath())
            assertEquals(path, path.localMediaPath())
        }
    }
}
