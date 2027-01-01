package com.ismartcoding.plain

import com.ismartcoding.plain.api.graphql.readMainSchema
import com.ismartcoding.plain.graphql.Fragments
import com.ismartcoding.plain.platform.system.Capability
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.test.fail

class ApiContractTest {
    private val sdl: String = readMainSchema()

    @Test
    fun appCapabilitiesMatchThePublicContractWithoutPlaybackConversionFlags() {
        val body = Regex("""enum Capability \{([\s\S]*?)\}""")
            .find(sdl)?.groupValues?.get(1) ?: fail("Capability enum missing")
        val names = Regex("""(?m)^\s*([A-Z_]+)\s*$""").findAll(body)
            .map { it.groupValues[1] }.toSet()
        assertFalse("VIDEO_REMUX" in names, "Remux is an internal playback operation")
        assertFalse("VIDEO_TRANSCODE" in names, "Transcode is an internal playback operation")
        assertEquals(names, Capability.entries.map { it.name }.toSet())
    }

    @Test
    fun nativeChatSelectionMatchesTheLockedCoreContentUnion() {
        val union = Regex("""(?m)^union ChatContent\s*=\s*(.+)$""")
            .find(sdl)?.groupValues?.get(1) ?: fail("ChatContent union missing")
        val declared = union.split('|').map(String::trim).toSet()
        val selected = Regex("""\.\.\. on (\w+)""").findAll(Fragments.CHAT_ITEM)
            .map { it.groupValues[1] }.toSet()
        assertEquals(declared, selected, "Native chat uses a fragment outside the locked Core ChatContent union")
    }

    @Test
    fun activeHttpsCertificateFingerprintIsNullableAppMetadata() {
        val app = Regex("type App \\{([\\s\\S]*?)\\}").find(sdl)?.groupValues?.get(1) ?: fail("App type missing")
        assertEquals("String", Regex("tlsCertificateSha256: ([^\\s]+)").find(app)?.groupValues?.get(1))
    }

    @Test
    fun localManagementOperationsAreNotGraphqlRoots() {
        for (name in listOf("cacheRemoteFile", "systemPrefs", "systemSettings", "userSettings", "toggleNotificationApp", "cycleAudioPlayMode",
            "tlsCertificateSignature", "resetPassword", "generatePassword", "passwordConfigured", "resetUrlToken", "resetAdbToken",
            "setNotificationFilterMode", "clearNotificationFilterApps", "pairingCode", "isPairingRequestCurrent",
            "logoutPeer", "controlPeerStatus", "filePaths", "importNoteImage", "importPomodoroSound",
            "dlnaReceiver", "controlDlnaReceiver", "scanHistory", "addScanHistory", "removeScanHistory",
            "vpnActive")) {
            if (Regex("(?m)^\\s*$name(?:\\(|:)").containsMatchIn(sdl)) fail("Internal operation exposed: $name")
        }

        // Core exposes authenticated, HTTP_SERVER-gated leases for Web diagnostics.
        val mutations = operationFieldDeclarationsIn("Mutation")
        for (name in listOf("acquireMdnsDebugSession", "releaseMdnsDebugSession")) {
            assertTrue("$name(token: String!): Boolean!" in mutations, "Web diagnostics lease contract drifted: $name")
            assertFalse(name in operationFieldNamesIn("Query"), "Lease changes must remain mutations: $name")
            assertFalse(name in operationFieldNamesIn("Subscription"), "Lease changes must remain mutations: $name")
        }
    }

    // Fields that keep a raw String id although the naming rule says ID.
    // Each entry must be justified in the API contract ("deliberate exceptions").
    private val stringIdAllowlist = setOf(
        // Each entry must be justified in the API contract ("deliberate exceptions").
        "photoId", // Android RawContact photo row id (Contact, Android-only feature)
        "thumbnailId",
        "requestId", // sendSms request id — idempotency key, not an entity id
        "subscriptionId", // Android SIM subscription integer (slot index), not an entity id
        // fileId value space is String, never ID (2026-09-21 user decision: all fileIds are String).
        "albumFileId", // Audio.albumFileId — album-art display fileId token
        "AppFile", // AppFile.id — content-addressable app file store fileId
        "fileId", // chunk-flow args (uploadedChunks/mergeStatus/deleteChunks/mergeChunks/mergeAppFileChunks)
        "fileIds", // ChatDownloadInput and ChatDownloadSource attachment file ids
        "runtimeId",
        "clientIds",
    )

    // Bulk destructive/modify mutations that must return ActionResult.
    private val actionResultMutations = setOf(
        "deleteNotifications", "deleteClipboardItems",
        "deleteSms", "trashSms", "restoreSms", "deleteCalls", "deleteContacts",
        "deleteChatItems", "trashNotes", "restoreNotes", "deleteNotes",
        "deleteFeedEntries", "markFeedEntriesRead", "trashMediaItems",
        "restoreMediaItems",
    )

    private val bulkQueryMutations = setOf(
        "deleteMediaItems", "trashMediaItems", "restoreMediaItems", "moveMediaItems",
        "trashNotes", "restoreNotes", "deleteNotes", "saveFeedEntriesToNotes",
        "deleteFeedEntries", "markFeedEntriesRead", "trashSms", "restoreSms", "deleteSms",
        "deleteCalls", "deleteContacts", "deleteChatItems", "deleteClipboardItems", "deleteFileTasks",
    )

    @Test
    fun sdlSnapshotCoversTheWholeContract() {
        val queries = operationFieldNamesIn("Query")
        val mutations = operationFieldNamesIn("Mutation")
        val subscriptions = operationFieldDeclarationsIn("Subscription")
        assertTrue("sharesChanged: [Share!]!" in subscriptions)
        if (queries.size != 126 || mutations.size != 191 || subscriptions.size != 43) {
            fail(
                "Shared Rust schema fragments declare ${queries.size} Query / ${mutations.size} " +
                    "Mutation and ${subscriptions.size} Subscription operations — the contract has 126 / 191 / 43. The snapshot looks truncated or " +
                    "drifted; every check in this class reads it, so they would pass on an empty file.",
            )
        }
    }

    @Test
    fun hardware_sharing_control_is_part_of_the_main_schema() {
        val queries = operationFieldDeclarationsIn("Query")
        val mutations = operationFieldDeclarationsIn("Mutation")
        assertTrue("hardwareSessions: [HardwareSession!]!" in queries)
        assertTrue("cameraControls(id: ID!): CameraControls!" in queries)
        assertTrue("startHardwareSession(type: HardwareType!): HardwareSession!" in mutations)
        assertTrue("setCameraFacing(id: ID!, facing: CameraFacing!): CameraControls!" in mutations)
        assertTrue("setCameraTorch(id: ID!, enabled: Boolean!): CameraControls!" in mutations)
        assertTrue("setCameraZoom(id: ID!, zoomPercent: Int!): CameraControls!" in mutations)
        assertTrue("requestCameraKeyFrame(id: ID!): Boolean!" in mutations)
        assertTrue("stopHardwareSession(id: ID!): Boolean!" in mutations)
        assertTrue("hardwareSessionChanged: HardwareSession!" in operationFieldDeclarationsIn("Subscription"))
    }

    @Test
    fun volumeNamesUseTheSharedVolumeContract() {
        assertTrue("volumes: [Volume!]!" in operationFieldDeclarationsIn("Query"))
        assertTrue("volumeChanged: [Volume!]!" in operationFieldDeclarationsIn("Subscription"))
        assertTrue("setVolumeName(id: ID!, name: String!): Boolean!" in operationFieldDeclarationsIn("Mutation"))
        assertTrue("refreshVolumeSizes: Boolean!" in operationFieldDeclarationsIn("Mutation"))
        assertFalse("setVolumeBookmarkAlias" in operationFieldNamesIn("Mutation"))

        val selectedFields = Fragments.VOLUME.split(' ').toSet()
        val volumeFields = mutableMapOf<String, String>()
        forEachTypedField { (owner, name, type) ->
            if (owner == "Volume" && name in selectedFields) volumeFields[name] = type
            if (owner == "Volume") assertFalse(name in setOf("displayName", "alias", "label"))
            if (owner == "Volume" && name == "diskId") assertEquals("ID!", type)
            if (owner == "Volume" && name == "mountPoint") assertEquals("String", type)
            if (owner == "VolumeBookmark") assertFalse(name == "alias")
        }
        assertEquals(
            mapOf("id" to "ID!", "name" to "String!", "path" to "String!",
                "totalBytes" to "Long", "usedBytes" to "Long", "driveType" to "DriveType!", "isAvailable" to "Boolean!"),
            volumeFields,
        )
    }

    @Test
    fun hostCallbacksAreNotExposedAsSubscriptions() {
        val declarations = operationFieldDeclarationsIn("Subscription")
        assertTrue("httpServerChanged: HttpServer!" in declarations)
        assertTrue("clipboardHistoryChanged: Boolean!" in declarations)
        assertTrue("audioQueueChanged: Boolean!" in declarations)
        assertTrue("fileTasksChanged: [FileTask!]!" in declarations)
        val subscriptions = operationFieldNamesIn("Subscription")
        for (name in listOf("contentChanged", "networkChanged", "audioLibraryChanged",
            "onlineClientsUpdated", "peerClipboardChanged",
            "sharedFolderDownloadsChanged", "dlnaRendererChanged", "dlnaSenderUpdated",
            "peerTransportsUpdated", "appUpdateDownloadUpdated", "feedSyncUpdated",
            "audioPlaybackChanged", "pairingSucceeded")) {
            if (name in subscriptions) fail("Host callback exposed as a subscription: $name")
        }
    }

    @Test
    fun clientIdentityUsesIdAndRetainsNullability() {
        val fields = mutableMapOf<String, String>()
        forEachTypedField { (owner, name, type) ->
            if (name == "clientId") fields[owner] = type
        }
        assertEquals("ID!", fields["App"])
        assertEquals("ID!", fields["Session"])
        assertFalse("FileTask" in fields, "File task ownership must stay internal")
        assertEquals("ID", fields["Event"])

        val arguments = mutableMapOf<String, String>()
        forEachOperationArgument { (op, name, type) ->
            if (name == "clientId") arguments[op] = type
        }
        assertEquals("ID!", arguments["renameSession"])
        assertEquals("ID!", arguments["revokeSession"])
    }

    @Test
    fun idSuffixedFieldsUseTheIdScalar() {
        val stringIdFields = mutableMapOf(
            "EventDisk.id" to "String", // Captured platform disk identifier.
            "EventVolume.id" to "String", // Captured platform volume identifier.
            "EventSession.clientId" to "String!", // Captured identity, not the current Session entity field.
            "ActionCompletion.confirmationId" to "String!",
            "DeleteReceipt.confirmationId" to "String",
        )
        forEachTypedField { (owner, name, type) ->
            val field = "$owner.$name"
            val stringType = stringIdFields.remove(field)
            if (stringType != null) {
                assertEquals(stringType, type, "Wire type changed: $field")
                return@forEachTypedField
            }
            val isIdName = isIdName(name)
            if (!isIdName) return@forEachTypedField
            val usesIdScalar = type.startsWith("ID") || type.startsWith("[ID")
            if (!usesIdScalar && owner !in stringIdAllowlist && name !in stringIdAllowlist) {
                fail("Field $field is typed '$type' — id-suffixed fields must use the ID scalar (spec §IDs).")
            }
        }
        assertTrue(stringIdFields.isEmpty(), "Missing string identifier fields: ${stringIdFields.keys}")
    }

    @Test
    fun idSuffixedArgumentsUseTheIdScalar() {
        forEachOperationArgument { (op, name, type) ->
            val isIdName = isIdName(name)
            if (!isIdName) return@forEachOperationArgument
            val usesIdScalar = type.startsWith("ID") || type.startsWith("[ID")
            if (!usesIdScalar && name !in stringIdAllowlist) {
                fail("Argument $op($name:) is typed '$type' — id-suffixed arguments must use the ID scalar (spec §IDs).")
            }
        }
    }

    @Test
    fun bulkMutationsReturnDeclaredReceipts() {
        val returns = mutationReturnTypes()
        actionResultMutations.forEach { op ->
            val type = returns[op] ?: fail("Mutation $op disappeared from the schema — update ApiContractTest.actionResultMutations.")
            assertEquals("ActionResult!", type, "Bulk mutation $op must return ActionResult! (spec §bulk operations).")
        }
        assertEquals("DeleteReceipt!", returns["deleteMediaItems"])
        assertEquals("MediaMoveResult!", returns["moveMediaItems"])
    }

    @Test
    fun fileTaskOperationsKeepTheirOwnContracts() {
        val mutations = operationFieldDeclarationsIn("Mutation")
        assertTrue("deleteFiles(paths: [String!]!): FileTask!" in mutations)
        assertTrue("deleteFileTasks(query: String!): Boolean" in mutations)
        assertTrue("fileTasks(query: String!, offset: Int!, limit: Int!): [FileTask!]!" in operationFieldDeclarationsIn("Query"))
    }

    @Test
    fun bulkQueryMutationsKeepQueryRequired() {
        val signatures = operationSignaturesIn("Mutation")
        bulkQueryMutations.forEach { op ->
            val sig = signatures.firstOrNull { it.startsWith("$op(") }
                ?: fail("Mutation $op disappeared from the schema — update ApiContractTest.bulkQueryMutations.")
            if (!sig.contains("query: String!")) {
                fail("Mutation $sig must declare query: String! — the empty-query bulk guard relies on a required query (spec §5).")
            }
        }
        val queryShaped = signatures
            .filter { it.contains("query: String!") }
            .map { it.substringBefore("(").trim() }
            .filter { it in actionResultMutations }
            .toSet()
        val expected = queryShaped + setOf("deleteMediaItems", "moveMediaItems", "saveFeedEntriesToNotes", "deleteFileTasks")
        assertEquals(expected, bulkQueryMutations,
            "Query-shaped bulk mutations drifted — update bulkQueryMutations and guard the new entry (spec §5).")
    }

    @Test
    fun paginatedListsAlwaysPairOffsetLimitAndQuery() {
        forEachQuerySignature { signature ->
            if (signature.contains("offset")) {
                if (Regex("""(?:offset|limit|query):[^,)]*=""").containsMatchIn(signature)) fail("Query $signature — pagination arguments must not have defaults.")
                if (!signature.contains("offset: Int!")) fail("Query $signature — offset must be Int!.")
                if (!signature.contains("limit: Int!")) fail("Query $signature — paginated query must declare limit: Int!.")
                if (!signature.contains("query: String!") && !signature.startsWith("dbTableRows(")) fail("Query $signature — paginated query must declare query: String! (spec §3).")
            }
            if (signature.contains("limit") && !signature.contains("offset")) {
                fail("Query $signature — limit without offset.")
            }
        }
    }

    @Test
    fun durationsAndSizesCarryUnitsAnd64BitWidth() {
        // Bare duration fields are forbidden — use durationMs / durationSec / *Min / *Sec.
        forbiddenPattern("""\bduration:""".trim()) { "bare duration is forbidden — use durationMs/durationSec — $it" }
        forbiddenPattern("""\btimeLeft(?!Sec):""".trim()) { "use timeLeftSec — $it" }
        forbiddenPattern("""\btotalTime(?!Sec):""".trim()) { "use totalTimeSec — $it" }
        forbiddenPattern("""\bworkDuration(?!Min):""".trim()) { "use workDurationMin — $it" }
        forbiddenPattern("""\bshortBreakDuration(?!Min):""".trim()) { "use shortBreakDurationMin — $it" }
        forbiddenPattern("""\blongBreakDuration(?!Min):""".trim()) { "use longBreakDurationMin — $it" }
        // Sizes/durations over 2 GiB overflow GraphQL Int (32-bit).
        forbiddenPattern("""\bsize: Int\b""".trim()) { "size must be Long — $it" }
    }

    @Test
    fun timestampsAreInstantsNotRawNumbersOrStrings() {
        forbiddenPattern("""\w+At: (Long|String)""".trim()) { "timestamp fields must use the Instant scalar — $it" }
    }

    @Test
    fun operationsReturningEntityIdsUseIdScalar() {
        // Operations whose return value is a list of entity ids must use [ID!]! —
        // raw [String!]! return shapes bypass the id-suffix field check.
        val returns = mutationReturnTypes()
        assertEquals("[ID!]!", returns["saveFeedEntriesToNotes"],
            "saveFeedEntriesToNotes returns feed-entry ids — must be [ID!]! (spec §1/§4).")
    }

    @Test
    fun countSiblingsCarryTheListFilter() {
        val querySigs = operationSignaturesIn("Query")
        querySigs.forEach { sig ->
            if (!sig.contains("offset")) return@forEach
            val list = sig.substringBefore("(")
            val countSig = querySigs.firstOrNull { it.startsWith("${list}Count(") } ?: return@forEach
            if (!countSig.contains("query: String!")) fail("Query $countSig must declare query: String! — sibling of paginated $sig (spec §3).")
        }
    }

    @Test
    fun legacyShapesAreGone() {
                forbiddenPattern("prefsPath|prefEntries|deletePrefEntry|setSystemPref|setUserPref|deletePref") {
                    "legacy preference operations must not return; use prefs and setPref/removePref: $it"
                }
        forbiddenPattern("restoreImageSearch") { "Image model restoration belongs to shared Rust startup: $it" }
        forbiddenPattern("peerAwareConfig|PeerAwareConfig") { "Aware SDK parameters belong to shared Rust platform requests: $it" }
        forbiddenPattern("MediaActionResult") { "legacy MediaActionResult must not come back — use ActionResult — $it" }
        forbiddenPattern("smsAllCounts") { "renamed to smsBoxCounts — $it" }
        forbiddenPattern("feedsCount") { "renamed to feedEntryCounts — $it" }
        forbiddenPattern("topItems|topItemPaths") { "use coverItems for media buckets — $it" }
        forbiddenPattern("fetchFeedContent") { "duplicate of syncFeedEntryContent was removed — $it" }
        // 2026-09-24 naming cleanup (API_SPEC §7) — old names must not come back.
        forbiddenPattern("filesCount") { "renamed to fileCount — $it" }
        if ("screenMirrorState" in operationFieldNamesIn("Query")) fail("Query screenMirrorState was renamed to isScreenMirroring")
        forbiddenPattern("syncFeedContent") { "renamed to syncFeedEntryContent (the id is a feed-entry id) — $it" }
        forbiddenPattern("renameAudioPlaylist") { "renamed to updateAudioPlaylist (returns the entity) — $it" }
        forbiddenPattern("archiveConversation") { "renamed to archiveSmsConversation/unarchiveSmsConversation — $it" }
        forbiddenPattern("""\bchildren:""") { "File.children was renamed to childCount (it is a count, not a collection) — $it" }
        forbiddenPattern("""\bdeleteClipboard\b""".trim()) { "renamed to deleteClipboardItems — $it" }
        forbiddenPattern("""\bdeleteClipboards\b""".trim()) { "renamed to deleteClipboardItems (the entity is ClipboardItem) — $it" }
        forbiddenPattern("""\barchivedConversations\b""".trim()) { "renamed to archivedSmsConversations (Sms prefix, aligned with smsConversations) — $it" }
    }

    // ------------------------------------------------------------------
    // SDL parsing helpers (line-oriented; the printer emits one field per line).
    // ------------------------------------------------------------------

    private fun forEachTypedField(block: (Triple<String, String, String>) -> Unit) {
        var owner = ""
        sdl.lineSequence().forEach { raw ->
            val line = raw.trim()
            val typeHeader = Regex("^(?:extend )?type (\\w+)( implements.*)? \\{$").find(line)
            val inputHeader = Regex("^input (\\w+) \\{$").find(line)
            if (typeHeader != null) owner = typeHeader.groupValues[1]
            if (inputHeader != null) owner = inputHeader.groupValues[1]
            if (line == "}") owner = ""
            val field = Regex("^(\\w+): ([^ ]+.*),?$").find(line)
            if (field != null && owner.isNotEmpty() && !line.startsWith("\"")) {
                block(Triple(owner, field.groupValues[1], field.groupValues[2].trimEnd(',')))
            }
        }
    }

    private fun forEachOperationArgument(block: (Triple<String, String, String>) -> Unit) {
        operationSignatures().forEach { signature ->
            val opName = signature.substringBefore("(").trim()
            signature.substringAfter("(", "").substringBeforeLast(")").split(", ").forEach { arg ->
                val name = arg.substringBefore(":").trim()
                val type = arg.substringAfter(":", "").trim()
                if (name.isNotEmpty() && type.isNotEmpty()) block(Triple(opName, name, type))
            }
        }
    }

    private fun forEachQuerySignature(block: (String) -> Unit) {
        sdl.lineSequence().map { it.trim() }.filter { it.contains("(") && it.contains("):") }
            .forEach { block(it.trimEnd(',')) }
    }

    private fun mutationReturnTypes(): Map<String, String> =
        operationSignatures().mapNotNull { signature ->
            if (!signature.contains("(")) return@mapNotNull null
            val name = signature.substringBefore("(").trim()
            val ret = signature.substringAfterLast("): ").trimEnd(',')
            name to ret
        }.toMap()

    /** Lines of the Query/Mutation blocks that declare an operation (contain a `(`). */
    private fun operationSignatures(): List<String> {
        val lines = sdl.lineSequence().map { it.trim() }.toList()
        val out = mutableListOf<String>()
        var inOperationBlock = false
        lines.forEach { line ->
            if (line == "type Query {" || line == "type Mutation {" || line == "extend type Query {" || line == "extend type Mutation {") inOperationBlock = true
            if (line == "}") inOperationBlock = false
            if (inOperationBlock && line.contains("(")) out.add(line.trimEnd(','))
        }
        return out
    }

    /** id/id-ish names, including casing drift like `diskID` (spec §IDs). */
    private fun isIdName(name: String): Boolean =
        name == "id" || name.endsWith("Id") || name.endsWith("Ids") || name.endsWith("IDs") || name.endsWith("ID")

    /** Lines of one top-level operation block (Query/Mutation) that declare an operation. */
    private fun operationSignaturesIn(block: String): List<String> {
        var inside = false
        val out = mutableListOf<String>()
        sdl.lineSequence().map { it.trim() }.forEach { line ->
            if ((line == "type $block {" || line == "extend type $block {")) inside = true
            if (inside && line == "}") inside = false
            if (inside && line.contains("(")) out.add(line.trimEnd(','))
        }
        return out
    }

    /**
     * Every operation declaration in one root, including argument-less fields.
     */
    private fun operationFieldDeclarationsIn(block: String): List<String> {
        var inside = false
        val out = mutableListOf<String>()
        var inDescription = false
        sdl.lineSequence().forEach { raw ->
            val line = raw.trim()
            if ((line == "type $block {" || line == "extend type $block {")) { inside = true; return@forEach }
            if (!inside) return@forEach
            if (line == "}") { inside = false; return@forEach }
            // Descriptions span triple-quoted lines and must not be parsed as fields.
            if (inDescription) { if (line.endsWith("\"\"\"")) inDescription = false; return@forEach }
            if (line.startsWith("\"\"\"")) {
                if (!line.endsWith("\"\"\"") || line.length < 6) inDescription = true
                return@forEach
            }
            if (line.isEmpty() || line.startsWith("#")) return@forEach
            if (Regex("^\\w+[(:]").containsMatchIn(line)) out.add(line)
        }
        return out
    }

    private fun operationFieldNamesIn(block: String): List<String> =
        operationFieldDeclarationsIn(block).map { it.substringBefore('(').substringBefore(':') }

    private fun forbiddenPattern(pattern: String, message: (String) -> String) {
        val regex = Regex(pattern)
        sdl.lineSequence().map { it.trim() }.filter { regex.containsMatchIn(it) }.firstOrNull()?.let {
            fail(message(it))
        }
    }
}
