package com.ismartcoding.plain.rust.host.terminal

import com.ismartcoding.plain.rust.host.HostResult
import kotlinx.serialization.json.JsonElement

internal expect suspend fun terminalHost(method: String, params: JsonElement?): HostResult

internal expect suspend fun disconnectTerminalHost()

internal expect suspend fun grantTerminalAccess(): Boolean
