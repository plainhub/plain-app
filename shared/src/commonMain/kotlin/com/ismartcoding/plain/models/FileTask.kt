package com.ismartcoding.plain.models

import com.ismartcoding.plain.features.files.FileTaskStatus
import com.ismartcoding.plain.features.files.FileTaskType
import kotlinx.serialization.Serializable

@Serializable
data class FileTask(
    var id: String,
    val type: FileTaskType,
    val status: FileTaskStatus,
    val error: String,
    val completedPaths: List<String>,
)
