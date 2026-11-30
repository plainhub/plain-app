package com.ismartcoding.plain.platform.permissions

import com.ismartcoding.plain.features.web.AccessFeature
import com.ismartcoding.plain.events.PickFileEvent
import com.ismartcoding.plain.events.StorageDirectoryPickedEvent
import com.ismartcoding.plain.features.files.PickFileTag
import com.ismartcoding.plain.features.files.PickFileType
import com.ismartcoding.plain.lib.Channel
import com.ismartcoding.plain.lib.sendEvent
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.onSubscription

expect val supportsDirectorySelection: Boolean

expect fun AccessFeature.systemPermissions(): Set<Permission>
fun AccessFeature.isGranted(): Boolean = systemPermissions().all { it.isGranted() }

internal expect suspend fun Set<AccessFeature>.requestSystemAccess(): Boolean

internal suspend fun pickStorageDirectory(): String? = Channel.sharedFlow
    .onSubscription { sendEvent(PickFileEvent(PickFileTag.DIRECTORY_ACCESS, PickFileType.FOLDER, multiple = false)) }
    .filterIsInstance<StorageDirectoryPickedEvent>()
    .first().path
