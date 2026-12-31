package com.ismartcoding.plain.ui.web.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.ismartcoding.plain.Prefs
import com.ismartcoding.plain.i18n.Res
import com.ismartcoding.plain.i18n.collapse_backup_addresses
import com.ismartcoding.plain.i18n.collapsed
import com.ismartcoding.plain.i18n.expanded
import com.ismartcoding.plain.i18n.home_try_other_addresses
import com.ismartcoding.plain.preferences.PrefKeys
import com.ismartcoding.plain.ui.resources.Res as UiRes
import com.ismartcoding.plain.ui.resources.chevron_down as ui_drawable_chevron_down
import com.ismartcoding.plain.ui.resources.chevron_up as ui_drawable_chevron_up
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource

@Composable
fun WebAddressPager(
    lanIpv4Addresses: List<String>,
    modifier: Modifier = Modifier,
    showAddressGuide: Boolean = false,
) {
    val isHttps = Prefs.https.collectAsState()
    val hostname by Prefs.mdnsHostname.collectAsState()
    val expanded by Prefs.webAddressBarExpanded.collectAsState()
    val primaryAddress = lanIpv4Addresses.firstOrNull() ?: hostname
    val backupAddresses = (listOf(hostname) + lanIpv4Addresses.drop(1)).filter { it != primaryAddress }
    val pagerState = rememberPagerState(
        initialPage = if (isHttps.value) 1 else 0,
        pageCount = { 2 },
    )
    val scope = rememberCoroutineScope()
    LaunchedEffect(pagerState) {
        snapshotFlow { pagerState.currentPage }.collect { page ->
            Prefs.set(PrefKeys.HTTPS, page == 1)
        }
    }
    val labelStyle = MaterialTheme.typography.labelLarge
    val textMeasurer = rememberTextMeasurer()
    val optionWidth = with(LocalDensity.current) {
        textMeasurer.measure("HTTPS", labelStyle.copy(fontWeight = FontWeight.Bold)).size.width.toDp() + 16.dp
    }.coerceAtLeast(48.dp)
    Column(modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(Modifier.selectableGroup()) {
                listOf("HTTP", "HTTPS").forEachIndexed { page, label ->
                    val selected = pagerState.currentPage == page
                    Box(
                        modifier = Modifier.width(optionWidth).heightIn(min = 48.dp).selectable(
                            selected = selected,
                            role = Role.Tab,
                            interactionSource = null,
                            indication = null,
                            onClick = { scope.launch { pagerState.animateScrollToPage(page) } },
                        ),
                        contentAlignment = Alignment.CenterStart,
                    ) {
                        Text(
                            text = label,
                            style = labelStyle,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
            if (backupAddresses.isNotEmpty()) {
                Box(Modifier.weight(1f), contentAlignment = Alignment.CenterEnd) {
                    val expansionState = stringResource(if (expanded) Res.string.expanded else Res.string.collapsed)
                    val toggleLabel = stringResource(
                        if (expanded) Res.string.collapse_backup_addresses else Res.string.home_try_other_addresses,
                    )
                    val toggleColor = MaterialTheme.colorScheme.onSurfaceVariant
                    Row(
                        modifier = Modifier
                            .clip(MaterialTheme.shapes.small)
                            .clickable(role = Role.Button) {
                                scope.launch { Prefs.set(PrefKeys.WEB_ADDRESS_BAR_EXPANDED, !expanded) }
                            }
                            .semantics { stateDescription = expansionState }
                            .heightIn(min = 48.dp)
                            .padding(horizontal = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = toggleLabel,
                            modifier = Modifier.weight(1f, fill = false),
                            style = labelStyle,
                            color = toggleColor,
                            textAlign = TextAlign.End,
                        )
                        Icon(
                            painter = painterResource(
                                if (expanded) UiRes.drawable.ui_drawable_chevron_up else UiRes.drawable.ui_drawable_chevron_down,
                            ),
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                            tint = toggleColor,
                        )
                    }
                }
            }
        }
        HorizontalPager(state = pagerState, modifier = Modifier.fillMaxWidth()) { page ->
            WebAddressBar(
                isHttps = page == 1,
                hostname = hostname,
                primaryAddress = primaryAddress,
                backupAddresses = backupAddresses,
                showBackupAddresses = expanded,
                showAddressGuide = showAddressGuide && pagerState.currentPage == page,
            )
        }
    }
}
