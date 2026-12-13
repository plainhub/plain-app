package com.ismartcoding.plain.features.files

import com.ismartcoding.plain.graphql.Mutation
import com.ismartcoding.plain.graphql.Subscription
import com.ismartcoding.plain.models.FileTask
import com.ismartcoding.plain.rust.graphql.AppSubscriptions
import com.ismartcoding.plain.rust.graphql.GraphqlClient
import com.ismartcoding.plain.rust.graphql.GraphqlApi
import com.ismartcoding.plain.rust.graphql.GraphqlRequest
import com.ismartcoding.plain.rust.graphql.SubscriptionUpdate
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.transform

object FileTaskClient : FileTaskApi()

open class FileTaskApi internal constructor(
    protected val api: GraphqlClient = GraphqlApi,
    private val subscribe: (GraphqlRequest<List<FileTask>>) -> Flow<List<FileTask>> = { request ->
        AppSubscriptions.subscription(request).transform { update ->
            when (update) {
                is SubscriptionUpdate.Data -> emit(update.value)
                is SubscriptionUpdate.Failed -> throw update.error
                SubscriptionUpdate.Attached -> Unit
            }
        }
    },
) {
    suspend fun execute(type: FileTaskType, src: List<String>, dstDir: String, dstPeerId: String? = null): FileTask =
        api.execute(Mutation.transferFiles(type, src, dstDir, dstPeerId))

    internal suspend fun awaitCompletion(task: FileTask): FileTask = when (task.status) {
        FileTaskStatus.DONE, FileTaskStatus.ERROR -> task
        else -> subscribe(Subscription.fileTasksChanged()).transform { snapshots ->
            val current = checkNotNull(snapshots.firstOrNull { it.id == task.id }) { "File task status unavailable" }
            if (current.status == FileTaskStatus.DONE || current.status == FileTaskStatus.ERROR) emit(current)
        }.first()
    }
}
