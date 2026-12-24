package com.ismartcoding.plain.platform.permissions

import com.ismartcoding.plain.features.web.AccessFeature
import com.ismartcoding.plain.i18n.*
import com.ismartcoding.plain.events.PermissionsResultEvent
import com.ismartcoding.plain.events.RequestPermissionsEvent
import com.ismartcoding.plain.lib.Channel
import com.ismartcoding.plain.lib.sendEvent
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.onSubscription
import com.ismartcoding.plain.platform.system.ShizukuHelper
import android.content.pm.PackageManager
import android.Manifest
import com.ismartcoding.plain.appContext

actual val supportsDirectorySelection: Boolean = false

actual fun AccessFeature.systemPermissions(): Set<Permission> = when (this) {
    AccessFeature.FILES -> setOf(Permission.WRITE_EXTERNAL_STORAGE)
    AccessFeature.IMAGES -> setOf(Permission.WRITE_EXTERNAL_STORAGE)
    AccessFeature.VIDEOS -> setOf(Permission.WRITE_EXTERNAL_STORAGE)
    AccessFeature.AUDIO -> setOf(Permission.WRITE_EXTERNAL_STORAGE)
    AccessFeature.DOCS -> setOf(Permission.WRITE_EXTERNAL_STORAGE)
    AccessFeature.CONTACTS -> setOf(Permission.READ_CONTACTS, Permission.WRITE_CONTACTS)
    AccessFeature.SMS -> setOf(Permission.READ_SMS, Permission.SEND_SMS)
    AccessFeature.CALLS -> setOf(Permission.READ_CALL_LOG, Permission.WRITE_CALL_LOG)
    AccessFeature.CALL_PHONE -> setOf(Permission.CALL_PHONE)
    AccessFeature.PHONE_NUMBER -> setOf(Permission.READ_PHONE_STATE, Permission.READ_PHONE_NUMBERS)
    AccessFeature.APPS -> setOf(Permission.QUERY_ALL_PACKAGES)
    AccessFeature.NOTIFICATIONS -> setOf(Permission.NOTIFICATION_LISTENER)
    AccessFeature.CLIPBOARD -> setOf(Permission.CLIPBOARD)
    AccessFeature.ADB -> setOf(Permission.ADB)
    AccessFeature.HARDWARE_MICROPHONE -> setOf(Permission.RECORD_AUDIO)
    AccessFeature.HARDWARE_CAMERA -> setOf(Permission.CAMERA)
    AccessFeature.HARDWARE_SPEAKER -> emptySet()
}

internal actual suspend fun Set<AccessFeature>.requestSystemAccess(): Boolean {
    if (usesShizukuAccess() && ShizukuHelper.isGranted()) return true
    val permissions = flatMap { it.systemPermissions() }.distinct().filter { !it.isGranted() }
    if (permissions.isNotEmpty()) {
        Channel.sharedFlow
            .onSubscription { sendEvent(RequestPermissionsEvent(*permissions.toTypedArray(), showDeniedDialog = false)) }
            .filterIsInstance<PermissionsResultEvent>()
            .first { result -> permissions.all { result.has(it) } }
    }
    return all { it.isGranted() }
}

internal actual fun Set<AccessFeature>.accessIssues(): List<AccessIssue> {
    if (usesShizukuAccess()) {
        if (ShizukuHelper.isGranted()) return emptyList()
        if (!declaresSmsAndCallLogPermissions()) {
            return listOf(AccessIssue(
                Res.string.access_shizuku_required, this, AccessAction.WIRELESS_DEBUGGING, Res.string.wireless_debugging,
            ))
        }
    }
    val missing = filterNot { it.isGranted() }.toSet()
    if (missing.isEmpty()) return emptyList()
    val files = missing.any { it in setOf(AccessFeature.IMAGES, AccessFeature.VIDEOS, AccessFeature.AUDIO, AccessFeature.DOCS, AccessFeature.FILES) }
    return listOf(AccessIssue(
        if (files) Res.string.access_files_help else Res.string.access_feature_help,
        missing, AccessAction.REQUEST, Res.string.access_allow,
    ))
}

private fun declaresSmsAndCallLogPermissions(): Boolean {
    val requested = appContext.packageManager
        .getPackageInfo(appContext.packageName, PackageManager.GET_PERMISSIONS)
        .requestedPermissions
        ?.toSet()
        .orEmpty()
    return Manifest.permission.READ_SMS in requested && Manifest.permission.READ_CALL_LOG in requested
}
