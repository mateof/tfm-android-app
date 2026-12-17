package com.mateof.tfm.data.model

import kotlinx.serialization.Serializable

// Endpoints added by TelegramFileManager 4.x. Every field has a default so
// older servers (and Gson on the SignalR side) can leave anything out.

// ---------------------------------------------------------------------------
// Capabilities (/api/mobile/capabilities)
// ---------------------------------------------------------------------------

@Serializable
data class CapabilitiesDto(
    val apiVersion: Int = 0,
    val serverVersion: String? = null,
    val features: List<String> = emptyList()
)

object Feature {
    const val THUMBNAILS = "files.thumbnails"
    const val PRELOAD = "files.preload"
    const val REFRESH_PROGRESS = "channels.refreshProgress"
    const val EVENTS = "events.hub"
    const val MESSAGES_BROWSE = "messages.browse"
    const val MESSAGES_CONTENT = "messages.content"
    const val SEARCH = "search.v1"
    const val PLAYER_SYNC = "player.sync"
    const val TRANSFERS_REMOVE = "transfers.remove"
    const val DELETE_OPERATIONS = "files.deleteOperations"
    const val CUE = "files.cue"
    const val AUDIO_INFO = "files.audioInfo"
    const val ARCHIVES = "local.archives"
    const val AUTO_EXTRACT = "transfers.autoExtract"
    const val AUDIOBOOKS = "audiobooks"
    /** "Mi lista", own lists and smart lists. */
    const val LIBRARY_LISTS = "library.lists"
    /** The sagas (TMDB collections) of the library. */
    const val LIBRARY_SAGAS = "library.sagas"
    /** Groups with topics: `isForum`, `GET channels/{id}/topics` and `topicId` on the message endpoints. */
    const val MESSAGES_TOPICS = "messages.topics"
    /** Documentaries as their own library section: `kind=documentary` and `isDocumentary`. */
    const val LIBRARY_DOCUMENTARIES = "library.documentaries"
}

// ---------------------------------------------------------------------------
// Channel refresh progress
// ---------------------------------------------------------------------------

@Serializable
data class RefreshFilterProgressDto(
    val type: String? = null,
    val fetched: Long = 0,
    val total: Long? = null,
    val done: Boolean = false,
    val pending: Boolean = false,
    val waitUntil: String? = null
)

@Serializable
data class ChannelRefreshProgressDto(
    val running: Boolean = false,
    val phase: String? = null,
    val startedAt: String? = null,
    val filters: List<RefreshFilterProgressDto> = emptyList(),
    val newFiles: Int = 0,
    val indexed: Int = 0,
    val cancelRequested: Boolean = false
)

// ---------------------------------------------------------------------------
// Messages search
// ---------------------------------------------------------------------------

@Serializable
data class MessagesPageDto(
    val items: List<ChannelMessageDto> = emptyList(),
    val total: Long = 0,
    val nextOffsetId: Long? = null
)

@Serializable
data class ChatWindowDto(
    // Newest first.
    val items: List<ChannelMessageDto> = emptyList(),
    val hasOlder: Boolean = false,
    val hasNewer: Boolean = false,
    // Ends of the window; they count unlisted service messages, so page with these.
    val oldestId: Long? = null,
    val newestId: Long? = null
)

/** A topic of a group with topics; [id] is what `topicId` takes ("General" is 1). */
@Serializable
data class ChatTopicDto(
    val id: Int = 0,
    val title: String = "",
    // #rrggbb
    val color: String? = null,
    val lastMessageDate: String? = null,
    val isPinned: Boolean = false,
    val isClosed: Boolean = false
)

@Serializable
data class MessageCountsDto(
    val media: Long = 0,
    val photos: Long = 0,
    val videos: Long = 0,
    val documents: Long = 0,
    val audio: Long = 0,
    val voice: Long = 0,
    val gifs: Long = 0,
    val links: Long = 0
)

// ---------------------------------------------------------------------------
// Global search
// ---------------------------------------------------------------------------

@Serializable
data class SearchChannelGroupDto(
    val channelId: String = "",
    val channelName: String? = null,
    val files: List<ApiFileDto> = emptyList()
)

@Serializable
data class GlobalSearchDto(
    val channels: List<SearchChannelGroupDto> = emptyList(),
    val local: List<ApiFileDto> = emptyList(),
    val truncated: Boolean = false
)

@Serializable
data class PreloadRequest(val fileIds: List<String>)

// ---------------------------------------------------------------------------
// Shared player data (/api/v1/player)
// ---------------------------------------------------------------------------

@Serializable
data class PlayerTrackDto(
    val key: String? = null,
    val channelId: String? = null,
    val fileId: String? = null,
    val isLocalFile: Boolean = false,
    val filePath: String? = null,
    val fileName: String? = null,
    val channelName: String? = null,
    val title: String? = null,
    val artist: String? = null,
    val album: String? = null,
    val duration: Double? = null,
    val fileSize: Long? = null
)

@Serializable
data class PlayerFavoriteDto(
    val key: String? = null,
    val channelId: String? = null,
    val fileId: String? = null,
    val isLocalFile: Boolean = false,
    val filePath: String? = null,
    val fileName: String? = null,
    val channelName: String? = null,
    val title: String? = null,
    val artist: String? = null,
    val album: String? = null,
    val duration: Double? = null,
    val fileSize: Long? = null,
    val addedAt: String? = null
) {
    fun toTrack() = PlayerTrackDto(
        key, channelId, fileId, isLocalFile, filePath, fileName, channelName,
        title, artist, album, duration, fileSize
    )
}

@Serializable
data class PlayerFavoritesPageDto(
    val items: List<PlayerFavoriteDto> = emptyList(),
    val total: Int = 0,
    val page: Int = 1,
    val pageSize: Int = 100
)

@Serializable
data class PlayerHistoryWriteRequest(
    val track: PlayerTrackDto,
    val positionSeconds: Double? = null,
    val completed: Boolean = false
)

@Serializable
data class PlayerHistoryEntryDto(
    val id: String? = null,
    val track: PlayerTrackDto = PlayerTrackDto(),
    val playedAt: String? = null,
    val positionSeconds: Double? = null,
    val completed: Boolean = false
)

@Serializable
data class PlayerHistoryPageDto(
    val items: List<PlayerHistoryEntryDto> = emptyList(),
    val hasMore: Boolean = false
)

@Serializable
data class PlayerTopTrackDto(
    val track: PlayerTrackDto = PlayerTrackDto(),
    val playCount: Int = 0,
    val lastPlayedAt: String? = null
)

@Serializable
data class PlayerResumeWriteRequest(
    val track: PlayerTrackDto,
    val positionSeconds: Double,
    val durationSeconds: Double
)

@Serializable
data class PlayerResumeDto(
    val track: PlayerTrackDto = PlayerTrackDto(),
    val positionSeconds: Double = 0.0,
    val durationSeconds: Double = 0.0,
    val updatedAt: String? = null,
    val finished: Boolean = false
)

// ---------------------------------------------------------------------------
// Server version
// ---------------------------------------------------------------------------

@Serializable
data class ServerReleaseDto(
    val version: String? = null,
    val name: String? = null,
    val url: String? = null,
    val publishedAt: String? = null,
    val prerelease: Boolean = false,
    val notes: String? = null
)

@Serializable
data class ServerVersionDto(
    val currentVersion: String? = null,
    val isDevVersion: Boolean = false,
    val latestRelease: ServerReleaseDto? = null,
    val latestDev: ServerReleaseDto? = null,
    val hasNewRelease: Boolean = false,
    val hasNewDev: Boolean = false
)

// ---------------------------------------------------------------------------
// /hubs/events payloads. The Java SignalR client decodes them with Gson, which
// needs a no-arg constructor: every parameter has a default.
// ---------------------------------------------------------------------------

data class NotificationEventDto(
    val level: String? = null,
    val title: String? = null,
    val message: String? = null,
    val at: String? = null
)

data class ChannelRefreshedEventDto(
    val channelId: String? = null,
    val result: ChannelRefreshResultDto? = null
)

data class ChannelRefreshProgressEventDto(
    val channelId: String? = null,
    val progress: ChannelRefreshProgressDto? = null
)

data class AuthStateEventDto(val telegramLoggedIn: Boolean = true)

data class PlayerDataChangedEventDto(
    val kind: String? = null,
    val key: String? = null
)

data class ImportProgressEventDto(
    val id: String? = null,
    val kind: String? = null,
    val percent: Int = 0,
    val message: String? = null,
    val total: Int = 0,
    val completed: Int = 0,
    val done: Boolean = false,
    val error: String? = null
)

// Also the REST shape of GET /api/v1/delete-operations/{id}.
@Serializable
data class DeleteProgressEventDto(
    val id: String? = null,
    val kind: String? = null,
    val channelId: String? = null,
    val channelName: String? = null,
    val itemCount: Int = 0,
    val phase: String? = null,
    val counted: Boolean = false,
    val finished: Boolean = false,
    val totalFiles: Int = 0,
    val totalFolders: Int = 0,
    val totalBytes: Long = 0,
    val processedFiles: Int = 0,
    val processedFolders: Int = 0,
    val processedBytes: Long = 0,
    val messagesDeleted: Int = 0,
    val indexOnly: Boolean = false,
    val currentItem: String? = null,
    val failedCount: Int = 0,
    val waitUntil: String? = null,
    val cancelRequested: Boolean = false,
    val error: String? = null
)

@Serializable
data class DeleteOperationStartedDto(val operationId: String? = null)

// ------------------------------------------------------------------ archives

/**
 * An extraction or compression of local files (`local.archives`): the
 * `ArchiveProgress` message of the events hub and GET /api/v1/archive-operations/{id}.
 * Phases: queued, preparing, working, done, failed, cancelled.
 */
@Serializable
data class ArchiveOperationDto(
    val id: String? = null,
    /** extract or compress. */
    val kind: String? = null,
    /** Archive (extract) or selection (compress), relative to the local root. */
    val source: String? = null,
    /** Folder extracted into / archive created. */
    val destination: String? = null,
    /** Started by "extract when the download finishes". */
    val automatic: Boolean = false,
    val phase: String? = null,
    val totalFiles: Int = 0,
    val totalBytes: Long = 0,
    val processedFiles: Int = 0,
    val processedBytes: Long = 0,
    val progress: Int = 0,
    val currentItem: String? = null,
    val failedCount: Int = 0,
    val archivesDeleted: Boolean = false,
    val cancelRequested: Boolean = false,
    val error: String? = null,
    /** password_required, wrong_password, not_enough_space, missing_volume, unsupported, corrupt, not_found, tool_missing. */
    val errorCode: String? = null
) {
    val finished: Boolean get() = phase == "done" || phase == "failed" || phase == "cancelled"
}

@Serializable
data class ArchiveInfoDto(
    val extractFormats: List<String> = emptyList(),
    /** zip, tar.gz, and 7z when 7-Zip is installed. */
    val createFormats: List<String> = listOf("zip", "tar.gz"),
    val sevenZipAvailable: Boolean = false
)

@Serializable
data class ArchiveEntriesRequest(val path: String, val password: String? = null, val maxEntries: Int? = null)

@Serializable
data class ArchiveEntryDto(
    val path: String = "",
    val isDirectory: Boolean = false,
    val size: Long = 0,
    val isEncrypted: Boolean = false
)

@Serializable
data class ArchiveListingDto(
    val format: String? = null,
    val volumeCount: Int = 1,
    val isEncrypted: Boolean = false,
    val fileCount: Int = 0,
    val folderCount: Int = 0,
    val totalSize: Long = 0,
    val entries: List<ArchiveEntryDto> = emptyList(),
    val truncated: Boolean = false
)

@Serializable
data class ExtractArchiveRequest(
    val path: String,
    val destination: String? = null,
    val intoFolder: Boolean = true,
    /** rename, skip or overwrite. */
    val overwrite: String = "rename",
    val password: String? = null,
    val deleteArchive: Boolean = false
)

@Serializable
data class CompressRequest(
    val paths: List<String>,
    val name: String? = null,
    /** zip, 7z or tar.gz. */
    val format: String = "zip",
    /** fastest, normal or maximum. */
    val level: String = "normal"
)

@Serializable
data class LocalPathsRequest(val paths: List<String>)

@Serializable
data class LocalCopyMoveRequest(val paths: List<String>, val targetPath: String, val overwrite: Boolean = false)

@Serializable
data class UploadPreviewRequest(
    val channelId: String,
    val localPaths: List<String>,
    val targetPath: String? = null,
    val findDuplicates: Boolean = false,
    val maxItems: Int = 0
)

@Serializable
data class UploadPreviewDto(
    val targetPath: String? = null,
    val targetFolderExists: Boolean = true,
    val newFiles: Int = 0,
    val newBytes: Long = 0,
    val replacedFiles: Int = 0,
    val replacedBytes: Long = 0,
    val filesToUpload: Int = 0,
    val bytesToUpload: Long = 0,
    val skippedFiles: Int = 0,
    val skippedEmpty: Int = 0,
    val skippedNewerInChannel: Int = 0,
    val foldersToCreate: Int = 0,
    val duplicateCheck: Boolean = false,
    val duplicates: List<kotlinx.serialization.json.JsonElement> = emptyList()
)

// ---------------------------------------------------------------------------
// System administration
// ---------------------------------------------------------------------------

@Serializable
data class ChannelDatabaseDto(
    val channelId: String = "",
    val channelName: String? = null,
    val sizeInBytes: Long = 0,
    val sizeText: String? = null,
    val documentCount: Long = 0,
    val createdAt: String? = null,
    val lastModified: String? = null
)

@Serializable
data class PathAnalysisDto(
    val databaseName: String? = null,
    val totalItems: Long = 0,
    val itemsWithIssues: Long = 0,
    val filterPathIssues: Long = 0,
    val filterIdIssues: Long = 0,
    val filePathIssues: Long = 0,
    val hasIssues: Boolean = false,
    val error: String? = null
)

@Serializable
data class ImageCacheInfoDto(
    val channelImages: Int = 0,
    val thumbnails: Int = 0,
    val libraryImages: Int = 0,
    val sizeInBytes: Long = 0,
    val sizeText: String? = null
)

@Serializable
data class FfmpegInfoDto(
    val available: Boolean = false,
    val version: String? = null,
    val transcodingEnabled: Boolean = false
)

@Serializable
data class LogEntryDto(
    val id: String = "",
    val timestamp: String? = null,
    val level: String? = null,
    val message: String? = null,
    val logger: String? = null,
    val exception: String? = null,
    val version: String? = null
)

// ---------------------------------------------------------------------------
// Cue sheets and Telegram audio details
// ---------------------------------------------------------------------------

/** A cue sheet matched with the audio files next to it (`files/{id}/cue`, `local/cue`). */
@Serializable
data class CueSheetDto(
    val id: String = "",
    val name: String = "",
    val title: String? = null,
    val performer: String? = null,
    val date: String? = null,
    val genre: String? = null,
    val tracks: List<CueTrackDto> = emptyList(),
    val missingFiles: List<String> = emptyList()
)

/** A slice of an audio file: [start] and [end] in seconds, no end = to the end of the file. */
@Serializable
data class CueTrackDto(
    val number: Int = 0,
    val title: String? = null,
    val performer: String? = null,
    val start: Double = 0.0,
    val end: Double? = null,
    val fileName: String = "",
    val file: ApiFileDto? = null
)

/** What Telegram keeps about an audio document, read without downloading it. */
@Serializable
data class AudioInfoDto(
    val fileId: String = "",
    val messageId: Int? = null,
    val duration: Int? = null,
    val title: String? = null,
    val performer: String? = null,
    val hasCover: Boolean = false,
    val coverUrl: String? = null
)

@Serializable
data class AudioInfoRequest(val fileIds: List<String>, val collectionId: String? = null)
