package com.ismartcoding.plain.features.upgrade

import kotlinx.serialization.Serializable
import okio.FileSystem
import okio.Path

internal const val LEGACY_ROOM_DATABASE_NAME = "plain.db"

internal fun hasLegacyRoomDatabase(directory: Path): Boolean =
    FileSystem.SYSTEM.metadataOrNull(directory / LEGACY_ROOM_DATABASE_NAME)?.isRegularFile == true

@Serializable
internal enum class LegacyDataUpgradeStatus {
    UNAVAILABLE, PENDING, SKIPPED, IMPORTED, CLEARED,
}

internal enum class LegacyDataUpgradeAction {
    STATUS, IMPORT, SKIP, CLEAR,
}

internal expect object LegacyDataUpgradeClient {
    val supported: Boolean
    suspend fun execute(action: LegacyDataUpgradeAction): LegacyDataUpgradeStatus
}
