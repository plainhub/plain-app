package com.ismartcoding.plain.ui.home

import androidx.compose.animation.core.EaseInOutSine
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.shape.GenericShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import com.ismartcoding.plain.events.PermissionsResultEvent
import com.ismartcoding.plain.events.RequestPermissionsEvent
import com.ismartcoding.plain.lib.Channel
import com.ismartcoding.plain.lib.sendEvent
import com.ismartcoding.plain.platform.network.localNetworkPermission
import com.ismartcoding.plain.platform.permissions.Permission
import com.ismartcoding.plain.platform.permissions.isGranted
import com.ismartcoding.plain.platform.system.supportsBackgroundService
import com.ismartcoding.plain.ui.base.*
import com.ismartcoding.plain.ui.components.ButtonSize
import com.ismartcoding.plain.i18n.*
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.onSubscription
import org.jetbrains.compose.resources.stringResource
import org.jetbrains.compose.resources.painterResource
import com.ismartcoding.plain.ui.resources.Res as UiRes
import com.ismartcoding.plain.ui.resources.bell as ui_drawable_bell
import com.ismartcoding.plain.ui.resources.folder as ui_drawable_folder
import com.ismartcoding.plain.ui.resources.wifi as ui_drawable_wifi

internal enum class HomeGuide { START_SERVICE, WEB_ADDRESS }

internal fun missingStartPermissions(
    backgroundService: Boolean = supportsBackgroundService,
    networkPermission: Permission? = localNetworkPermission(),
    granted: (Permission) -> Boolean = { it.isGranted() },
): List<Permission> = if (backgroundService) {
    listOfNotNull(Permission.POST_NOTIFICATIONS, Permission.WRITE_EXTERNAL_STORAGE, networkPermission).filterNot(granted)
} else emptyList()

internal suspend fun requestStartPermissions(permissions: List<Permission>): Boolean {
    for (permission in permissions) {
        if (permission.isGranted()) continue
        Channel.sharedFlow.onSubscription {
            sendEvent(RequestPermissionsEvent(permission, showDeniedDialog = false))
        }.filterIsInstance<PermissionsResultEvent>().first { it.has(permission) }
        if (!permission.isGranted()) return false
    }
    return true
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun StartPermissionsSheet(
    permissions: List<Permission>,
    onContinue: () -> Unit,
    onDismiss: () -> Unit,
) {
    PModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp).padding(top = 24.dp, bottom = 8.dp)) {
            Text(
                text = stringResource(Res.string.wizard_permissions_title),
                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = stringResource(Res.string.wizard_permissions_intro),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 6.dp),
            )
            VerticalSpace(20.dp)
            permissions.forEach { permission ->
                val (labelRes, icon) = when (permission) {
                    Permission.POST_NOTIFICATIONS -> Res.string.wizard_permission_notifications to UiRes.drawable.ui_drawable_bell
                    Permission.WRITE_EXTERNAL_STORAGE -> Res.string.wizard_permission_files to UiRes.drawable.ui_drawable_folder
                    else -> Res.string.wizard_permission_network to UiRes.drawable.ui_drawable_wifi
                }
                val label = stringResource(labelRes)
                Row(verticalAlignment = Alignment.Top) {
                    PIcon(
                        Modifier.padding(top = 2.dp).size(24.dp),
                        painterResource(icon), null, MaterialTheme.colorScheme.primary,
                    )
                    HorizontalSpace(12.dp)
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = label.substringBefore(" · "),
                            style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold),
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = label.substringAfter(" · ", ""),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 2.dp),
                        )
                    }
                }
                VerticalSpace(12.dp)
            }
            PFilledButton(
                text = stringResource(Res.string.pair_continue),
                onClick = onContinue,
                modifier = Modifier.fillMaxWidth().testTag("start-permissions-continue"),
                buttonSize = ButtonSize.LARGE,
            )
            PTextButton(
                text = stringResource(Res.string.wizard_later),
                onClick = onDismiss,
                modifier = Modifier.fillMaxWidth().testTag("start-permissions-later"),
            )
        }
    }
}

@Composable
internal fun HomeGuideTarget(
    active: Boolean,
    text: String,
    modifier: Modifier = Modifier,
    pill: Boolean = false,
    onDismiss: (() -> Unit)? = null,
    content: @Composable () -> Unit,
) {
    if (!active) {
        Box(modifier) { content() }
        return
    }
    val transition = rememberInfiniteTransition(label = "guideGlow")
    val alpha by transition.animateFloat(
        initialValue = 0.60f, targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(800, easing = EaseInOutSine), RepeatMode.Reverse),
        label = "guideGlowAlpha",
    )
    val gold = Color(0xffffba32)
    val density = LocalDensity.current
    val tipFraction = remember { mutableFloatStateOf(0.5f) }
    val position = remember(density, pill) {
        object : PopupPositionProvider {
            override fun calculatePosition(
                anchorBounds: IntRect,
                windowSize: IntSize,
                layoutDirection: LayoutDirection,
                popupContentSize: IntSize,
            ): IntOffset {
                val gap = with(density) { 5.dp.roundToPx() }
                val x = (anchorBounds.left + (anchorBounds.width - popupContentSize.width) / 2)
                    .coerceIn(0, (windowSize.width - popupContentSize.width).coerceAtLeast(0))
                if (popupContentSize.width > 0) {
                    val margin = with(density) { 19.dp.toPx() }.coerceAtMost(popupContentSize.width / 2f)
                    tipFraction.floatValue = (anchorBounds.left + anchorBounds.width / 2f - x)
                        .coerceIn(margin, popupContentSize.width - margin) / popupContentSize.width
                }
                val inset = if (pill) (anchorBounds.height - with(density) { ButtonSize.SMALL.height.roundToPx() }).coerceAtLeast(0) / 2 else 0
                return IntOffset(x, (anchorBounds.top + inset - popupContentSize.height - gap).coerceAtLeast(0))
            }
        }
    }
    val bringIntoView = remember { BringIntoViewRequester() }
    LaunchedEffect(Unit) {
        withFrameNanos { }
        bringIntoView.bringIntoView()
    }
    Box(modifier.bringIntoViewRequester(bringIntoView).drawBehind {
        val targetHeight = if (pill) ButtonSize.SMALL.height.toPx().coerceAtMost(size.height) else size.height
        val inset = (size.height - targetHeight) / 2
        val radius = if (pill) targetHeight / 2 else 8.dp.toPx()
        for (step in 4 downTo 1) {
            val outset = step.dp.toPx() * (0.75f + alpha * 0.75f)
            drawRoundRect(
                color = gold.copy(alpha = alpha * (5 - step) * 0.18f),
                topLeft = Offset(-outset, inset - outset),
                size = Size(size.width + 2 * outset, targetHeight + 2 * outset),
                cornerRadius = CornerRadius(radius + outset),
                style = Stroke(2.dp.toPx()),
            )
        }
    }) {
        content()
        Popup(popupPositionProvider = position, properties = PopupProperties(focusable = false)) {
            val surface = MaterialTheme.colorScheme.primaryContainer
            val fraction = tipFraction.floatValue
            val shape = remember(density, fraction) {
                GenericShape { size, _ ->
                    with(density) {
                        val bottom = size.height - 8.dp.toPx()
                        val center = size.width * fraction
                        val r = 12.dp.toPx()
                        val halfTip = 7.dp.toPx()
                        moveTo(r, 0f)
                        lineTo(size.width - r, 0f)
                        quadraticTo(size.width, 0f, size.width, r)
                        lineTo(size.width, bottom - r)
                        quadraticTo(size.width, bottom, size.width - r, bottom)
                        lineTo(center + halfTip, bottom)
                        lineTo(center, size.height)
                        lineTo(center - halfTip, bottom)
                        lineTo(r, bottom)
                        quadraticTo(0f, bottom, 0f, bottom - r)
                        lineTo(0f, r)
                        quadraticTo(0f, 0f, r, 0f)
                        close()
                    }
                }
            }
            Box(
                Modifier.graphicsLayer {
                    val scale = 0.85f + (alpha - 0.60f) / 0.40f * 0.19f
                    scaleX = scale
                    scaleY = scale
                    transformOrigin = TransformOrigin(fraction, 1f)
                }
                    .shadow(2.dp, shape, clip = false)
                    .background(surface, shape)
                    .then(if (onDismiss != null) Modifier.clickable(onClick = onDismiss) else Modifier)
                    .widthIn(max = 280.dp)
                    .padding(horizontal = 16.dp, vertical = 8.dp)
                    .padding(bottom = 8.dp)
                    .semantics { liveRegion = LiveRegionMode.Polite }
                    .testTag("home-guide-tip"),
            ) {
                Text(text, style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium, fontSize = 18.sp), color = MaterialTheme.colorScheme.onPrimaryContainer)
            }
        }
    }
}
