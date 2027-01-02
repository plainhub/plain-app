package com.ismartcoding.plain.models

import kotlinx.serialization.Serializable

@Serializable
data class PairAddressInput(
    val host: String,
    val port: Int,
    val password: String? = null,
)
