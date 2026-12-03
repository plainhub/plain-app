package com.ismartcoding.plain.models

import kotlinx.serialization.Serializable

@Serializable
data class VolumeBookmark(val id: String, val path: String, val alias: String, val bookmark: String)
