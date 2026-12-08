package com.ismartcoding.plain.tests

import com.ismartcoding.plain.rust.graphql.GraphqlRequest
import com.ismartcoding.plain.rust.graphql.GraphqlApi

import com.ismartcoding.plain.features.files.FileTaskType

import com.ismartcoding.plain.models.FileTask
import com.ismartcoding.plain.lib.JsonHelper
import kotlinx.serialization.json.*

internal object TestFileTaskClient {
    private const val fields = "id type status error completedPaths"

    suspend fun create(type: FileTaskType, sources: List<String>, directory: String): FileTask =
        GraphqlApi.execute(com.ismartcoding.plain.graphql.Mutation.transferFiles(type, sources, directory))

    suspend fun list(offset: Int, limit: Int): List<FileTask> = GraphqlApi.execute(GraphqlRequest<JsonObject>("query { fileTasks(query: ${JsonPrimitive("")}, offset: $offset, limit: $limit) { $fields } }")).getValue("fileTasks").jsonArray.map(::parse)
    private fun parse(value: JsonElement): FileTask = JsonHelper.jsonDecodeFromElement(value)
}
