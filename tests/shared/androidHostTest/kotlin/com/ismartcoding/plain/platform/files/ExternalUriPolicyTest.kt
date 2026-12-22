package com.ismartcoding.plain.platform.files

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class ExternalUriPolicyTest {
    @get:Rule
    val tmp = TemporaryFolder()

    private val pkg = "com.ismartcoding.plain"
    private val provider = "$pkg.provider"

    private lateinit var dataDir: File
    private lateinit var filesDir: File
    private lateinit var cacheDir: File
    private lateinit var noBackupDir: File
    private lateinit var codeCacheDir: File
    private lateinit var external: File

    private fun setup() {
        dataDir = tmp.newFolder("data", "user", "0", pkg)
        filesDir = File(dataDir, "files").apply { mkdirs() }
        cacheDir = File(dataDir, "cache").apply { mkdirs() }
        noBackupDir = File(dataDir, "no_backup").apply { mkdirs() }
        codeCacheDir = File(dataDir, "code_cache").apply { mkdirs() }
        external = tmp.newFolder("storage", "emulated", "0")
    }

    private fun roots() = listOf(dataDir, filesDir, cacheDir, noBackupDir, codeCacheDir).map { it.path }

    private fun allowed(raw: String?) = ExternalUriPolicy.isAllowedExternalSource(raw, pkg, provider, roots())

    @Test
    fun rejectsSelfFileProviderContentUris() {
        setup()
        assertFalse(allowed("content://$provider/cache/resource_downloads/secret.bin"))
        assertFalse(allowed("content://$provider/mms_attachments/a.jpg"))
        assertFalse(allowed("content://${provider.uppercase()}/cache/x"))
        assertFalse(allowed("CONTENT://$provider/cache/x"))
        assertFalse(allowed("content://user@$provider/cache/x"))
        assertFalse(allowed("content://com.ismartcoding.plain%2Eprovider/cache/x"))
    }

    @Test
    fun rejectsOwnPackageAndOwnOtherProviders() {
        setup()
        assertFalse(allowed("content://$pkg/anything"))
        assertFalse(allowed("content://$pkg.shizuku/anything"))
    }

    @Test
    fun allowsOtherAppsContentProvidersAndMediaStore() {
        setup()
        assertTrue(allowed("content://media/external/file/42"))
        assertTrue(allowed("content://com.android.providers.downloads.documents/document/12"))
        assertTrue(allowed("content://com.example.other.provider/shared/report.pdf"))
        assertTrue(allowed("content://org.other.com.ismartcoding.plain/x"))
    }

    @Test
    fun rejectsFileUrisInsidePrivateDirs() {
        setup()
        File(filesDir, "prefs").writeText("x")
        assertFalse(allowed("file://${filesDir.path}/prefs"))
        assertFalse(allowed("file://${cacheDir.path}/resource_downloads/a"))
        assertFalse(allowed("file://${noBackupDir.path}/internal_intent_origin"))
        assertFalse(allowed("file://${codeCacheDir.path}/x"))
        assertFalse(allowed("file://${dataDir.path}/databases/plain.db"))
        assertFalse(allowed("file://${dataDir.path}"))
        assertFalse(allowed("${filesDir.path}/prefs"))
    }

    @Test
    fun rejectsTraversalIntoPrivateDirs() {
        setup()
        assertFalse(allowed("file://${filesDir.path}/cache/../../files/prefs"))
        assertFalse(allowed("file://${external.path}/Download/../../../../data/user/0/$pkg/files/prefs"))
        assertFalse(allowed("file://${cacheDir.path}/../files/prefs"))
        assertFalse(allowed("file://${filesDir.path}/%2E%2E/files/prefs"))
    }

    @Test
    fun rejectsSymlinkFromExternalStorageIntoPrivateDir() {
        setup()
        val link = File(external, "link")
        val created = runCatching { java.nio.file.Files.createSymbolicLink(link.toPath(), filesDir.toPath()) }.isSuccess
        if (created) {
            assertFalse(allowed("file://${link.path}/prefs"))
        }
    }

    @Test
    fun rejectsProcAndSys() {
        setup()
        assertFalse(allowed("file:///proc/self/maps"))
        assertFalse(allowed("/proc/self/environ"))
        assertFalse(allowed("file:///sys/class"))
    }

    @Test
    fun allowsNormalExternalFiles() {
        setup()
        assertTrue(allowed("file://${external.path}/Download/readme.txt"))
        assertTrue(allowed("file://${external.path}/Documents/report.pdf"))
        assertTrue(allowed("${external.path}/Download/readme.txt"))
        val sibling = File(dataDir.parentFile, "${pkg}_other").apply { mkdirs() }
        assertTrue(allowed("file://${sibling.path}/a.txt"))
    }

    @Test
    fun rejectsEmptyAndMalformedSources() {
        setup()
        assertFalse(allowed(null))
        assertFalse(allowed(""))
        assertFalse(allowed("content:///no-authority"))
        assertFalse(allowed("file://evil.example/etc/hosts"))
    }
}
