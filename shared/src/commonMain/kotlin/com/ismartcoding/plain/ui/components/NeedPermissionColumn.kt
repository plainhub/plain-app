package com.ismartcoding.plain.ui.components

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ismartcoding.plain.events.RequestPermissionsEvent
import com.ismartcoding.plain.features.web.AccessFeature
import com.ismartcoding.plain.i18n.*
import com.ismartcoding.plain.lib.sendEvent
import com.ismartcoding.plain.platform.permissions.FeaturePermission
import com.ismartcoding.plain.rust.graphql.ContentSource
import com.ismartcoding.plain.ui.base.AnimatedIconContainer
import com.ismartcoding.plain.ui.navigation.LocalContentSource
import com.ismartcoding.plain.ui.permissions.getGrantAccessText
import com.ismartcoding.plain.ui.permissions.requestAccess
import com.ismartcoding.plain.ui.state.launchSafe
import com.ismartcoding.plain.ui.web.accessFeatureOf
import kotlinx.coroutines.Job
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.stringResource

@Composable
fun NeedPermissionColumn(
    icon: DrawableResource,
    permission: FeaturePermission,
    feature: AccessFeature = permission.permission.accessFeatureOf(),
) {
    val source = LocalContentSource.current
    val scope = rememberCoroutineScope()
    var requestJob by remember(source) { mutableStateOf<Job?>(null) }
    var waiting by remember(source, feature) { mutableStateOf(false) }
    NeedPermissionColumn(
        icon = icon,
        title = when {
            waiting -> stringResource(Res.string.remote_permission_request_sent)
            source is ContentSource.Remote -> stringResource(Res.string.remote_permission_required)
            else -> permission.permission.getGrantAccessText()
        },
        waiting = waiting,
        buttonText = stringResource(if (source is ContentSource.Remote) Res.string.request_permission else Res.string.grant_access),
    ) {
        if (source is ContentSource.Remote) {
            if (requestJob?.isActive != true) requestJob = scope.launchSafe {
                requestAccess(source.api, feature) { waiting = true }
            }
        } else sendEvent(RequestPermissionsEvent(*permission.permissions.toTypedArray()))
    }
}

@Composable
internal fun NeedPermissionColumn(
    icon: DrawableResource,
    title: String,
    waiting: Boolean,
    buttonText: String?,
    message: String? = null,
    onClick: () -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
    ) {
        if (waiting) TapPhone() else AnimatedIconContainer(icon)
        Text(
            text = title,
            style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.SemiBold, letterSpacing = 0.sp),
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 8.dp, start = 4.dp, end = 4.dp),
        )
        if (message != null) Text(
            text = message,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        if (buttonText != null) Button(
            onClick = onClick,
            modifier = Modifier.fillMaxWidth().padding(top = 16.dp, start = 16.dp, end = 16.dp)
                .shadow(8.dp, MaterialTheme.shapes.medium),
            shape = MaterialTheme.shapes.medium,
            contentPadding = PaddingValues(16.dp),
        ) {
            Text(buttonText, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        }
    }
}
