package com.ismartcoding.plain.models

import com.ismartcoding.plain.features.files.DriveType
import com.ismartcoding.plain.features.files.FilesType
import kotlinx.serialization.Serializable

@Serializable
internal data class Volume(
    val id: String,
    val name: String,
    val path: String,
    val driveType: DriveType,
    val totalBytes: Long? = null,
    val usedBytes: Long? = null,
    val isAvailable: Boolean,
    val bookmark: String? = null,
) {
    val filesType: FilesType get() = when (driveType) {
        DriveType.INTERNAL_STORAGE -> FilesType.INTERNAL_STORAGE
        DriveType.SDCARD -> FilesType.SDCARD
        DriveType.USB_STORAGE -> FilesType.USB_STORAGE
        DriveType.APP -> FilesType.APP
    }
}
