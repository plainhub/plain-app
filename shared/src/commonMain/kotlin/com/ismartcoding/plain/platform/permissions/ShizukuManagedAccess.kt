package com.ismartcoding.plain.platform.permissions

import com.ismartcoding.plain.features.web.AccessFeature

// SMS and call logs can be served through Shizuku. When Shizuku is authorized,
// those features use that access instead of the app's own SMS and call log permissions.
internal val shizukuManagedAccessFeatures = setOf(AccessFeature.SMS, AccessFeature.CALLS)

internal fun Set<AccessFeature>.usesShizukuAccess(): Boolean =
    isNotEmpty() && all { it in shizukuManagedAccessFeatures }
