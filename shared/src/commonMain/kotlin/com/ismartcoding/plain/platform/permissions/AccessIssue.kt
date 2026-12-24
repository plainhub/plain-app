package com.ismartcoding.plain.platform.permissions

import com.ismartcoding.plain.features.web.AccessFeature
import org.jetbrains.compose.resources.StringResource

internal enum class AccessAction { REQUEST, SETTINGS, FOLDER, WIRELESS_DEBUGGING }

internal data class AccessIssue(
    val description: StringResource,
    val features: Set<AccessFeature>,
    val action: AccessAction? = null,
    val actionText: StringResource? = null,
    val isError: Boolean = true,
) {
    fun actionFor(
        denied: Boolean,
        granted: (Permission) -> Boolean = { it.isGranted() },
        rationale: (Permission) -> Boolean = { it.shouldShowRationale() },
    ): AccessAction? {
        if (!denied || action != AccessAction.REQUEST || AccessFeature.SMS !in features) return action
        val needsSettings = AccessFeature.SMS.systemPermissions().any { !granted(it) && !rationale(it) }
        return if (needsSettings) AccessAction.SETTINGS else AccessAction.REQUEST
    }
}

internal expect fun Set<AccessFeature>.accessIssues(): List<AccessIssue>
