package com.mateof.tfm.data.model

import kotlinx.serialization.Serializable

// Audiobooks (`/api/v1/audiobooks`, capability "audiobooks"). Every position is
// on the book timeline: all tracks one after the other.

@Serializable
data class AudiobookProgressDto(
    val positionMs: Long = 0,
    val durationMs: Long = 0,
    val progress: Double = 0.0,
    val finished: Boolean = false,
    val finishedAt: String? = null,
    val speed: Double? = null,
    val startedAt: String? = null,
    val lastPlayedAt: String? = null
)

@Serializable
data class AudiobookSeriesRefDto(
    val name: String = "",
    val sequence: String? = null
)

@Serializable
data class AudiobookDto(
    val id: String = "",
    val title: String = "",
    val subtitle: String? = null,
    val authors: List<String> = emptyList(),
    val narrators: List<String> = emptyList(),
    val series: List<AudiobookSeriesRefDto> = emptyList(),
    val year: Int? = null,
    val language: String? = null,
    val coverUrl: String? = null,
    val durationMs: Long = 0,
    val size: Long = 0,
    val trackCount: Int = 0,
    val chapterCount: Int = 0,
    val status: String = "",
    val channelId: Long = 0,
    val folderPath: String = "/",
    val createdAt: String? = null,
    val progress: AudiobookProgressDto? = null
) {
    val inProgress: Boolean get() = progress != null && !progress.finished && progress.positionMs > 0
}

@Serializable
data class AudiobookTrackDto(
    val index: Int = 0,
    val fileId: String = "",
    val fileName: String = "",
    val title: String? = null,
    val size: Long = 0,
    val durationMs: Long = 0,
    val startMs: Long = 0,
    val isSplit: Boolean = false,
    val messageId: Int? = null,
    val contentUrl: String = "",
    val playbackUrl: String = ""
)

@Serializable
data class AudiobookChapterDto(
    val index: Int = 0,
    val title: String = "",
    val startMs: Long = 0,
    val endMs: Long = 0
)

@Serializable
data class AudiobookBookmarkDto(
    val id: String = "",
    val positionMs: Long = 0,
    val note: String? = null,
    val createdAt: String? = null
)

@Serializable
data class AudiobookDetailDto(
    val id: String = "",
    val title: String = "",
    val subtitle: String? = null,
    val authors: List<String> = emptyList(),
    val narrators: List<String> = emptyList(),
    val series: List<AudiobookSeriesRefDto> = emptyList(),
    val year: Int? = null,
    val language: String? = null,
    val coverUrl: String? = null,
    val durationMs: Long = 0,
    val size: Long = 0,
    val trackCount: Int = 0,
    val chapterCount: Int = 0,
    val status: String = "",
    val channelId: Long = 0,
    val folderPath: String = "/",
    val createdAt: String? = null,
    val progress: AudiobookProgressDto? = null,
    val description: String? = null,
    val publisher: String? = null,
    val genres: List<String> = emptyList(),
    val rating: Double? = null,
    val chapterSource: String = "",
    val tracks: List<AudiobookTrackDto> = emptyList(),
    val chapters: List<AudiobookChapterDto> = emptyList(),
    val bookmarks: List<AudiobookBookmarkDto> = emptyList()
) {
    /** The whole book: the server's sum, or where the last track ends. */
    val totalMs: Long
        get() = durationMs.takeIf { it > 0 }
            ?: tracks.lastOrNull()?.let { it.startMs + it.durationMs } ?: 0
}

@Serializable
data class AudiobookGroupDto(
    val name: String = "",
    val count: Int = 0,
    val coverUrl: String? = null,
    val bookIds: List<String> = emptyList()
)

@Serializable
data class AudiobookProgressRequest(
    val positionMs: Long,
    val durationMs: Long? = null,
    val finished: Boolean? = null,
    val speed: Double? = null
)

@Serializable
data class AudiobookBookmarkRequest(val positionMs: Long, val note: String? = null)

@Serializable
data class AudiobookBookmarkUpdateRequest(val note: String? = null)

object AudiobookSort {
    const val TITLE = "title"
    const val AUTHOR = "author"
    const val SERIES = "series"
    const val ADDED = "added"
    const val LAST_PLAYED = "lastPlayed"
}

object AudiobookProgressFilter {
    const val IN_PROGRESS = "inProgress"
    const val FINISHED = "finished"
    const val NOT_STARTED = "notStarted"
}
