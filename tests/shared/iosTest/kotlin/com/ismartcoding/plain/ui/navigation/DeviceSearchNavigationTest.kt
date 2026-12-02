package com.ismartcoding.plain.ui.navigation

import androidx.lifecycle.ViewModelStore
import androidx.navigation.NavHostController
import androidx.navigation.compose.ComposeNavigator
import androidx.navigation.compose.DialogNavigator
import androidx.navigation.createGraph
import androidx.navigation.toRoute
import com.ismartcoding.plain.ui.audio.AudioQueueViewModel
import com.ismartcoding.plain.ui.chat.ChannelViewModel
import com.ismartcoding.plain.ui.chat.PeerViewModel
import com.ismartcoding.plain.ui.search.GlobalSearchDomain
import com.ismartcoding.plain.ui.tags.TagsViewModel
import kotlinx.coroutines.flow.emptyFlow
import kotlin.test.Test
import kotlin.test.assertEquals

class DeviceSearchNavigationTest {
    @Test
    fun deviceContentGraphRegistersAndRestoresSearchRoutes() {
        val viewModels = ViewModelStore()
        try {
            val navController = NavHostController()
            navController.setViewModelStore(viewModels)
            navController.navigatorProvider.addNavigator(ComposeNavigator())
            navController.navigatorProvider.addNavigator(DialogNavigator())
            val audioQueue = AudioQueueViewModel(sourceChanges = emptyFlow())
            val peers = PeerViewModel()
            viewModels.put("audioQueue", audioQueue)
            viewModels.put("peers", peers)
            navController.graph = navController.createGraph(startDestination = Routing.Images) {
                addDeviceContentRoutes(navController, audioQueue, peers, ChannelViewModel(), TagsViewModel()) { null }
            }

            for (domain in GlobalSearchDomain.entries) {
                val route = Routing.Search(domain, "test-folder", "test-tag", true, "png", "title_asc")
                navController.navigate(route)
                assertEquals(route, navController.currentBackStackEntry?.toRoute<Routing.Search>())
                navController.popBackStack()
            }
        } finally {
            viewModels.clear()
        }
    }
}
