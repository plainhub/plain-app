package com.ismartcoding.plain.ui.chat

import androidx.compose.ui.unit.dp

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.navigation.NavHostController
import com.ismartcoding.plain.HttpServerManager
import com.ismartcoding.plain.features.settings.ServiceState
import com.ismartcoding.plain.i18n.plainapp_service_required_for_chat
import com.ismartcoding.plain.i18n.start_service
import com.ismartcoding.plain.lib.coIO
import com.ismartcoding.plain.ui.base.AlertType
import com.ismartcoding.plain.ui.base.PAlert
import com.ismartcoding.plain.ui.base.PAlertTextButton
import com.ismartcoding.plain.ui.theme.PlainTheme
import com.ismartcoding.plain.features.chat.peer.PeerStatusClient
import com.ismartcoding.plain.ui.platform.system.getIcon
import com.ismartcoding.plain.i18n.Res
import com.ismartcoding.plain.i18n.local_chat
import com.ismartcoding.plain.i18n.local_chat_desc
import com.ismartcoding.plain.platform.network.localNetworkPermission
import com.ismartcoding.plain.platform.permissions.Permission
import com.ismartcoding.plain.ui.nearby.NearbyLocalNetworkNotice
import com.ismartcoding.plain.ui.permissions.rememberLocalNetworkPermission
import com.ismartcoding.plain.ui.base.BottomSpace
import com.ismartcoding.plain.ui.base.TopSpace
import com.ismartcoding.plain.ui.base.VerticalSpace
import com.ismartcoding.plain.ui.base.pullrefresh.PullToRefresh
import com.ismartcoding.plain.ui.base.pullrefresh.RefreshContentState
import com.ismartcoding.plain.ui.base.pullrefresh.rememberRefreshLayoutState
import com.ismartcoding.plain.ui.base.pullrefresh.setRefreshState
import com.ismartcoding.plain.ui.media.extensions.collectAsStateValue
import com.ismartcoding.plain.ui.navigation.Routing
import com.ismartcoding.plain.ui.navigation.MainNavScaffold
import com.ismartcoding.plain.ui.chat.components.CreateChannelDialog
import com.ismartcoding.plain.ui.chat.components.PeerListItem
import com.ismartcoding.plain.ui.resources.Res as UiRes
import com.ismartcoding.plain.ui.resources.bot as ui_drawable_bot
import com.ismartcoding.plain.ui.resources.hash as ui_drawable_hash
import org.jetbrains.compose.resources.stringResource

@Composable
fun ChatListPage(
    navController: NavHostController,
    peerVM: PeerViewModel,
    channelVM: ChannelViewModel,
    onTabSelected: ((Int) -> Unit)? = null,
    observeUpdates: Boolean = true,
) {
    val local = com.ismartcoding.plain.ui.navigation.LocalContentSource.current is com.ismartcoding.plain.rust.graphql.ContentSource.Local
    val allPeers = peerVM.peerList.collectAsStateValue()
    val missingLanPermission = chatLanPermissionNotice(local)
    val latestChats by peerVM.latestChats.collectAsState()
    LaunchedEffect(peerVM, observeUpdates) { if (observeUpdates) peerVM.observe() }
    LaunchedEffect(channelVM) { channelVM.observe() }
    val refreshScope = rememberCoroutineScope()
    val refreshState = rememberRefreshLayoutState {
        if (local) PeerStatusClient.reconnectNow("chat_list_pull_refresh")
        peerVM.load()
        refreshScope.launch {
            channelVM.syncChannels()
            setRefreshState(RefreshContentState.Finished)
        }
    }
    val channels = sortChatChannels(channelVM.channels.collectAsStateValue(), latestChats)

    MainNavScaffold(
        selectedIndex = 1,
        onTabSelected = onTabSelected,
        topBar = { TopBarChat(navController, onCreateChannel = { channelVM.showCreateChannelDialog.value = true }) },
    ) { paddingValues ->
        PullToRefresh(
            modifier = Modifier
                .fillMaxSize()
                .padding(top = paddingValues.calculateTopPadding()),
            refreshLayoutState = refreshState
        ) {
            LazyColumn(modifier = Modifier.fillMaxSize()) {
                if (missingLanPermission != null) {
                    item { NearbyLocalNetworkNotice(missingLanPermission) }
                } else {
                    item { TopSpace() }
                }
                item {
                    if (local && HttpServerManager.httpServerState.collectAsStateValue() != ServiceState.STARTED) {
                        val error = HttpServerManager.httpServerError.collectAsStateValue()
                        PAlert(
                            description = error.ifEmpty { stringResource(Res.string.plainapp_service_required_for_chat) },
                            type = if (error.isEmpty()) AlertType.WARNING else AlertType.ERROR,
                            modifier = Modifier.padding(horizontal = PlainTheme.PAGE_HORIZONTAL_MARGIN),
                        ) {
                            PAlertTextButton(
                                text = stringResource(Res.string.start_service),
                                onClick = { coIO { HttpServerManager.configure(true) } },
                            )
                        }
                        VerticalSpace(16.dp)
                    }
                    PeerListItem(
                        title = stringResource(Res.string.local_chat),
                        desc = stringResource(Res.string.local_chat_desc),
                        icon = UiRes.drawable.ui_drawable_bot,
                        latestChat = latestChats["local"],
                        onClick = { navController.navigate(Routing.Chat("peer:local")) })
                    VerticalSpace(8.dp)
                }
                if (channels.isNotEmpty()) {
                    items(items = channels, key = { it.id }) { channel ->
                        PeerListItem(
                            title = channel.name,
                            desc = "",
                            icon = UiRes.drawable.ui_drawable_hash,
                            latestChat = latestChats[channel.id],
                            onClick = {
                                navController.navigate(Routing.Chat("channel:${channel.id}"))
                            },
                        )
                        VerticalSpace(8.dp)
                    }
                }
                if (allPeers.isNotEmpty()) {
                    items(items = allPeers, key = { it.id }) { peer ->
                        PeerListItem(
                            title = peer.name,
                            desc = peer.ip,
                            icon = peer.deviceType.getIcon(),
                            online = peer.online,
                            fullControl = peer.managed,
                            latestChat = latestChats[peer.id],
                            peerId = peer.id,
                            onDelete = { peerVM.removePeer(it) },
                            onClick = { navController.navigate(Routing.Chat("peer:${peer.id}")) },
                        )
                        VerticalSpace(8.dp)
                    }
                }
                item { BottomSpace(paddingValues) }
            }
        }

        CreateChannelDialog(
            channelVM.showCreateChannelDialog,
            onConfirm = {
                channelVM.createChannel(it)
            })
    }
}

@Composable
internal fun chatLanPermissionNotice(local: Boolean): Permission? {
    if (!local) return null
    val permission = remember { localNetworkPermission() } ?: return null
    return permission.takeIf { rememberLocalNetworkPermission(it).value == false }
}
