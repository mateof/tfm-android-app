package com.mateof.tfm.data.model

import kotlinx.serialization.Serializable

// ---------------------------------------------------------------------------
// Media library (/api/v1/library)
// ---------------------------------------------------------------------------

object LibraryKind {
    const val MOVIE = "movie"
    const val SERIES = "series"
    /**
     * Only a section filter (`kind=documentary` on items, recent, random and
     * genres, `library.documentaries`): an item's own kind stays movie or
     * series, with [LibraryItemDto.isDocumentary].
     */
    const val DOCUMENTARY = "documentary"
}

object LibraryFileStatus {
    const val MATCHED = "matched"
    const val REVIEW = "review"
    const val UNMATCHED = "unmatched"
    const val IGNORED = "ignored"
}

@Serializable
data class WatchStateDto(
    val channelId: Long = 0,
    val fileId: String = "",
    val fileName: String? = null,
    val itemId: String? = null,
    val season: Int? = null,
    val episode: Int? = null,
    val positionMs: Long = 0,
    val durationMs: Long = 0,
    val progress: Double = 0.0,
    val completed: Boolean = false,
    val playCount: Int = 0,
    val firstPlayedAt: String? = null,
    val lastPlayedAt: String? = null
) {
    val inProgress: Boolean get() = !completed && positionMs > 0
}

@Serializable
data class WatchSummaryDto(
    val completed: Boolean = false,
    val inProgress: Boolean = false,
    val positionMs: Long = 0,
    val durationMs: Long = 0,
    val progress: Double = 0.0,
    val episodesTotal: Int = 0,
    val episodesWatched: Int = 0,
    val lastPlayedAt: String? = null
)

@Serializable
data class ParsedNameDto(
    val title: String = "",
    val year: Int? = null,
    val season: Int? = null,
    val episode: Int? = null,
    val isSeries: Boolean = false,
    val source: String? = null
)

@Serializable
data class LibraryItemDto(
    val id: String = "",
    val kind: String = LibraryKind.MOVIE,
    val title: String = "",
    val originalTitle: String? = null,
    val year: Int? = null,
    val overview: String? = null,
    val genres: List<String> = emptyList(),
    val rating: Double? = null,
    val voteCount: Int? = null,
    val runtime: Int? = null,
    val posterUrl: String? = null,
    val backdropUrl: String? = null,
    val provider: String? = null,
    val providerId: String? = null,
    val imdbId: String? = null,
    val locked: Boolean = false,
    val fileCount: Int = 0,
    val channelIds: List<Long> = emptyList(),
    val seasonCount: Int = 0,
    val addedAt: String? = null,
    val watch: WatchSummaryDto = WatchSummaryDto(),
    /** A documentary movie or series (`library.documentaries`); older servers leave it out. */
    val isDocumentary: Boolean = false
)

@Serializable
data class LibraryFileDto(
    val channelId: Long = 0,
    val fileId: String = "",
    val fileName: String = "",
    val folderPath: String? = null,
    val size: Long = 0,
    val sizeText: String? = null,
    val status: String = LibraryFileStatus.UNMATCHED,
    val confidence: Double = 0.0,
    val matchSource: String? = null,
    val locked: Boolean = false,
    val parsed: ParsedNameDto = ParsedNameDto(),
    val itemId: String? = null,
    val kind: String? = null,
    val season: Int? = null,
    val episode: Int? = null,
    val file: ApiFileDto = ApiFileDto(),
    val watch: WatchStateDto? = null,
    val item: LibraryItemDto? = null,
    val scannedAt: String? = null,
    val error: String? = null
)

@Serializable
data class LibraryEpisodeDto(
    val season: Int = 0,
    val number: Int = 0,
    val title: String? = null,
    val overview: String? = null,
    val stillUrl: String? = null,
    val airDate: String? = null,
    val runtime: Int? = null,
    val rating: Double? = null,
    val files: List<LibraryFileDto> = emptyList(),
    val watch: WatchStateDto? = null,
    val completed: Boolean = false
)

@Serializable
data class LibrarySeasonDto(
    val number: Int = 0,
    val name: String? = null,
    val overview: String? = null,
    val posterUrl: String? = null,
    val episodeCount: Int? = null,
    val episodes: List<LibraryEpisodeDto> = emptyList(),
    val episodesWatched: Int = 0
)

@Serializable
data class LibraryItemDetailDto(
    val id: String = "",
    /** It is in "Mi lista" of the user (`library.lists`). */
    val inWatchlist: Boolean = false,
    /** The manual lists of the user that have it; null on servers without lists. */
    val inLists: List<String>? = null,
    val kind: String = LibraryKind.MOVIE,
    val title: String = "",
    val originalTitle: String? = null,
    val year: Int? = null,
    val overview: String? = null,
    val genres: List<String> = emptyList(),
    val rating: Double? = null,
    val voteCount: Int? = null,
    val runtime: Int? = null,
    val posterUrl: String? = null,
    val backdropUrl: String? = null,
    val provider: String? = null,
    val providerId: String? = null,
    val imdbId: String? = null,
    val locked: Boolean = false,
    val fileCount: Int = 0,
    val channelIds: List<Long> = emptyList(),
    val seasonCount: Int = 0,
    val addedAt: String? = null,
    val watch: WatchSummaryDto = WatchSummaryDto(),
    val isDocumentary: Boolean = false,
    val tagline: String? = null,
    val status: String? = null,
    val files: List<LibraryFileDto> = emptyList(),
    val seasons: List<LibrarySeasonDto> = emptyList(),
    val nextUp: LibraryEpisodeDto? = null,
    val resume: LibraryFileDto? = null
) {
    val isSeries: Boolean get() = kind == LibraryKind.SERIES
}

@Serializable
data class ProviderCandidateDto(
    val provider: String = "",
    val providerId: String = "",
    val kind: String = LibraryKind.MOVIE,
    val title: String = "",
    val originalTitle: String? = null,
    val year: Int? = null,
    val overview: String? = null,
    val posterUrl: String? = null,
    val imdbId: String? = null
)

@Serializable
data class LibraryProviderDto(
    val id: String = "",
    val name: String = "",
    val enabled: Boolean = false,
    val hasKey: Boolean = false,
    val priority: Int = 0
)

@Serializable
data class LibraryScanStateDto(
    val running: Boolean = false,
    val cancelled: Boolean = false,
    val startedAt: String? = null,
    val finishedAt: String? = null,
    val scope: String? = null,
    val channelsTotal: Int = 0,
    val channelsScanned: Int = 0,
    val currentChannel: String? = null,
    val filesSeen: Int = 0,
    val filesNew: Int = 0,
    val matched: Int = 0,
    val review: Int = 0,
    val unmatched: Int = 0,
    val failed: Int = 0,
    val error: String? = null
)

@Serializable
data class LibraryStatsDto(
    val enabled: Boolean = false,
    val language: String? = null,
    val autoScan: Boolean = false,
    val watchedThreshold: Double = 0.0,
    val providers: List<LibraryProviderDto> = emptyList(),
    val ready: Boolean = false,
    val movies: Int = 0,
    val series: Int = 0,
    /** Documentaries, left out of [movies] and [series]; null on servers without them. */
    val documentaries: Int? = null,
    val files: Map<String, Int> = emptyMap(),
    val inProgress: Int = 0,
    val scan: LibraryScanStateDto? = null
)

// ----- request bodies -----

@Serializable
data class WatchUpdateRequest(
    val positionMs: Long,
    val durationMs: Long,
    val completed: Boolean? = null
)

@Serializable
data class MatchFileRequest(
    val provider: String,
    val providerId: String,
    val kind: String,
    val season: Int? = null,
    val episode: Int? = null
)

@Serializable
data class IdentifyItemRequest(
    val provider: String,
    val providerId: String,
    val kind: String? = null
)

@Serializable
data class ItemWatchedRequest(val season: Int? = null)

@Serializable
data class LibraryScanRequest(val channelId: String? = null, val force: Boolean = false)

/** A list of the user: "Mi lista" (`isWatchlist`), its own, or a smart one (`library.lists`). */
@kotlinx.serialization.Serializable
data class LibraryListDto(
    val id: String = "",
    val name: String = "",
    /** `manual` or `smart`. */
    val kind: String = "manual",
    val isWatchlist: Boolean = false,
    val count: Int = 0,
    val posters: List<String> = emptyList(),
    /** Only in the list endpoint. */
    val items: List<LibraryItemDto>? = null
) {
    val title: String get() = if (isWatchlist) "Mi lista" else name
    val manual: Boolean get() = kind == "manual"
}

@kotlinx.serialization.Serializable
data class LibraryListCreateRequest(val name: String, val kind: String = "manual")

/** A saga of the library: a TMDB collection with movies in it (`library.sagas`). */
@kotlinx.serialization.Serializable
data class SagaDto(
    val id: String = "",
    val name: String = "",
    val posterUrl: String? = null,
    val owned: Int = 0,
    val watched: Int = 0,
    val firstYear: Int? = null,
    val lastYear: Int? = null
) {
    val years: String?
        get() = firstYear?.let { first -> if (lastYear != null && lastYear != first) "$first–$lastYear" else "$first" }
}

/** A saga with every movie of it from TMDB, each with the library one when there is. */
@kotlinx.serialization.Serializable
data class SagaDetailDto(
    val id: String = "",
    val name: String = "",
    val overview: String? = null,
    val posterUrl: String? = null,
    val backdropUrl: String? = null,
    val parts: List<SagaPartDto> = emptyList(),
    val total: Int = 0,
    val owned: Int = 0
)

@kotlinx.serialization.Serializable
data class SagaPartDto(
    val providerId: String? = null,
    val title: String = "",
    val year: Int? = null,
    val posterUrl: String? = null,
    /** The movie in the library; null when it is not there. */
    val item: LibraryItemDto? = null
)

