package com.ismartcoding.plain.tests

import com.ismartcoding.plain.rust.graphql.GraphqlRequest
import com.ismartcoding.plain.rust.graphql.GraphqlApi

import com.ismartcoding.plain.features.files.FileTaskType
import com.ismartcoding.plain.features.files.FileTaskOp

import com.ismartcoding.plain.models.FileTask
import com.ismartcoding.plain.lib.JsonHelper
import kotlinx.serialization.json.*

internal object TestFileTaskClient {
    private val json = Json { encodeDefaults = true }
    private const val fields = "id clientId type status error totalBytes doneBytes totalItems doneItems createdAt updatedAt completedOps { src dst }"

    suspend fun create(type: FileTaskType, ops: List<FileTaskOp>): FileTask =
        parse(GraphqlApi.execute(GraphqlRequest<JsonObject>("mutation(\$type:FileTaskType!,\$ops:[FileTaskOpInput!]!){createFileTask(type:\$type,ops:\$ops){ $fields }}", mapOf("type" to JsonPrimitive(type.name), "ops" to json.encodeToJsonElement(ops)))).getValue("createFileTask"))

    suspend fun list(offset: Int, limit: Int): List<FileTask> = GraphqlApi.execute(GraphqlRequest<JsonObject>("query { fileTasks(offset: $offset, limit: $limit) { $fields } }")).getValue("fileTasks").jsonArray.map(::parse)
    private fun parse(value: JsonElement): FileTask = JsonHelper.jsonDecodeFromElement(value)
}
