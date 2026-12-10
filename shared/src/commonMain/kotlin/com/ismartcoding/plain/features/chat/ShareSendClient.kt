package com.ismartcoding.plain.features.chat

import com.ismartcoding.plain.features.chat.data.ChatTarget
import com.ismartcoding.plain.features.chat.models.MessageContent
import com.ismartcoding.plain.graphql.Mutation
import com.ismartcoding.plain.models.ChatItem
import com.ismartcoding.plain.models.ChatContentInput
import com.ismartcoding.plain.models.ChatShareInput
import com.ismartcoding.plain.models.ShareInput
import com.ismartcoding.plain.models.SharePath
import com.ismartcoding.plain.rust.graphql.GraphqlApi
import kotlin.time.Instant

object ShareSendClient : ShareSendApi()

open class ShareSendApi internal constructor(private val api: com.ismartcoding.plain.rust.graphql.GraphqlClient = GraphqlApi) {
    private suspend fun send(targets: List<ChatTarget>, content: ChatContentInput): List<ChatItem> =
        targets.flatMap { api.execute(Mutation.sendChatItems(listOf(it.encodedToId), content)) }

    suspend fun sendContent(targets: List<ChatTarget>, content: MessageContent): List<ChatItem> =
        send(targets, ChatContentInput.from(content))

    suspend fun sendExistingShare(targets: List<ChatTarget>, shareId: String): List<ChatItem> =
        send(targets, ChatContentInput(share = ChatShareInput(shareId)))

    suspend fun shareFolder(
        targets: List<ChatTarget>,
        dirPath: String,
        name: String,
        expiresAt: Instant?,
    ): List<ChatItem> {
        if (targets.isEmpty()) return emptyList()
        val folderName = dirPath.trimEnd('/').substringAfterLast('/')
        val share = api.execute(Mutation.createShare(ShareInput(
            name, "", expiresAt, true, listOf(SharePath("/$folderName", dirPath, true)),
        )))
        return sendExistingShare(targets, share.id)
    }
}
