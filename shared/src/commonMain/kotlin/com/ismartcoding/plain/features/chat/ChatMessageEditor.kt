package com.ismartcoding.plain.features.chat

import com.ismartcoding.plain.graphql.Mutation
import com.ismartcoding.plain.models.ChatItem
import com.ismartcoding.plain.models.ChatContentInput
import com.ismartcoding.plain.rust.graphql.GraphqlApi

object ChatMessageEditor {
    suspend fun updateTextAsync(item: ChatItem, newText: String, api: com.ismartcoding.plain.rust.graphql.GraphqlClient = GraphqlApi): Boolean {
        val message = ChatContentInput.from(item.messageContent).message ?: return false
        val current = api.execute(Mutation.updateChatItem(item.id, ChatContentInput(message = message.copy(text = newText))))
        item.fromId = current.fromId
        item.toId = current.toId
        item.channelId = current.channelId
        item.createdAt = current.createdAt
        item.status = current.status
        item.deliveryResults = current.deliveryResults
        item.content = current.content
        item.updatedAt = current.updatedAt
        return message.text != newText
    }
}
