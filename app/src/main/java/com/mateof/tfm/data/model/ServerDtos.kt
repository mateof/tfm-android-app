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
