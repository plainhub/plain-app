package com.ismartcoding.plain.ui.media

import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import com.ismartcoding.plain.models.MediaChange
import com.ismartcoding.plain.models.MediaDataType
import com.ismartcoding.plain.rust.graphql.SubscriptionUpdate
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class LimitedPhotoLibraryUpdatesTest {
    @Test
    fun activePhotoAndVideoPagesReloadOnAttachmentAndMatchingCatalogChanges() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        try {
            val owner = object : LifecycleOwner {
                override val lifecycle = LifecycleRegistry.createUnsafe(this)
            }
            val events = MutableSharedFlow<SubscriptionUpdate<MediaChange>>()
            val updates = flow {
                emit(SubscriptionUpdate.Attached)
                emitAll(events)
            }
            val loads = mutableListOf<MediaDataType>()
            val requests = mutableListOf<MediaDataType>()
            var pendingResult: CompletableDeferred<Unit>? = null
            for (type in listOf(MediaDataType.IMAGE, MediaDataType.VIDEO)) {
                backgroundScope.launch {
                    observeLimitedPhotoLibrary(owner.lifecycle, type, updates) {
                        requests.add(type)
                        pendingResult?.await()
                        loads.add(type)
                    }
                }
            }

            owner.lifecycle.currentState = Lifecycle.State.STARTED
            runCurrent()
            assertEquals(listOf(MediaDataType.IMAGE, MediaDataType.VIDEO), loads)
            runCurrent()
            assertEquals(2, loads.size)

            events.emit(SubscriptionUpdate.Data(MediaChange(listOf(MediaDataType.IMAGE))))
            runCurrent()
            assertEquals(MediaDataType.IMAGE, loads.last())
            assertEquals(3, loads.size)

            events.emit(SubscriptionUpdate.Data(MediaChange(listOf(MediaDataType.VIDEO))))
            runCurrent()
            assertEquals(MediaDataType.VIDEO, loads.last())
            assertEquals(4, loads.size)

            owner.lifecycle.currentState = Lifecycle.State.CREATED
            runCurrent()
            events.emit(SubscriptionUpdate.Data(MediaChange(listOf(MediaDataType.IMAGE, MediaDataType.VIDEO))))
            runCurrent()
            assertEquals(4, loads.size)

            owner.lifecycle.currentState = Lifecycle.State.STARTED
            runCurrent()
            assertEquals(6, loads.size)

            events.emit(SubscriptionUpdate.Attached)
            runCurrent()
            assertEquals(8, loads.size)

            val lateResult = CompletableDeferred<Unit>()
            pendingResult = lateResult
            events.emit(SubscriptionUpdate.Data(MediaChange(listOf(MediaDataType.IMAGE))))
            runCurrent()
            assertEquals(9, requests.size)
            assertEquals(8, loads.size)

            owner.lifecycle.currentState = Lifecycle.State.CREATED
            runCurrent()
            lateResult.complete(Unit)
            runCurrent()
            assertEquals(8, loads.size)

            owner.lifecycle.currentState = Lifecycle.State.DESTROYED
            runCurrent()
        } finally {
            Dispatchers.resetMain()
        }
    }
}
