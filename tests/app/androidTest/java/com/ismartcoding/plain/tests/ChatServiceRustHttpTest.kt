package com.ismartcoding.plain.tests

import java.util.UUID
import com.ismartcoding.plain.rust.graphql.GraphqlRequest
import com.ismartcoding.plain.rust.graphql.GraphqlApi

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.ismartcoding.plain.features.chat.ChatClient
import com.ismartcoding.plain.features.chat.RustChatStore
import com.ismartcoding.plain.features.chat.ShareSendClient
import com.ismartcoding.plain.features.chat.data.ChatTarget
import com.ismartcoding.plain.features.chat.models.ChatMessage
import com.ismartcoding.plain.features.chat.models.MessageShare
import com.ismartcoding.plain.features.chat.ChatStatus
import com.ismartcoding.plain.features.chat.ChatSortBy
import com.ismartcoding.plain.features.shares.SharesClient
import com.ismartcoding.plain.models.ChatItem
import com.ismartcoding.plain.features.files.stored.AppFileStore
import com.ismartcoding.plain.rust.RustRuntime
import java.io.File
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.*
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import android.graphics.Bitmap
import androidx.core.content.FileProvider
import com.ismartcoding.plain.app.AppIntents
import com.ismartcoding.plain.appContext
import com.ismartcoding.plain.features.chat.sendPickedAttachments
import com.ismartcoding.plain.platform.network.ble.server.HttpServiceHandler
import com.ismartcoding.plain.Prefs
import com.ismartcoding.plain.lib.JsonHelper
import com.ismartcoding.plain.rust.native.RustNativeBindings
import com.ismartcoding.plain.rust.native.nativeCall
import kotlinx.serialization.Serializable

@Serializable
private data class BleFileReference(val clientId: String, val path: String)

@RunWith(AndroidJUnit4::class)
class ChatServiceRustHttpTest {
    @Test
    fun chatItemsReturnsTwoDistinctPagesOnAndroid() = runBlocking {
        val marker = "synthetic-chat-pages-${UUID.randomUUID()}"
        val target = ChatTarget.parseId("peer:local")
        val sent = mutableListOf<ChatItem>()
        try {
            repeat(5) { index -> sent += ChatClient.sendText(target, "$marker $index") }
            val expected = sent.sortedWith(compareBy<ChatItem> { it.createdAt }.thenBy { it.id }).map { it.id }
            for ((sortBy, order) in listOf(
                ChatSortBy.OLDEST_FIRST to expected,
                ChatSortBy.NEWEST_FIRST to expected.reversed(),
            )) {
                val first = RustChatStore.page(peer = "local", text = marker, offset = 0, limit = 3, sortBy = sortBy)
                val second = RustChatStore.page(peer = "local", text = marker, offset = 3, limit = 3, sortBy = sortBy)
                assertEquals(order.take(3), first.map { it.id })
                assertEquals(order.drop(3), second.map { it.id })
            }
            val searchFirst = RustChatStore.search(marker, offset = 0, limit = 3)
            val searchSecond = RustChatStore.search(marker, offset = 3, limit = 3)
            assertEquals(expected.reversed().take(3), searchFirst.map { it.id })
            assertEquals(expected.reversed().drop(3), searchSecond.map { it.id })
            assertEquals(5, RustChatStore.count(marker))
        } finally {
            for (row in sent) ChatClient.deleteOne(row.id)
        }
    }

    @Test
    fun pageShareForwardAndFolderUseNativeGraphqlWithActualOsSources() = runBlocking {
        val marker = "synthetic-chat-service-${UUID.randomUUID()}"
        val local = ChatTarget.parseId("peer:local")
        val root = File(appContext.cacheDir, marker).apply { mkdirs() }
        val source = File(root, "$marker.txt").apply { writeText("$marker actual source") }
        val ids = mutableSetOf<String>()
        val files = mutableSetOf<String>()
        val shares = mutableSetOf<String>()
        suspend fun created(): List<ChatItem> = RustChatStore.getByPeerId("local").filter { com.ismartcoding.plain.lib.JsonHelper.jsonEncode(it.content).contains(marker) }.also { rows -> ids += rows.map { it.id } }
        try {
            val longText = marker + "😀".repeat(1100)
            val text = ChatClient.sendText(local, longText).also { ids += it.id }
            assertEquals(ChatStatus.SENT, text.status)
            val longMessage = text.messageContent.value as ChatMessage
            assertEquals(longText, longMessage.text)
            assertTrue(longMessage.items.isEmpty())
            assertTrue(sendPickedAttachments(listOf(local, local), listOf(FileProvider.getUriForFile(appContext, AppIntents.AUTHORITY, source).toString()), null, "$marker caption"))
            val picked = created().filter { (it.messageContent.value as? ChatMessage)?.files?.any { item -> item.fileName == source.name } == true }
            assertEquals(1, picked.size)
            assertEquals("$marker caption", (picked.single().messageContent.value as ChatMessage).text)
            val attachment = (picked.first().messageContent.value as ChatMessage).files.single()
            val hash = attachment.uri.removePrefix("fid:").substringBefore('.')
            files += hash
            assertEquals(source.length(), attachment.size)
            val forward = ChatClient.forward(picked.first().id, listOf(local), note = null).single().also { ids += it.id }
            assertEquals(ChatStatus.SENT, forward.status)
            val session = GraphqlApi.execute(GraphqlRequest<JsonObject>("query { app { clientId urlToken } }", field = "app"))
            val clientId = session.getValue("clientId").jsonPrimitive.content
            val token = session.getValue("urlToken").jsonPrimitive.content
            val encoded = nativeCall<String> {
                RustNativeBindings.encryptResourceReference(token, JsonHelper.jsonEncode(BleFileReference(clientId, attachment.uri)))
            }
            val request = BleBinaryFixture.file("fixture-unpaired-${UUID.randomUUID()}", encoded)
            val failure = runCatching {
                HttpServiceHandler().handleRequest(request, "synthetic BLE MAC")
            }.exceptionOrNull()
            assertTrue("BLE file reads require a paired peer", failure?.message?.contains("Unknown peer") == true)
            ChatClient.deleteOne(picked.first().id)
            val page = GraphqlApi.execute(GraphqlRequest<JsonObject>("query { " + """chatItems(sortBy: NEWEST_FIRST, offset: 0, limit: 20, query: "peer:local text:$marker") { id }""" + " }"))["chatItems"]!!.jsonArray
            assertTrue("the sent message must appear in the contract page, got $page", page.any { it.jsonObject["id"]!!.jsonPrimitive.content == forward.id })
            val image = File(root, "$marker.png")
            val bitmap = Bitmap.createBitmap(7, 5, Bitmap.Config.ARGB_8888)
            image.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
            bitmap.recycle()
            val imageUri = FileProvider.getUriForFile(appContext, AppIntents.AUTHORITY, image).toString()
            assertTrue(sendPickedAttachments(listOf(local), listOf(imageUri), null, null))
            val picture = created().flatMap { (it.messageContent.value as? ChatMessage)?.images.orEmpty() }.single()
            files += picture.uri.removePrefix("fid:").substringBefore('.')
            assertEquals(7, picture.width)
            assertEquals(5, picture.height)
            assertEquals(image.length(), picture.size)
            assertEquals(1, ShareSendClient.sendFolderShare(listOf(local), root.absolutePath, marker, null).size)
            val card = created().mapNotNull { it.messageContent.value as? MessageShare }.single()
            shares += card.shareId
            assertEquals(2, card.itemCount)
            assertEquals(source.length() + image.length(), card.totalSize)
            assertTrue(SharesClient.getShare(card.shareId)!!.readOnly)
            assertEquals(android.net.Uri.parse(SharesClient.getShare(card.shareId)!!.url).fragment, card.urlToken)
            val staging = File(RustRuntime.dataDir, "chat-picks")
            assertTrue(staging.listFiles().orEmpty().isEmpty())
        } finally {
            created()
            ChatClient.deleteByIds(ids)
            shares.forEach { SharesClient.deleteShare(it) }
            files.forEach { assertFalse(AppFileFixtures.exists(it)) }
            root.deleteRecursively()
        }
    }
}
