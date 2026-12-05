package com.ismartcoding.plain.ui.chat

import androidx.compose.runtime.AbstractApplier
import androidx.compose.runtime.BroadcastFrameClock
import androidx.compose.runtime.Composition
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Recomposer
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.snapshots.Snapshot
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.ismartcoding.plain.platform.network.bonjourPermission
import com.ismartcoding.plain.platform.permissions.Permission
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

@OptIn(ExperimentalCoroutinesApi::class)
class ChatLanPermissionNoticeTest {
    @Test
    fun localChatShowsPermissionNoticeOnlyAfterDenial() = runTest {
        val previous = bonjourPermission.value
        bonjourPermission.value = null
        val frameClock = BroadcastFrameClock()
        val recomposer = Recomposer(coroutineContext)
        val composition = Composition(object : AbstractApplier<Unit>(Unit) {
            override fun insertTopDown(index: Int, instance: Unit) = Unit
            override fun insertBottomUp(index: Int, instance: Unit) = Unit
            override fun remove(index: Int, count: Int) = Unit
            override fun move(from: Int, to: Int, count: Int) = Unit
            override fun onClear() = Unit
        }, recomposer)
        val owner = object : LifecycleOwner {
            override val lifecycle = LifecycleRegistry.createUnsafe(this).apply {
                currentState = Lifecycle.State.RESUMED
            }
        }
        val local = mutableStateOf(true)
        var notice: Permission? = null
        var frame = 0L
        fun recompose() {
            runCurrent()
            Snapshot.sendApplyNotifications()
            runCurrent()
            frameClock.sendFrame(++frame)
            runCurrent()
        }
        val recomposition = launch(frameClock) { recomposer.runRecomposeAndApplyChanges() }
        try {
            composition.setContent {
                CompositionLocalProvider(LocalLifecycleOwner provides owner) {
                    val permission = chatLanPermissionNotice(local.value)
                    SideEffect { notice = permission }
                }
            }
            recompose()
            assertNull(notice, "Local chat must start without a notice while Bonjour is unresolved")

            bonjourPermission.value = true
            recompose()
            assertNull(notice)

            bonjourPermission.value = false
            recompose()
            assertEquals(Permission.ACCESS_LOCAL_NETWORK, notice)

            local.value = false
            recompose()
            assertNull(notice)

            local.value = true
            recompose()
            assertEquals(Permission.ACCESS_LOCAL_NETWORK, notice)

            bonjourPermission.value = true
            recompose()
            assertNull(notice)
        } finally {
            composition.dispose()
            recomposition.cancel()
            recomposer.cancel()
            bonjourPermission.value = previous
        }
    }
}
