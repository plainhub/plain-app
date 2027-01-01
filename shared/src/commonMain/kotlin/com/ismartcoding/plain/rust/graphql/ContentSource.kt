package com.ismartcoding.plain.rust.graphql

import com.ismartcoding.plain.features.chat.peer.ManagedDeviceClient
import com.ismartcoding.plain.features.files.FavoriteFoldersApi
import com.ismartcoding.plain.features.files.FavoriteFoldersClient
import com.ismartcoding.plain.features.files.FileLocationApi
import com.ismartcoding.plain.features.files.FileLocationClient
import com.ismartcoding.plain.features.files.FileTaskApi
import com.ismartcoding.plain.features.files.FileTaskClient
import com.ismartcoding.plain.features.files.FilesApi
import com.ismartcoding.plain.features.files.FilesClient
import com.ismartcoding.plain.features.shares.SharesApi
import com.ismartcoding.plain.features.shares.SharesClient
import com.ismartcoding.plain.graphql.Query
import com.ismartcoding.plain.graphql.Subscription
import com.ismartcoding.plain.models.ManagedDeviceInfo
import com.ismartcoding.plain.models.Volume
import com.ismartcoding.plain.platform.files.fileExists
import com.ismartcoding.plain.platform.files.getInternalStoragePath
import com.ismartcoding.plain.platform.files.hasSystemFolderAccess
import com.ismartcoding.plain.platform.files.isSystemFolderPath
import com.ismartcoding.plain.platform.permissions.supportsDirectorySelection
import com.ismartcoding.plain.platform.media.prepareFileForExternalUse
import com.ismartcoding.plain.platform.system.AppFeatureType
import com.ismartcoding.plain.platform.system.appDir
import com.ismartcoding.plain.platform.system.hasPermission
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.transform

sealed class ContentSource(val api: GraphqlClient) {
    object Local : ContentSource(GraphqlApi)
    class Remote internal constructor(internal val client: ManagedDeviceClient) : ContentSource(client.api) {
        val info: ManagedDeviceInfo get() = client.currentInfo
    }

    val key: String get() = when (this) { Local -> "local"; is Remote -> client.key }

    internal val usesSystemDirectoryPicker: Boolean get() = this === Local && supportsDirectorySelection

    internal val cast by lazy { when (this) {
        Local -> com.ismartcoding.plain.features.dlna.sender.RustDlnaSender
        is Remote -> com.ismartcoding.plain.features.dlna.sender.DlnaSenderClient(api)
    } }

    internal val audioPlayback by lazy { when (this) { Local -> null; is Remote -> com.ismartcoding.plain.features.audio.RemoteAudioPlayback(this) } }

    val capabilities: Collection<com.ismartcoding.plain.platform.system.Capability> get() = when (this) {
        Local -> com.ismartcoding.plain.platform.system.getDeviceCapabilities()
        is Remote -> info.capabilities
    }

    val catalog by lazy {
        if (this is Remote) com.ismartcoding.plain.features.media.MediaCatalogApi(api) { _, _, path -> fileForOpen(path) }
        else com.ismartcoding.plain.features.media.MediaCatalogClient
    }
    val media by lazy { com.ismartcoding.plain.features.media.MediaApi(api) }
    val mediaActions by lazy { com.ismartcoding.plain.features.media.actions.MediaActionApi(api) }
    val chats by lazy { com.ismartcoding.plain.features.chat.ChatApi(api) }
    val chatSender by lazy { com.ismartcoding.plain.features.chat.ShareSendApi(api) }
    val storedFiles by lazy { com.ismartcoding.plain.features.files.stored.AppFilesApi(api) }
    val packages by lazy { com.ismartcoding.plain.features.packages.PackagesApi(api) }
    internal val tags by lazy { com.ismartcoding.plain.features.tags.TagsApi(api) }
    internal val notes by lazy { com.ismartcoding.plain.features.notes.NotesApi(api) }
    internal val feeds by lazy { com.ismartcoding.plain.features.feeds.FeedsApi(api) }
    val feedEntries by lazy { com.ismartcoding.plain.features.feeds.FeedEntriesApi(api) }
    val queue by lazy { if (this is Remote) com.ismartcoding.plain.features.audio.AudioQueueApi(api) else com.ismartcoding.plain.features.audio.AudioQueueClient }
    val playlists by lazy { com.ismartcoding.plain.features.audio.AudioPlaylistsApi(api) }
    val audioOverview by lazy { com.ismartcoding.plain.features.audio.AudioOverviewApi(api) }
    val history by lazy { com.ismartcoding.plain.features.media.MediaPlayHistoryApi(api) }
    val files: FilesApi by lazy { when (this) {
        Local -> FilesClient
        is Remote -> FilesApi(api, client::writeChunks, tasks::awaitCompletion)
    } }

    internal fun volumeChanged(): Flow<List<Volume>> {
        val request = Subscription.volumeChanged()
        return when (this) {
            Local -> AppSubscriptions.subscription(request).transform { update ->
                when (update) {
                    is SubscriptionUpdate.Data -> emit(update.value)
                    is SubscriptionUpdate.Failed -> throw update.error
                    SubscriptionUpdate.Attached -> Unit
                }
            }
            is Remote -> client.subscribe(request.operation).map { request.decode(checkNotNull(it.data)) }
        }
    }
    val tasks: FileTaskApi by lazy {
        when (this) {
            Local -> FileTaskClient
            is Remote -> FileTaskApi(api) { request ->
                client.subscribe(request.operation).map { request.decode(checkNotNull(it.data)) }
            }
        }
    }
    val favorites: FavoriteFoldersApi by lazy { if (this is Remote) FavoriteFoldersApi(api) else FavoriteFoldersClient }
    val locations: FileLocationApi by lazy { if (this is Remote) FileLocationApi(api) else FileLocationClient }
    val shares: SharesApi by lazy { if (this is Remote) SharesApi(api) else SharesClient }
    val appPath: String get() = when (this) {
        Local -> appDir()
        is Remote -> info.appDir
    }
    val rootPath: String get() = when (this) {
        Local -> getInternalStoragePath()
        is Remote -> info.appDir
    }

    suspend fun fileForOpen(path: String, name: String = path.substringAfterLast('/')): String = when (this) {
        Local -> prepareFileForExternalUse(path)
        is Remote -> client.downloadFile(path, name)
    }

    suspend fun exists(path: String): Boolean = when (this) {
        Local -> if (path.isSystemFolderPath() && hasSystemFolderAccess() && AppFeatureType.FILES.hasPermission()) {
            api.execute(Query.fileInfo(path)) != null
        } else fileExists(path)
        is Remote -> if (path == info.appDir || path == info.downloadsDir) true else {
            val parent = path.trimEnd('/').substringBeforeLast('/', "/")
            files.searchName(path.trimEnd('/').substringAfterLast('/'), parent, true, com.ismartcoding.plain.features.files.FileSortBy.NAME_ASC).any { it.path == path }
        }
    }
}
