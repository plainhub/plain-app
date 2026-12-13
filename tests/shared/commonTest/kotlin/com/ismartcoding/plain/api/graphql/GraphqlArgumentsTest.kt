package com.ismartcoding.plain.api.graphql

import com.ismartcoding.plain.features.files.FileSortBy
import com.ismartcoding.plain.features.dlna.sender.CastCommand
import com.ismartcoding.plain.features.dlna.sender.CastItem
import com.ismartcoding.plain.models.DlnaCastType
import com.ismartcoding.plain.features.files.FileTaskType
import com.ismartcoding.plain.features.media.actions.MediaAction
import com.ismartcoding.plain.graphql.Mutation
import com.ismartcoding.plain.graphql.Query
import com.ismartcoding.plain.lib.JsonHelper
import com.ismartcoding.plain.platform.system.DataType
import com.ismartcoding.plain.models.ImageEditorProject
import com.ismartcoding.plain.models.ImageEditorProjectSummary
import com.ismartcoding.plain.features.nearby.PairingMode
import com.ismartcoding.plain.models.PairPeerInput
import kotlin.time.Instant
import kotlinx.serialization.json.*
import kotlin.test.*

class GraphqlArgumentsTest {
    @OptIn(kotlinx.serialization.ExperimentalSerializationApi::class)
    @Test
    fun pairPeerInputContainsOnlyPairingDetails() {
        val descriptor = PairPeerInput.serializer().descriptor
        assertEquals(listOf("mode", "password"), (0 until descriptor.elementsCount).map(descriptor::getElementName))
    }

    @Test
    fun pairPeerPassesTheTargetIdOutsideTheInput() {
        val peerId = "peer-with:opaque-id"
        val password = "fixture-password"
        for ((mode, suppliedPassword) in listOf(PairingMode.CHAT to null, PairingMode.MANAGE to password)) {
            val request = Mutation.pairPeer(peerId, PairPeerInput(mode, suppliedPassword))
            assertEquals("pairPeer", request.field)
            assertEquals(
                $$"mutation($peerId: ID!, $input: PairPeerInput!) { pairPeer(peerId: $peerId, input: $input) }",
                request.operation.query,
            )
            assertEquals(
                mapOf(
                    "peerId" to JsonPrimitive(peerId),
                    "input" to buildJsonObject {
                        put("mode", mode.name)
                        put("password", suppliedPassword)
                    },
                ),
                request.operation.variables,
            )
        }
    }

    @Test
    fun imageEditorSaveRequiresAnExplicitProjectId() {
        val project = ImageEditorProject("fixture")
        for (blank in listOf("", "   ")) {
            assertFailsWith<IllegalArgumentException> { Mutation.saveImageEditorProject(blank, project) }
        }
        assertEquals(JsonPrimitive(project.id), Mutation.saveImageEditorProject(project.id, project).operation.variables["id"])
    }
    @Test
    fun catalog_sorts_use_their_own_graphql_enum() {
        val sorts = listOf(
            DataType.IMAGE to com.ismartcoding.plain.models.ImageSortBy.TAKEN_AT_DESC,
            DataType.VIDEO to com.ismartcoding.plain.models.VideoSortBy.TAKEN_AT_DESC,
            DataType.DOC to com.ismartcoding.plain.models.DocSortBy.NAME_ASC,
            DataType.AUDIO to com.ismartcoding.plain.models.AudioSortBy.TITLE_ASC,
        )
        for ((type, sort) in sorts) {
            val request = Query.mediaRows(type, "", 10, 0, sort).operation
            assertTrue(request.query.contains("\$sortBy: ${sort.graphqlType}!"))
            assertEquals(sort.name, request.variables.getValue("sortBy").jsonPrimitive.content)
        }
        assertFailsWith<IllegalArgumentException> {
            Query.mediaRows(DataType.AUDIO, "", 10, 0, com.ismartcoding.plain.models.ImageSortBy.NAME_ASC)
        }
    }

    @Test
    fun playlist_items_pass_the_required_sort_argument() {
        val request = Query.audioPlaylistItems("playlist", 20, 10, "", com.ismartcoding.plain.models.AudioSortBy.TITLE_DESC)
        assertTrue(request.operation.query.contains("\$sortBy: AudioSortBy!"))
        assertTrue(request.operation.query.contains("sortBy: \$sortBy"))
        val operation = JsonHelper.jsonDecode<JsonObject>(JsonHelper.jsonEncode(request.operation))
        assertEquals("TITLE_DESC", operation.getValue("variables").jsonObject.getValue("sortBy").jsonPrimitive.content)
    }

    @Test
    fun audio_queue_count_passes_the_filter_as_a_required_argument() {
        val request = Query.audioQueueItemCount("text:alpha")
        assertTrue(request.operation.query.contains("\$query: String!"))
        assertTrue(request.operation.query.contains("audioQueueItemCount(query: \$query)"))
        val operation = JsonHelper.jsonDecode<JsonObject>(JsonHelper.jsonEncode(request.operation))
        assertEquals("text:alpha", operation.getValue("variables").jsonObject.getValue("query").jsonPrimitive.content)
    }

    @Test
    fun mdns_status_only_requests_debug_data_when_selected() {
        val status = Query.mdnsState().operation.query
        val debug = Query.mdnsState(debug = true).operation.query
        assertTrue(status.contains("runtimeId revision running scanning"))
        for (field in listOf("services", "packetsIn", "packetsOut")) {
            assertFalse(status.contains(field))
            assertTrue(debug.contains(field))
        }
    }

    @Test
    fun typedRequestsOwnTheirResponseFieldsWithoutChangingTheEnvelope() {
        val requests = listOf(
            Query.audioPlaylists() to "audioPlaylists",
            Query.audioPlaylist("playlist") to "audioPlaylist",
            Query.audioPlaylistItems("playlist", 0, 10, "", com.ismartcoding.plain.models.AudioSortBy.TITLE_ASC) to "audioPlaylistItems",
            Query.audioPlayback() to "audioPlayback",
            Query.audioQueueIds(10) to "audioQueueItems",
            Query.audioQueueItemCount("") to "audioQueueItemCount",
            Query.audioQueueItems(0, 10, "") to "audioQueueItems",
            Mutation.createAudioPlaylist("Playlist") to "createAudioPlaylist",
            Query.contacts("", 10, 0) to "contacts",
            Query.calls("", 10, 0) to "calls",
            Query.sms("", 0, 10) to "sms",
            Query.packages("", 0, 10, FileSortBy.NAME_ASC) to "packages",
            Query.appFileName("file") to "appFiles",
            Query.feed("feed") to "feed",
            Query.feeds(false) to "feeds",
            Query.notes("", 10, 0) to "notes",
            Query.clipboardItems(10, 0, "") to "clipboardItems",
            Query.favoriteFolders() to "favoriteFolders",
            Query.shares() to "shares",
            Query.mediaRows(DataType.IMAGE, "", 10, 0, com.ismartcoding.plain.models.ImageSortBy.NAME_ASC) to "images",
            Query.mediaCount(DataType.IMAGE, "") to "imageCount",
            Query.selectedMediaPaths("videos", "ids:=video", 1) to "videos",
            Query.mdnsState() to "mdnsState",
            Mutation.saveNote("", "Title", "Content") to "createNote",
            Mutation.saveNote("note", "Title", "Content") to "updateNote",
        )

        for ((request, expected) in requests) {
            assertEquals(expected, request.field)
            val root = request.operation.query.substringAfter('{').trimStart().substringBefore('(').substringBefore(' ')
            assertEquals(expected, root)
            assertFalse("field" in JsonHelper.jsonDecode<JsonObject>(JsonHelper.jsonEncode(request.operation)))
        }
    }

    @Test
    fun typed_data_types_and_sort_orders_keep_graphql_enum_names() {
        assertEquals(JsonPrimitive("IMAGE"), Query.tags(DataType.IMAGE).operation.variables["type"])
        assertEquals(JsonPrimitive("IMAGE"), Mutation.createTag(DataType.IMAGE, "Tag").operation.variables["type"])
        assertEquals(
            JsonPrimitive("IMAGE"),
            Mutation.mediaAction(MediaAction.TRASH, DataType.IMAGE, "ids:=image", "").operation.variables["type"],
        )
        assertEquals(
            JsonPrimitive("NAME_ASC"),
            Query.mediaRows(DataType.IMAGE, "", 10, 0, com.ismartcoding.plain.models.ImageSortBy.NAME_ASC).operation.variables["sortBy"],
        )
    }

    @Test
    fun valuesRemainSeparateFromTheDocumentAndRoundTripThroughTheEnvelope() {
        val input = "a\"b\\c\n) { deleteNotes(query: \"all:true\") }"
        val request = Query.chatCount(input)
        assertEquals(Query.chatCount("ordinary").operation.query, request.operation.query)
        assertFalse(request.operation.query.contains(input))
        assertTrue(request.operation.query.contains("chatCount(query: \$query)"))
        val envelope = JsonHelper.jsonDecode<JsonObject>(JsonHelper.jsonEncode(request.operation))
        assertEquals(input, envelope.getValue("variables").jsonObject.getValue("query").jsonPrimitive.content)
        assertEquals(request.operation.query, envelope.getValue("query").jsonPrimitive.content)
        val paths = listOf("a\"", "b\\c", "line\nbreak")
        assertEquals(paths, Mutation.deleteFiles(paths).operation.variables.getValue("paths").jsonArray.map { it.jsonPrimitive.content })
    }

    @Test
    fun optionalUpdateArgumentsAreOmittedAndFalseIsRetained() {
        assertEquals(setOf("id"), Mutation.updateFeed("id", null, null, null).operation.variables.keys)
        val variables = Mutation.updateFeed("id", "", null, false).operation.variables
        assertEquals(JsonPrimitive(""), variables["name"])
        assertEquals(JsonPrimitive(false), variables["fetchContent"])
        assertFalse("url" in variables)
        assertEquals(JsonNull, Mutation.syncFeeds("").operation.variables["id"])
    }

    @Test
    fun retryChatItemPreservesRecipientSelection() {
        val retry = Mutation.retryChatItem("id", listOf("peer"))
        assertEquals("retryChatItem", retry.field)
        assertTrue(retry.operation.query.contains("retryChatItem(id: \$id, recipientIds: \$recipientIds)"))
        assertEquals(JsonArray(listOf(JsonPrimitive("peer"))), retry.operation.variables["recipientIds"])
        assertEquals(JsonNull, Mutation.retryChatItem("id", null).operation.variables["recipientIds"])
        assertEquals(JsonArray(emptyList()), Mutation.retryChatItem("id", emptyList()).operation.variables["recipientIds"])
    }

    @Test
    fun batchAliasesAndVariablesStayUniqueWhenIdsRepeat() {
        val request = Query.chatSnapshot(listOf("a\"", "a\""))
        assertTrue(request.operation.query.contains("message0:chatItem(id: \$id0)"))
        assertTrue(request.operation.query.contains("message1:chatItem(id: \$id1)"))
        assertEquals(mapOf("id0" to JsonPrimitive("a\""), "id1" to JsonPrimitive("a\"")), request.operation.variables)
    }

    @Test
    fun onlyMoveIncludesDestination() {
        for (action in MediaAction.entries) {
            val request = Mutation.mediaAction(action, DataType.IMAGE, "ids:=1", "a\"b")
            assertEquals(action == MediaAction.MOVE, "destDir" in request.operation.variables)
            if (action == MediaAction.MOVE) assertEquals(JsonPrimitive("a\"b"), request.operation.variables["destDir"])
        }
    }

    @Test
    fun dlnaCommandsBindTypedInputsAndKeepResponseMetadataOffTheWire() {
        val item = CastItem("a\"b", "title", durationMs = 4_000, type = DlnaCastType.AUDIO)
        val commands = listOf(
            CastCommand.StartScan to "startDlnaScan",
            CastCommand.StopScan to "stopDlnaScan",
            CastCommand.Select("id") to "selectDlnaDevice",
            CastCommand.Cast(item) to "castDlnaMedia",
            CastCommand.Play to "playDlna",
            CastCommand.Pause to "pauseDlna",
            CastCommand.Seek(42) to "seekDlna",
            CastCommand.Stop to "stopDlna",
            CastCommand.Exit to "exitDlna",
            CastCommand.Add(item) to "addDlnaItem",
            CastCommand.Remove("path") to "removeDlnaItem",
            CastCommand.RemoveAt(1) to "removeDlnaItemAt",
            CastCommand.Reorder(1, 2) to "reorderDlnaItems",
            CastCommand.Clear to "clearDlnaItems",
        )
        for ((command, expected) in commands) {
            val request = Mutation.dlna(command)
            assertEquals(expected, request.field)
            assertEquals(expected, request.operation.query.substringAfter('{').trimStart().substringBefore('(').substringBefore(' '))
            assertFalse("field" in JsonHelper.jsonDecode<JsonObject>(JsonHelper.jsonEncode(request.operation)))
        }
        val input = Mutation.dlna(CastCommand.Cast(item)).operation.variables.getValue("item").jsonObject
        assertEquals(JsonPrimitive(item.path), input["path"])
        assertEquals(JsonPrimitive(4_000L), input["durationMs"])
        assertEquals(JsonPrimitive("AUDIO"), input["type"])
        assertFalse("audio" in input)
    }

    @Test
    fun mediaSelectionsKeepTypeSpecificFields() {
        assertTrue(Query.mediaRows(DataType.AUDIO, "", 10, 0, com.ismartcoding.plain.models.AudioSortBy.TITLE_ASC).operation.query.contains("albumFileId"))
        assertTrue(Query.mediaRows(DataType.IMAGE, "", 10, 0, com.ismartcoding.plain.models.ImageSortBy.NAME_ASC).operation.query.contains("takenAt"))
        assertFalse(Query.mediaRows(DataType.DOC, "", 10, 0, com.ismartcoding.plain.models.DocSortBy.NAME_ASC).operation.query.contains("isFavorite"))
        assertTrue(Query.mediaCount(DataType.VIDEO, "").operation.query.contains("videoCount(query: \$query)"))
    }

    @Test
    fun variableRequestsOwnNamesAndPreserveDefaultInputFields() {
        val path = "a\"b\\c\n"
        assertEquals(mapOf("path" to JsonPrimitive(path)), Query.audioDuration(path).operation.variables)
        for ((type, field) in listOf(FileTaskType.COPY to "copyFiles", FileTaskType.MOVE to "moveFiles")) {
            val request = Mutation.transferFiles(type, listOf(path), "b")
            assertTrue(request.operation.query.contains(field))
            assertEquals(JsonPrimitive(path), request.operation.variables.getValue("src").jsonArray.single())
            assertEquals(JsonPrimitive("b"), request.operation.variables.getValue("dstDir"))
            assertEquals(setOf("src", "dstDir"), request.operation.variables.keys)
            assertTrue(request.operation.query.contains("dstDir: \$dstDir"))
            val remote = Mutation.transferFiles(type, listOf(path), "b", "peer")
            assertTrue(remote.operation.query.contains("dstPeerId: \$dstPeerId"))
            assertEquals(JsonPrimitive("peer"), remote.operation.variables.getValue("dstPeerId"))
        }
    }

    @Test
    fun imageEditorReadsAndWritesProjectDimensionsWithoutLayerCount() {
        val timestamp = "2026-01-01T00:00:00Z"
        val summary = JsonHelper.jsonDecode<ImageEditorProjectSummary>(
            """{"id":"fixture","thumbnail":null,"canvasWidth":640,"canvasHeight":480,"updatedAt":"$timestamp"}"""
        )
        val project = JsonHelper.jsonDecode<ImageEditorProject>(
            """{"id":"fixture","stateB64":"","thumbnail":null,"canvasWidth":640,"canvasHeight":480,"createdAt":"$timestamp","updatedAt":"$timestamp"}"""
        )
        assertEquals(640 to 480, summary.canvasWidth to summary.canvasHeight)
        assertEquals(640 to 480, project.canvasWidth to project.canvasHeight)
        for (operation in listOf(
            Query.imageEditorProjects().operation, Query.imageEditorProject(project.id).operation,
            Mutation.saveImageEditorProject(project.id, project).operation,
        )) {
            assertTrue(operation.query.contains("canvasWidth canvasHeight"))
            assertFalse(operation.query.contains("layerCount"))
        }
    }

    @Test
    fun structuredInputsExcludeOutputFieldsAndPreserveDatesAndNulls() {
        val created = Mutation.saveNote("", "title", "body")
        assertEquals("createNote", created.field)
        assertEquals(setOf("input"), created.operation.variables.keys)
        assertEquals(setOf("title", "content"), created.operation.variables.getValue("input").jsonObject.keys)
        val edited = Mutation.saveNote("id", "", "body")
        assertEquals("updateNote", edited.field)
        assertEquals(JsonPrimitive("id"), edited.operation.variables["id"])
        val project = Mutation.saveImageEditorProject("id", ImageEditorProject("id")).operation.variables.getValue("input").jsonObject
        assertEquals(setOf("stateB64", "thumbnail", "canvasWidth", "canvasHeight"), project.keys)
        assertEquals(JsonNull, project["thumbnail"])
        val expiresAt = Instant.parse("2026-01-01T00:00:00.123456789Z")
        val shareInput = com.ismartcoding.plain.models.ShareInput("name", "", expiresAt, true, listOf(com.ismartcoding.plain.models.SharePath("/file", "/file", false)))
        assertEquals(JsonHelper.jsonEncodeToElement(shareInput), Mutation.createShare(shareInput).operation.variables["input"])
        assertEquals(JsonPrimitive(expiresAt.toString()), Mutation.createShare(shareInput).operation.variables.getValue("input").jsonObject["expiresAt"])
        assertEquals(JsonNull, Mutation.updateShare("share", shareInput.copy(expiresAt = null)).operation.variables.getValue("input").jsonObject["expiresAt"])
    }
}
