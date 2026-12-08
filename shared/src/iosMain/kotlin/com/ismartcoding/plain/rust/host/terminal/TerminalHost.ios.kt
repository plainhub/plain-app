package com.ismartcoding.plain.rust.host.terminal

import com.ismartcoding.plain.rust.host.HostResult
import kotlinx.serialization.json.JsonElement

internal actual suspend fun terminalHost(method: String, params: JsonElement?): HostResult =
    error("Terminal is not available on this device")

internal actual suspend fun disconnectTerminalHost() = Unit

internal actual suspend fun grantTerminalAccess(): Boolean = false
