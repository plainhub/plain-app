package com.ismartcoding.plain.tests

import android.app.ActivityManager
import android.app.Notification
import android.app.NotificationManager
import android.os.Build
import android.os.SystemClock
import android.provider.Settings
import android.view.View
import android.view.ViewGroup
import android.view.inspector.WindowInspector
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.ismartcoding.plain.MainActivity
import com.ismartcoding.plain.Prefs
import com.ismartcoding.plain.i18n.Res
import com.ismartcoding.plain.i18n.local_chat
import com.ismartcoding.plain.i18n.plainapp_service_required_for_chat
import com.ismartcoding.plain.i18n.start_service
import com.ismartcoding.plain.i18n.stop_service
import com.ismartcoding.plain.services.HttpServerForegroundService
import com.ismartcoding.plain.ui.app.MainViewModel
import com.ismartcoding.plain.ui.i18n.LocaleHelper
import java.net.ConnectException
import java.net.Socket
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeFalse
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class BackgroundServiceTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext

    @Test
    fun foregroundNotificationShowsBackgroundStatusInEnglish() {
        assumeTrue(context.resources.configuration.locales[0].language == "en")
        val notification = HttpServerForegroundService.createNotification(context)
        assertEquals("Keep online in background", notification.extras.getCharSequence(Notification.EXTRA_TITLE)?.toString())
    }

    @Test
    fun removingAppTaskStopsServiceAndRemovesNotification() {
        val activityManager = context.getSystemService(ActivityManager::class.java)
        val notifications = context.getSystemService(NotificationManager::class.java)
        fun serviceRunning() = activityManager.getRunningServices(Int.MAX_VALUE).any {
            it.service.className == HttpServerForegroundService::class.java.name
        }
        fun notificationPosted() = notifications.activeNotifications.any {
            it.id == HttpServerForegroundService.notificationId
        }

        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            val deadline = SystemClock.elapsedRealtime() + 5_000
            while ((!serviceRunning() || (notifications.areNotificationsEnabled() && !notificationPosted())) &&
                SystemClock.elapsedRealtime() < deadline
            ) {
                SystemClock.sleep(50)
            }
            assertTrue("Opening PlainApp should start its service", serviceRunning())
            if (notifications.areNotificationsEnabled()) {
                assertTrue("Opening PlainApp should post its service notification", notificationPosted())
            }

            scenario.onActivity { it.finishAndRemoveTask() }

            val removalDeadline = SystemClock.elapsedRealtime() + 5_000
            while ((serviceRunning() || notificationPosted()) && SystemClock.elapsedRealtime() < removalDeadline) {
                SystemClock.sleep(50)
            }
            assertFalse("Removing the task should stop the foreground service", serviceRunning())
            assertFalse("Removing the task should remove its foreground notification", notificationPosted())
        }
    }

    @Test
    fun openingAppKeepsServiceInForegroundAfterUiStops() {
        val activityManager = context.getSystemService(ActivityManager::class.java)
        fun isInForeground(): Boolean = activityManager.getRunningServices(Int.MAX_VALUE).any {
            it.service.className == HttpServerForegroundService::class.java.name && it.foreground
        }

        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            val deadline = SystemClock.elapsedRealtime() + 5_000
            while (!isInForeground() && SystemClock.elapsedRealtime() < deadline) {
                SystemClock.sleep(50)
            }
            assertTrue("Opening PlainApp should start its foreground service", isInForeground())
            scenario.onActivity { assertTrue(it.moveTaskToBack(true)) }
            val stopDeadline = SystemClock.elapsedRealtime() + 5_000
            while (scenario.state != Lifecycle.State.CREATED && SystemClock.elapsedRealtime() < stopDeadline) {
                SystemClock.sleep(50)
            }
            assertEquals(Lifecycle.State.CREATED, scenario.state)
            assertTrue("Stopping the activity should leave the service in the foreground", isInForeground())

            val notifications = context.getSystemService(NotificationManager::class.java)
            if (notifications.areNotificationsEnabled()) {
                val notification = notifications.activeNotifications.single {
                    it.id == HttpServerForegroundService.notificationId
                }.notification
                assertEquals(LocaleHelper.getString(Res.string.stop_service), notification.actions.single().title.toString())
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) assertTrue(notification.actions.single().actionIntent.isImmutable)
            }
        }
    }

    @Test
    fun openingAppKeepsNotificationPermissionUnrequested() {
        assumeTrue(Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU)
        val notifications = context.getSystemService(NotificationManager::class.java)
        assumeFalse(notifications.areNotificationsEnabled())

        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            val deadline = SystemClock.elapsedRealtime() + 5_000
            do {
                val window = instrumentation.uiAutomation.rootInActiveWindow
                assertTrue("Opening PlainApp must not launch the system permission prompt",
                    window?.findAccessibilityNodeInfosByViewId("com.android.permissioncontroller:id/permission_allow_button").isNullOrEmpty())
                SystemClock.sleep(100)
            } while (SystemClock.elapsedRealtime() < deadline)
            scenario.onActivity { assertTrue("PlainApp should retain focus", it.hasWindowFocus()) }
            assertTrue(!notifications.areNotificationsEnabled())
        }
    }

    @Test
    fun settingsLeavesSixteenDpBetweenWarningAndRemoteAccessCard() {
        assumeFalse(Settings.canDrawOverlays(context))
        val onboardingCompleted = Prefs.onboardingCompleted.value
        val rootTab = MainViewModel.currentRootTab.intValue
        try {
            instrumentation.runOnMainSync {
                Prefs.onboardingCompleted.value = true
                MainViewModel.currentRootTab.intValue = 0
            }
            ActivityScenario.launch(MainActivity::class.java).use {
                val deadline = SystemClock.elapsedRealtime() + 10_000
                var notificationWarningVisible = false
                var gap: Float? = null
                while (gap == null && SystemClock.elapsedRealtime() < deadline) {
                    instrumentation.runOnMainSync {
                        val nodes = WindowInspector.getGlobalWindowViews().filter(View::isShown)
                            .flatMap(::composeRoots)
                            .flatMap { flatten(it.semanticsOwner.unmergedRootSemanticsNode) }
                        notificationWarningVisible = nodes.any { it.config.getOrNull(SemanticsProperties.TestTag) == "settings-notification-warning" }
                        val alert = nodes.firstOrNull { it.config.getOrNull(SemanticsProperties.TestTag) == "settings-overlay-warning" }
                        val card = nodes.firstOrNull { it.config.getOrNull(SemanticsProperties.TestTag) == "settings-remote-access" }
                        if (alert != null && card != null) gap = card.boundsInRoot.top - alert.boundsInRoot.bottom
                    }
                    if (gap == null) SystemClock.sleep(50)
                }
                assertEquals("Settings should prompt when notifications are disabled",
                    !context.getSystemService(NotificationManager::class.java).areNotificationsEnabled(), notificationWarningVisible)
                val density = context.resources.displayMetrics.density
                assertEquals(16f * density, checkNotNull(gap) { "Settings warning and Remote Access card must be visible" }, 1f)
            }
        } finally {
            instrumentation.runOnMainSync {
                Prefs.onboardingCompleted.value = onboardingCompleted
                MainViewModel.currentRootTab.intValue = rootTab
            }
        }
    }

    @Test
    fun notificationAndHomeStopBothListenersUntilExplicitStart() {
        val notifications = context.getSystemService(NotificationManager::class.java)
        assumeTrue(notifications.areNotificationsEnabled())
        fun notification() = notifications.activeNotifications.firstOrNull {
            it.id == HttpServerForegroundService.notificationId
        }?.notification
        fun awaitState(message: String, ready: () -> Boolean) {
            val deadline = SystemClock.elapsedRealtime() + 15_000
            while (!ready() && SystemClock.elapsedRealtime() < deadline) SystemClock.sleep(50)
            assertTrue(message, ready())
        }
        fun listening(port: Int): Boolean = try {
            Socket("127.0.0.1", port).use { true }
        } catch (_: ConnectException) {
            false
        }
        fun nodes() = WindowInspector.getGlobalWindowViews().filter(View::isShown)
            .flatMap(::composeRoots)
            .flatMap { flatten(it.semanticsOwner.unmergedRootSemanticsNode) }
        fun awaitRemoteSwitch(enabled: Boolean, checked: Boolean) {
            awaitState("Remote Access enabled=$enabled checked=$checked") {
                var matches = false
                instrumentation.runOnMainSync {
                    val card = nodes().firstOrNull { it.config.getOrNull(SemanticsProperties.TestTag) == "settings-remote-access" }
                    val toggle = card?.let(::flatten)?.firstOrNull { SemanticsProperties.ToggleableState in it.config }
                    matches = toggle != null && (SemanticsProperties.Disabled !in toggle.config) == enabled &&
                        (toggle.config[SemanticsProperties.ToggleableState] == ToggleableState.On) == checked
                }
                matches
            }
        }
        fun clickService() {
            var clicked = false
            awaitState("Home service button") {
                if (!clicked) instrumentation.runOnMainSync {
                    val card = nodes().firstOrNull { it.config.getOrNull(SemanticsProperties.TestTag) == "http-service" }
                    clicked = card?.let(::flatten)?.firstNotNullOfOrNull {
                        it.config.getOrNull(SemanticsActions.OnClick)?.action
                    }?.invoke() == true
                }
                clicked
            }
        }
        fun checkChat(start: Boolean) {
            val alert = LocaleHelper.getString(Res.string.plainapp_service_required_for_chat)
            val localChat = LocaleHelper.getString(Res.string.local_chat)
            val button = LocaleHelper.getString(Res.string.start_service)
            var ready = false
            awaitState("Chat list visible with service prompt=$start") {
                if (!ready) instrumentation.runOnMainSync {
                    val all = nodes()
                    fun label(text: String) = all.firstOrNull { node ->
                        node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == text } == true
                    }
                    if (start && label(alert) != null && label(localChat) != null) {
                        ready = generateSequence(label(button)) { it.parent }.firstNotNullOfOrNull {
                            it.config.getOrNull(SemanticsActions.OnClick)?.action
                        }?.invoke() == true
                    } else if (!start) {
                        ready = label(alert) == null && label(localChat) != null
                    }
                }
                ready
            }
        }
        val originalDevice = MainViewModel.selectedDevice.value
        val originalTab = MainViewModel.currentRootTab.intValue
        try {
            instrumentation.runOnMainSync { MainViewModel.currentRootTab.intValue = 0 }
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                awaitState("Started with notification") { notification() != null && Prefs.httpPort.value > 0 && Prefs.httpsPort.value > 0 }
                val originalAccess = Prefs.remoteAccess.value
                val ports = listOf(Prefs.httpPort.value, Prefs.httpsPort.value)
                assertTrue(ports.all(::listening))
                val ongoing = requireNotNull(notification())
                assertTrue(ongoing.deleteIntent != null)
                scenario.moveToState(Lifecycle.State.CREATED)
                ongoing.actions.single().actionIntent.send()
                repeat(2) { index ->
                    awaitState("Notification removed and both ports closed") {
                        notification() == null && !HttpServerForegroundService.isRunning() &&
                            ports.none(::listening)
                    }
                    scenario.moveToState(Lifecycle.State.RESUMED)
                    instrumentation.waitForIdleSync()
                    assertTrue(ports.none(::listening))
                    assertEquals(originalAccess, Prefs.remoteAccess.value)
                    awaitRemoteSwitch(enabled = false, checked = originalAccess)
                    if (index == 0) {
                        clickService()
                    } else {
                        scenario.onActivity {
                            MainViewModel.selectDevice(null)
                            MainViewModel.currentRootTab.intValue = 1
                        }
                        checkChat(start = true)
                        checkChat(start = false)
                        scenario.onActivity { MainViewModel.currentRootTab.intValue = 0 }
                    }
                    awaitState("Both listeners restart") { notification() != null && ports.all(::listening) }
                    assertEquals(originalAccess, Prefs.remoteAccess.value)
                    awaitRemoteSwitch(enabled = true, checked = originalAccess)
                    if (index == 0) clickService()
                }
            }
        } finally {
            instrumentation.runOnMainSync {
                MainViewModel.selectDevice(originalDevice)
                MainViewModel.currentRootTab.intValue = originalTab
            }
        }
    }

    private fun composeRoots(view: View): List<ViewRootForTest> = when (view) {
        is ViewRootForTest -> listOf(view)
        is ViewGroup -> (0 until view.childCount).flatMap { composeRoots(view.getChildAt(it)) }
        else -> emptyList()
    }

    private fun flatten(node: SemanticsNode): List<SemanticsNode> = listOf(node) + node.children.flatMap(::flatten)
}
