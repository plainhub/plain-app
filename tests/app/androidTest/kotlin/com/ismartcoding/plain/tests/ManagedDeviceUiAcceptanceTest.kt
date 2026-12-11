package com.ismartcoding.plain.tests

import com.ismartcoding.plain.i18n.share_read_only
import com.ismartcoding.plain.i18n.share_expiry_never
import com.ismartcoding.plain.i18n.share_expires_on
import com.ismartcoding.plain.platform.system.formatDateTime
import com.ismartcoding.plain.ui.resources.smartphone
import com.ismartcoding.plain.ui.resources.srl_header_finish
import com.ismartcoding.plain.ui.resources.srl_header_failed
import com.ismartcoding.plain.ui.resources.srl_header_refreshing
import androidx.activity.compose.setContent
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.snapshotFlow
import androidx.navigation.compose.rememberNavController
import com.ismartcoding.plain.features.audio.toPlaylistAudio
import androidx.compose.foundation.background
import androidx.compose.runtime.collectAsState
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.unit.dp
import android.accessibilityservice.AccessibilityService
import android.os.Bundle
import android.graphics.Bitmap
import android.media.MediaScannerConnection
import android.os.Environment
import android.view.accessibility.AccessibilityNodeInfo
import androidx.test.core.app.ActivityScenario
import com.ismartcoding.plain.platform.system.DataType
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SdkSuppress
import androidx.test.platform.app.InstrumentationRegistry
import com.ismartcoding.plain.MainActivity
import com.ismartcoding.plain.graphql.Mutation
import com.ismartcoding.plain.graphql.Query
import com.ismartcoding.plain.i18n.*
import com.ismartcoding.plain.lib.JsonHelper
import com.ismartcoding.plain.Prefs
import com.ismartcoding.plain.platform.system.AppFeatureType
import com.ismartcoding.plain.platform.permissions.Permission
import com.ismartcoding.plain.models.Peer
import com.ismartcoding.plain.models.Share
import com.ismartcoding.plain.models.SharePath
import com.ismartcoding.plain.rust.graphql.GraphqlApi
import com.ismartcoding.plain.rust.graphql.GraphqlRequest
import com.ismartcoding.plain.rust.graphql.AppSubscriptions
import com.ismartcoding.plain.rust.graphql.changes
import com.ismartcoding.plain.ui.i18n.LocaleHelper
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.onCompletion
import com.ismartcoding.plain.features.nearby.PairingMode
import com.ismartcoding.plain.ui.nearby.PairingStep
import com.ismartcoding.plain.features.nearby.RustPairingRuntime
import com.ismartcoding.plain.ui.app.DeviceIdentity
import com.ismartcoding.plain.ui.app.MainViewModel
import android.view.View
import android.view.ViewGroup
import com.ismartcoding.plain.features.files.FileWriteAction
import com.ismartcoding.plain.features.files.FileSortBy
import com.ismartcoding.plain.features.chat.ChatClient
import com.ismartcoding.plain.features.chat.models.getBaseUrl
import com.ismartcoding.plain.features.chat.ChatQueries
import com.ismartcoding.plain.features.chat.ChatStatus
import com.ismartcoding.plain.features.chat.peer.ManagedDeviceClient
import com.ismartcoding.plain.features.chat.data.ChatTarget
import com.ismartcoding.plain.features.chat.data.ChatTargetType
import com.ismartcoding.plain.features.chat.models.ChatMessage
import android.view.inspector.WindowInspector
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.AnnotatedString
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.Serializable
import com.ismartcoding.plain.rust.graphql.ContentSource
import com.ismartcoding.plain.rust.graphql.GraphqlResponse
import com.ismartcoding.plain.rust.graphql.PeerHttpClient
import com.ismartcoding.plain.ui.audio.AudioQueueViewModel
import com.ismartcoding.plain.ui.chat.ChannelViewModel
import com.ismartcoding.plain.ui.chat.ChatListPage
import com.ismartcoding.plain.ui.chat.PeerViewModel
import com.ismartcoding.plain.ui.components.DialogHelper
import com.ismartcoding.plain.ui.files.FilesPage
import com.ismartcoding.plain.ui.files.stored.AppFilesPage
import com.ismartcoding.plain.ui.navigation.LocalContentSource
import com.ismartcoding.plain.ui.navigation.MainDialogs
import com.ismartcoding.plain.ui.shares.EditSharePage
import com.ismartcoding.plain.ui.search.GlobalSearchDevices
import com.ismartcoding.plain.ui.search.GlobalSearchDomain
import com.ismartcoding.plain.ui.search.SearchPage
import com.ismartcoding.plain.ui.search.GlobalSearchViewModel
import com.ismartcoding.plain.ui.theme.AppTheme
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeout
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.util.UUID

@Serializable
private data class ManagedAcceptanceIdentity(val clientId: String, val deviceName: String)

@Serializable
private data class ManagedAcceptancePaths(val appDir: String, val deviceName: String)

@Serializable
private data class ManagedAcceptanceCastItem(val path: String)

@Serializable
private data class ManagedAcceptanceCastState(
    val version: Long,
    val items: List<ManagedAcceptanceCastItem>,
    val currentUri: String,
    val playing: Boolean,
)

@Serializable
private data class ManagedAcceptanceSession(
    val clientId: String,
    val osName: String,
    val osVersion: String,
    val appName: String,
    val appVersion: String,
)

@Serializable
private data class ManagedAcceptancePeer(val id: String, val manageable: Boolean)

@Serializable
private data class ManagedAcceptanceDescriptor(val id: String, val peers: List<ManagedAcceptancePeer>)

@Serializable
private data class ManagedFixtureApp(val app: com.ismartcoding.plain.models.ManagedDeviceInfo)

@Serializable
private data class ManagedFixturePrefs(val prefs: Map<String, String>)

@RunWith(AndroidJUnit4::class)
class ManagedDeviceUiAcceptanceTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    @org.junit.Before
    fun resetSelectedDevice() {
        instrumentation.runOnMainSync {
            MainViewModel.selectDevice(null)
            MainViewModel.pendingSearchHit.value = null
        }
    }

    private val identityRequest = GraphqlRequest<ManagedAcceptanceIdentity>("query { app { clientId deviceName } }", field = "app")

    @Test
    fun shareItemsPickerReadsOnlyItsOwningDevice() = runBlocking {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            val requests = java.util.Collections.synchronizedList(mutableListOf<com.ismartcoding.plain.rust.graphql.GraphqlOperation>())
            val source = shareFixtureSource(requests)
            val picked = java.util.concurrent.atomic.AtomicReference<Map<String, Boolean>>()
            scenario.onActivity { activity ->
                activity.setContent {
                    com.ismartcoding.plain.ui.theme.AppTheme(useDarkTheme = false) {
                        androidx.compose.runtime.CompositionLocalProvider(com.ismartcoding.plain.ui.navigation.LocalContentSource provides source) {
                            com.ismartcoding.plain.ui.shares.ShareItemsPickerSheet(
                                initialSelected = emptyMap(), onDismiss = {}, onConfirm = { picked.set(it) },
                            )
                        }
                    }
                }
            }
            awaitNode("target share picker file") { it.text == "target-only-share-item.txt" }
            awaitNode("target share picker root") { it.text == "/target-share-root" }
            click("target-only-share-item.txt", "select target share item")
            click(text(Res.string.done), "confirm target share item")
            awaitValue("confirmed target share item") { picked.get()?.takeIf { it.containsKey("/target-share-root/target-only-share-item.txt") } }
            val files = requests.filter { it.query.contains("files(") }
            assertEquals(1, files.size)
            assertEquals(kotlinx.serialization.json.JsonPrimitive("/target-share-root"), files.single().variables["root"])
        }
    }

    @Test
    fun remoteShareAndDestinationPickersReachTargetMounts() = runBlocking {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            val requests = java.util.Collections.synchronizedList(mutableListOf<com.ismartcoding.plain.rust.graphql.GraphqlOperation>())
            val source = shareFixtureSource(requests)
            val picked = java.util.concurrent.atomic.AtomicReference<Map<String, Boolean>>()
            scenario.onActivity { activity ->
                activity.setContent {
                    com.ismartcoding.plain.ui.theme.AppTheme(useDarkTheme = false) {
                        com.ismartcoding.plain.ui.shares.ShareItemsPickerSheet(emptyMap(), {}, { picked.set(it) }, source)
                    }
                }
            }
            awaitNode("initial target app directory") { it.text == "/target-share-root" }
            click("..", "target storage roots")
            click("Target storage", "target primary storage")
            click("target-public-file.txt", "select primary target file")
            click("..", "target storage roots again")
            click("Target secondary", "target secondary storage")
            click("target-secondary-file.txt", "select secondary target file")
            click(text(Res.string.done), "confirm files from target volumes")
            awaitValue("files from both target volumes") { picked.get()?.takeIf { it.size == 2 } }
            assertEquals(setOf("/target-public/target-public-file.txt", "/target-secondary/target-secondary-file.txt"), picked.get().keys)
            val destination = java.util.concurrent.atomic.AtomicReference<String>()
            scenario.onActivity { activity ->
                activity.setContent {
                    com.ismartcoding.plain.ui.theme.AppTheme(useDarkTheme = false) {
                        com.ismartcoding.plain.ui.components.SaveToSheet(
                            title = "Save destination fixture",
                            source = source,
                            onDismiss = {},
                            onDownloads = { error("Expected a chosen folder") },
                            onDirectory = { destination.set(it) },
                        )
                    }
                }
            }
            click(text(Res.string.pick_directory), "open save directory picker")
            awaitNode("default target volume folder") { it.text == "target-folder" }
            click("Target storage", "open destination volume selector")
            click("Target secondary", "switch destination to the second volume")
            awaitNode("second target volume selected") { it.text == "Target secondary" }
            click(text(Res.string.choose_this_folder), "confirm the second volume root")
            awaitValue("target volume root destination") { destination.get()?.takeIf { it == "/target-secondary" } }
            assertTrue(synchronized(requests) { requests.any { it.query.contains("volumes {") } })
            assertTrue(synchronized(requests) { requests.filter { it.query.contains("files(") }.all { it.variables["root"].toString().contains("/target-") } })
        }
    }

    @Test
    fun remoteSharePickerKeepsItsSheetWhenTheTargetReadFails() = runBlocking {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            val requests = java.util.Collections.synchronizedList(mutableListOf<com.ismartcoding.plain.rust.graphql.GraphqlOperation>())
            val source = shareFixtureSource(requests, failRead = { it.query.contains("files(") })
            instrumentation.runOnMainSync { com.ismartcoding.plain.ui.components.ToastManager.current.value = null }
            scenario.onActivity { activity ->
                activity.setContent {
                    com.ismartcoding.plain.ui.theme.AppTheme(useDarkTheme = false) {
                        com.ismartcoding.plain.ui.shares.ShareItemsPickerSheet(emptyMap(), {}, {}, source)
                    }
                }
            }
            awaitValue("friendly target directory failure") {
                var error: String? = null
                instrumentation.runOnMainSync { error = com.ismartcoding.plain.ui.components.ToastManager.current.value?.message }
                error?.takeIf { it == text(Res.string.load_failed) }
            }
            awaitNode("share picker retained after target failure") { it.text == text(Res.string.add_items) }
            awaitNode("target directory retained after failure") { it.text == "/target-share-root" }
            assertEquals(1, synchronized(requests) { requests.count { it.query.contains("files(") } })
        }
    }

    @Test
    fun shareEditorShowsTheFullDirectoryPathOnANarrowScreen() = runBlocking {
        val directory = "/fixture/library/" + "Archive".repeat(12) + "/shared-directory"
        val file = "$directory/shared-file.txt"
        val source = shareFixtureSource(mutableListOf(), sharePaths = listOf(
            SharePath("/shared-directory", directory, true),
            SharePath("/shared-file.txt", file, false),
        ))
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                activity.setContent {
                    AppTheme(useDarkTheme = false) {
                        val navigation = rememberNavController()
                        CompositionLocalProvider(LocalContentSource provides source) {
                            Box(Modifier.width(414.dp)) {
                                EditSharePage(navigation, "share-ui-fixture")
                            }
                        }
                    }
                }
            }
            val directoryNode = awaitNode("shared directory path") { it.text == directory }
            val fileNode = awaitNode("shared file path") { it.text == file }
            instrumentation.runOnMainSync {
                val directoryLayouts = mutableListOf<androidx.compose.ui.text.TextLayoutResult>()
                assertTrue(directoryNode.semantic.config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action?.invoke(directoryLayouts) == true)
                val directoryLayout = directoryLayouts.single()
                assertFalse("The directory path overflows its text area", directoryLayout.hasVisualOverflow)
                assertTrue("The directory path wraps", directoryLayout.lineCount > 1)
                assertEquals(directory.length, directoryLayout.getLineEnd(directoryLayout.lineCount - 1, visibleEnd = true))

                val fileLayouts = mutableListOf<androidx.compose.ui.text.TextLayoutResult>()
                assertTrue(fileNode.semantic.config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action?.invoke(fileLayouts) == true)
                val fileLayout = fileLayouts.single()
                assertEquals(1, fileLayout.lineCount)
                assertTrue(fileLayout.isLineEllipsized(0))
            }
        }
    }

    @Test
    fun remoteShareEditorReportsTargetLoadAndSaveFailures() = runBlocking {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            val stage = InstrumentationRegistry.getArguments().getString("managedShareFailure") ?: "SAVE"
            require(stage == "LOAD" || stage == "SAVE")
            val operationName = if (stage == "LOAD") "share(" else "updateShare("
            val requests = java.util.Collections.synchronizedList(mutableListOf<com.ismartcoding.plain.rust.graphql.GraphqlOperation>())
            val source = shareFixtureSource(requests, failRead = { it.query.contains(operationName) })
            instrumentation.runOnMainSync { com.ismartcoding.plain.ui.components.ToastManager.current.value = null }
            scenario.onActivity { activity ->
                activity.setContent {
                    com.ismartcoding.plain.ui.theme.AppTheme(useDarkTheme = false) {
                        val navigation = androidx.navigation.compose.rememberNavController()
                        androidx.compose.runtime.CompositionLocalProvider(com.ismartcoding.plain.ui.navigation.LocalContentSource provides source) {
                            com.ismartcoding.plain.ui.shares.EditSharePage(navigation, "share-ui-fixture")
                        }
                    }
                }
            }
            if (stage == "SAVE") {
                awaitNode("target share editor") { it.text?.contains("target-share-root/existing.txt") == true }
                click(text(Res.string.save), "save target share")
            }
            awaitValue("reported target share failure") {
                var message: String? = null
                instrumentation.runOnMainSync { message = com.ismartcoding.plain.ui.components.ToastManager.current.value?.message }
                message?.takeIf { it == if (stage == "LOAD") text(Res.string.load_failed) else "connection_timeout" }
            }
            awaitNode("share editor retained after failure") { it.text == text(Res.string.edit_share_link) }
            if (stage == "SAVE") {
                awaitNode("save enabled after failure") { it.text == text(Res.string.save) && generateSequence(it) { node -> node.parent }.any { node -> node.isClickable && node.isEnabled } }
                awaitNode("target share paths retained after failure") { it.text?.contains("target-share-root/existing.txt") == true }
            }
            assertEquals(1, synchronized(requests) { requests.count { it.query.contains(operationName) } })
        }
    }

    @Test
    fun remoteShareForwardingWritesOnlyTheOwningDeviceChat() = runBlocking {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            val before = GraphqlApi.execute(Query.chatConversations())
            val requests = java.util.Collections.synchronizedList(mutableListOf<com.ismartcoding.plain.rust.graphql.GraphqlOperation>())
            val source = shareFixtureSource(requests)
            scenario.onActivity { activity ->
                activity.setContent {
                    com.ismartcoding.plain.ui.theme.AppTheme(useDarkTheme = false) {
                        val navigation = androidx.navigation.compose.rememberNavController()
                        androidx.compose.runtime.CompositionLocalProvider(com.ismartcoding.plain.ui.navigation.LocalContentSource provides source) {
                            com.ismartcoding.plain.ui.shares.EditSharePage(navigation, "share-ui-fixture")
                        }
                    }
                }
            }
            awaitNode("target share editor") { it.text?.contains("target-share-root/existing.txt") == true }
            click(text(Res.string.forward), "target share forward dialog")
            click(text(Res.string.local_chat), "target device local conversation")
            var container = checkNotNull(awaitNode("one forward recipient") { it.text == "1" }.parent)
            while (nodes(container).none { it.isClickable } && container.parent != null) container = checkNotNull(container.parent)
            performClick(nodes(container).last { it.isClickable }, "send target share")
            val sent = awaitValue("target share send request") {
                synchronized(requests) { requests.firstOrNull { it.query.contains("sendChatItems(") && it.variables.toString().contains("shareId") } }
            }
            assertEquals(kotlinx.serialization.json.JsonPrimitive("share-ui-fixture"), sent.variables["content"]?.jsonObject?.get("share")?.jsonObject?.get("shareId"))
            assertEquals(kotlinx.serialization.json.JsonArray(listOf(kotlinx.serialization.json.JsonPrimitive("peer:local"))), sent.variables["targets"])
            assertEquals(before, GraphqlApi.execute(Query.chatConversations()))
        }
    }

    @Test
    fun realRemoteSharedBrowserDownloadsOnTheCurrentApp() = runBlocking {
        check(instrumentation.targetContext.packageName == "com.ismartcoding.plain.managedtest")
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            val targetId = checkNotNull(InstrumentationRegistry.getArguments().getString("managedPeerId"))
            val peer = checkNotNull(GraphqlApi.execute(Query.peers()).find { it.id == targetId })
            val client = com.ismartcoding.plain.features.chat.peer.ManagedDeviceClient.load(peer)
            val source = com.ismartcoding.plain.rust.graphql.ContentSource.Remote(client)
            val remote = client.api
            val localDownloads = GraphqlApi.execute(Query.downloads())
            val remoteDownloadIds = remote.execute(Query.downloads()).map { it.id }.toSet()
            val marker = "managed-real-share-${UUID.randomUUID()}"
            val directory = source.info.appDir.trimEnd('/') + "/" + marker
            val fileName = "$marker.txt"
            val originalPath = "$directory/$fileName"
            val downloadedPath = com.ismartcoding.plain.platform.media.getDownloadsDirPath().trimEnd('/') + "/PlainApp/" + fileName
            val contents = "Synthetic target-owned shared file $marker"
            var shareId: String? = null
            var messageId: String? = null
            var cachedPath: String? = null
            remote.execute(Mutation.fileWrite(FileWriteAction.CREATE_DIRECTORY, directory, "", false))
            try {
                remote.execute(Mutation.fileWrite(FileWriteAction.WRITE_TEXT, originalPath, contents, false))
                val share = remote.execute(Mutation.createShare(com.ismartcoding.plain.models.ShareInput(marker,"",null,true,listOf(com.ismartcoding.plain.models.SharePath("/$fileName",originalPath,false)))))
                shareId = share.id
                val message = remote.execute(Mutation.sendChatItems(listOf("peer:local"), com.ismartcoding.plain.models.ChatContentInput(share = com.ismartcoding.plain.models.ChatShareInput(share.id)))).single()
                messageId = message.id
                assertNull(GraphqlApi.execute(Query.chatItem(message.id)))
                val card = checkNotNull(message.messageContent?.value as? com.ismartcoding.plain.features.chat.models.MessageShare)
                val entry = source.files.list(card.browserUrl(), false, FileSortBy.NAME_ASC).single { it.name == fileName }
                val path = com.ismartcoding.plain.features.files.FilesClient.copyToDirectory(entry.path, instrumentation.targetContext.cacheDir.absolutePath, fileName)
                cachedPath = path
                assertTrue("Shared preview is cached on the current App", java.io.File(path).exists())
                val cached = GraphqlApi.execute(Query.files(path.substringBeforeLast('/'), "", FileSortBy.NAME_ASC, 0, 1000)).single { it.path == path }
                assertEquals(contents.encodeToByteArray().size.toLong(), cached.size)
                scenario.onActivity { activity ->
                    activity.setContent {
                        com.ismartcoding.plain.ui.theme.AppTheme(useDarkTheme = false) {
                            val navigation = androidx.navigation.compose.rememberNavController()
                            androidx.compose.runtime.CompositionLocalProvider(com.ismartcoding.plain.ui.navigation.LocalContentSource provides source) {
                                com.ismartcoding.plain.ui.shares.browser.SharedFolderPage(
                                    navigation, message.id,
                                    audioQueueVM = androidx.lifecycle.viewmodel.compose.viewModel { AudioQueueViewModel() },
                                )
                            }
                        }
                    }
                }
                awaitNode("real target shared entry") { it.text == fileName }
                click(text(Res.string.download), "download target shared entry")
                click(text(Res.string.download_to_downloads), "save into current App Downloads")
                val completed = awaitValue("current App shared transfer completes") {
                    GraphqlApi.execute(Query.downloads()).find { it.title == fileName && localDownloads.none { old -> old.id == it.id } }?.let { task ->
                        assertFalse("Target shared download failed: ${task.error}; ${task.failures}", task.status in setOf(
                            com.ismartcoding.plain.features.downloads.DownloadStatus.FAILED,
                            com.ismartcoding.plain.features.downloads.DownloadStatus.PARTIAL,
                            com.ismartcoding.plain.features.downloads.DownloadStatus.CANCELED,
                        ))
                        task.takeIf { it.status == com.ismartcoding.plain.features.downloads.DownloadStatus.COMPLETED }
                    }
                }
                assertEquals(contents.encodeToByteArray().size.toLong(), completed.downloadedBytes)
                assertEquals(1, completed.doneFiles)
                assertEquals(contents, java.io.File(downloadedPath).readText())
                assertEquals(remoteDownloadIds, remote.execute(Query.downloads()).map { it.id }.toSet())
                report("remote_shared_browser", "remote_browse_cache_and_current_app_download_bytes_verified")
            } finally {
                GraphqlApi.execute(Query.downloads()).filter { it.title == fileName && localDownloads.none { old -> old.id == it.id } }.forEach { task ->
                    GraphqlApi.execute(Mutation.downloadControl(task.id, com.ismartcoding.plain.features.downloads.DownloadCommand.REMOVE))
                }
                messageId?.let { remote.execute(Mutation.deleteChatItems("ids:${it}")) }
                shareId?.let { remote.execute(Mutation.deleteShare(it)) }
                remote.execute(Mutation.deleteFiles(listOf(directory)))
                cachedPath?.let { check(java.io.File(it).delete()) }
                java.io.File(downloadedPath).delete()
                assertEquals(localDownloads.map { it.id }.toSet(), GraphqlApi.execute(Query.downloads()).map { it.id }.toSet())
            }
        }
    }

    @Test
    fun sharedBrowserShowsAccessAndExpiryAboveBreadcrumbs() = runBlocking {
        for (expiry in listOf(kotlin.time.Instant.parse("2030-04-07T09:15:00Z"), null)) {
            val source = shareFixtureSource(java.util.Collections.synchronizedList(mutableListOf()), expiry = expiry)
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                scenario.onActivity { activity ->
                    activity.setContent {
                        com.ismartcoding.plain.ui.theme.AppTheme(useDarkTheme = false) {
                            androidx.compose.runtime.CompositionLocalProvider(com.ismartcoding.plain.ui.navigation.LocalContentSource provides source) {
                                val scope = androidx.compose.runtime.rememberCoroutineScope()
                                com.ismartcoding.plain.ui.shares.browser.SharedFolderPage(
                                    androidx.navigation.compose.rememberNavController(), "share-card-ui-fixture",
                                    audioQueueVM = androidx.lifecycle.viewmodel.compose.viewModel { AudioQueueViewModel() },
                                    downloads = androidx.compose.runtime.remember { com.ismartcoding.plain.features.downloads.DownloadsClient(source.api, scope) },
                                )
                            }
                        }
                    }
                }
                awaitNode("shared entry") { it.text == "target-card-file.txt" }
                val expiryText = expiry?.let { org.jetbrains.compose.resources.getString(Res.string.share_expires_on, it.formatDateTime()) }
                    ?: text(Res.string.share_expiry_never)
                val expected = text(Res.string.share_read_only) + " · " + expiryText
                val metadata = uiNodes().singleOrNull { it.text == expected }
                assertNotNull("The shared folder must show read-only mode and its expiry", metadata)
                val crumb = uiNodes().filter { it.text == "Target folder" }.maxBy { it.boundsInWindow.top }
                assertTrue("Share details must appear above the breadcrumb", metadata!!.boundsInWindow.bottom <= crumb.boundsInWindow.top)
            }
        }
    }

    @Test
    fun targetConversationShareCardLoadsFromTheOwningDevice() = runBlocking {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            val id = "share-card-ui-fixture"
            val nativeDownloads = GraphqlApi.execute(Query.downloads())
            assertNull(GraphqlApi.execute(Query.chatItem(id)))
            val requests = java.util.Collections.synchronizedList(mutableListOf<com.ismartcoding.plain.rust.graphql.GraphqlOperation>())
            val source = shareFixtureSource(requests)
            scenario.onActivity { activity ->
                activity.setContent {
                    com.ismartcoding.plain.ui.theme.AppTheme(useDarkTheme = false) {
                        val navigation = androidx.navigation.compose.rememberNavController()
                        val downloadsScope = androidx.compose.runtime.rememberCoroutineScope()
                        androidx.compose.runtime.CompositionLocalProvider(com.ismartcoding.plain.ui.navigation.LocalContentSource provides source) {
                            com.ismartcoding.plain.ui.shares.browser.SharedFolderPage(
                                navigation, id,
                                audioQueueVM = androidx.lifecycle.viewmodel.compose.viewModel { AudioQueueViewModel() },
                                downloads = androidx.compose.runtime.remember { com.ismartcoding.plain.features.downloads.DownloadsClient(source.api, downloadsScope) },
                            )
                        }
                    }
                }
            }
            awaitNode("target conversation shared entry") { it.text == "target-card-file.txt" }
            assertTrue(allText().contains("Target folder"))
            val fileCount = org.jetbrains.compose.resources.getPluralString(Res.plurals.x_files, 1, 1)
            assertFalse("The file count must not appear as a toolbar subtitle", allText().contains(fileCount))
            assertTrue(synchronized(requests) { requests.any { it.query.contains("chatItem(") && it.variables["id"] == kotlinx.serialization.json.JsonPrimitive(id) } })
            assertTrue(synchronized(requests) { requests.any { it.query.contains("files(") && it.variables["root"] == kotlinx.serialization.json.JsonPrimitive("https://device.test:8443/s/fixture-shared-link#fixture-link-key") } })
            click(text(Res.string.download), "save shared target entry")
            click(text(Res.string.download_to_downloads), "target Downloads destination")
            val enqueued = awaitValue("target shared download enqueue") {
                synchronized(requests) { requests.firstOrNull { it.query.contains("createDownload(") } }
            }
            val input = JsonHelper.jsonDecodeFromElement<com.ismartcoding.plain.models.DownloadInput>(enqueued.variables.getValue("input"))
            assertNull(input.chat)
            assertEquals(listOf("https://device.test:8443/s/fixture-shared-link/root/target-card-file.txt#fixture-link-key"), checkNotNull(input.resources).urls)
            click("Target shared download", "target download summary")
            click(text(Res.string.cancel), "cancel target download")
            awaitValue("target shared download cancel") {
                synchronized(requests) { requests.firstOrNull { it.query.contains("cancelDownload(") } }
            }
            click(text(Res.string.completed), "finished target downloads")
            click(text(Res.string.cancel), "remove finished target download")
            awaitValue("target shared download remove") {
                synchronized(requests) { requests.firstOrNull { it.query.contains("removeDownload(") } }
            }
            assertEquals(nativeDownloads, GraphqlApi.execute(Query.downloads()))
            assertNull(GraphqlApi.execute(Query.chatItem(id)))
        }
    }

    @Test
    fun remoteForwardRecipientsFollowOnlyTheirTargetUpdates() = runBlocking {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            val requests = java.util.Collections.synchronizedList(mutableListOf<com.ismartcoding.plain.rust.graphql.GraphqlOperation>())
            val targetPeers = java.util.concurrent.atomic.AtomicReference<List<Peer>>(emptyList())
            val updates = kotlinx.coroutines.flow.MutableSharedFlow<com.ismartcoding.plain.rust.graphql.SubscriptionUpdate<com.ismartcoding.plain.rust.graphql.GraphqlResponse>>(replay = 1)
            val opens = java.util.concurrent.atomic.AtomicInteger()
            val closed = java.util.concurrent.atomic.AtomicInteger()
            val visible = androidx.compose.runtime.mutableStateOf(true)
            val source = shareFixtureSource(requests, kotlinx.coroutines.flow.flow {
                opens.incrementAndGet()
                try { updates.collect { emit(it) } }
                finally { closed.incrementAndGet() }
            }, readPeers = { targetPeers.get() })
            scenario.onActivity { activity ->
                activity.setContent {
                    com.ismartcoding.plain.ui.theme.AppTheme(useDarkTheme = false) {
                        androidx.compose.runtime.CompositionLocalProvider(com.ismartcoding.plain.ui.navigation.LocalContentSource provides source) {
                            androidx.compose.foundation.layout.Column {
                                if (visible.value) {
                                    com.ismartcoding.plain.ui.chat.components.chatTargetOptions().forEach { androidx.compose.material3.Text(it.title) }
                                } else androidx.compose.material3.Text("Recipient picker closed")
                            }
                        }
                    }
                }
            }
            awaitNode("local destination") { it.text == text(Res.string.local_chat) }
            awaitValue("initial target recipient read") { synchronized(requests) { requests.firstOrNull { it.query.contains("peers {") } } }
            targetPeers.set(listOf(Peer(
                id = "fixture-recipient", name = "Target recipient", ip = "device.test", port = 8443,
                status = com.ismartcoding.plain.features.nearby.PeerStatus.PAIRED,
                deviceType = com.ismartcoding.plain.platform.system.DeviceType.PHONE,
                createdAt = kotlin.time.Instant.fromEpochMilliseconds(0), updatedAt = kotlin.time.Instant.fromEpochMilliseconds(0),
                publicKey = "recipient-key",
            )))
            updates.emit(com.ismartcoding.plain.rust.graphql.SubscriptionUpdate.Data(com.ismartcoding.plain.rust.graphql.GraphqlResponse(data = JsonHelper.jsonDecode("""{"peersChanged":true}"""))))
            awaitNode("new target recipient after target event") { it.text == "Target recipient" }
            val recipient = targetPeers.get().single()
            targetPeers.set(emptyList())
            updates.emit(com.ismartcoding.plain.rust.graphql.SubscriptionUpdate.Data(com.ismartcoding.plain.rust.graphql.GraphqlResponse(data = JsonHelper.jsonDecode("""{"peersChanged":true}"""))))
            awaitValue("target recipient removed after target event") {
                var visible = true
                instrumentation.runOnMainSync { visible = currentNodes().any { it.text == "Target recipient" } }
                if (!visible) true else null
            }
            assertEquals("Recipient ViewModels share one target subscription", 1, opens.get())
            instrumentation.runOnMainSync { visible.value = false }
            awaitNode("closed recipient picker") { it.text == "Recipient picker closed" }
            awaitValue("recipient target subscription released") { closed.get().takeIf { it == 1 } }
            targetPeers.set(listOf(recipient.copy(name = "Updated target recipient")))
            instrumentation.runOnMainSync { visible.value = true }
            awaitNode("recipient after picker reopens") { it.text == "Updated target recipient" }
            assertEquals(2, opens.get())
        }
    }

    @Test
    fun nativeSharedPreviewUsesItsExistingLoopbackResourceAndLocalCache() = runBlocking {
        check(instrumentation.targetContext.packageName == "com.ismartcoding.plain.managedtest")
        ActivityScenario.launch(MainActivity::class.java).use {
            val root = java.io.File(instrumentation.targetContext.cacheDir, "owned-shared-preview-${UUID.randomUUID()}").apply { mkdirs() }
            val file = java.io.File(root, "preview.txt").apply { writeText("Synthetic shared preview") }
            val image = java.io.File(root, "wide.jpg")
            android.graphics.Bitmap.createBitmap(640, 320, android.graphics.Bitmap.Config.ARGB_8888).let { bitmap ->
                try {
                    bitmap.eraseColor(android.graphics.Color.GREEN)
                    image.outputStream().use { check(bitmap.compress(android.graphics.Bitmap.CompressFormat.JPEG, 90, it)) }
                } finally { bitmap.recycle() }
            }
            var shareId: String? = null
            var cached: java.io.File? = null
            var thumbnail: java.io.File? = null
            try {
                val share = com.ismartcoding.plain.features.shares.SharesClient.createShare(com.ismartcoding.plain.models.ShareInput("Owned preview","",null,true,listOf(file,image).map { com.ismartcoding.plain.models.SharePath("/"+it.name,it.absolutePath,false) }))
                shareId = share.id
                val entries = com.ismartcoding.plain.features.files.FilesClient.list(share.url, false, FileSortBy.NAME_ASC)
                val entry = entries.single { it.name == file.name }
                val path = com.ismartcoding.plain.features.files.FilesClient.copyToDirectory(entry.path, root.absolutePath, file.name)
                val preview = java.io.File(path).canonicalFile
                assertTrue(preview.path.startsWith(instrumentation.targetContext.cacheDir.canonicalPath + "/"))
                cached = preview
                assertEquals(file.readText(), preview.readText())
                val imageEntry = entries.single { it.name == image.name }
                val thumbnailUrl = imageEntry.path.replaceFirst("#", "?action=PREVIEW&size=SM&v=${imageEntry.updatedAt.toEpochMilliseconds()}#")
                val thumbnailPath = com.ismartcoding.plain.features.files.FilesClient.copyToDirectory(thumbnailUrl, root.absolutePath, "thumbnail")
                val thumbnailFile = java.io.File(thumbnailPath).canonicalFile
                assertTrue(thumbnailFile.path.startsWith(instrumentation.targetContext.cacheDir.canonicalPath + "/"))
                thumbnail = thumbnailFile
                val bitmap = checkNotNull(android.graphics.BitmapFactory.decodeFile(thumbnailPath))
                try {
                    assertEquals("Shared thumbnail must preserve the original 2:1 aspect ratio", bitmap.height * 2, bitmap.width)
                    assertTrue(bitmap.width <= 200 && bitmap.height <= 200)
                    report("native_shared_thumbnail", "${bitmap.width}x${bitmap.height}")
                } finally { bitmap.recycle() }
            } finally {
                shareId?.let { com.ismartcoding.plain.features.shares.SharesClient.deleteShare(it) }
                cached?.let { check(it.delete()) }
                thumbnail?.let { check(it.delete()) }
                check(root.deleteRecursively())
            }
        }
    }

    private suspend fun shareFixtureSource(
        requests: MutableList<com.ismartcoding.plain.rust.graphql.GraphqlOperation>,
        updates: kotlinx.coroutines.flow.Flow<com.ismartcoding.plain.rust.graphql.SubscriptionUpdate<com.ismartcoding.plain.rust.graphql.GraphqlResponse>> = kotlinx.coroutines.flow.emptyFlow(),
        readPeers: () -> List<Peer> = { emptyList() },
        failRead: (com.ismartcoding.plain.rust.graphql.GraphqlOperation) -> Boolean = { false },
        capabilities: List<com.ismartcoding.plain.platform.system.Capability> = emptyList(),
        readFeatures: () -> String = { "NOTES|FILES" },
        expiry: kotlin.time.Instant? = null,
        sharePaths: List<SharePath> = listOf(SharePath("/root", "/target-share-root/existing.txt", false)),
    ): com.ismartcoding.plain.rust.graphql.ContentSource.Remote {
        val peer = com.ismartcoding.plain.models.Peer(
            id = "share-ui-fixture-peer", name = "Target fixture", ip = "device.test", port = 8443,
            status = com.ismartcoding.plain.features.nearby.PeerStatus.PAIRED,
            deviceType = com.ismartcoding.plain.platform.system.DeviceType.PHONE,
            createdAt = kotlin.time.Instant.fromEpochMilliseconds(0), updatedAt = kotlin.time.Instant.fromEpochMilliseconds(0),
            publicKey = "fixture-key", token = "fixture-token",

        )
        val card = com.ismartcoding.plain.features.chat.models.MessageShare(
            "fixture-shared-link", "fixture-link-key", com.ismartcoding.plain.features.chat.models.SharePeerInfo("link-peer", "device.test", 8443), "Target folder", expiresAt = expiry,
        )
        val chat = com.ismartcoding.plain.models.ChatItem(
            id = "share-card-ui-fixture", content = com.ismartcoding.plain.models.ChatContent.Share(card.shareId, card.urlToken, card.peerInfo, card.name, card.itemCount, card.totalSize, card.expiresAt),
        )
        val browsed = listOf(com.ismartcoding.plain.models.File(name="target-card-file.txt",path="https://device.test:8443/s/fixture-shared-link/root/target-card-file.txt#fixture-link-key",createdAt=null,updatedAt=kotlin.time.Instant.fromEpochMilliseconds(0),size=8,isDir=false,childCount=0))
        val downloads = java.util.concurrent.atomic.AtomicReference<List<com.ismartcoding.plain.models.Download>>(emptyList())
        val http = com.ismartcoding.plain.rust.graphql.PeerHttpClient(
            peer, peers = { listOf(peer) }, clientId = { "706c6169-b9ef-8b64-b37d-1162ef232835" },
            executeGraphql = { _, operation ->
                requests.add(operation)
                if (failRead(operation)) error("connection_timeout")
                val response = when {
                    operation.query.contains("app {") -> JsonHelper.jsonEncode(com.ismartcoding.plain.rust.graphql.GraphqlResponse(
                        data = JsonHelper.jsonEncodeToElement(ManagedFixtureApp(com.ismartcoding.plain.models.ManagedDeviceInfo(
                            "Target fixture", capabilities, listOf(com.ismartcoding.plain.features.web.AccessFeature.FILES), "/target-share-root", "/target-downloads", "fixture-resource-token", "fixture-certificate",
                        ))).jsonObject,
                    ))
                    operation.query.contains("prefs(keys:") -> JsonHelper.jsonEncode(com.ismartcoding.plain.rust.graphql.GraphqlResponse(
                        data = JsonHelper.jsonEncodeToElement(ManagedFixturePrefs(mapOf("app_home_features" to readFeatures()))).jsonObject,
                    ))
                    operation.query.contains("createNote(") -> {
                        val content = operation.variables.getValue("input").jsonObject.getValue("content").jsonPrimitive.content
                        val note = com.ismartcoding.plain.models.Note(id = "fixture-note", content = content)
                        JsonHelper.jsonEncode(mapOf("data" to mapOf("createNote" to JsonHelper.jsonEncodeToElement(note))))
                    }
                    operation.query.contains("setKeyValue(") -> """{"data":{"setKeyValue":true}}"""
                    operation.query.contains("share(") -> {
                        val share = Share(
                            id = "share-ui-fixture", name = "Target fixture share", password = "", expiresAt = null,
                            readOnly = true, data = sharePaths, url = "https://device.test:8443/s/share-ui-fixture#fixture-share-token",
                        )
                        JsonHelper.jsonEncode(mapOf("data" to mapOf("share" to share)))
                    }
                    operation.query.contains("sendChatItems(") && operation.variables.toString().contains("shareId") -> """{"data":{"sendChatItems":[]}}"""
                    operation.query.contains("peers {") -> JsonHelper.jsonEncode(mapOf("data" to mapOf("peers" to JsonHelper.jsonEncodeToElement(readPeers()))))
                    operation.query.contains("chatChannels") || operation.query.contains("chatConversations") -> """{"data":{"chatChannels":[],"chatConversations":[],"peers":[]}}"""
                    operation.query.contains("chatItem(") -> JsonHelper.jsonEncode(mapOf("data" to mapOf("chatItem" to JsonHelper.jsonEncodeToElement(chat))))
                    operation.query.contains("downloads {") -> JsonHelper.jsonEncode(mapOf("data" to mapOf("downloads" to JsonHelper.jsonEncodeToElement(downloads.get()))))
                    operation.query.contains("keyValue(") -> """{"data":{"keyValue":null}}"""
                    operation.query.contains("createDownload(") -> {
                        val input = JsonHelper.jsonDecodeFromElement<com.ismartcoding.plain.models.DownloadInput>(operation.variables.getValue("input"))
                        val resources = checkNotNull(input.resources)
                        val task = com.ismartcoding.plain.models.Download(
                            "fixture-download", "Target shared download", com.ismartcoding.plain.models.ResourceDownloadSource(resources.urls), resources.targetDir, resources.zipName,
                            com.ismartcoding.plain.features.downloads.DownloadStatus.DOWNLOADING, 4, 8, 4, 1, 0, "target-card-file.txt", "", emptyList(),
                        )
                        downloads.set(listOf(task))
                        JsonHelper.jsonEncode(mapOf("data" to mapOf("createDownload" to JsonHelper.jsonEncodeToElement(task))))
                    }
                    operation.query.contains("cancelDownload(") -> {
                        downloads.updateAndGet { current -> current.map { it.copy(status = com.ismartcoding.plain.features.downloads.DownloadStatus.CANCELED) } }
                        """{"data":{"cancelDownload":true}}"""
                    }
                    operation.query.contains("removeDownload(") -> {
                        downloads.set(emptyList())
                        """{"data":{"removeDownload":true}}"""
                    }
                    operation.query.contains("volumes {") -> """{"data":{"volumes":[{"name":"Target storage","path":"/target-public"},{"name":"Target secondary","path":"/target-secondary"}]}}"""
                    operation.query.contains("files(") -> when (operation.variables["root"]) {
                        kotlinx.serialization.json.JsonPrimitive(card.browserUrl()) -> JsonHelper.jsonEncode(mapOf("data" to mapOf("files" to JsonHelper.jsonEncodeToElement(browsed))))
                        kotlinx.serialization.json.JsonPrimitive("/target-share-root") -> """{"data":{"files":[{"name":"target-only-share-item.txt","path":"/target-share-root/target-only-share-item.txt","createdAt":null,"updatedAt":"2026-01-01T00:00:00Z","size":8,"isDir":false,"childCount":0}]}}"""
                        kotlinx.serialization.json.JsonPrimitive("/target-public") -> """{"data":{"files":[{"name":"target-public-file.txt","path":"/target-public/target-public-file.txt","createdAt":null,"updatedAt":"2026-01-01T00:00:00Z","size":8,"isDir":false,"childCount":0},{"name":"target-folder","path":"/target-public/target-folder","createdAt":null,"updatedAt":"2026-01-01T00:00:00Z","size":0,"isDir":true,"childCount":0}]}}"""
                        kotlinx.serialization.json.JsonPrimitive("/target-secondary") -> """{"data":{"files":[{"name":"target-secondary-file.txt","path":"/target-secondary/target-secondary-file.txt","createdAt":null,"updatedAt":"2026-01-01T00:00:00Z","size":8,"isDir":false,"childCount":0}]}}"""
                        kotlinx.serialization.json.JsonPrimitive("/target-public/target-folder") -> """{"data":{"files":[]}}"""
                        else -> error("Unexpected target fixture directory")
                    }
                    else -> error("Unexpected share fixture operation")
                }
                JsonHelper.jsonDecode(response)
            },
        )
        return com.ismartcoding.plain.rust.graphql.ContentSource.Remote(com.ismartcoding.plain.features.chat.peer.ManagedDeviceClient.load(peer, http, updates = { updates }))
    }

    @Test
    fun alertOwnsOnlyItsInternalPaddingAcrossVariants() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            val variants = InstrumentationRegistry.getArguments().getString("alertVariant")?.toInt()?.let { listOf(it) } ?: (0..7).toList()
            for (variant in variants) {
                val marker = "Alert variant $variant"
                scenario.onActivity { activity ->
                    activity.setContent {
                        com.ismartcoding.plain.ui.theme.AppTheme(useDarkTheme = variant == 3) {
                            val density = androidx.compose.ui.platform.LocalDensity.current
                            androidx.compose.runtime.CompositionLocalProvider(
                                androidx.compose.ui.platform.LocalDensity provides androidx.compose.ui.unit.Density(density.density, if (variant == 5) 1.8f else 1f),
                                androidx.compose.ui.platform.LocalLayoutDirection provides if (variant == 4) androidx.compose.ui.unit.LayoutDirection.Rtl else androidx.compose.ui.unit.LayoutDirection.Ltr,
                            ) {
                                com.ismartcoding.plain.ui.base.PScaffold { insets ->
                                    androidx.compose.foundation.layout.Column(Modifier.fillMaxWidth().padding(insets).padding(16.dp)) {
                                        com.ismartcoding.plain.ui.base.PAlert(
                                            description = if (variant == 1 || variant == 5) "$marker " + "Long description that wraps across lines. ".repeat(5) else marker,
                                            type = com.ismartcoding.plain.ui.base.AlertType.entries[variant % 3],
                                            modifier = Modifier.testTag("alert-padding"),
                                            trailing = if (variant == 2) ({ androidx.compose.material3.Text("Status") }) else null,
                                            content = if (variant == 3) ({ androidx.compose.material3.Text("Expanded details") }) else if (variant == 6) ({}) else null,
                                            actions = if (variant == 2) ({ com.ismartcoding.plain.ui.base.PTextButton(text = "Action", onClick = {}) }) else if (variant == 7) ({}) else null,
                                        )
                                        androidx.compose.material3.Text("After $variant")
                                    }
                                }
                            }
                        }
                    }
                }
                val description = awaitNode("alert description $variant") { it.text?.startsWith(marker) == true }
                val alert = awaitNode("alert root $variant") { it.semantic.config.getOrNull(SemanticsProperties.TestTag) == "alert-padding" }
                val after = awaitNode("next element $variant") { it.text == "After $variant" }
                val density = instrumentation.targetContext.resources.displayMetrics.density
                val textStart = if (variant == 4) alert.boundsInWindow.right - description.boundsInWindow.right else description.boundsInWindow.left - alert.boundsInWindow.left
                assertEquals(40f * density, textStart, 1f)
                assertEquals(16f * density, description.boundsInWindow.top - alert.boundsInWindow.top, 1f)
                assertEquals(alert.boundsInWindow.bottom, after.boundsInWindow.top, 1f)
                if (variant in 6..7) assertEquals(56f * density, alert.boundsInWindow.height, 1f)
                captureNavigation("alert-variant-$variant")
            }
        }
    }

    @Test
    fun remoteServerFailureUsesFriendlyMessage() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                activity.setContent {
                    com.ismartcoding.plain.ui.theme.AppTheme(useDarkTheme = false) {
                        com.ismartcoding.plain.ui.tools.ManagedError(com.ismartcoding.plain.rust.graphql.GraphqlHttpException(500))
                    }
                }
            }
            awaitNode("friendly remote server error") { it.text == text(Res.string.feed_err_server) || it.text == "HTTP 500" }
            assertFalse(allText().contains("HTTP 500"))
            awaitNode("server error description") { it.text == text(Res.string.feed_err_server) }
        }
    }



    @Test
    fun localRootStartsWithChatAndKeepsSettingsLastWithTheLocalDeviceName() = runBlocking {
        instrumentation.runOnMainSync {
            Prefs.onboardingCompleted.value = true
            MainViewModel.selectDevice(null)
            MainViewModel.currentRootTab.intValue = 1
        }
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            awaitNode("Chat tab") { it.contentDescription == text(Res.string.chat) }
            assertSettingsTabIsLast()
            click(text(Res.string.select_a_device), "open nearby devices")
            awaitNode("nearby devices page") { it.text == text(Res.string.nearby_devices) }
            awaitNode("this device row") { it.text == text(Res.string.this_device) }
            awaitNode("current device indicator") { it.contentDescription == text(Res.string.nearby_current_device) }
            val deviceName = Prefs.deviceName.value.ifEmpty { com.ismartcoding.plain.platform.system.getDeviceName() }
            awaitNode("local device") { it.text == deviceName }
            assertFalse(uiNodes().any { it.overlay && it.text == text(Res.string.select_a_device) })
            click(text(Res.string.back), "return from nearby devices")
            awaitMainWindowFocus(scenario)
            assertEquals(1, MainViewModel.currentRootTab.intValue)
            click(text(Res.string.tools), "local tools tab")
            click(text(Res.string.more), "local tools actions")
            click(text(Res.string.customize_features), "local customization remains available")
            awaitNode("local customization page") { it.text == text(Res.string.customize_features) }
            awaitMainWindowFocus(scenario)
            click(text(Res.string.back), "return from local customization")
            click(text(Res.string.settings), "settings tab")
            awaitNode("Remote Access service") { it.text == text(Res.string.home_remote_access) }
            assertEquals(0, MainViewModel.currentRootTab.intValue)
            assertLocalDeviceNameInSettings()
            click(text(Res.string.settings), "app settings", firstMatch = true)
            awaitNode("application settings") { it.text == text(Res.string.dark_theme) }
            click(text(Res.string.back), "return from app settings")
            awaitNode("Remote Access service after return") { it.text == text(Res.string.home_remote_access) }
            click(text(Res.string.chat), "chat tab")
            awaitNode("device selector after returning to Chat") { it.contentDescription == text(Res.string.select_a_device) }
            assertEquals(1, MainViewModel.currentRootTab.intValue)
        }
    }

    @Test
    fun settingsStaysLastAndLocalWhenTheSelectedRemoteDeviceIsUnavailable() = runBlocking {
        val remote = DeviceIdentity("unavailable-settings-${UUID.randomUUID()}", "fixture-key")
        val onboardingCompleted = Prefs.onboardingCompleted.value
        instrumentation.runOnMainSync { Prefs.onboardingCompleted.value = true }
        try {
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                scenario.onActivity { MainViewModel.selectDevice(remote) }
                awaitNode("unavailable remote Chat") { it.text == text(Res.string.managed_authorization_changed) }
                assertSettingsTabIsLast()

                click(text(Res.string.settings), "settings tab on the remote device")
                awaitNode("local Remote Access service") { it.text == text(Res.string.home_remote_access) }
                assertLocalDeviceNameInSettings()
                assertEquals(remote, MainViewModel.selectedDevice.value)

                click(text(Res.string.chat), "return to remote Chat")
                awaitNode("same unavailable remote Chat") { it.text == text(Res.string.managed_authorization_changed) }
                assertEquals(remote, MainViewModel.selectedDevice.value)
            }
        } finally {
            instrumentation.runOnMainSync {
                MainViewModel.selectDevice(null)
                Prefs.onboardingCompleted.value = onboardingCompleted
            }
        }
    }

    @Test
    fun settingsStaysLastAndLocalWhileConnectedToARemoteDevice() = runBlocking {
        val peerId = checkNotNull(InstrumentationRegistry.getArguments().getString("managedPeerId"))
        val onboardingCompleted = Prefs.onboardingCompleted.value
        instrumentation.runOnMainSync { Prefs.onboardingCompleted.value = true }
        try {
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                val peer = GraphqlApi.execute(Query.peers()).single { it.id == peerId }
                val remoteName = GraphqlApi.forPeer(peer).execute(identityRequest).deviceName
                val remote = DeviceIdentity(peer.id, peer.publicKey)
                scenario.onActivity { MainViewModel.selectDevice(remote) }
                awaitNode("connected remote device name") { it.text == remoteName }
                awaitNode("connected remote Chat") { it.contentDescription == text(Res.string.folders) }
                assertSettingsTabIsLast()

                click(text(Res.string.settings), "settings tab on the connected remote device")
                awaitNode("local Remote Access service") { it.text == text(Res.string.home_remote_access) }
                assertLocalDeviceNameInSettings()

                click(text(Res.string.chat), "return to remote Chat")
                awaitNode("same connected remote device name") { it.text == remoteName }
                assertEquals(remote, MainViewModel.selectedDevice.value)
            }
        } finally {
            instrumentation.runOnMainSync {
                MainViewModel.selectDevice(null)
                Prefs.onboardingCompleted.value = onboardingCompleted
            }
        }
    }

    @Test
    fun settingsNameAndPenShareTheLocalRenameActionWhileARemoteDeviceIsSelected() = runBlocking {
        val remote = DeviceIdentity("unavailable-rename-${UUID.randomUUID()}", "fixture-key")
        val onboardingCompleted = Prefs.onboardingCompleted.value
        val originalName = Prefs.deviceName.value
        val displayedName = originalName.ifEmpty { com.ismartcoding.plain.platform.system.getDeviceName() }
        val newName = "Rename fixture ${UUID.randomUUID().toString().take(8)}"
        var saveAttempted = false
        instrumentation.runOnMainSync { Prefs.onboardingCompleted.value = true }
        try {
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                scenario.onActivity { MainViewModel.selectDevice(remote) }
                awaitNode("unavailable remote Chat") { it.text == text(Res.string.managed_authorization_changed) }
                click(text(Res.string.settings), "local Settings tab")
                val title = assertLocalDeviceNameInSettings()
                val pen = awaitNode("rename icon beside the local device name") { it.contentDescription == text(Res.string.rename) }
                val iconSize = 16 * instrumentation.targetContext.resources.displayMetrics.density
                assertEquals(iconSize, pen.boundsInWindow.width, 1f)
                assertEquals(iconSize, pen.boundsInWindow.height, 1f)
                assertEquals(title.screenCenter.y, pen.screenCenter.y, 1f)
                assertTrue(pen.screenCenter.x > title.screenCenter.x)
                val titleAction = generateSequence(title) { it.parent }.firstOrNull { it.isClickable }
                val penAction = generateSequence(pen) { it.parent }.firstOrNull { it.isClickable }
                assertNotNull("The device name must open the rename dialog", titleAction)
                assertEquals(titleAction?.semantic?.id, penAction?.semantic?.id)

                touch(pen.screenCenter.x, pen.screenCenter.y)
                awaitNode("device name dialog from the pen") { it.overlay && it.text == text(Res.string.device_name) }
                click(text(Res.string.cancel), "dismiss the device name dialog")
                awaitMainWindowFocus(scenario)

                touch(title.screenCenter.x, title.screenCenter.y)
                awaitNode("device name dialog from the title") { it.overlay && it.text == text(Res.string.device_name) }
                val field = awaitNode("prefilled local device name") { it.overlay && it.isEditable && it.text == displayedName }
                assertTrue(field.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, Bundle().apply {
                    putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, newName)
                }))
                saveAttempted = true
                click(text(Res.string.save), "save the local device name")
                awaitNode("updated local device name in Settings") { !it.overlay && it.text == newName }
                assertEquals(newName, GraphqlApi.execute(identityRequest).deviceName)
                assertEquals(remote, MainViewModel.selectedDevice.value)
            }
        } finally {
            try {
                if (saveAttempted) {
                    assertTrue(GraphqlApi.execute(Mutation.updateDeviceName(originalName)))
                    awaitValue("restored local device name") { true.takeIf { Prefs.deviceName.value == originalName } }
                }
            } finally {
                instrumentation.runOnMainSync {
                    MainViewModel.selectDevice(null)
                    Prefs.onboardingCompleted.value = onboardingCompleted
                }
            }
        }
    }

    private fun assertSettingsTabIsLast() {
        val searchTab = awaitNode("search tab") { it.contentDescription == text(Res.string.search) }
        val settingsTab = awaitNode("settings tab") { it.contentDescription == text(Res.string.settings) }
        assertEquals(searchTab.screenCenter.y, settingsTab.screenCenter.y, 1f)
        assertTrue(settingsTab.screenCenter.x > searchTab.screenCenter.x)
    }

    private fun assertLocalDeviceNameInSettings(): UiNode {
        val deviceName = Prefs.deviceName.value.ifEmpty { com.ismartcoding.plain.platform.system.getDeviceName() }
        val title = awaitNode("local device name in Settings") { it.text == deviceName }
        assertFalse(uiNodes().any { it.isVisible && it.contentDescription == text(Res.string.select_a_device) })
        return title
    }



    @Test
    fun sharedToolsPageRefreshesPreferencesAndWritesDraftOnlyToTheSelectedDevice() = runBlocking<Unit> {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            val localBefore = GraphqlApi.execute(Query.keyValue("quick_note_draft", ""))
            val requests = java.util.Collections.synchronizedList(mutableListOf<com.ismartcoding.plain.rust.graphql.GraphqlOperation>())
            val features = java.util.concurrent.atomic.AtomicReference("NOTES|FILES")
            val failRefresh = java.util.concurrent.atomic.AtomicBoolean(false)
            val source = shareFixtureSource(requests, readFeatures = { features.get() }, failRead = { failRefresh.get() && "prefs(keys:" in it.query })
            scenario.onActivity { activity ->
                activity.setContent {
                    com.ismartcoding.plain.ui.theme.AppTheme(useDarkTheme = false) {
                        val nav = androidx.navigation.compose.rememberNavController()
                        androidx.compose.runtime.CompositionLocalProvider(com.ismartcoding.plain.ui.navigation.LocalContentSource provides source) {
                            com.ismartcoding.plain.ui.tools.ToolsPage(nav, onTabSelected = {})
                        }
                    }
                }
            }
            awaitNode("selected device notes tool") { it.text == text(Res.string.notes) }
            awaitNode("selected device files tool") { it.text == text(Res.string.files) }
            assertFalse(allText().contains(text(Res.string.sound_meter)))
            assertTrue(uiNodes().none { it.contentDescription == text(Res.string.add) })
            val draft = "Selected device quick draft"
            val field = awaitNode("selected device quick note") { it.isEditable }
            assertTrue(field.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, Bundle().apply {
                putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, draft)
            }))
            awaitValue("selected device draft save") {
                synchronized(requests) {
                    requests.firstOrNull { "setKeyValue(" in it.query && it.variables["value"]?.jsonPrimitive?.content == draft }
                }
            }
            assertEquals(localBefore, GraphqlApi.execute(Query.keyValue("quick_note_draft", "")))
            features.set("FILES")
            pullToolsDown()
            awaitValue("refreshed selected-device tools") {
                if (uiNodes().none { it.isVisible && it.text == text(Res.string.notes) }) true else null
            }
            awaitNode("files after refresh") { it.text == text(Res.string.files) }
            awaitToolsRefreshFinished()
            features.set("NOTES|FILES")
            failRefresh.set(true)
            pullToolsDown()
            awaitValue("failed refresh reached the selected device") {
                if (synchronized(requests) { requests.count { "prefs(keys:" in it.query } } == 3) true else null
            }
            awaitNode("failed tools refresh indicator") { it.text == text(com.ismartcoding.plain.ui.resources.Res.string.srl_header_failed) }
            awaitToolsRefreshFinished()
            assertTrue(uiNodes().none { it.isVisible && it.text == text(Res.string.notes) })
            awaitNode("tools preserved after failed refresh") { it.text == text(Res.string.files) }
            failRefresh.set(false)
            pullToolsDown()
            awaitNode("notes restored after refresh recovery") { it.text == text(Res.string.notes) }
            assertEquals(draft, awaitNode("draft preserved across refresh") { it.isEditable }.text)
            assertEquals(4, synchronized(requests) { requests.count { "prefs(keys:" in it.query } })
            assertTrue(synchronized(requests) { requests.none { "setPref(" in it.query } })
            assertEquals(localBefore, GraphqlApi.execute(Query.keyValue("quick_note_draft", "")))
            captureNavigation("selected-tools")
        }
    }

    @Test
    fun quickNoteSavesALineBreakWithoutOtherText() = runBlocking<Unit> {
        val requests = java.util.Collections.synchronizedList(mutableListOf<com.ismartcoding.plain.rust.graphql.GraphqlOperation>())
        val source = shareFixtureSource(requests)
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                activity.setContent {
                    AppTheme(useDarkTheme = false) {
                        CompositionLocalProvider(LocalContentSource provides source) {
                            com.ismartcoding.plain.ui.notes.components.QuickNoteCard(
                                onOpenNote = {}, onEmptyExpand = {}, onEditorFocused = {}, onEditorPositioned = {},
                            )
                        }
                    }
                }
            }
            fun enter(value: String) {
                val field = awaitNode("quick note input") { it.isEditable }
                assertTrue(field.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, Bundle().apply {
                    putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, value)
                }))
                awaitNode("updated draft") { it.isEditable && it.text == value }
            }
            val save = text(Res.string.save)
            enter("\n")
            awaitNode("save a line break") { it.contentDescription == save }
            enter(" ")
            assertFalse(uiNodes().any { it.isVisible && it.contentDescription == save })
            enter("\n")
            click(save, "save a line break")
            val operation = awaitValue("create note") {
                synchronized(requests) { requests.singleOrNull { "createNote(" in it.query } }
            }
            assertEquals("\n", operation.variables.getValue("input").jsonObject.getValue("content").jsonPrimitive.content)
            awaitNode("cleared draft") { it.isEditable && it.text.isNullOrEmpty() }
        }
    }

    @Test
    fun quickNoteUndoTrashesTheNoteOnTheSelectedDevice() = runBlocking {
        ActivityScenario.launch(MainActivity::class.java).use {
            val name = checkNotNull(InstrumentationRegistry.getArguments().getString("managedPeerName"))
            val peer = GraphqlApi.execute(Query.peers()).single { it.name == name && it.isPaired() }
            val remote = com.ismartcoding.plain.features.chat.peer.ManagedDeviceClient.load(peer)
            val originalDraft = remote.notes.readDraft()
            check(originalDraft.isEmpty()) { "Selected device already has a quick-note draft" }
            val marker = "routing-quick-note-${UUID.randomUUID()}"
            val query = "text:$marker"
            try {
                instrumentation.runOnMainSync {
                    MainViewModel.selectDevice(com.ismartcoding.plain.ui.app.DeviceIdentity(peer.id, peer.publicKey))
                }
                click(text(Res.string.tools), "selected device tools")
                val field = awaitNode("quick-note draft") { it.isEditable }
                touch(field.screenCenter.x, field.screenCenter.y)
                instrumentation.sendStringSync(marker)
                awaitNode("typed quick note") { it.isEditable && it.text == marker }
                click(text(Res.string.save), "save the remote quick note")
                click(text(Res.string.undo), "undo the remote quick note")
                val trashed = awaitValue("owned note in remote trash", timeoutMillis = 12_000) {
                    remote.notes.search("$query trash:true", 10, 0).singleOrNull { it.content == marker }
                }
                assertNotNull(trashed.deletedAt)
                assertTrue(remote.notes.search("$query trash:false", 10, 0).isEmpty())
                assertTrue(GraphqlApi.execute(Query.notes(query, 10, 0)).isEmpty())
                assertEquals(marker, awaitNode("restored quick-note draft") { it.isEditable }.text)
                report("quick_note_undo", "remote_note_trashed_and_draft_restored")
            } finally {
                uiNodes().firstOrNull { it.isEditable && it.text == marker }
                    ?.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, Bundle().apply {
                        putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, originalDraft)
                    })
                remote.notes.writeDraft(originalDraft)
                for (trash in listOf(false, true)) {
                    remote.notes.search("$query trash:$trash", 10, 0).filter { it.content == marker }.forEach { note ->
                        if (!trash) remote.notes.trashAsync(setOf(note.id))
                        remote.api.execute(Mutation.deleteNotes("ids:=${note.id}"))
                    }
                }
            }
        }
    }

    @Test
    fun batchShareUsesTheSelectedDevicesImages() = runBlocking { shareSelectedMedia(DataType.IMAGE, "png") }

    @Test
    fun batchShareUsesTheSelectedDevicesVideos() = runBlocking { shareSelectedMedia(DataType.VIDEO, "mp4") }

    private suspend fun shareSelectedMedia(type: DataType, extension: String) {
        val args = InstrumentationRegistry.getArguments()
        val name = checkNotNull(args.getString("managedPeerName"))
        val root = checkNotNull(args.getString("managedFixtureRoot"))
        val context = instrumentation.targetContext
        val fixtures = java.io.File(context.cacheDir, checkNotNull(args.getString("managedMediaFixtures")))
        val fixtureBytes = listOf("red", "blue").associateWith { java.io.File(fixtures, "$it.$extension").readBytes() }
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            val peer = GraphqlApi.execute(Query.peers()).single { it.name == name && it.isPaired() }
            val source = ContentSource.Remote(ManagedDeviceClient.load(peer))
            val marker = "routing-media-${UUID.randomUUID()}"
            val directory = "${root.trimEnd('/')}/$marker"
            source.files.createDirectory(directory)
            val downloads = java.io.File(context.cacheDir, "resource_downloads")
            val previousDownloads = downloads.list()?.toSet().orEmpty()
            val chooser = java.util.concurrent.atomic.AtomicReference<android.content.Intent>()
            val monitor = object : android.app.Instrumentation.ActivityMonitor() {
                override fun onStartActivity(intent: android.content.Intent): android.app.Instrumentation.ActivityResult? {
                    if (intent.action == android.content.Intent.ACTION_CHOOSER) chooser.set(intent)
                    return null
                }
            }
            instrumentation.addMonitor(monitor)
            try {
                fixtureBytes.forEach { (color, bytes) ->
                    assertTrue(source.files.writeChunks("$directory/$marker-$color.$extension", listOf(bytes).iterator()))
                }
                val rows = awaitValue("two indexed remote $extension fixtures") {
                    source.catalog.rows(type, "text:$marker", 4, 0,
                        com.ismartcoding.plain.models.mediaSortBy(type, "UPDATED_AT_DESC")).takeIf { it.size == 2 }
                }
                scenario.onActivity { activity ->
                    activity.setContent {
                        com.ismartcoding.plain.ui.theme.AppTheme(useDarkTheme = false) {
                            val tags = androidx.compose.runtime.remember { com.ismartcoding.plain.ui.tags.TagsViewModel(source.tags) }
                            val selection = com.ismartcoding.plain.ui.base.dragselect.rememberDragSelectState(initialSelection = rows.map { it.id })
                            if (type == DataType.IMAGE) {
                                val model = androidx.compose.runtime.remember { com.ismartcoding.plain.ui.images.ImagesViewModel(source) }
                                com.ismartcoding.plain.ui.components.MediaFilesSelectModeBottomActions(model, tags, emptyList(), selection, { emptyList() }, false)
                            } else {
                                val model = androidx.compose.runtime.remember { com.ismartcoding.plain.ui.videos.VideosViewModel(source) }
                                com.ismartcoding.plain.ui.components.MediaFilesSelectModeBottomActions(model, tags, emptyList(), selection, { emptyList() }, false)
                            }
                        }
                    }
                }
                click(text(Res.string.share), "share both remote $extension fixtures")
                val intent = awaitValue("system share intent for $extension", timeoutMillis = 15_000) { chooser.get() }
                val payload = checkNotNull(androidx.core.content.IntentCompat.getParcelableExtra(
                    intent, android.content.Intent.EXTRA_INTENT, android.content.Intent::class.java,
                ))
                assertEquals(android.content.Intent.ACTION_SEND_MULTIPLE, payload.action)
                val streams = checkNotNull(androidx.core.content.IntentCompat.getParcelableArrayListExtra(
                    payload, android.content.Intent.EXTRA_STREAM, android.net.Uri::class.java,
                ))
                val shared = streams.map { uri -> checkNotNull(context.contentResolver.openInputStream(uri)).use { it.readBytes() } }
                assertEquals(2, shared.size)
                assertTrue(fixtureBytes.values.all { bytes -> shared.count { it.contentEquals(bytes) } == 1 })
                report("batch_share_$extension", "system_chooser_received_both_verified_originals")
            } finally {
                instrumentation.removeMonitor(monitor)
                downloads.listFiles().orEmpty().filter { it.name !in previousDownloads && it.extension == extension }.forEach { file ->
                    val bytes = file.readBytes()
                    if (fixtureBytes.values.any { it.contentEquals(bytes) }) check(file.delete())
                }
                check(source.files.delete(directory))
            }
        }
    }

    @Test
    fun audioHomeRequeriesTheSelectedDeviceAfterRemoteIndexChanges() = runBlocking {
        val args = InstrumentationRegistry.getArguments()
        val name = checkNotNull(args.getString("managedPeerName"))
        val root = checkNotNull(args.getString("managedFixtureRoot"))
        val fixtureDirectory = java.io.File(instrumentation.targetContext.cacheDir, checkNotNull(args.getString("managedMediaFixtures")))
        ActivityScenario.launch(MainActivity::class.java).use {
            val peer = GraphqlApi.execute(Query.peers()).single { it.name == name && it.isPaired() }
            val source = com.ismartcoding.plain.rust.graphql.ContentSource.Remote(
                com.ismartcoding.plain.features.chat.peer.ManagedDeviceClient.load(peer),
            )
            val marker = "routing-audio-${UUID.randomUUID()}"
            val directory = "${root.trimEnd('/')}/$marker"
            val audioPath = "$directory/$marker.mp3"
            source.files.createDirectory(directory)
            fun overviewReads(): Int {
                val process = ProcessBuilder("logcat", "-d", "--pid=${android.os.Process.myPid()}", "-v", "brief", "PlainApp:D", "RoutingTest:I", "*:S").start()
                val log = process.inputStream.bufferedReader().use { it.readText() }
                check(process.waitFor() == 0)
                return log.substringAfter(marker, "").lineSequence().zipWithNext().count { (header, fields) ->
                    "GraphQL transport=native-peer" in header && "result=success" in header && "audioArtists {" in fields
                }
            }
            try {
                instrumentation.runOnMainSync {
                    MainViewModel.selectDevice(com.ismartcoding.plain.ui.app.DeviceIdentity(peer.id, peer.publicKey))
                }
                click(text(Res.string.tools), "selected device tools")
                android.util.Log.i("RoutingTest", marker)
                click(text(Res.string.audios), "selected device audio")
                var reads = 0
                var lastRead = android.os.SystemClock.elapsedRealtime()
                val before = awaitValue("stable initial remote audio overview") {
                    val current = overviewReads()
                    if (current != reads) {
                        reads = current
                        lastRead = android.os.SystemClock.elapsedRealtime()
                    }
                    reads.takeIf { it > 0 && android.os.SystemClock.elapsedRealtime() - lastRead >= 1500 }
                }
                val bytes = java.io.File(fixtureDirectory, "tone.mp3").readBytes()
                assertTrue(source.files.writeChunks(audioPath, listOf(bytes).iterator()))
                awaitValue("owned audio indexed by the selected device") {
                    source.catalog.rows(DataType.AUDIO, "text:\"Plain routing fixture tone\"", 10, 0,
                        com.ismartcoding.plain.models.mediaSortBy(DataType.AUDIO, "UPDATED_AT_DESC"))
                        .filterIsInstance<com.ismartcoding.plain.models.Audio>().singleOrNull { it.path == audioPath }
                }
                awaitValue("updated audio overview requested from the selected device", timeoutMillis = 15_000) {
                    overviewReads().takeIf { it > before }
                }
                report("remote_audio_updates", "live_push_reloaded_the_remote_overview")
            } finally {
                check(source.files.delete(directory))
            }
        }
    }

    private suspend fun awaitToolsRefreshFinished() {
        val finished = text(com.ismartcoding.plain.ui.resources.Res.string.srl_header_finish)
        val refreshing = text(com.ismartcoding.plain.ui.resources.Res.string.srl_header_refreshing)
        val failed = text(com.ismartcoding.plain.ui.resources.Res.string.srl_header_failed)
        awaitValue("tools refresh indicator retracted") {
            if (uiNodes().none { it.isVisible && (it.text == finished || it.text == refreshing || it.text == failed) }) true else null
        }
    }

    private fun pullToolsDown() {
        val display = instrumentation.targetContext.resources.displayMetrics
        val x = display.widthPixels * 0.5f
        val start = display.heightPixels * 0.45f
        val distance = display.heightPixels * 0.3f
        val down = android.os.SystemClock.uptimeMillis()
        for (step in 0..24) {
            val action = when (step) {
                0 -> android.view.MotionEvent.ACTION_DOWN
                24 -> android.view.MotionEvent.ACTION_UP
                else -> android.view.MotionEvent.ACTION_MOVE
            }
            val event = android.view.MotionEvent.obtain(down, android.os.SystemClock.uptimeMillis(), action, x, start + distance * step / 24, 0)
            assertTrue(instrumentation.uiAutomation.injectInputEvent(event, true))
            event.recycle()
            android.os.SystemClock.sleep(16)
        }
        instrumentation.waitForIdleSync()
    }

    private fun captureNavigation(name: String) {
        val image = instrumentation.uiAutomation.takeScreenshot()
        java.io.File(instrumentation.targetContext.cacheDir, "navigation-$name.png").outputStream().use {
            image.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it)
        }
        image.recycle()
    }

    @Test
    fun chatListShowsTheFullControlBadgeOnlyForManagedPeers() {
        val pairedAt = kotlin.time.Instant.fromEpochMilliseconds(0)
        val managed = Peer(
            id = "fixture-managed", name = "Managed fixture", ip = "device.test",
            status = com.ismartcoding.plain.features.nearby.PeerStatus.PAIRED,
            port = null, deviceType = com.ismartcoding.plain.platform.system.DeviceType.PHONE,
            createdAt = pairedAt, updatedAt = pairedAt, managed = true,
        )
        val chatOnly = managed.copy(id = "fixture-chat", name = "Chat-only fixture", managed = false, online = true)
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                val peers = PeerViewModel(readPeers = { listOf(managed, chatOnly) }, readLatestChats = { emptyMap() }, sourceChanges = emptyFlow())
                val channels = ChannelViewModel(readChannels = { emptyList() }, sourceChanges = emptyFlow())
                activity.setContent {
                    AppTheme(useDarkTheme = false) {
                        ChatListPage(rememberNavController(), peers, channels)
                    }
                }
            }
            awaitNode("chat-only peer") { it.text == chatOnly.name }
            val badgeLabel = text(Res.string.pair_full_control)
            val badge = awaitNode("full control badge") { it.contentDescription == badgeLabel }
            assertEquals(1, uiNodes().count { it.isVisible && it.contentDescription == badgeLabel })
            assertTrue(generateSequence(badge.parent) { it.parent }.any { row ->
                row.isClickable && nodes(row).any { it.text == managed.name }
            })
        }
    }

    @Test
    fun longChatPreviewUsesOneEllipsizedLine() {
        val message = "managed-chat-2bf41508-8317-426e-9d7c-b3c4fe7c8f0f ".repeat(4)
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                activity.setContent {
                    com.ismartcoding.plain.ui.theme.AppTheme(useDarkTheme = false) {
                        Box(Modifier.width(320.dp)) {
                            com.ismartcoding.plain.ui.chat.components.PeerListItem(
                                title = "Device", desc = message,
                                icon = com.ismartcoding.plain.ui.resources.Res.drawable.smartphone,
                            )
                        }
                    }
                }
            }
            val subtitle = awaitNode("long device chat preview") { it.text == message }
            instrumentation.runOnMainSync {
                val layouts = mutableListOf<androidx.compose.ui.text.TextLayoutResult>()
                assertTrue(subtitle.semantic.config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action?.invoke(layouts) == true)
                assertEquals(1, layouts.single().lineCount)
                assertTrue(layouts.single().isLineEllipsized(0))
            }
            report("chat_preview_result", "one_line_ellipsis_verified")
        }
    }

    @Test
    fun mediaSearchReusesSubmittedKeywordsAfterReopeningThePage() = runBlocking {
        val pages = listOf(Res.string.images, Res.string.videos, Res.string.audios, Res.string.docs).map { text(it) }
        val search = text(Res.string.search)
        val back = text(Res.string.back)
        ActivityScenario.launch(MainActivity::class.java).use {
            click(text(Res.string.tools), "open tools")
            for (page in pages) {
                val keyword = "media-${UUID.randomUUID().toString().take(8)}"
                val draft = "draft-${UUID.randomUUID().toString().take(8)}"
                click(page, "open $page")
                click(search, "open search from $page")
                awaitNode("$page search back button") { it.contentDescription == back }
                assertTrue("$page search should hide the category tabs", pages.none { it in allText() })

                typeSearchKeyword(draft)
                click(text(Res.string.clear_search_term), "clear unsubmitted draft")
                submitSearchKeyword(keyword)
                click(text(Res.string.clear_search_term), "clear submitted search input")
                awaitNode("submitted keyword in recent searches") { !it.isEditable && it.text == keyword }
                assertFalse(allText().contains(draft))

                click(back, "close $page search")
                awaitNode("$page folders button") { it.contentDescription == text(Res.string.folders) }
                click(search, "reopen $page search")
                click(keyword, "rerun recent keyword")
                awaitNode("keyword from recent searches") { it.isEditable && it.text == keyword }
                click(text(Res.string.clear_search_term), "show recent keywords")
                click(text(Res.string.clear), "clear recent keywords")
                assertFalse(allText().contains(keyword))
                click(back, "close $page search")
                click(text(Res.string.close), "return from $page to tools")
            }
        }
    }

    @Test
    @SdkSuppress(minSdkVersion = 29)
    fun scopedImageSearchShowsActionsWithoutSectionHeading() = runBlocking {
        withSearchImage { keyword ->
            val images = text(Res.string.images)
            val search = text(Res.string.search)
            ActivityScenario.launch(MainActivity::class.java).use {
                click(text(Res.string.tools), "open tools")
                click(images, "open images")
                click(search, "open image search")
                submitSearchKeyword(keyword)
                val imageResult = awaitNode("image search result") { it.contentDescription == keyword }
                assertFalse("Scoped image results should omit their section heading", images in allText())
                assertTrue("A scoped image result opens its original action menu", imageResult.performAction(AccessibilityNodeInfo.ACTION_LONG_CLICK))
                click(text(Res.string.select), "select the search result")
                click(text(Res.string.unselect_all), "clear search selection")
                click(text(Res.string.close), "leave search selection")
                val preview = awaitNode("image result after selection") { it.contentDescription == keyword && it.isClickable }
                assertTrue("Search can open the image preview", preview.performAction(AccessibilityNodeInfo.ACTION_CLICK))
                click(text(Res.string.more_info), "open metadata and tags from the search preview")
                awaitNode("media information shows tags") { it.text == text(Res.string.tags) }
                assertTrue(instrumentation.uiAutomation.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK))
                val moreInfo = text(Res.string.more_info)
                awaitNode("preview after dismissing media information") { it.contentDescription == moreInfo }
                assertTrue(instrumentation.uiAutomation.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK))
                awaitValue("scoped result after closing preview") {
                    val visible = uiNodes().filter { it.isVisible }
                    Unit.takeIf { visible.any { it.contentDescription == keyword } && visible.none { it.contentDescription == moreInfo } }
                }
            }
        }
    }

    @Test
    @SdkSuppress(minSdkVersion = 29)
    fun globalImagePreviewOpensInformation() = runBlocking {
        withSearchImage { keyword ->
            val images = text(Res.string.images)
            ActivityScenario.launch(MainActivity::class.java).use {
                click(text(Res.string.tools), "open tools")
                click(text(Res.string.search), "open global search")
                click(images, "select the global Images tab")
                submitSearchKeyword(keyword)
                val result = awaitNode("global image result") { it.contentDescription == keyword && it.isClickable }
                val count = awaitNode("global image section count") {
                    it.text == "1" && it.boundsInWindow.center.y < result.boundsInWindow.top
                }
                assertTrue(uiNodes().any {
                    it.isVisible && it.text == images && it.boundsInWindow.center.y in count.boundsInWindow.top..count.boundsInWindow.bottom
                })
                assertTrue("Search can open the image preview", result.performAction(AccessibilityNodeInfo.ACTION_CLICK))
                click(text(Res.string.more_info), "open information from the global preview")
                awaitNode("media information shows the file size") { it.text == text(Res.string.file_size) }
            }
        }
    }

    private suspend fun withSearchImage(test: suspend (String) -> Unit) {
        val keyword = "searchimage${UUID.randomUUID().toString().take(8)}"
        val context = instrumentation.targetContext
        val file = java.io.File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES), "$keyword.png")
        val bitmap = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888)
        var image: android.net.Uri? = null
        try {
            file.outputStream().use {
                check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it))
            }
            val scanned = CompletableDeferred<android.net.Uri?>()
            MediaScannerConnection.scanFile(context, arrayOf(file.absolutePath), null) { _, uri -> scanned.complete(uri) }
            image = checkNotNull(withTimeout(10_000) { scanned.await() })
            awaitValue("fixture becomes searchable", timeoutMillis = 15_000) {
                GraphqlApi.execute(Query.mediaCount(DataType.IMAGE, "$keyword trash:false")).takeIf { it == 1 }
            }
            test(keyword)
        } finally {
            bitmap.recycle()
            image?.let { context.contentResolver.delete(it, null, null) }
            if (file.exists()) check(file.delete())
        }
    }

    private fun typeSearchKeyword(value: String): UiNode {
        val input = awaitNode("search input") { it.isEditable }
        assertTrue(input.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, Bundle().apply {
            putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, value)
        }))
        return awaitNode("typed search keyword") { it.isEditable && it.text == value }
    }

    private fun submitSearchKeyword(value: String) {
        val input = typeSearchKeyword(value)
        instrumentation.runOnMainSync {
            val submit = input.semantic.config.getOrNull(SemanticsActions.OnImeAction)?.action
            assertNotNull("Search must support keyboard submission", submit)
            assertTrue(submit!!.invoke())
        }
    }

    @Test
    fun globalSearchKeepsItsDevicePickerAndTabsWithoutResultActions() = runBlocking {
        fun clickable(node: UiNode): UiNode = generateSequence(node) { it.parent }.first { it.isClickable }
        val now = kotlin.time.Instant.fromEpochMilliseconds(0)
        val peers = listOf("Desk fixture", "Phone fixture").map { name ->
            Peer(
                id = name, name = name, ip = "127.0.0.1", status = com.ismartcoding.plain.features.nearby.PeerStatus.PAIRED,
                port = 8443, deviceType = com.ismartcoding.plain.platform.system.DeviceType.PHONE,
                createdAt = now, updatedAt = now, token = "fixture", online = true,
            )
        }
        val types = listOf(GlobalSearchDomain.FILES, GlobalSearchDomain.IMAGES, GlobalSearchDomain.VIDEOS, GlobalSearchDomain.NOTES)
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            lateinit var model: GlobalSearchViewModel
            scenario.onActivity { activity ->
                model = GlobalSearchViewModel(
                    readDevices = { _, _ -> GlobalSearchDevices(emptyList()) },
                    initialDomains = types,
                    readPeers = { peers },
                )
                activity.viewModelStore.put("search-controls-fixture", model)
                val audio = AudioQueueViewModel()
                activity.viewModelStore.put("search-controls-audio-fixture", audio)
                model.domain.value = GlobalSearchDomain.FILES
                model.queryText.value = "journey"
                model.submitted.value = true
                model.searchedQuery.value = "journey"
                activity.setContent {
                    AppTheme(useDarkTheme = false) {
                        SearchPage(rememberNavController(), audio, model, onTabSelected = {})
                    }
                }
            }
            awaitNode("empty result hint") { it.text == text(Res.string.no_results_hint_scope) }
            scenario.onActivity { model.domains.value = types }
            awaitNode("visible Files tab") { it.text == text(Res.string.files) && clickable(it).isChecked }
            val clearInput = awaitNode("clear search input") { it.contentDescription == text(Res.string.clear_search_term) }
            val picker = awaitNode("search device filter") { it.text == text(Res.string.search_all_devices) }
            assertTrue(clearInput.boundsInWindow.bottom <= clickable(picker).boundsInWindow.top)
            assertDevicePickerPressStaysInsideFill(clickable(picker))
            assertFalse(allText().contains(text(Res.string.clear_search_term)))
            assertFalse(allText().contains("Search in all types"))
            captureNavigation("search-controls")
            performClick(clearInput, "clear search input")
            awaitNode("blank search input") { it.isEditable && it.text.isNullOrEmpty() }
            assertEquals("", model.queryText.value)
            assertFalse(allText().contains("Recent searches"))

            click(text(Res.string.search_all_devices), "open search device picker")
            val phone = awaitNode("checkbox for the phone") { it.text == "Phone fixture" }.let(::clickable)
            assertTrue(phone.isCheckable && phone.isChecked)
            performClick(phone, "uncheck the phone")
            awaitNode("unchecked phone") { it.text == "Phone fixture" && !clickable(it).isChecked }
            assertEquals(3, model.selectedSearchDevices.value.size)
            awaitNode("partial device selection") {
                it.text == text(Res.string.search_all_devices) &&
                    clickable(it).semantic.config.getOrNull(SemanticsProperties.ToggleableState) == ToggleableState.Indeterminate
            }
            captureNavigation("search-device-choices")
            click(text(Res.string.ok), "apply device selection")
            awaitValue("two devices selected") { model.selectedSearchDevices.value.takeIf { it.size == 2 } }
            assertEquals(setOf(ContentSource.Local.key, "Desk fixture"), model.selectedSearchDevices.value)

            awaitMainWindowFocus(scenario)
            val all = awaitNode("All types tab") { it.text == text(Res.string.all) }
            performClick(all, "switch back to all types")
            awaitValue("cleared type filter") { true.takeIf { model.domain.value == null } }
            assertTrue(awaitNode("selected All tab") { it.text == text(Res.string.all) }.let(::clickable).isChecked)
        }
    }

    private fun assertDevicePickerPressStaysInsideFill(picker: UiNode) {
        val center = picker.screenCenter
        val density = instrumentation.targetContext.resources.displayMetrics.density
        val before = requireNotNull(instrumentation.uiAutomation.takeScreenshot())
        val down = android.os.SystemClock.uptimeMillis()
        fun pointer(action: Int) {
            val event = android.view.MotionEvent.obtain(down, android.os.SystemClock.uptimeMillis(), action, center.x, center.y, 0)
            try {
                event.source = android.view.InputDevice.SOURCE_TOUCHSCREEN
                assertTrue(instrumentation.uiAutomation.injectInputEvent(event, true))
            } finally {
                event.recycle()
            }
        }
        pointer(android.view.MotionEvent.ACTION_DOWN)
        val pressed = try {
            Thread.sleep(300)
            requireNotNull(instrumentation.uiAutomation.takeScreenshot())
        } finally {
            pointer(android.view.MotionEvent.ACTION_CANCEL)
        }
        try {
            val left = (center.x - picker.boundsInWindow.width / 2 + 4 * density).toInt()
            val right = (center.x + picker.boundsInWindow.width / 2 - 4 * density).toInt()
            val top = (center.y - 28 * density).toInt()
            val bottom = (center.y + 28 * density).toInt()
            val pageColor = before.getPixel(center.x.toInt(), top)
            var changedInside = false
            var changedOutside = 0
            val margin = (2 * density).toInt().coerceAtLeast(1)
            for (y in top..bottom) for (x in left..right) {
                val initial = before.getPixel(x, y)
                val current = pressed.getPixel(x, y)
                if ((0..16 step 8).none { shift -> kotlin.math.abs((initial shr shift and 255) - (current shr shift and 255)) > 8 }) continue
                if (initial != pageColor) {
                    changedInside = true
                } else if ((x - margin..x + margin step margin).all { column ->
                        (y - margin..y + margin step margin).all { row -> before.getPixel(column, row) == pageColor }
                    }
                ) {
                    changedOutside++
                }
            }
            assertTrue("The device picker must show pressed feedback", changedInside)
            assertEquals("Pressed feedback must not tint the page outside the device picker", 0, changedOutside)
        } finally {
            before.recycle()
            pressed.recycle()
        }
    }

    @Test
    fun globalSearchRetainsPagedResultsAndScrollAfterDetailAndTabNavigation() = runBlocking {
        val marker = "scroll-fixture-${UUID.randomUUID()}"
        val ids = mutableListOf<String>()
        try {
            repeat(48) { index ->
                ids += GraphqlApi.execute(Mutation.saveNote("", "$marker $index", "$marker body $index")).id
            }
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                lateinit var search: GlobalSearchViewModel
                val searches = java.util.concurrent.atomic.AtomicInteger()
                scenario.onActivity { activity ->
                    search = GlobalSearchViewModel(readDevices = { _, _ ->
                        searches.incrementAndGet()
                        GlobalSearchDevices(listOf(ContentSource.Local))
                    })
                    activity.viewModelStore.put("globalSearchVM", search)
                    search.domain.value = GlobalSearchDomain.NOTES
                    search.queryText.value = marker
                    search.submitted.value = true
                    MainViewModel.currentRootTab.intValue = 3
                }
                scenario.recreate()
                scenario.onActivity { search.search() }
                awaitNode("first page of notes") { it.text?.startsWith("$marker ") == true && !it.isEditable }
                scenario.onActivity { search.loadMore(GlobalSearchDomain.NOTES, 20) }
                awaitValue("second page of notes") {
                    search.domainStates[GlobalSearchDomain.NOTES]?.devices?.single()?.takeIf { it.loaded.intValue >= 40 }
                }
                val grid = awaitNode("results grid") { it.semantic.config.getOrNull(SemanticsActions.ScrollToIndex) != null }
                scenario.onActivity { search.gridState.requestScrollToItem(25, 19) }
                awaitValue("scrolled second page") {
                    search.gridState.layoutInfo.visibleItemsInfo.firstOrNull { it.index == 25 && it.offset.y == -19 }
                }
                val row = awaitNode("note on second page") { it.text?.startsWith("$marker ") == true && it.boundsInWindow.top > grid.boundsInWindow.top + 16 && !it.isEditable }
                val title = requireNotNull(row.text)
                val top = row.boundsInWindow.top
                val requests = searches.get()
                fun checkReturn() {
                    val restored = awaitNode("previously visible note") { it.text == title }
                    assertEquals(top, restored.boundsInWindow.top, 0f)
                    assertEquals(25, search.gridState.firstVisibleItemIndex)
                    assertEquals(19, search.gridState.firstVisibleItemScrollOffset)
                    assertEquals(requests, searches.get())
                    assertTrue(search.domainStates.getValue(GlobalSearchDomain.NOTES).devices.single().loaded.intValue >= 40)
                }
                fun activate(node: UiNode) {
                    val action = generateSequence(node) { it.parent }.first { it.isClickable }
                    assertTrue(action.performAction(AccessibilityNodeInfo.ACTION_CLICK))
                }
                activate(row)
                awaitNode("note editor") { it.isEditable && it.text?.contains("$marker body") == true }
                activate(awaitNode("return from note") { it.contentDescription == text(Res.string.back) })
                checkReturn()
                fun tab(label: String, selected: Boolean) = awaitNode("$label tab") { node ->
                    node.isCheckable && node.isChecked == selected && nodes(node).any {
                        it.contentDescription == label || it.text == label
                    }
                }
                activate(tab(text(Res.string.tools), false))
                tab(text(Res.string.tools), true)
                activate(tab(text(Res.string.search), false))
                checkReturn()
            }
        } finally {
            ids.forEach { GraphqlApi.execute(Mutation.deleteNotes("ids:=$it")) }
        }
    }

    @Test
    fun globalSearchOpensNativeResultsAfterLeavingARemoteDeviceScope() = runBlocking {
        val marker = "search-navigation-${UUID.randomUUID()}"
        val note = GraphqlApi.execute(Mutation.saveNote("", marker, "$marker note body"))
        val document = java.io.File(instrumentation.targetContext.cacheDir, "$marker.txt").apply { writeText("$marker document body") }
        try {
            instrumentation.runOnMainSync {
                Prefs.onboardingCompleted.value = true
                MainViewModel.selectDevice(com.ismartcoding.plain.ui.app.DeviceIdentity("unavailable-search-fixture", "fixture-key"))
            }
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                lateinit var search: com.ismartcoding.plain.ui.search.GlobalSearchViewModel
                scenario.onActivity { activity ->
                    search = com.ismartcoding.plain.ui.search.GlobalSearchViewModel(readDevices = { _, _ ->
                        com.ismartcoding.plain.ui.search.GlobalSearchDevices(listOf(com.ismartcoding.plain.rust.graphql.ContentSource.Local))
                    })
                    search.domain.value = com.ismartcoding.plain.ui.search.GlobalSearchDomain.NOTES
                    search.queryText.value = marker
                    search.submitted.value = true
                    activity.viewModelStore.put("globalSearchVM", search)
                }
                scenario.recreate()
                scenario.onActivity { search.search() }
                click(text(Res.string.search), "search while remote device is selected")
                val result = searchResultNode(marker)
                assertNotNull(MainViewModel.selectedDevice.value)
                performClick(result, "open native note result")
                awaitNode("original native note page") { it.isEditable && it.text?.contains("$marker note body") == true }
                assertNull(MainViewModel.selectedDevice.value)
                awaitValue("native search navigation consumed") { if (MainViewModel.pendingSearchHit.value == null) true else null }
                captureNavigation("search-native-note")

                val now = kotlin.time.Instant.fromEpochMilliseconds(0)
                val doc = com.ismartcoding.plain.models.Doc(
                    id = "", title = document.name, path = document.absolutePath, size = document.length(),
                    bucketId = "", createdAt = now, updatedAt = now,
                )
                scenario.onActivity {
                    MainViewModel.selectDevice(com.ismartcoding.plain.ui.app.DeviceIdentity("unavailable-search-fixture", "fixture-key"))
                }
                awaitNode("remote scope before document navigation") { it.text == text(Res.string.managed_authorization_changed) }
                scenario.onActivity {
                    MainViewModel.openSearchHit(com.ismartcoding.plain.ui.search.GlobalSearchHit(
                        key = "native-document", title = doc.title,
                        source = com.ismartcoding.plain.ui.search.GlobalSearchSource.Doc(doc),
                        action = com.ismartcoding.plain.ui.search.GlobalSearchAction.Navigate(com.ismartcoding.plain.ui.navigation.Routing.Docs),
                    ))
                }
                click(text(Res.string.edit), "open original native document editor")
                awaitNode("original native document content") { it.isEditable && it.text == "$marker document body" }
                assertNull(MainViewModel.selectedDevice.value)
                assertNull(MainViewModel.pendingSearchHit.value)
                captureNavigation("search-native-document")
            }
        } finally {
            document.delete()
            GraphqlApi.execute(Mutation.trashNotes("ids:=${note.id}"))
            GraphqlApi.execute(Mutation.deleteNotes("ids:=${note.id}"))
        }
    }

    @Test
    fun globalSearchKeepsLocalAndRemoteNotesSeparateAndUsesTheExistingTargetPage() = runBlocking {
        val marker = "managed-search-${UUID.randomUUID()}"
        val peerId = checkNotNull(InstrumentationRegistry.getArguments().getString("managedPeerId"))
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            awaitNode("main navigation") { it.contentDescription == text(Res.string.chat) }
            val peer = checkNotNull(GraphqlApi.execute(Query.peers()).find { it.id == peerId })
            val client = com.ismartcoding.plain.features.chat.peer.ManagedDeviceClient.load(peer)
            val remote = com.ismartcoding.plain.rust.graphql.ContentSource.Remote(client)
            val localNote = GraphqlApi.execute(Mutation.saveNote("", "$marker-local", "$marker local body"))
            val targetNote = client.api.execute(Mutation.saveNote("", "$marker-target", "$marker target body"))
            try {
                assertNull(GraphqlApi.execute(Query.note(targetNote.id)))
                val vm = installGlobalSearchFixture(scenario, remote, com.ismartcoding.plain.ui.search.GlobalSearchDomain.NOTES, marker)
                click(text(Res.string.search), "global search navigation")
                awaitNode("local search note") { it.text == localNote.title }
                awaitNode("target search note") { it.text == targetNote.title }
                val state = vm.domainStates.getValue(com.ismartcoding.plain.ui.search.GlobalSearchDomain.NOTES)
                assertEquals(2, state.total.value)
                assertEquals(2, state.hits.value.map { it.key }.toSet().size)
                assertEquals(1, state.hits.value.count { it.device is com.ismartcoding.plain.rust.graphql.ContentSource.Local })
                assertEquals(1, state.hits.value.count { it.device === remote })
                click(targetNote.title, "remote search result")
                awaitNode("existing target note detail") { it.text?.contains("$marker target body") == true }
                assertNull(GraphqlApi.execute(Query.note(targetNote.id)))
                report("global_search_notes", "both_sources_and_target_existing_detail_verified_no_native_import")
            } finally {
                GraphqlApi.execute(Mutation.trashNotes("ids:=${localNote.id}"))
                GraphqlApi.execute(Mutation.deleteNotes("ids:=${localNote.id}"))
                client.api.execute(Mutation.trashNotes("ids:=${targetNote.id}"))
                client.api.execute(Mutation.deleteNotes("ids:=${targetNote.id}"))
                assertNull(GraphqlApi.execute(Query.note(localNote.id)))
                assertNull(client.api.execute(Query.note(targetNote.id)))
            }
        }
    }

    @Test
    fun globalSearchChatGlyphAndFullTargetConversationKeepWritesOnTheTarget() = runBlocking {
        val marker = "managed-search-${UUID.randomUUID()}"
        val context = "managed-context-${UUID.randomUUID()}"
        val reply = "$marker-reply"
        val peerId = checkNotNull(InstrumentationRegistry.getArguments().getString("managedPeerId"))
        var remote: com.ismartcoding.plain.rust.graphql.ContentSource.Remote? = null
        val owned = mutableSetOf<String>()
        var originalDraft: String? = null
        try {
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                awaitNode("main navigation") { it.contentDescription == text(Res.string.chat) }
                val peer = checkNotNull(GraphqlApi.execute(Query.peers()).find { it.id == peerId })
                val source = com.ismartcoding.plain.rust.graphql.ContentSource.Remote(com.ismartcoding.plain.features.chat.peer.ManagedDeviceClient.load(peer))
                remote = source
                originalDraft = source.chats.readDraft("peer:local")
                owned.add(source.chats.sendText(ChatTarget("local", ChatTargetType.PEER), marker).id)
                owned.add(source.chats.sendText(ChatTarget("local", ChatTargetType.PEER), context).id)
                assertTrue(ChatClient.records.search(marker, 20, 0).isEmpty())
                installGlobalSearchFixture(scenario, source, com.ismartcoding.plain.ui.search.GlobalSearchDomain.CHAT, marker)
                click(text(Res.string.search), "global search navigation")
                awaitNode("target chat search result") { it.text == marker }
                assertGlobalSearchChatGlyph(scenario, marker)
                var result = searchResultNode(marker)
                while (!result.isClickable) result = checkNotNull(result.parent)
                assertTrue(result.performAction(AccessibilityNodeInfo.ACTION_CLICK))
                awaitNode("full conversation matching message") { it.text == marker }
                awaitNode("full conversation nonmatching context") { it.text == context }
                awaitNode("target device subtitle") { it.text == source.info.deviceName }
                val input = awaitNode("target conversation input") { it.isEditable && it.text != marker }
                assertTrue(input.performAction(AccessibilityNodeInfo.ACTION_CLICK))
                assertTrue(input.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, Bundle().apply { putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, reply) }))
                awaitValue("target draft persisted") { if (source.chats.readDraft("peer:local") == reply) true else null }
                click(text(Res.string.send_message), "send target conversation text")
                val saved = awaitValue("target text persisted") { source.chats.records.search(reply, 10, 0).firstOrNull { (it.messageContent.value as? ChatMessage)?.text == reply } }
                owned.add(saved.id)
                awaitValue("target draft cleared") { if (source.chats.readDraft("peer:local").isEmpty()) true else null }
                assertTrue(ChatClient.records.search(marker, 20, 0).isEmpty())
                report("global_search_chat", "glyph_full_conversation_and_target_only_send_verified")
            }
        } finally {
            remote?.let { source ->
                source.chats.records.search(reply, 10, 0).filter { (it.messageContent.value as? ChatMessage)?.text == reply }.forEach { owned.add(it.id) }
                source.chats.deleteByIds(owned)
                originalDraft?.let { source.chats.writeDraft("peer:local", it) }
                assertTrue(source.chats.records.search(marker, 20, 0).isEmpty())
                assertTrue(ChatClient.records.search(marker, 20, 0).isEmpty())
            }
        }
    }

    @Test
    fun playlistPickerSearchKeepsTracksVisibleAndShowsKeyboardSubmittedResults() = runBlocking {
        val now = kotlin.time.Instant.fromEpochMilliseconds(0)
        val peer = Peer(
            id = "playlist-search-fixture", name = "Fixture", ip = "device.test", port = 8443,
            status = com.ismartcoding.plain.features.nearby.PeerStatus.PAIRED,
            deviceType = com.ismartcoding.plain.platform.system.DeviceType.PHONE,
            createdAt = now, updatedAt = now, publicKey = "fixture-key", token = "fixture-token",
        )
        val info = com.ismartcoding.plain.models.ManagedDeviceInfo(
            peer.name, emptyList(), listOf(com.ismartcoding.plain.features.web.AccessFeature.AUDIO),
            "/fixture", "/downloads", "fixture-resource", null,
        )
        fun track(id: String, title: String) =
            """{"id":"$id","title":"$title","artist":"Fixture","path":"/music/$id.wav","durationMs":1234,"size":2000,"bucketId":"music","albumId":"album","albumFileId":"cover","createdAt":"2026-01-01T00:00:00Z","updatedAt":"2026-01-01T00:00:00Z","isFavorite":false}"""
        val client = PeerHttpClient(peer, peers = { listOf(peer) }, executeGraphql = { _, operation ->
            val data = when {
                "app {" in operation.query -> JsonHelper.jsonEncodeToElement(ManagedFixtureApp(info)).jsonObject
                "audioPlaylistItems(" in operation.query -> JsonHelper.jsonDecode<JsonObject>("""{"audioPlaylistItems":[]}""")
                "audios(" in operation.query -> {
                    val match = track("needle", "Needle song")
                    val rows = if ("Needle" in operation.variables.getValue("query").jsonPrimitive.content) match
                    else track("other", "Other song") + "," + match
                    JsonHelper.jsonDecode<JsonObject>("""{"audios":[$rows]}""")
                }
                else -> error("Unexpected playlist picker fixture operation")
            }
            GraphqlResponse(data)
        })
        val source = ContentSource.Remote(ManagedDeviceClient.load(peer, client))

        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                activity.setContent {
                    AppTheme(useDarkTheme = false) {
                        com.ismartcoding.plain.ui.audio.playlists.PlaylistAddItemsPage(rememberNavController(), "playlist", source)
                    }
                }
            }
            awaitNode("initial playlist picker track") { it.text == "Other song" }
            click(text(Res.string.search), "open playlist search")
            val input = awaitNode("playlist search field") { it.isEditable }
            assertTrue("Opening search must keep the songs visible", uiNodes().any { it.isVisible && it.text == "Other song" })
            assertTrue(input.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, Bundle().apply {
                putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, "Needle")
            }))
            val typed = awaitNode("typed playlist search field") { it.isEditable && it.text == "Needle" }
            instrumentation.runOnMainSync {
                val submit = typed.semantic.config.getOrNull(SemanticsActions.OnImeAction)?.action
                assertNotNull("Search field must support keyboard submission", submit)
                assertTrue(submit!!.invoke())
            }
            awaitValue("filtered playlist tracks visible") {
                val titles = uiNodes().filter { it.isVisible }.map { it.text }
                true.takeIf { "Needle song" in titles && "Other song" !in titles }
            }
            click(text(Res.string.back), "close playlist search")
            awaitNode("unfiltered tracks restored") { it.text == "Other song" }
            assertFalse("The search field must close", uiNodes().any { it.isVisible && it.isEditable })
        }
    }

    @Test
    fun globalSearchRemoteAudioQueueIconsFollowInitialAndExternalTargetChanges() = runBlocking {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            awaitNode("main navigation") { it.contentDescription == text(Res.string.chat) }
            val args = InstrumentationRegistry.getArguments()
            val peerId = checkNotNull(args.getString("managedPeerId"))
            val prefix = checkNotNull(args.getString("managedAudioPrefix"))
            require(prefix.startsWith("managed-acceptance-"))
            val peer = checkNotNull(GraphqlApi.execute(Query.peers()).find { it.id == peerId })
            val source = com.ismartcoding.plain.rust.graphql.ContentSource.Remote(com.ismartcoding.plain.features.chat.peer.ManagedDeviceClient.load(peer))
            val tracks = source.catalog.rows(com.ismartcoding.plain.platform.system.DataType.AUDIO, "text:$prefix trash:false", 10, 0, com.ismartcoding.plain.models.AudioSortBy.TITLE_ASC).filterIsInstance<com.ismartcoding.plain.models.Audio>()
            assertEquals(2, tracks.size)
            val before = source.queue.queuePage(0, 10000)
            val localQueue = com.ismartcoding.plain.features.audio.AudioQueueClient.queuePage(0, 10000)
            val localPlayback = com.ismartcoding.plain.features.audio.AudioQueueClient.playback()
            try {
                source.queue.enqueue(listOf(tracks.first().toPlaylistAudio()))
                installGlobalSearchFixture(scenario, source, com.ismartcoding.plain.ui.search.GlobalSearchDomain.AUDIO, prefix)
                click(text(Res.string.search), "global search navigation")
                awaitSearchAudioAction(tracks.first().title, text(Res.string.remove_from_queue))
                awaitSearchAudioAction(tracks.last().title, text(Res.string.add_to_queue))
                assertTrue(awaitSearchAudioAction(tracks.first().title, text(Res.string.remove_from_queue)).performAction(AccessibilityNodeInfo.ACTION_CLICK))
                awaitValue("owned target track removed") { if (tracks.first().id !in source.queue.queuedMediaIds()) true else null }
                awaitSearchAudioAction(tracks.first().title, text(Res.string.add_to_queue))
                assertTrue(awaitSearchAudioAction(tracks.last().title, text(Res.string.add_to_queue)).performAction(AccessibilityNodeInfo.ACTION_CLICK))
                awaitValue("owned target track added") { if (tracks.last().id in source.queue.queuedMediaIds()) true else null }
                awaitSearchAudioAction(tracks.last().title, text(Res.string.remove_from_queue))
                source.queue.removeQueued(tracks.last().id)
                awaitSearchAudioAction(tracks.last().title, text(Res.string.add_to_queue))
                assertEquals(localQueue, com.ismartcoding.plain.features.audio.AudioQueueClient.queuePage(0, 10000))
                assertEquals(localPlayback, com.ismartcoding.plain.features.audio.AudioQueueClient.playback())
                assertEquals(before, source.queue.queuePage(0, 10000))
                report("global_search_remote_audio", "initial_membership_ui_toggle_and_external_event_verified_native_unchanged")
            } finally {
                tracks.forEach { source.queue.removeQueued(it.id) }
                assertEquals(before, source.queue.queuePage(0, 10000))
            }
        }
    }

    @Test
    fun globalSearchLocalAudioQueueIconUsesMediaIdAndReactsToTheExistingProjection() = runBlocking {
        val file = createOwnedWave(1)
        try {
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                awaitNode("main navigation") { it.contentDescription == text(Res.string.chat) }
                val before = com.ismartcoding.plain.features.audio.AudioQueueClient.queuePage(0, 10000)
                val now = kotlin.time.Instant.parse("2026-01-01T00:00:00Z")
                val audio = com.ismartcoding.plain.models.Audio("owned-media-id", "Owned queue icon", "Fixture", file.absolutePath, 1000, file.length(), "", createdAt = now, updatedAt = now)
                lateinit var queue: com.ismartcoding.plain.ui.audio.AudioQueueViewModel
                scenario.onActivity { activity ->
                    activity.setContent {
                        com.ismartcoding.plain.ui.theme.AppTheme(useDarkTheme = false) {
                            val nav = androidx.navigation.compose.rememberNavController()
                            val model = androidx.lifecycle.viewmodel.compose.viewModel(key = "owned-search-audio") { com.ismartcoding.plain.ui.audio.AudioQueueViewModel() }
                            queue = model
                            val context = com.ismartcoding.plain.ui.search.rememberGlobalSearchRowContext(nav, model)
                            val hit = com.ismartcoding.plain.ui.search.GlobalSearchHit("owned-audio", audio.title, source = com.ismartcoding.plain.ui.search.GlobalSearchSource.Audio(audio), action = com.ismartcoding.plain.ui.search.GlobalSearchAction.PlayAudio(audio))
                            com.ismartcoding.plain.ui.search.GlobalSearchRow(hit, "Owned", context, onOpen = {})
                        }
                    }
                }
                awaitNode("owned audio row") { it.text == audio.title }
                queue.loadAsync()
                scenario.onActivity { queue.queuedMediaIds.value = setOf(audio.id) }
                awaitSearchAudioAction(audio.title, text(Res.string.remove_from_queue))
                scenario.onActivity { queue.queuedMediaIds.value = emptySet() }
                awaitSearchAudioAction(audio.title, text(Res.string.add_to_queue))
                assertEquals(before, com.ismartcoding.plain.features.audio.AudioQueueClient.queuePage(0, 10000))
                report("global_search_local_audio", "media_id_projection_binding_verified_without_queue_writes")
            }
        } finally { check(file.delete()) }
    }

    @Test
    fun freshNativeAudioUsesTheLocalPathAndReportsPlaybackThroughRust() = runBlocking {
        ActivityScenario.launch(MainActivity::class.java).use {
            awaitNode("main navigation") { it.contentDescription == text(Res.string.chat) }
            val queue = com.ismartcoding.plain.features.audio.AudioQueueClient
            assertTrue("Fresh-data fixture requires an empty native queue", queue.queuePage(0, 10).isEmpty())
            assertTrue("Fresh-data fixture requires no native selection", queue.playback().path.isNullOrEmpty())
            val file = createOwnedWave(20)
            try {
                com.ismartcoding.plain.features.audio.AudioCommands.play(com.ismartcoding.plain.models.AudioItem(title = "Owned native audio", artist = "", path = file.absolutePath, durationMs = 20000), enqueue = true)
                awaitValue("native SDK actually playing") {
                    var ready = false
                    instrumentation.runOnMainSync { ready = com.ismartcoding.plain.platform.media.AndroidAudioPlayer.isPlaying() }
                    if (ready) true else null
                }
                var actualPath = ""
                instrumentation.runOnMainSync { actualPath = com.ismartcoding.plain.platform.media.createAudioPlayer().currentPath }
                assertEquals(file.canonicalFile, java.io.File(actualPath.removePrefix("file://")).canonicalFile)
                assertTrue(com.ismartcoding.plain.features.audio.AudioCommands.output.value.source is com.ismartcoding.plain.rust.graphql.ContentSource.Local)
                assertTrue(queue.queuePage(0, 10).isEmpty())
                com.ismartcoding.plain.features.audio.AudioCommands.command(com.ismartcoding.plain.models.AudioCommand.SEEK, 5000)
                awaitValue("native seek applied by SDK") { com.ismartcoding.plain.platform.media.audioPlayerProgressAsync().takeIf { it >= 5000 } }
                com.ismartcoding.plain.features.audio.AudioCommands.command(com.ismartcoding.plain.models.AudioCommand.PAUSE)
                awaitValue("native pause applied") {
                    var playing = true
                    instrumentation.runOnMainSync { playing = com.ismartcoding.plain.platform.media.AndroidAudioPlayer.isPlaying() }
                    if (!playing) true else null
                }
                report("native_audio", "direct_path_actual_sdk_seek_pause_and_native_rust_state_verified")
            } finally {
                com.ismartcoding.plain.features.audio.AudioCommands.command(com.ismartcoding.plain.models.AudioCommand.CLEAR)
                awaitValue("owned native selection cleared") { if (queue.playback().path.isNullOrEmpty()) true else null }
                assertTrue(queue.queuePage(0, 10).isEmpty())
                check(file.delete())
            }
        }
    }

    private fun createOwnedWave(seconds: Int): java.io.File {
        val file = java.io.File(instrumentation.targetContext.cacheDir, "managed-audio-${UUID.randomUUID()}.wav")
        val samples = 8000 * seconds * 2
        val header = java.nio.ByteBuffer.allocate(44).order(java.nio.ByteOrder.LITTLE_ENDIAN)
            .put("RIFF".toByteArray()).putInt(samples + 36).put("WAVEfmt ".toByteArray()).putInt(16)
            .putShort(1).putShort(1).putInt(8000).putInt(16000).putShort(2).putShort(16)
            .put("data".toByteArray()).putInt(samples).array()
        file.outputStream().use { it.write(header); it.write(ByteArray(samples)) }
        return file
    }

    @Test
    fun opensLocalMediaPageWithoutEnteringManagedDeviceScope() {
        val feature = checkNotNull(InstrumentationRegistry.getArguments().getString("localMediaFeature"))
        val titleResource = when (feature) {
            "IMAGES" -> Res.string.images
            "VIDEOS" -> Res.string.videos
            "AUDIO" -> Res.string.audios
            else -> error("Unsupported media fixture")
        }
        val intent = android.content.Intent(instrumentation.targetContext, MainActivity::class.java)
            .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK or android.content.Intent.FLAG_ACTIVITY_CLEAR_TASK)
        ActivityScenario.launch<MainActivity>(intent).use {
            awaitNode("localized main navigation") { it.contentDescription == text(Res.string.tools) }
            click(text(Res.string.tools), "local tools navigation")
            val title = text(titleResource)
            click(title, "local media entry")
            awaitNode("local media content or permission action") {
                it.contentDescription == text(Res.string.search) || it.text == text(Res.string.grant_access)
            }
            assertTrue(allText().any { it == title })
            awaitNode("local media title after navigation") { it.text == title }
            val transitionDeadline = System.nanoTime() + 30_000_000_000L
            while (uiNodes().any { it.isVisible && it.text == text(Res.string.tools) } && System.nanoTime() < transitionDeadline) Thread.sleep(100)
            assertFalse(uiNodes().any { it.isVisible && it.text == text(Res.string.tools) })
            if (allText().any { it == text(Res.string.grant_access) }) {
                assertFalse(uiNodes().any { it.isVisible && it.contentDescription == text(Res.string.folders) })
                assertFalse(uiNodes().any { it.isVisible && it.contentDescription == text(Res.string.search) })
            }
            report("local_media_result", feature + "_opened_without_managed_scope")
        }
    }

    @Test
    fun configuresOwnedPairingAcceptanceSettings() = runBlocking {
        check(instrumentation.targetContext.packageName == "com.ismartcoding.plain.managedtest")
        ActivityScenario.launch(MainActivity::class.java).use {
            val args = InstrumentationRegistry.getArguments()
            val identity = GraphqlApi.execute(identityRequest)
            check(identity.clientId == checkNotNull(args.getString("managedInstanceId")))
            report("device_name_before", JsonHelper.jsonEncode(identity.deviceName))
            report("approval_before", Prefs.loginRequireApproval.value.toString())
            val name = checkNotNull(args.getString("managedDeviceName"))
            Prefs.set(com.ismartcoding.plain.preferences.PrefKeys.DEVICE_NAME, name)
            args.getString("managedApprovalEnabled")?.let { Prefs.setLoginRequireApproval(it.toBooleanStrict()) }
            awaitValue("owned device name updated") { GraphqlApi.execute(identityRequest).takeIf { it.deviceName == name } }
            Unit
        }
    }

    @Test
    fun describeExistingDeviceAccess() = runBlocking {
        ActivityScenario.launch(MainActivity::class.java).use {
            val local = GraphqlApi.execute(identityRequest)
            val peers = GraphqlApi.execute(Query.peers())
            instrumentation.sendStatus(2, Bundle().apply {
                putString("managed_descriptor", JsonHelper.jsonEncode(ManagedAcceptanceDescriptor(local.clientId, peers.map { ManagedAcceptancePeer(it.id, it.isPaired() && it.token.isNotEmpty()) })))
            })
        }
    }

    @Test
    fun configuresAnAuthorizedTestApiPermission() = runBlocking {
        ActivityScenario.launch(MainActivity::class.java).use {
            val args = InstrumentationRegistry.getArguments()
            val permission = com.ismartcoding.plain.features.web.AccessFeature.valueOf(checkNotNull(args.getString("managedAccessFeature")))
            val enabled = checkNotNull(args.getString("managedPermissionEnabled")).toBooleanStrict()
            report("permission_before", (permission in Prefs.apiAccessFeatures.value).toString())
            Prefs.setApiAccess(setOf(permission), enabled)
            awaitValue("updated API permission state") { if ((permission in Prefs.apiAccessFeatures.value) == enabled) true else null }
            assertEquals(enabled, permission in Prefs.apiAccessFeatures.value)
        }
    }

    @Test
    fun answersRemotePermissionRequestWithoutOpeningAccessSettings() = runBlocking {
        ActivityScenario.launch(MainActivity::class.java).use {
            val args = InstrumentationRegistry.getArguments()
            val permission = com.ismartcoding.plain.features.web.AccessFeature.valueOf(checkNotNull(args.getString("managedAccessFeature")))
            val feature = permission
            val decision = checkNotNull(args.getString("managedAccessDecision"))
            val previous = permission in Prefs.apiAccessFeatures.value
            try {
                Prefs.setApiAccess(setOf(permission), false)
                awaitValue("disabled test permission") { if (permission !in Prefs.apiAccessFeatures.value) true else null }
                report("permission_request_ready", feature.name)
                awaitNode("direct access confirmation") { it.text == text(Res.string.web_access_request) }
                assertEquals(feature, com.ismartcoding.plain.ui.app.MainViewModel.pendingWebAccessRequest.value?.feature)
                assertFalse(permission in Prefs.apiAccessFeatures.value)
                when (decision) {
                    "APPROVE" -> click(text(Res.string.grant_access), "approve remote permission")
                    "REJECT" -> click(text(Res.string.reject), "reject remote permission")
                    "DISMISS" -> instrumentation.sendKeyDownUpSync(android.view.KeyEvent.KEYCODE_BACK)
                    else -> error("Unsupported permission fixture decision")
                }
                awaitValue("closed access request") {
                    if (com.ismartcoding.plain.ui.app.MainViewModel.pendingWebAccessRequest.value == null) true else null
                }
                if (decision == "APPROVE") {
                    awaitValue("confirmed API permission") { if (permission in Prefs.apiAccessFeatures.value) true else null }
                } else assertFalse(permission in Prefs.apiAccessFeatures.value)
                report("permission_request_result", decision + "_verified")
                delay(args.getString("managedHoldMillis")?.toLong() ?: 3000L)
            } finally {
                Prefs.setApiAccess(setOf(permission), previous)
                awaitValue("restored original API permission") { if ((permission in Prefs.apiAccessFeatures.value) == previous) true else null }
                report("permission_request_restored", previous.toString())
            }
        }
    }

    @Test
    fun sendsTheExistingRemotePermissionRequest() = runBlocking {
        ActivityScenario.launch(MainActivity::class.java).use {
            val args = InstrumentationRegistry.getArguments()
            val peerId = checkNotNull(args.getString("managedPeerId"))
            val permission = com.ismartcoding.plain.features.web.AccessFeature.valueOf(checkNotNull(args.getString("managedAccessFeature")))
            val feature = permission
            val decision = checkNotNull(args.getString("managedAccessDecision"))
            val peer = checkNotNull(GraphqlApi.execute(Query.peers()).find { it.id == peerId })
            val remote = GraphqlApi.forPeer(peer)
            awaitValue("target permission fixture ready") {
                if (permission !in remote.execute(Query.appAccess())) true else null
            }
            assertTrue(remote.execute(Mutation.requestAccess(feature)))
            if (decision == "APPROVE") {
                awaitValue("effective remote permission") { if (permission in remote.execute(Query.appAccess())) true else null }
            } else assertFalse(permission in remote.execute(Query.appAccess()))
            report("permission_request_sent", feature.name + "_" + decision)
        }
    }

    @Test
    fun opensLocalAppDetailsAndManifestThroughTheSharedRoutes() = runBlocking {
        val intent = android.content.Intent(instrumentation.targetContext, MainActivity::class.java)
            .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK or android.content.Intent.FLAG_ACTIVITY_CLEAR_TASK)
        ActivityScenario.launch<MainActivity>(intent).use {
            awaitNode("local tools navigation") { it.contentDescription == text(Res.string.tools) }
            val previous = Prefs.appHomeFeatures.value
            val configured = Prefs.formatFeatures(listOf(AppFeatureType.APPS.name) + Prefs.parseFeatures(previous).filterNot { it == AppFeatureType.APPS.name })
            try {
                Prefs.set(com.ismartcoding.plain.preferences.PrefKeys.APP_HOME_FEATURES, configured)
                awaitValue("configured local Apps entry") { if (Prefs.appHomeFeatures.value == configured) true else null }
                click(text(Res.string.tools), "local tools")
                click(text(Res.string.apps), "local apps")
                val id = InstrumentationRegistry.getArguments().getString("managedLocalPackageId") ?: instrumentation.targetContext.packageName
                val item = checkNotNull(com.ismartcoding.plain.features.packages.PackagesClient.find(id))
                val manifest = com.ismartcoding.plain.features.packages.PackagesClient.manifest(id)
                assertTrue("Native manifest query must return XML", manifest.contains("<manifest") && manifest.contains(id))
                report("local_manifest_query", "xml_bytes_" + manifest.length)
                click(text(Res.string.search), "search local applications")
                val input = awaitNode("local application search input") { it.isEditable }
                assertTrue(input.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, Bundle().apply {
                    putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, id)
                }))
                val search = awaitNode("local application query") { it.isEditable && it.text == id }
                instrumentation.runOnMainSync {
                    assertTrue(search.semantic.config.getOrNull(SemanticsActions.OnImeAction)?.action?.invoke() == true)
                }
                val results = com.ismartcoding.plain.features.packages.PackagesClient.search(
                    com.ismartcoding.plain.helpers.SearchHelper.buildTextFilter(id), 50, 0, FileSortBy.NAME_ASC,
                )
                val index = results.indexOfFirst { it.id == id }
                assertTrue("Selected local application must be in search results", index >= 0)
                val list = awaitNode("local application list") { it.semantic.config.getOrNull(SemanticsActions.ScrollToIndex) != null }
                instrumentation.runOnMainSync {
                    assertTrue(list.semantic.config.getOrNull(SemanticsActions.ScrollToIndex)?.action?.invoke(index + 1) == true)
                }
                val row = awaitNode("local application result") { it.text == id && !it.isEditable && it.isVisible }
                performClick(row, "local application details")
                awaitNode("local source directory") { it.text == text(Res.string.source_directory) }
                awaitNode("native local data directory") { it.text == text(Res.string.data_directory) }
                assertTrue(allText().contains(item.path))
                assertTrue(allText().contains(id))
                click("Manifest", "local package manifest")
                awaitNode("local manifest content") { it.text?.contains("<manifest") == true && it.text.contains(id) }
                report("local_package_details", "shared_routes_preserve_native_details_and_manifest")
            } finally {
                Prefs.set(com.ismartcoding.plain.preferences.PrefKeys.APP_HOME_FEATURES, previous)
                awaitValue("restored local Tools customization") { if (Prefs.appHomeFeatures.value == previous) true else null }
                assertEquals(previous, Prefs.appHomeFeatures.value)
            }
        }
    }

    @Test
    fun opensRemoteOnlyAppDetailsAndManifest() = runBlocking {
        val intent = android.content.Intent(instrumentation.targetContext, MainActivity::class.java)
            .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK or android.content.Intent.FLAG_ACTIVITY_CLEAR_TASK)
        ActivityScenario.launch<MainActivity>(intent).use {
            awaitNode("localized chat navigation") { it.contentDescription == text(Res.string.chat) }
            val peerId = checkNotNull(InstrumentationRegistry.getArguments().getString("managedPeerId"))
            val peer = checkNotNull(GraphqlApi.execute(Query.peers()).find { it.id == peerId })
            val remote = GraphqlApi.forPeer(peer)
            val localIds = GraphqlApi.execute(Query.packages("", 0, 1000, FileSortBy.NAME_ASC)).map { it.id }.toSet()
            val packages = remote.execute(Query.packages("", 0, 50, FileSortBy.NAME_ASC))
            val target = checkNotNull(packages.take(5).find { it.id !in localIds }) { "A visible target-only package is required" }
            openRemoteTools(peer.name)
            click(text(Res.string.apps), "remote apps")
            click(target.id, "target-only package row")
            awaitNode("existing application details") { it.text == text(Res.string.source_directory) }
            assertTrue(allText().contains(target.path))
            assertTrue(allText().contains(target.id))
            assertFalse(allText().contains(text(Res.string.launch)))
            assertFalse(allText().contains(text(Res.string.data_directory)))
            assertFalse(allText().contains(text(Res.string.settings)))
            click("Manifest", "target package manifest")
            awaitNode("target manifest content") { it.text?.contains("<manifest") == true && it.text.contains(target.id) }
            assertTrue(com.ismartcoding.plain.features.packages.PackagesClient.find(target.id) == null)
            report("remote_package_details", "target_only_package_and_manifest_verified")
        }
    }

    @Test
    fun requestsPermissionFromTheRemoteContentPage() = runBlocking {
        val intent = android.content.Intent(instrumentation.targetContext, MainActivity::class.java)
            .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK or android.content.Intent.FLAG_ACTIVITY_CLEAR_TASK)
        ActivityScenario.launch<MainActivity>(intent).use {
            awaitNode("localized chat navigation") { it.contentDescription == text(Res.string.chat) }
            val args = InstrumentationRegistry.getArguments()
            val peerId = checkNotNull(args.getString("managedPeerId"))
            val permission = com.ismartcoding.plain.features.web.AccessFeature.valueOf(checkNotNull(args.getString("managedAccessFeature")))
            val decision = checkNotNull(args.getString("managedAccessDecision"))
            val title = text(when (args.getString("managedContentFeature") ?: "FILES") {
                "FILES" -> Res.string.files
                "IMAGES" -> Res.string.images
                "VIDEOS" -> Res.string.videos
                "AUDIO" -> Res.string.audios
                "DOCS" -> Res.string.docs
                "APPS" -> Res.string.apps
                else -> error("Unsupported permission content fixture")
            })
            val peer = checkNotNull(GraphqlApi.execute(Query.peers()).find { it.id == peerId })
            val remote = GraphqlApi.forPeer(peer)
            awaitValue("target permission disabled") { if (permission !in remote.execute(Query.appAccess())) true else null }
            openRemoteTools(peer.name)
            click(title, "remote content requiring access")
            awaitNode("remote request permission button") { it.text == text(Res.string.request_permission) }
            assertFalse("Search must not query content before permission", uiNodes().any { it.isVisible && it.contentDescription == text(Res.string.search) })
            assertFalse("Folders must not query content before permission", uiNodes().any { it.isVisible && it.contentDescription == text(Res.string.folders) })
            assertFalse(allText().any { it.contains("no_permission") })
            click(text(Res.string.request_permission), "request target permission")
            if (decision == "APPROVE") {
                awaitValue("granted target permission") { if (permission in remote.execute(Query.appAccess())) true else null }
                awaitValue("permission action replaced by content") {
                    if (uiNodes().none { it.isVisible && it.text == text(Res.string.request_permission) }) true else null
                }
            } else {
                assertFalse(permission in remote.execute(Query.appAccess()))
                awaitNode("permission request remains available") { it.text == text(Res.string.request_permission) }
            }
            assertFalse(allText().any { it.contains("no_permission") })
            report("remote_permission_page", title + "_" + decision)
        }
    }

    @Test
    fun deniedRemoteFilesNeverDisplayTheLocalFiles() = runBlocking {
        ActivityScenario.launch(MainActivity::class.java).use {
            val id = checkNotNull(InstrumentationRegistry.getArguments().getString("managedPeerId"))
            val peer = checkNotNull(GraphqlApi.execute(Query.peers()).find { it.id == id })
            val pathsRequest = GraphqlRequest<ManagedAcceptancePaths>("query { app { appDir deviceName } }", field = "app")
            val remote = GraphqlApi.forPeer(peer)
            val target = remote.execute(pathsRequest)
            val local = GraphqlApi.execute(pathsRequest)
            GraphqlApi.execute(Query.files(local.appDir, "", FileSortBy.NAME_ASC, 0, 1))
            try {
                remote.execute(Query.files(target.appDir, "", FileSortBy.NAME_ASC, 0, 1))
                fail("The target must reject disabled file access")
            } catch (expected: IllegalStateException) { assertEquals("no_permission", expected.message) }
            openRemoteTools(peer.name)
            click(text(Res.string.files), "remote files")
            awaitNode("target permission request action") { it.text == text(Res.string.request_permission) }
            assertFalse(allText().any { it.contains("no_permission") })
            report("remote_file_denial", "verified_local_native_still_available")
        }
    }

    @Test
    fun sendsAndCleansAnOwnedChatMessage() = runBlocking {
        ActivityScenario.launch(MainActivity::class.java).use {
            val args = InstrumentationRegistry.getArguments()
            val target = checkNotNull(args.getString("managedPeerId"))
            val marker = checkNotNull(args.getString("managedChatMarker"))
            check(marker.startsWith("managed-chat-"))
            val peer = checkNotNull(GraphqlApi.execute(Query.peers()).find { it.id == target })
            assertTrue(peer.isPaired())
            val item = ChatClient.sendText(ChatTarget(target, ChatTargetType.PEER), marker)
            try {
                assertEquals(ChatStatus.SENT, item.status)
                report("chat_delivery", "SENT")
            } finally {
                val stored = ChatQueries.getChatItem(item.id)
                if ((stored?.messageContent?.value as? ChatMessage)?.text == marker) ChatClient.deleteOne(item.id)
                assertNull(ChatQueries.getChatItem(item.id))
            }
        }
    }

    @Test
    fun receivesAndCleansAnOwnedChatMessage() = runBlocking {
        ActivityScenario.launch(MainActivity::class.java).use {
            val args = InstrumentationRegistry.getArguments()
            val sender = checkNotNull(args.getString("managedPeerId"))
            val marker = checkNotNull(args.getString("managedChatMarker"))
            check(marker.startsWith("managed-chat-"))
            val item = awaitValue("delivered chat fixture") {
                ChatQueries.searchAsync(marker, 100, 0).find {
                    it.fromId == sender && (it.messageContent.value as? ChatMessage)?.text == marker
                }
            }
            ChatClient.deleteOne(item.id)
            assertNull(ChatQueries.getChatItem(item.id))
            report("chat_received", "verified_and_cleaned")
            delay(5_000)
        }
    }

    @Test
    fun cleansAnOwnedNoteFixture() = runBlocking {
        ActivityScenario.launch(MainActivity::class.java).use {
            val args = InstrumentationRegistry.getArguments()
            val id = checkNotNull(args.getString("managedFixtureId"))
            val title = checkNotNull(args.getString("managedFixtureTitle"))
            check(title.startsWith("managed-ui-"))
            val note = GraphqlApi.execute(Query.note(id))
            if (note != null) {
                assertEquals(title, note.title)
                GraphqlApi.execute(Mutation.trashNotes("ids:=$id"))
                GraphqlApi.execute(Mutation.deleteNotes("ids:=$id"))
            }
            assertNull(GraphqlApi.execute(Query.note(id)))
        }
    }

    @Test
    fun remoteCastCommandsAndStateReadStayOnTheTarget() = runBlocking {
        ActivityScenario.launch(MainActivity::class.java).use {
            val targetId = checkNotNull(InstrumentationRegistry.getArguments().getString("managedPeerId"))
            val peer = checkNotNull(GraphqlApi.execute(Query.peers()).find { it.id == targetId })
            val remote = GraphqlApi.forPeer(peer)
            val selection = "version items {path} currentUri playing"
            val state = GraphqlRequest<ManagedAcceptanceCastState>("query { dlnaSenderState { $selection } }", field = "dlnaSenderState")
            val localBefore = GraphqlApi.execute(state)
            val targetBefore = remote.execute(state)
            val marker = "/managed-cast-${UUID.randomUUID()}.mp3"
            val add = GraphqlRequest<ManagedAcceptanceCastState>(
                "mutation(\$path:String!){addDlnaItem(item:{path:\$path,title:\$path,type:VIDEO}){$selection}}",
                mapOf("path" to JsonHelper.jsonEncodeToElement(marker)), field = "addDlnaItem",
            )
            val remove = GraphqlRequest<ManagedAcceptanceCastState>(
                "mutation(\$path:String!){removeDlnaItem(path:\$path){$selection}}",
                mapOf("path" to JsonHelper.jsonEncodeToElement(marker)), field = "removeDlnaItem",
            )
            val updates = kotlinx.coroutines.channels.Channel<ManagedAcceptanceCastState>(8)
            val subscription = launch(kotlinx.coroutines.Dispatchers.IO) {
                com.ismartcoding.plain.rust.graphql.RustGraphqlSubscriptions.subscribePeerUpdates(
                    peer, listOf(com.ismartcoding.plain.rust.graphql.GraphqlOperation("subscription { dlnaSenderChanged { $selection } }")),
                ).collect { update ->
                    when (update) {
                        com.ismartcoding.plain.rust.graphql.SubscriptionUpdate.Attached -> Unit
                        is com.ismartcoding.plain.rust.graphql.SubscriptionUpdate.Failed -> throw update.error
                        is com.ismartcoding.plain.rust.graphql.SubscriptionUpdate.Data -> {
                            val response = update.value
                            check(response.errors.isEmpty()) { response.errors.joinToString { it.message } }
                            updates.send(JsonHelper.jsonDecodeFromElement(checkNotNull(checkNotNull(response.data)["dlnaSenderChanged"])))
                        }
                    }
                }
            }
            suspend fun nextState(): ManagedAcceptanceCastState = kotlinx.coroutines.withTimeout(15_000) { updates.receive() }
            try {
                assertEquals(targetBefore, nextState())
                val added = remote.execute(add)
                assertEquals(added, nextState())
                assertTrue(added.version > targetBefore.version)
                assertEquals(targetBefore.items + ManagedAcceptanceCastItem(marker), added.items)
                assertEquals(added, remote.execute(state))
                assertEquals(localBefore, GraphqlApi.execute(state))
            } finally {
                if (remote.execute(state).items.any { item -> item.path == marker }) remote.execute(remove)
                assertEquals(targetBefore.items, remote.execute(state).items)
                subscription.cancel()
                subscription.join()
                updates.close()
            }
            assertEquals(localBefore, GraphqlApi.execute(state))
            report("remote_cast_state", "encrypted_subscription_http_commands_and_cancellation_verified_controller_unchanged")
        }
    }

    @Test
    fun remoteCastDialogAndViewModelKeepCommandsAndLiveStateOnTheTarget() = runBlocking {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            awaitNode("chat navigation") { it.contentDescription == text(Res.string.chat) }
            val targetId = checkNotNull(InstrumentationRegistry.getArguments().getString("managedPeerId"))
            val peer = checkNotNull(GraphqlApi.execute(Query.peers()).find { it.id == targetId })
            val client = com.ismartcoding.plain.features.chat.peer.ManagedDeviceClient.load(peer)
            val source = com.ismartcoding.plain.rust.graphql.ContentSource.Remote(client)
            val selection = "version items {path} currentUri playing"
            val state = GraphqlRequest<ManagedAcceptanceCastState>("query { dlnaSenderState { $selection } }", field = "dlnaSenderState")
            val localBefore = GraphqlApi.execute(state)
            val targetBefore = client.api.execute(state)
            val marker = "/managed-cast-vm-${UUID.randomUUID()}.mp3"
            var model: com.ismartcoding.plain.ui.casting.CastViewModel? = null
            val remove = GraphqlRequest<ManagedAcceptanceCastState>(
                "mutation(\$path:String!){removeDlnaItem(path:\$path){$selection}}",
                mapOf("path" to JsonHelper.jsonEncodeToElement(marker)), field = "removeDlnaItem",
            )
            try {
                scenario.onActivity { activity ->
                    activity.setContent {
                        val vm = androidx.lifecycle.viewmodel.compose.viewModel<com.ismartcoding.plain.ui.casting.CastViewModel>(key = "owned-remote-cast") {
                            com.ismartcoding.plain.ui.casting.CastViewModel(source)
                        }
                        model = vm
                        androidx.compose.runtime.LaunchedEffect(Unit) { vm.showCastDialog.value = true }
                        com.ismartcoding.plain.ui.casting.CastDialog(vm)
                    }
                }
                awaitNode("production target casting dialog") { it.text == text(Res.string.cast_select_screen) }
                awaitValue("target discovery command") { client.api.execute(state).takeIf { it.version > targetBefore.version } }
                client.api.execute(GraphqlRequest<ManagedAcceptanceCastState>(
                    "mutation(\$path:String!){addDlnaItem(item:{path:\$path,title:\$path,type:VIDEO}){$selection}}",
                    mapOf("path" to JsonHelper.jsonEncodeToElement(marker)), field = "addDlnaItem",
                ))
                awaitValue("production ViewModel receives target subscription") { model?.items?.value?.find { it.path == marker } }
                scenario.onActivity { checkNotNull(model).removeCastItem(com.ismartcoding.plain.features.dlna.sender.CastItem(marker, marker, type = com.ismartcoding.plain.models.DlnaCastType.VIDEO)) }
                val removed = awaitValue("ViewModel command removes only target item") { client.api.execute(state).takeIf { value -> value.items.none { it.path == marker } } }
                scenario.onActivity { checkNotNull(model).showCastDialog.value = false }
                awaitValue("target discovery stops when dialog closes") { client.api.execute(state).takeIf { it.version > removed.version } }
                assertEquals(localBefore, GraphqlApi.execute(state))
                assertEquals(targetBefore.items, client.api.execute(state).items)
                report("remote_cast_viewmodel", "production_dialog_target_scan_subscription_queue_command_and_cleanup_local_unchanged")
            } finally {
                scenario.onActivity { model?.showCastDialog?.value = false }
                if (client.api.execute(state).items.any { it.path == marker }) client.api.execute(remove)
            }
        }
    }

    @Test
    fun freshManagedLoginStoresTheControllerOsMetadata() = runBlocking {
        ActivityScenario.launch(MainActivity::class.java).use {
            val controller = checkNotNull(InstrumentationRegistry.getArguments().getString("managedPeerId"))
            val request = GraphqlRequest<List<ManagedAcceptanceSession>>(
                "query { sessions { clientId osName osVersion appName appVersion } }", field = "sessions",
            )
            val session = awaitValue("management login session") {
                GraphqlApi.execute(request).find { it.clientId == controller }
            }
            assertEquals("Android", session.osName)
            assertTrue(session.osVersion.isNotBlank())
            assertEquals("PlainApp", session.appName)
            assertTrue(session.appVersion.isNotBlank())
            report("management_session_os", "controller_os_and_app_metadata_present")
        }
    }

    @Test
    fun unpairRequiresConfirmationAndPreservesChatHistory() = runBlocking {
        val device = com.ismartcoding.plain.models.NearbyDevice(
            id = "unpair-confirmation-${UUID.randomUUID()}", name = "Confirmation device", port = 8443, remoteAccess = true,
            signaturePublicKey = "AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=",
            deviceType = com.ismartcoding.plain.platform.system.DeviceType.PHONE,
            version = "4.0.0", platform = "Android", lastSeen = kotlin.time.Instant.fromEpochMilliseconds(0),
            status = com.ismartcoding.plain.features.nearby.PeerStatus.PAIRED,
        )
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                activity.setContent {
                    com.ismartcoding.plain.ui.theme.AppTheme(useDarkTheme = false) {
                        Box(Modifier.fillMaxSize().padding(32.dp)) {
                            com.ismartcoding.plain.ui.chat.components.NearbyPairedDeviceItem(
                                com.ismartcoding.plain.models.Peer(
                                    id = device.id, name = device.name, ip = "device.test", status = device.status,
                                    port = device.port, deviceType = device.deviceType,
                                    createdAt = kotlin.time.Instant.fromEpochMilliseconds(0), updatedAt = kotlin.time.Instant.fromEpochMilliseconds(0),
                                ), device, onPair = { error("Pairing is not part of this unpair test") },
                            )
                        }
                        com.ismartcoding.plain.ui.navigation.MainDialogs()
                    }
                }
            }
            try {
                awaitMainWindowFocus(scenario)
                repeat(2) { opening ->
                    assertFalse("Unpair must be hidden until More is opened", uiNodes().any { it.text == text(Res.string.unpair) })
                    click(text(Res.string.more), "open paired-device menu")
                    click(text(Res.string.unpair), "menu unpair opens confirmation")
                    awaitNode("chat history is kept") { it.text == text(Res.string.unpair_device_hint) }
                    assertFalse("Unpair must not offer history deletion", uiNodes().any { it.isCheckable })
                    assertNull(com.ismartcoding.plain.ui.components.DialogHelper.confirmation.value?.checkbox)
                    assertNull(com.ismartcoding.plain.ui.nearby.NearbyViewModel.itemStatus[device.id])
                    if (opening == 0) captureNavigation("unpair-confirmation")
                    click(text(Res.string.cancel), "cancel unpair")
                    awaitMainWindowFocus(scenario)
                    assertNull(com.ismartcoding.plain.ui.components.DialogHelper.confirmation.value)
                    assertNull(com.ismartcoding.plain.ui.nearby.NearbyViewModel.itemStatus[device.id])
                }
            } finally {
                instrumentation.runOnMainSync { com.ismartcoding.plain.ui.components.DialogHelper.confirmation.value = null }
            }
        }
    }

    @Test
    fun unpairsTheExpectedPeerWithoutDeletingMessages() = runBlocking {
        ActivityScenario.launch(MainActivity::class.java).use {
            val id = checkNotNull(InstrumentationRegistry.getArguments().getString("managedPeerId"))
            val before = com.ismartcoding.plain.features.chat.RustChatStore.getByPeerId(id).map { it.id to it.content }
            GraphqlApi.execute(Mutation.unpairPeer(id))
            val peer = checkNotNull(GraphqlApi.execute(Query.peers()).find { it.id == id })
            assertFalse(peer.isPaired())
            assertTrue(peer.token.isEmpty())
            assertEquals(before, com.ismartcoding.plain.features.chat.RustChatStore.getByPeerId(id).map { it.id to it.content })
        }
    }

    @Test
    fun pairsFromNearbyWithTheSelectedAccess() = runBlocking {
        ActivityScenario.launch(MainActivity::class.java).use {
            val args = InstrumentationRegistry.getArguments()
            val targetId = checkNotNull(args.getString("managedPeerId"))
            val mode = PairingMode.valueOf(checkNotNull(args.getString("managedPairMode")))
            val expectedName = args.getString("managedExpectedDeviceName")
            click(text(Res.string.chat), "chat navigation")
            click(text(Res.string.add), "add menu")
            click(text(Res.string.pair_device), "nearby navigation")
            val nearby = awaitValue("discovered target") { GraphqlApi.execute(Query.nearbyDevices()).find { it.id == targetId && (expectedName == null || it.name == expectedName) } }
            val pair = awaitValue("target pair action") {
                var candidate: UiNode? = null
                instrumentation.runOnMainSync {
                    val current = currentNodes()
                    val row = current.firstOrNull {
                        it.isVisible && it.semantic.config.getOrNull(SemanticsProperties.TestTag) == "nearby-device:$targetId"
                    }
                    candidate = row?.let { nodes(it).firstOrNull { child -> child.isVisible && child.text == text(if (nearby.remoteAccess == true) Res.string.pair else Res.string.pair_chat_only) } }
                }
                candidate
            }
            var pairAction = pair
            while (pairAction.semantic.config.getOrNull(SemanticsProperties.Role) != androidx.compose.ui.semantics.Role.Button && pairAction.parent != null) pairAction = checkNotNull(pairAction.parent)
            assertEquals(androidx.compose.ui.semantics.Role.Button, pairAction.semantic.config.getOrNull(SemanticsProperties.Role))
            assertTrue(pairAction.performAction(AccessibilityNodeInfo.ACTION_CLICK))
            if (nearby.remoteAccess == true) {
                awaitNode("pair dialog belongs to the expected device") { it.text == text(Res.string.pair_with_device).replace("%1\$s", nearby.name) }
                val label = text(if (mode == PairingMode.CHAT) Res.string.pair_chat_only else Res.string.pair_full_control)
                var choices = awaitNode("access choice") { it.text?.toString()?.contains(label) == true }
                while (choices.semantic.config.getOrNull(SemanticsProperties.Role) != androidx.compose.ui.semantics.Role.RadioButton && choices.parent != null) choices = checkNotNull(choices.parent)
                assertEquals(androidx.compose.ui.semantics.Role.RadioButton, choices.semantic.config.getOrNull(SemanticsProperties.Role))
                performClick(choices, "access radio")
                awaitNode("selected access radio") { it.text?.toString()?.contains(label) == true && it.isChecked }
                click(text(Res.string.pair_continue), "confirm pairing")
            } else {
                assertEquals("Remote access must be enabled for full control", PairingMode.CHAT, mode)
                assertFalse(uiNodes().any { it.overlay && it.text == text(Res.string.pair_full_control) })
            }
            awaitNode("waiting for the other device to confirm pairing") {
                it.overlay && it.text == text(Res.string.waiting_for_confirmation)
            }
            assertFalse(uiNodes().any { it.overlay && it.text == text(Res.string.pair_device) })
            var lastPhase: PairingStep? = null
            val terminal = awaitValue("pairing completion") {
                val state = com.ismartcoding.plain.ui.nearby.NearbyViewModel.pairingViews[targetId]
                if (state?.step != lastPhase) {
                    lastPhase = state?.step
                    report("pairing_phase", state?.step?.name.orEmpty())
                    state?.verificationCode?.let { report("pairing_code", it) }
                }
                state?.takeIf { it.step in setOf(PairingStep.SUCCEEDED, PairingStep.FAILED, PairingStep.CANCELED, PairingStep.PASSWORD_REQUIRED) }
            }
            assertEquals("Pairing error: ${terminal.error}", PairingStep.SUCCEEDED, terminal.step)
            val peer = awaitValue("paired record") { GraphqlApi.execute(Query.peers()).find { it.id == targetId && it.isPaired() } }
            assertEquals(mode == PairingMode.MANAGE, peer.token.isNotEmpty())
            if (mode == PairingMode.MANAGE) assertEquals(targetId, GraphqlApi.forPeer(peer).execute(identityRequest).clientId)
            click(text(Res.string.back), "back to chat list")
            click(text(Res.string.chat), "chat navigation")
            click(peer.name, "paired chat")
            assertFalse(allText().any { it == text(Res.string.remote_management) })
            report("pairing_result", mode.name + "_verified")
        }
    }

    @Test
    fun checksExistingPairingAccessFromChat() = runBlocking {
        ActivityScenario.launch(MainActivity::class.java).use {
            val args = InstrumentationRegistry.getArguments()
            val targetId = checkNotNull(args.getString("managedPeerId"))
            val mode = PairingMode.valueOf(checkNotNull(args.getString("managedPairMode")))
            val peer = checkNotNull(GraphqlApi.execute(Query.peers()).find { it.id == targetId })
            assertTrue(peer.isPaired())
            assertEquals(mode == PairingMode.MANAGE, peer.token.isNotEmpty())
            click(text(Res.string.chat), "chat navigation")
            awaitNode("paired device") { it.text == peer.name }
            assertFalse(allText().any { it == text(Res.string.pair_chat_only) })
            click(peer.name, "paired chat")
            if (mode == PairingMode.MANAGE) {
                assertFalse(allText().any { it == text(Res.string.remote_management) })
                assertEquals(targetId, GraphqlApi.forPeer(peer).execute(identityRequest).clientId)
            } else {
                assertFalse(allText().any { it == text(Res.string.remote_management) })
                try {
                    GraphqlApi.forPeer(peer).execute(identityRequest)
                    fail("Chat-only peer must not execute management requests")
                } catch (expected: IllegalStateException) {
                    assertEquals("no_permission", expected.message)
                }
            }
            report("existing_access_result", mode.name + "_verified")
        }
    }

    @Test
    fun approvesExpectedIncomingPairingOnTheRenderedPage() = runBlocking {
        ActivityScenario.launch(MainActivity::class.java).use {
            val args = InstrumentationRegistry.getArguments()
            val senderId = checkNotNull(args.getString("managedPeerId"))
            val mode = PairingMode.valueOf(checkNotNull(args.getString("managedPairMode")))
            awaitValue("expected incoming request") {
                if (mode == PairingMode.CHAT) MainViewModel.pendingPairingRequest.value?.takeIf { it.fromId == senderId }
                else MainViewModel.pendingLoginRequest.value?.takeIf { it.clientId == senderId }
            }
            if (mode == PairingMode.MANAGE) report("pairing_code", checkNotNull(MainViewModel.pendingLoginRequest.value).request.verificationCode)
            if (mode == PairingMode.CHAT) {
                awaitNode("incoming chat pairing page") { it.text == text(Res.string.pairing_request) }
                instrumentation.runOnMainSync {
                    currentNodes().firstOrNull { it.semantic.config.getOrNull(SemanticsActions.ScrollBy) != null }?.let { page ->
                        page.semantic.config.getOrNull(SemanticsActions.ScrollBy)?.action?.invoke(0f, page.boundsInWindow.height)
                    }
                }
            }
            click(text(Res.string.allow), "approve expected request")
            report("pairing_approval", mode.name)
            delay(args.getString("managedHoldMillis")?.toLong() ?: 90_000L)
        }
    }

    private fun report(key: String, value: String) = instrumentation.sendStatus(2, Bundle().apply { putString(key, value) })

    private suspend fun <T> awaitValue(role: String, timeoutMillis: Long = 90_000, value: suspend () -> T?): T {
        val deadline = System.nanoTime() + timeoutMillis * 1_000_000L
        while (System.nanoTime() < deadline) {
            value()?.let { return it }
            delay(200)
        }
        throw AssertionError("Timed out waiting for $role; visible text: ${allText()}")
    }

    @Test
    fun managesRemoteNoteThroughTheDeviceSelectorWithoutWritingLocalContent() = runBlocking {
        ActivityScenario.launch(MainActivity::class.java).use {
            val targetId = checkNotNull(InstrumentationRegistry.getArguments().getString("managedPeerId"))
            val peer = checkNotNull(GraphqlApi.execute(Query.peers()).find { it.id == targetId })
            check(peer.isPaired() && peer.token.isNotEmpty())
            val remote = GraphqlApi.forPeer(peer)
            val target = remote.execute(identityRequest)
            assertEquals(targetId, target.clientId)
            val marker = "managed-ui-${UUID.randomUUID()}"
            val note = remote.execute(Mutation.saveNote("", marker, "# $marker\n\nInitial $marker"))
            try {
                assertNull(GraphqlApi.execute(Query.note(note.id)))
                openRemoteTools(peer.name)
                awaitNode("target tools page") { it.text?.toString() == target.deviceName }
                val tools = allText()
                for (excluded in listOf(Res.string.sound_meter, Res.string.pomodoro_timer, Res.string.image_editor)) {
                    assertFalse("Local tool exposed for remote management", tools.contains(text(excluded)))
                }
                click(text(Res.string.notes), "remote notes")
                awaitNode("note fixture") { it.text?.toString()?.contains(marker) == true }
                click(marker, "remote note fixture")
                val paragraph = awaitNode("existing paragraph preview") { it.text?.contains("Initial $marker") == true }
                val point = paragraph.screenCenter
                val down = android.os.SystemClock.uptimeMillis()
                for (action in listOf(android.view.MotionEvent.ACTION_DOWN, android.view.MotionEvent.ACTION_UP)) {
                    val event = android.view.MotionEvent.obtain(down, android.os.SystemClock.uptimeMillis(), action, point.x, point.y, 0)
                    instrumentation.sendPointerSync(event)
                    event.recycle()
                }
                val field = awaitNode("remote note editor") { it.isEditable && it.text?.toString()?.contains("Initial $marker") == true }
                val edited = "Edited $marker"
                val args = Bundle().apply { putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, edited) }
                assertTrue(field.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args))
                awaitValue("persisted remote edit") { remote.execute(Query.note(note.id))?.takeIf { it.content.contains(edited) } }
                assertTrue(checkNotNull(remote.execute(Query.note(note.id))).content.contains(edited))
                click(text(Res.string.back), "return to remote notes")
                awaitValue("closed remote note editor") { if (uiNodes().none { it.isEditable }) true else null }
                assertNull(GraphqlApi.execute(Query.note(note.id)))
                openActions(marker)
                click(text(Res.string.trash), "trash remote note")
                awaitValue("trashed remote note") { remote.execute(Query.note(note.id))?.takeIf { it.deletedAt != null } }
                openNotesSidebar()
                selectDrawerItem(text(Res.string.trash), "remote trash list")
                awaitNode("trashed note row") { it.text == marker }
                openActions(marker)
                click(text(Res.string.restore), "restore remote note")
                awaitValue("restored remote note") { remote.execute(Query.note(note.id))?.takeIf { it.deletedAt == null } }
                openNotesSidebar()
                selectDrawerItem(text(Res.string.all), "active remote notes list")
                awaitNode("restored note row") { it.text == marker }
                openActions(marker)
                click(text(Res.string.trash), "trash remote note again")
                awaitValue("second remote trash") { remote.execute(Query.note(note.id))?.takeIf { it.deletedAt != null } }
                openNotesSidebar()
                selectDrawerItem(text(Res.string.trash), "remote trash list")
                awaitNode("trashed note for permanent deletion") { it.text == marker }
                openActions(marker)
                click(text(Res.string.delete), "delete remote note permanently")
                awaitValue("removed remote note") { if (remote.execute(Query.note(note.id)) == null) true else null }
                assertNull(GraphqlApi.execute(Query.note(note.id)))
                report("remote_note_result", "edit_trash_restore_delete_verified_local_absent")
            } finally {
                val remoteNote = remote.execute(Query.note(note.id))
                if (remoteNote?.title == marker) {
                    remote.execute(Mutation.trashNotes("ids:=${note.id}"))
                    remote.execute(Mutation.deleteNotes("ids:=${note.id}"))
                }
                val localNote = GraphqlApi.execute(Query.note(note.id))
                if (localNote?.title == marker) {
                    GraphqlApi.execute(Mutation.trashNotes("ids:=${note.id}"))
                    GraphqlApi.execute(Mutation.deleteNotes("ids:=${note.id}"))
                }
                assertNull(remote.execute(Query.note(note.id)))
            }
        }
    }

    private suspend fun assertNoteImageRendered(scenario: ActivityScenario<MainActivity>, colorTolerance: Int = 0) {
        awaitValue("note image rendered in the current window") {
            val capture = kotlinx.coroutines.CompletableDeferred<android.graphics.Bitmap>()
            scenario.onActivity { activity ->
                val decor = activity.window.decorView
                val bitmap = android.graphics.Bitmap.createBitmap(decor.width, decor.height, android.graphics.Bitmap.Config.ARGB_8888)
                android.view.PixelCopy.request(activity.window, bitmap, { result ->
                    if (result == android.view.PixelCopy.SUCCESS) capture.complete(bitmap)
                    else {
                        bitmap.recycle()
                        capture.completeExceptionally(AssertionError("Window pixel copy failed: $result"))
                    }
                }, android.os.Handler(android.os.Looper.getMainLooper()))
            }
            val screen = kotlinx.coroutines.withTimeout(5000) { capture.await() }
            var matching = 0
            for (y in 0 until screen.height step 4) for (x in 0 until screen.width step 4) {
                val pixel = screen.getPixel(x, y)
                if (android.graphics.Color.red(pixel) >= 255 - colorTolerance && android.graphics.Color.green(pixel) <= colorTolerance && android.graphics.Color.blue(pixel) >= 255 - colorTolerance) matching++
            }
            screen.recycle()
            if (matching >= 64) true else null
        }
    }

    private fun openRemoteTools(peerName: String) {
        click(text(Res.string.chat), "chat navigation")
        click(text(Res.string.select_a_device), "device selector")
        val peer = awaitNode("paired device") { it.text == peerName }
        val row = generateSequence(peer) { it.parent }.first { node ->
            nodes(node).any { it.text == text(Res.string.nearby_switch_device) }
        }
        performClick(nodes(row).first { it.text == text(Res.string.nearby_switch_device) }, "switch to paired device")
        click(text(Res.string.tools), "selected device tools")
    }

    private suspend fun openRemoteNoteImageEditor(peerName: String, noteTitle: String) {
        openRemoteTools(peerName)
        click(text(Res.string.notes), "remote notes")
        click(noteTitle, "owned remote note")
        val paragraph = awaitNode("editable note preview") { it.text?.contains("Initial $noteTitle") == true }
        val point = paragraph.screenCenter
        touch(point.x, point.y)
        awaitNode("note editor") { it.isEditable }
        click(text(Res.string.md_insert), "insert toolbar")
        click(text(Res.string.image), "insert image")
        awaitNode("image insert dialog") { it.text == text(Res.string.insert_image) }
    }

    @Test
    fun resourceDownloadsShowProgressAndCancelWithoutPublishingPartialFiles() = runBlocking {
        val context = instrumentation.targetContext
        val intent = android.content.Intent(context, MainActivity::class.java)
            .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK or android.content.Intent.FLAG_ACTIVITY_CLEAR_TASK)
        ActivityScenario.launch<MainActivity>(intent).use {
            awaitNode("chat navigation") { it.contentDescription == text(Res.string.chat) }
            val bytes = ByteArray(128 * 1024) { (it % 251).toByte() }
            val downloads = java.io.File(context.cacheDir, "resource_downloads")
            for (cancel in listOf(true, false)) {
                val marker = "managed-download-${UUID.randomUUID()}"
                val directory = java.io.File(context.cacheDir, marker)
                val before = downloads.list()?.toSet().orEmpty()
                val firstChunk = kotlinx.coroutines.CompletableDeferred<Unit>()
                val complete = kotlinx.coroutines.CompletableDeferred<Unit>()
                val server = java.net.ServerSocket(0, 1, java.net.InetAddress.getByName("127.0.0.1"))
                val serving = async(kotlinx.coroutines.Dispatchers.IO) {
                    try { server.accept().use { connection ->
                        val input = connection.getInputStream().bufferedReader()
                        while (input.readLine()?.isNotEmpty() == true) { }
                        val output = connection.getOutputStream()
                        output.write("HTTP/1.1 200 OK\r\nContent-Length: ${bytes.size}\r\nContent-Type: application/octet-stream\r\nConnection: close\r\n\r\n".toByteArray())
                        output.write(bytes, 0, bytes.size / 2)
                        output.flush()
                        firstChunk.complete(Unit)
                        complete.await()
                        if (!cancel) { output.write(bytes, bytes.size / 2, bytes.size / 2); output.flush() }
                    } } catch (error: java.net.SocketException) {
                        if (!server.isClosed) throw error
                    }
                }
                val operation = async {
                    com.ismartcoding.plain.platform.media.savePreviewMedia(
                        com.ismartcoding.plain.ui.media.viewer.PreviewItem(marker, "http://127.0.0.1:${server.localPort}/$marker.pdf"), directory.path,
                    )
                }
                try {
                    kotlinx.coroutines.withTimeout(10000) { firstChunk.await() }
                    awaitNode("visible download file name") { it.text == "$marker.pdf" }
                    awaitNode("visible received and total bytes") { it.text?.contains(" / ") == true }
                    assertFalse(directory.exists())
                    if (cancel) {
                        click(text(Res.string.cancel), "cancel resource download")
                        kotlinx.coroutines.withTimeout(10000) { operation.join() }
                        assertTrue("Canceled download must not return", operation.isCancelled)
                        assertFalse(directory.exists())
                    } else {
                        complete.complete(Unit)
                        kotlinx.coroutines.withTimeout(10000) { operation.await() }
                        assertArrayEquals(bytes, java.io.File(directory, "$marker.pdf").readBytes())
                    }
                    awaitValue("download files released") {
                        if (before == downloads.list()?.toSet().orEmpty()) true else null
                    }
                } finally {
                    complete.complete(Unit)
                    operation.cancel()
                    server.close()
                    serving.cancel()
                    if (directory.exists()) check(directory.deleteRecursively())
                }
            }
            report("resource_download", "progress_cancel_partial_cleanup_and_complete_bytes_verified")
        }
    }

    @Test
    fun localFileReplacementStillUsesNativeChunks() = runBlocking {
        ActivityScenario.launch(MainActivity::class.java).use {
            val paths = GraphqlApi.execute(GraphqlRequest<ManagedAcceptancePaths>("query { app { appDir deviceName } }", field = "app"))
            val directory = paths.appDir.trimEnd('/') + "/managed-local-file-" + UUID.randomUUID()
            val path = "$directory/owned.txt"
            GraphqlApi.execute(Mutation.fileWrite(FileWriteAction.CREATE_DIRECTORY, directory, "", false))
            try {
                GraphqlApi.execute(Mutation.fileWrite(FileWriteAction.WRITE_TEXT, path, "before", false))
                val bytes = ByteArray(2 * 1024 * 1024 + 3) { (it % 251).toByte() }
                assertTrue(com.ismartcoding.plain.features.files.FilesClient.writeChunks(
                    path, bytes.asSequence().chunked(65537).map { it.toByteArray() }.iterator(),
                ))
                assertArrayEquals(bytes, java.io.File(path).readBytes())
                assertEquals(bytes.size.toLong(), checkNotNull(GraphqlApi.execute(Query.fileInfo(path))).size)
                report("local_file_chunks", "native_replace_exact_bytes_verified")
            } finally {
                GraphqlApi.execute(Mutation.deleteFiles(listOf(directory)))
                assertFalse(java.io.File(directory).exists())
            }
        }
    }

    @Test
    fun localNoteImageImportStillUsesTheNativeStore() = runBlocking {
        val intent = android.content.Intent(instrumentation.targetContext, MainActivity::class.java)
            .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK or android.content.Intent.FLAG_ACTIVITY_CLEAR_TASK)
        ActivityScenario.launch<MainActivity>(intent).use { scenario ->
            awaitNode("local tools navigation") { it.contentDescription == text(Res.string.tools) }
            val marker = "managed-local-image-${UUID.randomUUID()}"
            val paths = GraphqlApi.execute(GraphqlRequest<ManagedAcceptancePaths>("query { app { appDir deviceName } }", field = "app"))
            val permissionSnapshot = Prefs.apiAccessFeatures.value
            val picked = java.io.File(instrumentation.targetContext.cacheDir, "$marker.png")
            val bitmap = android.graphics.Bitmap.createBitmap(64, 64, android.graphics.Bitmap.Config.ARGB_8888)
            bitmap.eraseColor(android.graphics.Color.MAGENTA)
            picked.outputStream().use { check(bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it)) }
            bitmap.recycle()
            val note = GraphqlApi.execute(Mutation.saveNote("", marker, "Initial $marker"))
            var reference: String? = null
            val exported = java.io.File(instrumentation.targetContext.cacheDir, "$marker-export")
            assertFalse(exported.exists())
            try {
                click(text(Res.string.tools), "local tools")
                click(text(Res.string.notes), "local notes")
                click(marker, "owned local note")
                val paragraph = awaitNode("local note preview") { it.text?.contains("Initial $marker") == true }
                touch(paragraph.screenCenter.x, paragraph.screenCenter.y)
                awaitNode("local note editor") { it.isEditable }
                click(text(Res.string.md_insert), "local insert toolbar")
                click(text(Res.string.image), "local image dialog")
                awaitNode("local browse needs no remote authorization") { it.text == text(Res.string.browse) }
                assertFalse(allText().contains(text(Res.string.request_permission)))
                com.ismartcoding.plain.lib.sendEvent(com.ismartcoding.plain.events.PickFileResultEvent(
                    com.ismartcoding.plain.features.files.PickFileTag.EDITOR,
                    com.ismartcoding.plain.features.files.PickFileType.IMAGE,
                    setOf(androidx.core.content.FileProvider.getUriForFile(instrumentation.targetContext, instrumentation.targetContext.packageName + ".provider", picked).toString()),
                ))
                reference = awaitNode("native image reference") { it.isEditable && it.text?.startsWith("app://note-images/$marker") == true }.text
                val imageReference = checkNotNull(reference)
                click(text(Res.string.confirm), "insert native image")
                awaitValue("native note image saved") { GraphqlApi.execute(Query.note(note.id))?.takeIf { it.content.contains(imageReference) } }
                val localPath = paths.appDir.trimEnd('/') + "/" + imageReference.removePrefix("app://")
                assertEquals(picked.length(), java.io.File(localPath).length())
                assertEquals(permissionSnapshot, Prefs.apiAccessFeatures.value)
                click(text(Res.string.view), "view local note image")
                assertNoteImageRendered(scenario)
                com.ismartcoding.plain.platform.media.savePreviewMedia(
                    com.ismartcoding.plain.ui.media.viewer.PreviewItem(marker, localPath, picked.length()), exported.path,
                )
                val saved = java.io.File(exported, java.io.File(localPath).name)
                assertArrayEquals(picked.readBytes(), saved.readBytes())
                assertArrayEquals(picked.readBytes(), java.io.File(localPath).readBytes())
                report("local_note_image", "native_store_import_render_and_export_without_remote_permission")
            } finally {
                if (exported.exists()) check(exported.deleteRecursively())
                GraphqlApi.execute(Mutation.trashNotes("ids:=${note.id}"))
                GraphqlApi.execute(Mutation.deleteNotes("ids:=${note.id}"))
                reference?.let { check(java.io.File(paths.appDir, it.removePrefix("app://")).delete()) }
                check(picked.delete())
            }
        }
    }

    @Test
    fun requestsTargetStorageAccessFromTheNoteImageEditor() = runBlocking {
        val intent = android.content.Intent(instrumentation.targetContext, MainActivity::class.java)
            .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK or android.content.Intent.FLAG_ACTIVITY_CLEAR_TASK)
        ActivityScenario.launch<MainActivity>(intent).use {
            awaitNode("chat navigation") { it.contentDescription == text(Res.string.chat) }
            val args = InstrumentationRegistry.getArguments()
            val peer = checkNotNull(GraphqlApi.execute(Query.peers()).find { it.id == args.getString("managedPeerId") })
            val remote = GraphqlApi.forPeer(peer)
            val permission = com.ismartcoding.plain.features.web.AccessFeature.FILES
            awaitValue("target storage access disabled") { if (permission !in remote.execute(Query.appAccess())) true else null }
            val marker = "managed-image-permission-${UUID.randomUUID()}"
            val note = remote.execute(Mutation.saveNote("", marker, "Initial $marker"))
            try {
                openRemoteNoteImageEditor(peer.name, marker)
                awaitNode("image upload permission action") { it.text == text(Res.string.request_permission) }
                assertFalse(allText().any { it.contains("no_permission") })
                click(text(Res.string.request_permission), "request image upload access")
                if (args.getString("managedAccessDecision") == "APPROVE") {
                    awaitNode("image browse restored after consent") { it.text == text(Res.string.browse) }
                    assertTrue(permission in remote.execute(Query.appAccess()))
                } else {
                    awaitNode("permission remains available after rejection") { it.text == text(Res.string.request_permission) }
                    assertFalse(permission in remote.execute(Query.appAccess()))
                }
                assertTrue(allText().contains(text(Res.string.insert_image)))
                assertFalse(allText().any { it.contains("no_permission") })
                report("remote_note_image_permission", "editor_preserved_with_target_consent")
            } finally {
                remote.execute(Mutation.trashNotes("ids:=${note.id}"))
                remote.execute(Mutation.deleteNotes("ids:=${note.id}"))
            }
        }
    }

    @Test
    fun rectangularThumbnailsKeepTheirRatioInsideSquareCells() = runBlocking {
        val context = instrumentation.targetContext
        val intent = android.content.Intent(context, MainActivity::class.java)
            .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK or android.content.Intent.FLAG_ACTIVITY_CLEAR_TASK)
        ActivityScenario.launch<MainActivity>(intent).use { scenario ->
            awaitNode("chat navigation") { it.contentDescription == text(Res.string.chat) }
            for ((width, height, extension) in listOf(Triple(900, 300, "png"), Triple(300, 900, "png"), Triple(900, 300, "svg"), Triple(300, 900, "svg"))) {
                val file = java.io.File(context.cacheDir, "thumbnail-ratio-${UUID.randomUUID()}.$extension")
                val bitmap = android.graphics.Bitmap.createBitmap(width, height, android.graphics.Bitmap.Config.ARGB_8888)
                bitmap.eraseColor(android.graphics.Color.MAGENTA)
                try {
                    if (extension == "svg") {
                        file.writeText("""<svg xmlns="http://www.w3.org/2000/svg" width="$width" height="$height" viewBox="0 0 $width $height"><rect width="$width" height="$height" fill="#ff00ff"/></svg>""")
                    } else {
                        file.outputStream().use { output -> check(bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, output)) }
                    }
                    val thumbnail = checkNotNull(com.ismartcoding.plain.ui.media.thumbnail.ThumbnailGenerator.getBitmapAsync(
                        context, file, 256, 256, centerCrop = false,
                    ))
                    try {
                        assertEquals(width.toFloat() / height, thumbnail.width.toFloat() / thumbnail.height, 0.03f)
                    } finally { thumbnail.recycle() }
                    var item: com.ismartcoding.plain.ui.media.viewer.previewer.TransformItemState? = null
                    scenario.onActivity { activity ->
                        activity.setContent {
                            androidx.compose.runtime.key(file.path) {
                                val state = com.ismartcoding.plain.ui.media.viewer.previewer.rememberTransformItemState()
                                item = state
                                com.ismartcoding.plain.ui.media.viewer.previewer.TransformImageViewWithUri(
                                    modifier = Modifier.width(160.dp).height(160.dp),
                                    path = file.path, fileName = file.name, key = file.path,
                                    itemState = state,
                                    previewerState = com.ismartcoding.plain.ui.media.viewer.previewer.rememberPreviewerState(pageCount = { 1 }),
                                    widthPx = 256,
                                )
                            }
                        }
                    }
                    awaitValue("rectangular image decoded inside square cell") {
                        var ready = false
                        scenario.onActivity {
                            val state = item
                            val size = state?.intrinsicSize
                            val bounds = state?.bounds
                            if (bounds != null && size != null) {
                                assertEquals(bounds.width, bounds.height, 0f)
                                assertEquals(width.toFloat() / height, size.width / size.height, 0.03f)
                                ready = true
                            }
                        }
                        if (ready) true else null
                    }
                    assertNoteImageRendered(scenario)
                } finally { bitmap.recycle(); check(file.delete()) }
            }
            report("thumbnail_ratio", "png_and_svg_landscape_and_portrait_preserved_inside_square_cells")
        }
    }

    @Test
    fun remoteNoteImagesAreUploadedToTheTargetStore() = runBlocking {
        val intent = android.content.Intent(instrumentation.targetContext, MainActivity::class.java)
            .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK or android.content.Intent.FLAG_ACTIVITY_CLEAR_TASK)
        ActivityScenario.launch<MainActivity>(intent).use { scenario ->
            awaitNode("chat navigation") { it.contentDescription == text(Res.string.chat) }
            val peerId = checkNotNull(InstrumentationRegistry.getArguments().getString("managedPeerId"))
            val peer = checkNotNull(GraphqlApi.execute(Query.peers()).find { it.id == peerId })
            val remote = GraphqlApi.forPeer(peer)
            val marker = "managed-image-${UUID.randomUUID()}"
            val targetPaths = remote.execute(GraphqlRequest<ManagedAcceptancePaths>("query { app { appDir deviceName } }", field = "app"))
            val localPaths = GraphqlApi.execute(GraphqlRequest<ManagedAcceptancePaths>("query { app { appDir deviceName } }", field = "app"))
            val localImages = java.io.File(localPaths.appDir, "note-images")
            fun imageNames() = if (localImages.exists()) checkNotNull(localImages.list()).toSet() else emptySet()
            val beforeImages = imageNames()
            val picked = java.io.File(instrumentation.targetContext.cacheDir, "$marker.png")
            val bitmap = android.graphics.Bitmap.createBitmap(512, 512, android.graphics.Bitmap.Config.ARGB_8888)
            bitmap.eraseColor(android.graphics.Color.MAGENTA)
            val qrValue = "managed-image-${UUID.randomUUID()}"
            val qrBitmap = com.ismartcoding.plain.ui.qrcode.generateQrCode(qrValue, 384, 384).asAndroidBitmap()
            android.graphics.Canvas(bitmap).drawBitmap(qrBitmap, 64f, 64f, null)
            qrBitmap.recycle()
            picked.outputStream().use { output -> check(bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, output)) }
            bitmap.recycle()
            val note = remote.execute(Mutation.saveNote("", marker, "Initial $marker"))
            var reference: String? = null
            var attachment: com.ismartcoding.plain.models.AppFile? = null
            var messageId: String? = null
            var savedImage: String? = null
            val downloaded = java.io.File(instrumentation.targetContext.cacheDir, "resource_downloads")
            val beforeDownloads = downloaded.list()?.toSet().orEmpty()
            var failure: Throwable? = null
            try {
                openRemoteNoteImageEditor(peer.name, marker)
                com.ismartcoding.plain.lib.sendEvent(com.ismartcoding.plain.events.PickFileResultEvent(
                    com.ismartcoding.plain.features.files.PickFileTag.EDITOR,
                    com.ismartcoding.plain.features.files.PickFileType.IMAGE,
                    setOf(androidx.core.content.FileProvider.getUriForFile(instrumentation.targetContext, instrumentation.targetContext.packageName + ".provider", picked).toString()),
                ))
                reference = awaitNode("target stored image reference") { it.isEditable && it.text?.startsWith("app://note-images/") == true }.text
                val imageReference = checkNotNull(reference)
                report("owned_note_image_reference", imageReference)
                click(text(Res.string.confirm), "insert target image")
                awaitValue("remote note image saved") { remote.execute(Query.note(note.id))?.takeIf { it.content.contains(imageReference) } }
                assertEquals(picked.length(), checkNotNull(remote.execute(Query.fileInfo(imageReference))).size)
                val fileQuery = "text:" + imageReference.substringAfterLast('/')
                assertEquals(0, remote.execute(Query.appFileCount(fileQuery)))
                assertEquals(0, GraphqlApi.execute(Query.appFileCount(fileQuery)))
                val copied = com.ismartcoding.plain.features.chat.peer.ManagedDeviceClient.load(peer).importAttachment(picked.absolutePath, "$marker.png", "image/png")
                attachment = copied
                val content = com.ismartcoding.plain.features.chat.models.MessageContent(
                    com.ismartcoding.plain.features.chat.models.MessageType.MESSAGE,
                    ChatMessage(items = listOf(com.ismartcoding.plain.features.chat.models.ChatMessageAttachment(
                        com.ismartcoding.plain.features.chat.models.ChatAttachmentType.IMAGE, com.ismartcoding.plain.features.chat.models.MessageFile(
                        uri = "fid:" + copied.realPath.substringAfterLast('/'), size = copied.size, fileName = "$marker.png",
                    )))),
                )
                val sent = remote.execute(Mutation.sendChatItems(listOf("peer:local"), com.ismartcoding.plain.models.ChatContentInput.from(content))).single()
                messageId = sent.id
                remote.execute(Mutation.deleteChatItems("ids:${sent.id}"))
                messageId = null
                attachment = null
                assertEquals(picked.length(), checkNotNull(remote.execute(Query.fileInfo(imageReference))).size)
                assertTrue(checkNotNull(remote.execute(Query.note(note.id))).content.contains(imageReference))
                assertEquals(beforeImages, imageNames())
                assertNull(GraphqlApi.execute(Query.note(note.id)))
                click(text(Res.string.view), "read saved note")
                assertNoteImageRendered(scenario)
                click(imageReference, "preview the remote note image")
                val preview = awaitValue("target-scoped preview item") {
                    com.ismartcoding.plain.ui.media.MediaPreviewData.items.firstOrNull { it.path == imageReference }
                }
                assertTrue(preview.source is com.ismartcoding.plain.rust.graphql.ContentSource.Remote)
                val targetSource = preview.source as com.ismartcoding.plain.rust.graphql.ContentSource.Remote
                assertEquals(qrValue, com.ismartcoding.plain.ui.platform.media.tryDecodeQrCode(imageReference, preview.source))
                val output = targetSource.info.downloadsDir.trimEnd('/') + "/" + imageReference.substringAfterLast('/')
                assertEquals(0L, checkNotNull(remote.execute(Query.fileInfo(output))).size)
                savedImage = output
                click(text(Res.string.save), "save remote image")
                click(text(Res.string.download_to_downloads), "save to target Downloads")
                awaitValue("image saved on the target") {
                    checkNotNull(remote.execute(Query.fileInfo(output))).size.takeIf { it == picked.length() }
                }
                assertEquals(beforeDownloads, downloaded.list()?.toSet().orEmpty())
                assertEquals(beforeImages, imageNames())
                assertEquals(picked.length(), checkNotNull(remote.execute(Query.fileInfo(imageReference))).size)
                report("remote_note_image", "target_store_preview_and_target_save_verified_local_absent")
            } catch (error: Throwable) {
                failure = error
                throw error
            } finally {
                try {
                    remote.execute(Mutation.trashNotes("ids:=${note.id}"))
                    remote.execute(Mutation.deleteNotes("ids:=${note.id}"))
                    messageId?.let { remote.execute(Mutation.deleteChatItems("ids:${it}")) }
                    if (messageId == null) attachment?.let { remote.execute(Mutation.releaseAppFile(it.id)) }
                    savedImage?.let { remote.execute(Mutation.deleteFiles(listOf(it))) }
                    reference?.let { remote.execute(Mutation.deleteFiles(listOf(targetPaths.appDir.trimEnd('/') + "/" + it.removePrefix("app://")))) }
                    check(picked.delete())
                } catch (cleanup: Throwable) {
                    if (failure == null) throw cleanup
                    failure.addSuppressed(cleanup)
                }
            }
        }
    }

    @Test
    fun remoteAudioUsesTheTargetQueueAndFsWithLocalRendering() = runBlocking {
        val intent = android.content.Intent(instrumentation.targetContext, MainActivity::class.java)
            .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK or android.content.Intent.FLAG_ACTIVITY_CLEAR_TASK)
        ActivityScenario.launch<MainActivity>(intent).use {
            awaitNode("chat navigation") { it.contentDescription == text(Res.string.chat) }
            val args = InstrumentationRegistry.getArguments()
            val peerId = checkNotNull(args.getString("managedPeerId"))
            val prefix = checkNotNull(args.getString("managedAudioPrefix"))
            require(prefix.startsWith("managed-acceptance-"))
            val peer = checkNotNull(GraphqlApi.execute(Query.peers()).find { it.id == peerId })
            val remote = GraphqlApi.forPeer(peer)
            val type = com.ismartcoding.plain.platform.system.DataType.AUDIO
            val tracks = remote.execute(Query.mediaRows(type, "text:$prefix trash:false", 10, 0, com.ismartcoding.plain.models.mediaSortBy(type, "UPDATED_AT_DESC")))
                .filterIsInstance<com.ismartcoding.plain.models.Audio>().sortedBy { it.title }
            assertEquals("Two owned MP3 fixtures must be scanned on the target", 2, tracks.size)
            require(tracks.all { it.path.substringAfterLast('/').startsWith(prefix) && it.path.endsWith(".mp3") })
            val nativeQueue = GraphqlApi.execute(Query.audioQueueItems(0, 10000, ""))
            val nativePlayback = GraphqlApi.execute(Query.audioPlayback())
            val targetQueue = remote.execute(Query.audioQueueItems(0, 10000, ""))
            val targetPlayback = remote.execute(Query.audioPlayback())
            var controllerPlaying = false
            instrumentation.runOnMainSync { controllerPlaying = com.ismartcoding.plain.platform.media.AndroidAudioPlayer.isPlaying() }
            assertFalse("Controller player must be idle before acceptance", controllerPlaying)
            val targetMode = com.ismartcoding.plain.models.audioPlayMode(remote.execute(Query.prefs(listOf("audio_play_mode"))))
            val historyQuery = "type:AUDIO ids:" + tracks.joinToString(",") { it.id }
            val nativeHistory = GraphqlApi.execute(Query.mediaPlayHistory(historyQuery, 0, 100))
            val previousSelection = targetPlayback.mediaId?.takeIf { id ->
                remote.execute(Query.mediaRows(type, "ids:=$id", 1, 0, com.ismartcoding.plain.models.mediaSortBy(type, "UPDATED_AT_DESC"))).any { it.id == id }
            }
            var failure: Throwable? = null
            val nativeMode = com.ismartcoding.plain.Prefs.audioPlayMode.value
            val nativeSpeed = com.ismartcoding.plain.Prefs.audioPlaybackSpeed.value
            try {
                remote.execute(Mutation.updateAudioPlayMode(com.ismartcoding.plain.features.audio.MediaPlayMode.REPEAT))
                openRemoteTools(peer.name)
                click(text(Res.string.audios), "remote audio library")
                assertFalse("Granted remote storage must not flash the request-permission page", allText().contains(text(Res.string.remote_permission_required)))
                click(text(Res.string.view_all), "all remote audio", firstMatch = true)
                var playbackStartedAt = 0L
                click(tracks.first().title, "target MP3 fixture", onClick = { playbackStartedAt = android.os.SystemClock.elapsedRealtime() })
                awaitValue("current phone is rendering remote audio") {
                    var playing = false
                    instrumentation.runOnMainSync { playing = com.ismartcoding.plain.platform.media.AndroidAudioPlayer.isPlaying() }
                    if (playing) true else null
                }
                val playbackStartMs = android.os.SystemClock.elapsedRealtime() - playbackStartedAt
                report("remote_audio_start_ms", playbackStartMs.toString())
                args.getString("managedAudioStartLimitMs")?.toLong()?.let { limit ->
                    assertTrue("Remote audio took ${playbackStartMs}ms; limit ${limit}ms", playbackStartMs <= limit)
                }
                var sdkPath = ""
                instrumentation.runOnMainSync { sdkPath = com.ismartcoding.plain.platform.media.createAudioPlayer().currentPath }
                assertTrue("Renderer must read target /fs", sdkPath.startsWith(peer.getBaseUrl().trimEnd('/') + "/fs?"))
                awaitValue("remote playing history") { remote.execute(Query.mediaPlayHistory(historyQuery, 0, 100)).firstOrNull { it.mediaId == tracks.first().id } }
                remote.execute(Mutation.addAudioToQueue("ids:=" + tracks.last().id))
                com.ismartcoding.plain.features.audio.AudioCommands.command(com.ismartcoding.plain.models.AudioCommand.NEXT)
                awaitValue("target next-track selection") { remote.execute(Query.audioPlayback()).takeIf { it.mediaId == tracks.last().id } }
                awaitValue("next track actually started") { remote.execute(Query.mediaPlayHistory(historyQuery, 0, 100)).firstOrNull { it.mediaId == tracks.last().id } }
                com.ismartcoding.plain.features.audio.AudioCommands.command(com.ismartcoding.plain.models.AudioCommand.SEEK, 10_000)
                awaitValue("current phone seek") {
                    var position = 0L
                    instrumentation.runOnMainSync { position = com.ismartcoding.plain.platform.media.audioPlayerProgress() }
                    if (position >= 10_000) true else null
                }
                com.ismartcoding.plain.features.audio.AudioCommands.command(com.ismartcoding.plain.models.AudioCommand.PAUSE)
                awaitValue("target progress record") { remote.execute(Query.mediaPlayHistory(historyQuery, 0, 100)).firstOrNull { it.mediaId == tracks.last().id && it.positionMs >= 10_000 } }
                assertEquals(nativeQueue, GraphqlApi.execute(Query.audioQueueItems(0, 10000, "")))
                assertEquals(nativePlayback, GraphqlApi.execute(Query.audioPlayback()))
                assertEquals(nativeHistory, GraphqlApi.execute(Query.mediaPlayHistory(historyQuery, 0, 100)))
                assertEquals(nativeMode, com.ismartcoding.plain.Prefs.audioPlayMode.value)
                assertEquals(nativeSpeed, com.ismartcoding.plain.Prefs.audioPlaybackSpeed.value)
                report("remote_audio", "target_queue_history_fs_and_controller_playback_verified_local_unchanged")
            } catch (error: Throwable) {
                failure = error
                throw error
            } finally {
                try {
                    if (com.ismartcoding.plain.features.audio.AudioCommands.output.value.source is com.ismartcoding.plain.rust.graphql.ContentSource.Remote) {
                        com.ismartcoding.plain.features.audio.AudioCommands.command(com.ismartcoding.plain.models.AudioCommand.PAUSE)
                    }
                    tracks.forEach { remote.execute(Mutation.removeAudioFromQueue(it.id)) }
                    remote.execute(Mutation.deleteFiles(tracks.map { it.path }))
                    remote.execute(Mutation.updateAudioPlayMode(targetMode))
                    previousSelection?.let { remote.execute(Mutation.selectAudio(it)) }
                    assertEquals(targetQueue.map { it.mediaId }, remote.execute(Query.audioQueueItems(0, 10000, "")).map { it.mediaId })
                } catch (cleanup: Throwable) {
                    if (failure == null) throw cleanup
                    failure.addSuppressed(cleanup)
                }
            }
        }
    }

    @Test
    fun remoteFeedManagementKeepsItsCatalogAndEditsOnTheTarget() = runBlocking {
        val peerId = checkNotNull(InstrumentationRegistry.getArguments().getString("managedPeerId"))
        val marker = "managed-feed-${UUID.randomUUID()}"
        ActivityScenario.launch(MainActivity::class.java).use {
            awaitNode("main navigation") { it.contentDescription == text(Res.string.chat) }
            val peer = checkNotNull(GraphqlApi.execute(Query.peers()).find { it.id == peerId })
            val source = com.ismartcoding.plain.rust.graphql.ContentSource.Remote(com.ismartcoding.plain.features.chat.peer.ManagedDeviceClient.load(peer))
            source.feeds.importAsync("""<opml version="2.0"><head><title>Owned acceptance</title></head><body><outline type="rss" text="$marker" title="$marker" xmlUrl="https://example.test/$marker.xml"/></body></opml>""")
            val feed = source.feeds.getAll().single { it.name == marker }
            try {
                assertNull(com.ismartcoding.plain.features.feeds.FeedsClient.getById(feed.id))
                openRemoteTools(peer.name)
                click(text(Res.string.feeds), "existing target feed page")
                var drawer = awaitNode("target feeds drawer") { it.contentDescription == text(Res.string.feeds) }
                while (!drawer.isClickable) drawer = checkNotNull(drawer.parent)
                assertTrue(drawer.performAction(AccessibilityNodeInfo.ACTION_CLICK))
                openActions(marker)
                click(text(Res.string.edit), "edit target feed")
                val field = awaitNode("target feed name input") { it.isEditable && it.text == marker }
                val edited = "$marker-edited"
                assertTrue(field.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, Bundle().apply {
                    putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, edited)
                }))
                click(text(Res.string.save), "persist target feed name")
                awaitValue("target feed rename") { source.feeds.getById(feed.id)?.takeIf { it.name == edited } }
                assertNull(com.ismartcoding.plain.features.feeds.FeedsClient.getById(feed.id))
                openActions(edited)
                click(text(Res.string.delete), "delete owned target feed")
                awaitValue("target feed deleted") { if (source.feeds.getById(feed.id) == null) true else null }
                assertNull(com.ismartcoding.plain.features.feeds.FeedsClient.getById(feed.id))
                report("remote_feeds", "target_catalog_rename_delete_and_native_isolation_verified")
            } finally {
                if (source.feeds.getById(feed.id) != null) source.feeds.deleteAsync(setOf(feed.id))
                assertNull(source.feeds.getById(feed.id))
            }
        }
    }

    @Test
    fun globalSearchDiscoversThePairedDeviceAndOpensItsMedia() = runBlocking {
        val args = InstrumentationRegistry.getArguments()
        val peerId = checkNotNull(args.getString("managedPeerId"))
        val prefix = checkNotNull(args.getString("managedMediaPrefix"))
        require(prefix.startsWith("managed-acceptance-"))
        val domain = com.ismartcoding.plain.ui.search.GlobalSearchDomain.valueOf(checkNotNull(args.getString("managedMediaFeature")))
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            awaitNode("main navigation") { it.contentDescription == text(Res.string.chat) }
            val peer = checkNotNull(GraphqlApi.execute(Query.peers()).find { it.id == peerId })
            val expected = com.ismartcoding.plain.rust.graphql.ContentSource.Remote(com.ismartcoding.plain.features.chat.peer.ManagedDeviceClient.load(peer))
            lateinit var model: com.ismartcoding.plain.ui.search.GlobalSearchViewModel
            scenario.onActivity { activity ->
                model = com.ismartcoding.plain.ui.search.GlobalSearchViewModel()
                model.queryText.value = prefix
                model.domain.value = domain
                model.submitted.value = true
                activity.viewModelStore.put("globalSearchVM", model)
            }
            scenario.recreate()
            click(text(Res.string.search), "production global search")
            scenario.onActivity { model.search() }
            val hit = awaitValue("production-enumerated target search hit") {
                model.domainStates[domain]?.hits?.value?.singleOrNull { it.device.key == expected.key }
            }
            assertFalse(model.domainStates.getValue(domain).hits.value.any { it.device is com.ismartcoding.plain.rust.graphql.ContentSource.Local })
            assertTrue(model.deviceErrors.value.none { it.name == peer.name })
            if (domain == com.ismartcoding.plain.ui.search.GlobalSearchDomain.DOCS) {
                click(hit.title, "production target document result")
                awaitNode("downloaded target search document") { it.text?.contains("Target document $prefix") == true }
            } else {
                val path = when (val value = hit.source) {
                    is com.ismartcoding.plain.ui.search.GlobalSearchSource.Image -> value.image.path
                    is com.ismartcoding.plain.ui.search.GlobalSearchSource.Video -> value.video.path
                    else -> error("Unexpected media search source")
                }
                var row = awaitNode("production target media result") { it.contentDescription == path }
                while (!row.isClickable) row = checkNotNull(row.parent)
                assertTrue(row.performAction(AccessibilityNodeInfo.ACTION_CLICK))
                awaitValue("search preview uses discovered target") {
                    com.ismartcoding.plain.ui.media.MediaPreviewData.items.firstOrNull { it.path == path && it.source.key == expected.key }
                }
                assertNoteImageRendered(scenario, colorTolerance = 4)
            }
            report("production_search_media", domain.name + "_device_enumeration_target_result_and_preview_verified")
        }
    }

    @Test
    fun remoteMediaPagesReadAndPreviewOnlyTheSelectedDevice() = runBlocking {
        val args = InstrumentationRegistry.getArguments()
        val peerId = checkNotNull(args.getString("managedPeerId"))
        val prefix = checkNotNull(args.getString("managedMediaPrefix"))
        require(prefix.startsWith("managed-acceptance-"))
        val feature = checkNotNull(args.getString("managedMediaFeature"))
        val (type, title) = when (feature) {
            "IMAGES" -> com.ismartcoding.plain.platform.system.DataType.IMAGE to Res.string.images
            "VIDEOS" -> com.ismartcoding.plain.platform.system.DataType.VIDEO to Res.string.videos
            "DOCS" -> com.ismartcoding.plain.platform.system.DataType.DOC to Res.string.docs
            else -> error("Unsupported media fixture")
        }
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            awaitNode("main navigation") { it.contentDescription == text(Res.string.chat) }
            val peer = checkNotNull(GraphqlApi.execute(Query.peers()).find { it.id == peerId })
            val source = com.ismartcoding.plain.rust.graphql.ContentSource.Remote(com.ismartcoding.plain.features.chat.peer.ManagedDeviceClient.load(peer))
            val query = "text:$prefix trash:false"
            report("remote_media_stage", feature + "_catalog")
            val rows = awaitValue("owned target media scan") {
                source.catalog.rows(type, query, 10, 0, com.ismartcoding.plain.models.mediaSortBy(type, "UPDATED_AT_DESC")).takeIf { it.size == 1 }
            }
            val selectedId = rows.single().id
            val (path, itemTitle) = when (val row = rows.single()) {
                is com.ismartcoding.plain.models.Image -> row.path to row.title
                is com.ismartcoding.plain.models.Video -> row.path to row.title
                is com.ismartcoding.plain.models.Doc -> row.path to row.title
                else -> error("Unexpected media type")
            }
            assertTrue(path.substringAfterLast('/').startsWith(prefix))
            assertTrue(com.ismartcoding.plain.features.media.MediaCatalogClient.rows(type, query, 10, 0, com.ismartcoding.plain.models.mediaSortBy(type, "UPDATED_AT_DESC")).isEmpty())
            assertFalse(java.io.File(path).exists())
            openRemoteTools(peer.name)
            click(text(title), "selected remote media page")
            click(text(Res.string.search), "remote media search")
            val field = awaitNode("remote media search input") { it.isEditable }
            assertTrue(field.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, Bundle().apply {
                putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, prefix)
            }))
            val currentField = awaitNode("updated media search input") { it.isEditable && it.text == prefix }
            instrumentation.runOnMainSync {
                check(currentField.semantic.config.getOrNull(SemanticsActions.OnImeAction)?.action?.invoke() == true)
            }
            report("remote_media_stage", feature + "_open")
            if (feature == "DOCS") {
                click(itemTitle, "owned remote document")
                awaitNode("downloaded target document text") { it.text?.contains("Target document $prefix") == true }
            } else {
                awaitNode("owned target thumbnail") { it.contentDescription == path }
                if (feature == "IMAGES") assertNoteImageRendered(scenario, colorTolerance = 4)
                report("remote_media_stage", feature + "_thumbnail_rendered")
                var targetAction = awaitNode("settled target thumbnail") { it.contentDescription == path }
                while (!targetAction.isClickable) targetAction = checkNotNull(targetAction.parent)
                assertTrue(targetAction.performAction(AccessibilityNodeInfo.ACTION_CLICK))
                awaitValue("preview retains target provenance") {
                    com.ismartcoding.plain.ui.media.MediaPreviewData.items.find { it.id == selectedId }?.takeIf {
                        it.source is com.ismartcoding.plain.rust.graphql.ContentSource.Remote && it.source.key == source.key && it.path == path
                    }
                }
                assertNoteImageRendered(scenario, colorTolerance = 4)
                if (feature == "VIDEOS") {
                    val historyQuery = "type:VIDEO ids:=$selectedId"
                    awaitValue("target video actually playing") { source.api.execute(Query.mediaPlayHistory(historyQuery, 0, 10)).firstOrNull { it.mediaId == selectedId } }
                    assertTrue(GraphqlApi.execute(Query.mediaPlayHistory(historyQuery, 0, 10)).isEmpty())
                }
            }
            assertTrue(com.ismartcoding.plain.features.media.MediaCatalogClient.rows(type, query, 10, 0, com.ismartcoding.plain.models.mediaSortBy(type, "UPDATED_AT_DESC")).isEmpty())
            report("remote_media_page", feature + "_target_catalog_existing_page_and_preview_verified")
        }
    }

    @Test
    fun previewsRemoteAppFilesImageWithoutGlobalLoading() = verifyRemoteFileImagePreview(appFiles = true)

    @Test
    fun previewsRemoteFilesImageWithoutGlobalLoading() = verifyRemoteFileImagePreview(appFiles = false)

    private fun verifyRemoteFileImagePreview(appFiles: Boolean) = runBlocking {
        val image = android.graphics.Bitmap.createBitmap(240, 120, android.graphics.Bitmap.Config.ARGB_8888)
        val bytes = try {
            image.eraseColor(android.graphics.Color.MAGENTA)
            java.io.ByteArrayOutputStream().use {
                check(image.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it))
                it.toByteArray()
            }
        } finally {
            image.recycle()
        }
        java.net.ServerSocket(0, 1, java.net.InetAddress.getByName("127.0.0.1")).use { server ->
            val serving = launch(Dispatchers.IO) {
                try {
                    server.accept().use { connection ->
                        connection.soTimeout = 5_000
                        val input = connection.getInputStream().bufferedReader()
                        while (input.readLine()?.isNotEmpty() == true) { }
                        val output = connection.getOutputStream()
                        output.write("HTTP/1.1 200 OK\r\nContent-Length: ${bytes.size}\r\nContent-Type: image/png\r\nConnection: close\r\n\r\n".toByteArray())
                        output.write(bytes)
                        output.flush()
                    }
                } catch (error: java.net.SocketException) {
                    if (!server.isClosed) throw error
                }
            }
            val name = "remote-preview-${UUID.randomUUID()}.png"
            val path = "http://127.0.0.1:${server.localPort}/$name"
            val metadataRequested = CompletableDeferred<Unit>()
            val releaseMetadata = CompletableDeferred<Unit>()
            try {
                val source = remoteFileImageSource(name, path, bytes.size.toLong()) {
                    metadataRequested.complete(Unit)
                    releaseMetadata.await()
                }
                ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                    scenario.onActivity { activity ->
                        activity.setContent {
                            AppTheme(useDarkTheme = false) {
                                CompositionLocalProvider(LocalContentSource provides source) {
                                    val navController = rememberNavController()
                                    val audioQueue = androidx.lifecycle.viewmodel.compose.viewModel {
                                        AudioQueueViewModel(source, sourceChanges = emptyFlow())
                                    }
                                    if (appFiles) AppFilesPage(navController, audioQueue)
                                    else FilesPage(navController, audioQueue)
                                    MainDialogs()
                                }
                            }
                        }
                    }
                    awaitNode("remote image row") { it.text == name }
                    val globalLoadingShown = async(Dispatchers.Main) { snapshotFlow { DialogHelper.loading.value }.first { it } }
                    try {
                        click(name, "open remote image")
                        withTimeout(10_000) { metadataRequested.await() }
                        var loadingDuringMetadata = false
                        scenario.onActivity { loadingDuringMetadata = DialogHelper.loading.value }
                        releaseMetadata.complete(Unit)
                        awaitNode("image preview close button") { it.contentDescription == text(Res.string.close) }
                        assertNoteImageRendered(scenario, colorTolerance = 4)
                        click(text(Res.string.close), "close image preview")
                        awaitNode("remote image row after closing") { it.text == name }
                        assertFalse("Global loading while waiting for remote image metadata", loadingDuringMetadata)
                        assertFalse("Global loading while opening the remote preview", globalLoadingShown.isCompleted)
                    } finally {
                        globalLoadingShown.cancel()
                    }
                }
            } finally {
                releaseMetadata.complete(Unit)
                server.close()
                serving.join()
            }
        }
    }

    private suspend fun remoteFileImageSource(
        name: String,
        path: String,
        size: Long,
        readImageMetadata: suspend () -> Unit,
    ): ContentSource.Remote {
        val now = kotlin.time.Instant.fromEpochMilliseconds(0)
        val peer = Peer(
            id = "remote-image-fixture", name = "Remote image fixture", ip = "device.test", port = 8443,
            status = com.ismartcoding.plain.features.nearby.PeerStatus.PAIRED,
            deviceType = com.ismartcoding.plain.platform.system.DeviceType.PHONE,
            createdAt = now, updatedAt = now, publicKey = "fixture-key", token = "fixture-token",
        )
        val appFile = com.ismartcoding.plain.models.AppFile("fixture-image", size, "image/png", path, name, now, now)
        val file = com.ismartcoding.plain.models.File(
            name = name, path = path, createdAt = now, updatedAt = now, size = size, isDir = false, childCount = 0,
        )
        val info = com.ismartcoding.plain.models.ManagedDeviceInfo(
            peer.name, emptyList(), listOf(com.ismartcoding.plain.features.web.AccessFeature.FILES),
            "/fixture", "/downloads", "fixture-resource-token", null,
        )
        val http = PeerHttpClient(
            peer, peers = { listOf(peer) }, clientId = { "fixture-client" },
            executeGraphql = { _, operation ->
                val data = when {
                    "app {" in operation.query -> JsonHelper.jsonEncodeToElement(ManagedFixtureApp(info)).jsonObject
                    "appFileCount(" in operation.query -> JsonObject(mapOf("appFileCount" to JsonPrimitive(1)))
                    "appFiles(" in operation.query -> JsonHelper.jsonEncodeToElement(mapOf("appFiles" to listOf(appFile))).jsonObject
                    "files(" in operation.query -> JsonHelper.jsonEncodeToElement(mapOf("files" to listOf(file))).jsonObject
                    "fileInfo(" in operation.query -> {
                        assertEquals(path, operation.variables.getValue("path").jsonPrimitive.content)
                        readImageMetadata()
                        JsonHelper.jsonDecode<JsonObject>("""{"fileInfo":{"data":{"__typename":"ImageFileInfo","width":240,"height":120,"location":null}}}""")
                    }
                    "keyValue(" in operation.query -> JsonObject(mapOf("keyValue" to JsonNull))
                    "volumes {" in operation.query -> JsonHelper.jsonDecode<JsonObject>("""{"volumes":[]}""")
                    "favoriteFolders {" in operation.query -> JsonHelper.jsonDecode<JsonObject>("""{"favoriteFolders":[]}""")
                    "audioPlayback {" in operation.query -> JsonHelper.jsonDecode<JsonObject>(
                        """{"audioPlayback":{"mediaId":null,"path":null},"prefs":{},"count":0,"items":[],"queuedIds":[]}""",
                    )
                    else -> error("Unexpected image fixture query: ${operation.query}")
                }
                GraphqlResponse(data)
            },
        )
        return ContentSource.Remote(ManagedDeviceClient.load(peer, http, updates = { emptyFlow() }))
    }

    @Test
    fun managesOwnedRemoteFilesWithoutWritingLocalContent() = runBlocking {
        ActivityScenario.launch(MainActivity::class.java).use {
            val targetId = checkNotNull(InstrumentationRegistry.getArguments().getString("managedPeerId"))
            val peer = checkNotNull(GraphqlApi.execute(Query.peers()).find { it.id == targetId })
            val remote = GraphqlApi.forPeer(peer)
            val pathsRequest = GraphqlRequest<ManagedAcceptancePaths>("query { app { appDir deviceName } }", field = "app")
            val target = remote.execute(pathsRequest)
            val local = GraphqlApi.execute(pathsRequest)
            val name = "000-managed-ui-${UUID.randomUUID()}"
            val directory = target.appDir.trimEnd('/') + "/" + name
            val fileName = "original.txt"
            val path = "$directory/$fileName"
            val initial = "Initial $name"
            val edited = "Edited $name"
            suspend fun entries(root: String, query: String = "") = remote.execute(Query.files(root, query, FileSortBy.NAME_ASC, 0, 1000))
            report("file_stage", "create_directory")
            remote.execute(Mutation.fileWrite(FileWriteAction.CREATE_DIRECTORY, directory, "", false))
            try {
                report("file_stage", "seed_text")
                remote.execute(Mutation.fileWrite(FileWriteAction.WRITE_TEXT, path, initial, false))
                assertTrue(GraphqlApi.execute(Query.files(local.appDir, "", FileSortBy.NAME_ASC, 0, 1000)).none { it.name == name })
                openRemoteTools(peer.name)
                report("file_stage", "open_remote_root")
                click(text(Res.string.files), "remote files")
                click(text(Res.string.folders), "remote storage drawer")
                selectDrawerItem(text(Res.string.app_data), "target app storage")
                click(name, "owned remote directory")
                click(fileName, "remote text file")
                click(text(Res.string.edit), "edit downloaded target text")
                val editor = awaitNode("downloaded remote text") { it.isEditable && it.text == initial }
                assertTrue(editor.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, Bundle().apply {
                    putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, edited)
                }))
                click(text(Res.string.save), "save remote text")
                awaitValue("target file updated size") { entries(directory).find { it.name == fileName && it.size == edited.encodeToByteArray().size.toLong() } }
                awaitValue("remote editor save finished") { if (!com.ismartcoding.plain.ui.components.DialogHelper.loading.value) true else null }
                click(text(Res.string.close), "leave saved edit mode")
                leaveTextFileViewer("return to target directory")
                click(fileName, "reopen remote text")
                click(text(Res.string.edit), "verify fresh target text in existing editor")
                awaitNode("fresh remote content after save") { it.isEditable && it.text == edited }
                click(text(Res.string.close), "leave unchanged edit mode")
                leaveTextFileViewer("return to remote files")
                openActions(fileName)
                report("file_stage", "rename_dialog")
                click(text(Res.string.rename), "remote file rename")
                val rename = awaitNode("remote rename input") { it.isEditable && it.text == fileName }
                assertTrue(rename.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, Bundle().apply {
                    putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, "renamed.txt")
                }))
                click(text(Res.string.save), "confirm remote rename")
                awaitValue("renamed target file") { entries(directory).find { it.name == "renamed.txt" } }
                awaitNode("renamed file row") { it.text == "renamed.txt" }
                openActions("renamed.txt")
                click(text(Res.string.delete), "delete remote file")
                click(text(Res.string.confirm), "confirm target file deletion")
                awaitValue("deleted target file") { if (entries(directory).isEmpty()) true else null }
                click(text(Res.string.more), "target file actions")
                click(text(Res.string.create_folder), "create remote folder")
                val folder = awaitNode("remote folder input") { it.isEditable }
                assertTrue(folder.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, Bundle().apply {
                    putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, "child")
                }))
                click(text(Res.string.confirm), "confirm remote folder")
                awaitValue("created target child directory") { entries(directory).find { it.name == "child" && it.isDir } }
                click(text(Res.string.app_data), "return to remote root breadcrumb")
                awaitNode("owned directory row") { it.text == name }
                openActions(name)
                click(text(Res.string.delete), "delete owned remote directory")
                click(text(Res.string.confirm), "confirm owned directory deletion")
                awaitValue("removed target directory") { if (entries(target.appDir).none { it.path == directory }) true else null }
                assertTrue(GraphqlApi.execute(Query.files(local.appDir, "", FileSortBy.NAME_ASC, 0, 1000)).none { it.name == name })
                report("remote_files_result", "read_edit_reopen_rename_create_delete_verified_local_absent")
            } catch (error: Throwable) {
                report("file_ui_failure", uiNodes().mapNotNull { it.text ?: it.contentDescription }.joinToString(" | "))
                throw error
            } finally {
                if (entries(target.appDir).any { it.path == directory }) remote.execute(Mutation.deleteFiles(listOf(directory)))
                assertTrue(entries(target.appDir).none { it.path == directory })
            }
        }
    }

    private fun text(resource: org.jetbrains.compose.resources.StringResource) = LocaleHelper.getString(resource)

    private fun installGlobalSearchFixture(
        scenario: ActivityScenario<MainActivity>,
        remote: com.ismartcoding.plain.rust.graphql.ContentSource.Remote,
        domain: com.ismartcoding.plain.ui.search.GlobalSearchDomain,
        query: String,
    ): com.ismartcoding.plain.ui.search.GlobalSearchViewModel {
        lateinit var model: com.ismartcoding.plain.ui.search.GlobalSearchViewModel
        scenario.onActivity { activity ->
            model = com.ismartcoding.plain.ui.search.GlobalSearchViewModel(readDevices = { _, _ ->
                com.ismartcoding.plain.ui.search.GlobalSearchDevices(listOf(com.ismartcoding.plain.rust.graphql.ContentSource.Local, remote))
            })
            model.domain.value = domain
            model.queryText.value = query
            model.submitted.value = true
            activity.viewModelStore.put("globalSearchVM", model)
        }
        scenario.recreate()
        scenario.onActivity { model.search() }
        return model
    }

    private fun awaitSearchAudioAction(title: String, description: String): UiNode {
        var action = awaitNode("audio row action $description") { candidate ->
            if (candidate.contentDescription != description) false else {
                var parent = candidate.parent
                var matches = false
                while (parent != null) {
                    val texts = nodes(parent).mapNotNull { it.text }
                    if (texts.isNotEmpty()) { matches = title in texts; break }
                    parent = parent.parent
                }
                matches
            }
        }
        while (!action.isClickable) action = checkNotNull(action.parent)
        return action
    }

    private fun searchResultNode(marker: String): UiNode = awaitNode("chat search snippet") { candidate ->
        var current: UiNode? = candidate
        var editable = false
        while (current != null) {
            if (current.isEditable) editable = true
            current = current.parent
        }
        candidate.text == marker && !editable
    }

    private suspend fun assertGlobalSearchChatGlyph(scenario: ActivityScenario<MainActivity>, marker: String) {
        awaitValue("chat search glyph pixels") {
            var row = searchResultNode(marker)
            while (!row.isClickable) row = checkNotNull(row.parent)
            val density = instrumentation.targetContext.resources.displayMetrics.density
            val bounds = row.boundsInWindow.translate(row.windowOffset)
            val left = (bounds.left + 24 * density).toInt()
            val top = (bounds.top + 16 * density).toInt()
            val size = (24 * density).toInt()
            val capture = kotlinx.coroutines.CompletableDeferred<android.graphics.Bitmap>()
            scenario.onActivity { activity ->
                val decor = activity.window.decorView
                val bitmap = android.graphics.Bitmap.createBitmap(decor.width, decor.height, android.graphics.Bitmap.Config.ARGB_8888)
                android.view.PixelCopy.request(activity.window, bitmap, { result ->
                    if (result == android.view.PixelCopy.SUCCESS) capture.complete(bitmap)
                    else { bitmap.recycle(); capture.completeExceptionally(AssertionError("Window pixel copy failed: $result")) }
                }, android.os.Handler(android.os.Looper.getMainLooper()))
            }
            val bitmap = kotlinx.coroutines.withTimeout(5000) { capture.await() }
            val background = bitmap.getPixel(left + 1, top + 1)
            var ink = 0
            for (y in top until top + size) for (x in left until left + size) {
                val pixel = bitmap.getPixel(x, y)
                if (listOf(0, 8, 16).any { shift -> kotlin.math.abs((pixel shr shift and 255) - (background shr shift and 255)) > 32 }) ink++
            }
            bitmap.recycle()
            if (ink >= 24) true else null
        }
    }

    private fun nodes(root: UiNode): List<UiNode> = listOf(root) + root.children.flatMap { nodes(it) }

    private inner class UiNode(val semantic: SemanticsNode, val parent: UiNode?, val windowOffset: androidx.compose.ui.geometry.Offset, val overlay: Boolean) {
        val boundsInWindow = semantic.boundsInWindow
        val screenCenter get() = boundsInWindow.center + windowOffset
        val isVisible: Boolean get() {
            val bounds = boundsInWindow.translate(windowOffset)
            val display = instrumentation.targetContext.resources.displayMetrics
            return !bounds.isEmpty && bounds.right > 0 && bounds.bottom > 0 &&
                bounds.left < display.widthPixels && bounds.top < display.heightPixels
        }
        val text = semantic.config.getOrNull(SemanticsProperties.EditableText)?.text
            ?: semantic.config.getOrNull(SemanticsProperties.Text)?.joinToString("\n") { it.text }
        val contentDescription = semantic.config.getOrNull(SemanticsProperties.ContentDescription)?.joinToString("\n")
        val isEnabled = semantic.config.getOrNull(SemanticsProperties.Disabled) == null
        val isEditable = semantic.config.getOrNull(SemanticsActions.SetText) != null
        val isLongClickable = semantic.config.getOrNull(SemanticsActions.OnLongClick) != null
        val isClickable = semantic.config.getOrNull(SemanticsActions.OnClick) != null
        val isCheckable = semantic.config.getOrNull(SemanticsProperties.Selected) != null || semantic.config.getOrNull(SemanticsProperties.ToggleableState) != null
        val isChecked = semantic.config.getOrNull(SemanticsProperties.Selected) == true || semantic.config.getOrNull(SemanticsProperties.ToggleableState) == ToggleableState.On
        val children: List<UiNode> = semantic.children.map { UiNode(it, this, windowOffset, overlay) }
        fun performAction(action: Int, args: Bundle? = null): Boolean {
            var result = false
            instrumentation.runOnMainSync {
                result = when (action) {
                    AccessibilityNodeInfo.ACTION_LONG_CLICK -> semantic.config.getOrNull(SemanticsActions.OnLongClick)?.action?.invoke() == true
                    AccessibilityNodeInfo.ACTION_CLICK -> semantic.config.getOrNull(SemanticsActions.OnClick)?.action?.invoke() == true
                    AccessibilityNodeInfo.ACTION_SET_TEXT -> semantic.config.getOrNull(SemanticsActions.SetText)?.action?.invoke(AnnotatedString(args?.getCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE).toString())) == true
                    else -> false
                }
            }
            return result
        }
    }

    private fun currentNodes(): List<UiNode> {
        fun roots(view: View): List<ViewRootForTest> = when (view) {
            is ViewRootForTest -> listOf(view)
            is ViewGroup -> (0 until view.childCount).flatMap { roots(view.getChildAt(it)) }
            else -> emptyList()
        }
        val window = WindowInspector.getGlobalWindowViews().asReversed().filter { it.isShown }.sortedByDescending { it.hasWindowFocus() }
            .firstOrNull { roots(it).isNotEmpty() } ?: return emptyList()
        val screen = IntArray(2)
        val inside = IntArray(2)
        window.getLocationOnScreen(screen)
        window.getLocationInWindow(inside)
        val offset = androidx.compose.ui.geometry.Offset((screen[0] - inside[0]).toFloat(), (screen[1] - inside[1]).toFloat())
        val overlay = (window.layoutParams as android.view.WindowManager.LayoutParams).type != android.view.WindowManager.LayoutParams.TYPE_BASE_APPLICATION
        return roots(window).flatMap { nodes(UiNode(it.semanticsOwner.unmergedRootSemanticsNode, null, offset, overlay)) }
    }

    private fun uiNodes(): List<UiNode> {
        var result = emptyList<UiNode>()
        instrumentation.runOnMainSync { result = currentNodes() }
        return result
    }

    private fun awaitNode(role: String, predicate: (UiNode) -> Boolean): UiNode {
        val deadline = System.nanoTime() + 30_000_000_000L
        while (System.nanoTime() < deadline) {
            uiNodes().firstOrNull { it.isVisible && predicate(it) }?.let { return it }
            Thread.sleep(100)
        }
        throw AssertionError("Timed out waiting for $role; visible text: ${allText()}")
    }

    private suspend fun awaitMainWindowFocus(scenario: ActivityScenario<MainActivity>) {
        awaitValue("main window focus after dialog dismissal") {
            var focused = false
            scenario.onActivity { focused = it.window.decorView.hasWindowFocus() }
            if (focused) true else null
        }
    }

    private fun allText(): List<String> = uiNodes().filter { it.isVisible }.mapNotNull { it.text }

    private fun openNotesSidebar() {
        val title = awaitNode("notes toolbar") {
            (it.text == text(Res.string.notes) || it.text == text(Res.string.notes) + " - " + text(Res.string.trash)) &&
                it.isVisible
        }
        val bounds = title.boundsInWindow
        val button = uiNodes().filter {
            it.isClickable && it.isEnabled && it.boundsInWindow.center.y in bounds.top..bounds.bottom &&
                nodes(it).drop(1).none { child -> child.isClickable }
        }.minByOrNull { it.boundsInWindow.left } ?: error("Notes sidebar button unavailable")
        performClick(button, "notes sidebar")
    }

    private suspend fun selectDrawerItem(value: String, role: String) {
        var action = awaitNode(role) { node ->
            node.text == value && generateSequence(node) { it.parent }.any {
                it.semantic.config.getOrNull(SemanticsProperties.PaneTitle) != null
            }
        }
        while (!action.isClickable) action = checkNotNull(action.parent)
        assertTrue(action.performAction(AccessibilityNodeInfo.ACTION_CLICK))
        awaitValue("closed navigation drawer") {
            if (uiNodes().none { pane ->
                pane.isVisible && pane.semantic.config.getOrNull(SemanticsProperties.PaneTitle) != null &&
                    nodes(pane).any { it.text == value }
            }) true else null
        }
    }

    private suspend fun leaveTextFileViewer(role: String) {
        val action = awaitNode("text file viewer edit action") { it.contentDescription == text(Res.string.edit) }
        click(text(Res.string.back), role)
        awaitValue("removed text file viewer") {
            if (uiNodes().none { it.semantic.id == action.semantic.id }) true else null
        }
    }

    private fun openActions(title: String) {
        fun longClickable(node: UiNode): Boolean = node.isLongClickable || node.parent?.let { longClickable(it) } == true
        var row = awaitNode("owned content row") { it.text == title && longClickable(it) }
        while (!row.isLongClickable) row = checkNotNull(row.parent)
        assertTrue(row.performAction(AccessibilityNodeInfo.ACTION_LONG_CLICK))
    }

    private fun touch(x: Float, y: Float, holdMillis: Long = 0) {
        val down = android.os.SystemClock.uptimeMillis()
        val press = android.view.MotionEvent.obtain(down, down, android.view.MotionEvent.ACTION_DOWN, x, y, 0)
        instrumentation.sendPointerSync(press)
        press.recycle()
        if (holdMillis > 0) Thread.sleep(holdMillis)
        val release = android.view.MotionEvent.obtain(down, android.os.SystemClock.uptimeMillis(), android.view.MotionEvent.ACTION_UP, x, y, 0)
        instrumentation.sendPointerSync(release)
        release.recycle()
        instrumentation.waitForIdleSync()
    }

    private fun performClick(start: UiNode, role: String) {
        var node = start
        while (!node.isClickable && node.parent != null) node = checkNotNull(node.parent)
        assertTrue("Disabled action $role", node.isEnabled)
        if (node.overlay) {
            assertTrue(node.performAction(AccessibilityNodeInfo.ACTION_CLICK))
        } else {
            val point = node.screenCenter
            touch(point.x, point.y)
        }
    }

    private fun click(value: String, role: String, firstMatch: Boolean = false, onClick: (() -> Unit)? = null) {
        fun clickable(node: UiNode): Boolean = if (node.isClickable) node.isEnabled else node.parent?.let { clickable(it) } == true
        val deadline = System.nanoTime() + 30_000_000_000L
        var previousPoint: androidx.compose.ui.geometry.Offset? = null
        var previousNodeId: Int? = null
        while (System.nanoTime() < deadline) {
            var nodeId: Int? = null
            var point: androidx.compose.ui.geometry.Offset? = null
            var activated = false
            instrumentation.runOnMainSync {
                val candidates = currentNodes().filter { (it.text?.contains(value) == true || it.contentDescription == value) && clickable(it) && it.isVisible }
                val exact = candidates.filter { it.text == value || it.contentDescription == value }
                val matches = exact.ifEmpty { candidates }
                if (matches.isNotEmpty()) {
                    var target = if (firstMatch) matches.first() else matches.last()
                    if (target.overlay) {
                        while (!target.isClickable) target = checkNotNull(target.parent)
                        onClick?.invoke()
                        activated = target.semantic.config.getOrNull(SemanticsActions.OnClick)?.action?.invoke() == true
                    } else {
                        point = target.screenCenter
                        nodeId = target.semantic.id
                    }
                }
            }
            if (activated) return
            if (point != null && point == previousPoint && nodeId == previousNodeId) {
                onClick?.invoke()
                touch(point!!.x, point!!.y)
                return
            }
            previousPoint = point
            previousNodeId = nodeId
            Thread.sleep(100)
        }
        throw AssertionError("Timed out waiting for $role; visible text: ${allText()}")
    }
}
