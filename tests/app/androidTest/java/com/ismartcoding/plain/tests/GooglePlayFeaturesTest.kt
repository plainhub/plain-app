package com.ismartcoding.plain.tests

import android.Manifest
import android.content.pm.PackageManager
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SdkSuppress
import androidx.test.platform.app.InstrumentationRegistry
import com.ismartcoding.plain.BuildConfig
import com.ismartcoding.plain.platform.system.Capability
import com.ismartcoding.plain.platform.system.getDeviceCapabilities
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class GooglePlayFeaturesTest {
    @SdkSuppress(minSdkVersion = 33)
    @Test
    fun existingFeaturesAreAvailableWithoutSmsOrCallLogPermissions() {
        assumeTrue(BuildConfig.CHANNEL == "GOOGLE")
        val capabilities = getDeviceCapabilities()
        for (capability in listOf(Capability.SCREEN_MIRROR, Capability.NOTIFICATIONS, Capability.PACKAGES)) {
            assertTrue("Missing capability: $capability", capability in capabilities)
        }
        assertFalse(Capability.APP_UPDATES in capabilities)

        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val permissions = context.packageManager.getPackageInfo(
            context.packageName, PackageManager.PackageInfoFlags.of(PackageManager.GET_PERMISSIONS.toLong()),
        ).requestedPermissions.orEmpty().toSet()
        for (permission in listOf(
            Manifest.permission.QUERY_ALL_PACKAGES,
            Manifest.permission.REQUEST_INSTALL_PACKAGES,
            Manifest.permission.REQUEST_DELETE_PACKAGES,
        )) {
            assertTrue("Missing permission declaration: $permission", permission in permissions)
        }
        for (permission in listOf(
            Manifest.permission.READ_SMS,
            Manifest.permission.SEND_SMS,
            Manifest.permission.READ_CALL_LOG,
            Manifest.permission.WRITE_CALL_LOG,
        )) {
            assertFalse("Unexpected permission declaration: $permission", permission in permissions)
        }
    }
}
