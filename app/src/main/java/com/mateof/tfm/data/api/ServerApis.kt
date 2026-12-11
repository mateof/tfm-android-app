package com.mateof.tfm.data.api

import com.mateof.tfm.core.ApiEnvelope
import com.mateof.tfm.data.model.GlobalSearchDto
import com.mateof.tfm.data.model.ItemWatchedRequest
import com.mateof.tfm.data.model.LibraryFileDto
import com.mateof.tfm.data.model.LibraryItemDetailDto
import com.mateof.tfm.data.model.LibraryItemDto
import com.mateof.tfm.data.model.LibraryScanRequest
import com.mateof.tfm.data.model.LibraryScanStateDto
import com.mateof.tfm.data.model.LibraryStatsDto
import com.mateof.tfm.data.model.PlayerFavoriteDto
import com.mateof.tfm.data.model.PlayerFavoritesPageDto
import com.mateof.tfm.data.model.PlayerHistoryEntryDto
import com.mateof.tfm.data.model.PlayerHistoryPageDto
import com.mateof.tfm.data.model.PlayerHistoryWriteRequest
import com.mateof.tfm.data.model.PlayerResumeDto
import com.mateof.tfm.data.model.PlayerResumeWriteRequest
import com.mateof.tfm.data.model.PlayerTopTrackDto
import com.mateof.tfm.data.model.PlayerTrackDto
import com.mateof.tfm.data.model.WatchStateDto
import com.mateof.tfm.data.model.WatchUpdateRequest
import kotlinx.serialization.json.JsonElement
import retrofit2.http.Body
import retrofit2.http.DELETE
import retrofit2.http.GET
import retrofit2.http.POST
import retrofit2.http.PUT
import retrofit2.http.Path
import retrofit2.http.Query

interface SearchApi {
    /** File names in every channel index and in the local storage (`search.v1`). */
    @GET("api/v1/search")
    suspend fun search(
        @Query("q") q: String,
        @Query("filter") filter: String = "all",
        @Query("scope") scope: String = "all",
        @Query("limit") limit: Int = 200
    ): ApiEnvelope<GlobalSearchDto>
}

/** Favourites, history and resume points shared with the web player (`player.sync`). */
interface PlayerApi {
    @GET("api/v1/player/favorites")
    suspend fun favorites(
        @Query("page") page: Int = 1,
        @Query("pageSize") pageSize: Int = 500
    ): ApiEnvelope<PlayerFavoritesPageDto>

    @GET("api/v1/player/favorites/keys")
    suspend fun favoriteKeys(): ApiEnvelope<List<String>>

    @PUT("api/v1/player/favorites")
    suspend fun addFavorite(@Body track: PlayerTrackDto): ApiEnvelope<PlayerFavoriteDto>

    @DELETE("api/v1/player/favorites")
    suspend fun removeFavorite(@Query("key") key: String): retrofit2.Response<Unit>

    @POST("api/v1/player/history")
    suspend fun recordPlay(@Body body: PlayerHistoryWriteRequest): ApiEnvelope<PlayerHistoryEntryDto>

    @GET("api/v1/player/history")
    suspend fun history(@Query("limit") limit: Int = 100): ApiEnvelope<PlayerHistoryPageDto>

    @GET("api/v1/player/history/top")
    suspend fun top(
        @Query("limit") limit: Int = 50,
        @Query("days") days: Int? = null
    ): ApiEnvelope<List<PlayerTopTrackDto>>

    @PUT("api/v1/player/resume")
    suspend fun saveResume(@Body body: PlayerResumeWriteRequest): ApiEnvelope<PlayerResumeDto>

    @GET("api/v1/player/resume")
    suspend fun resume(@Query("key") key: String): ApiEnvelope<PlayerResumeDto>

    @GET("api/v1/player/resume/list")
    suspend fun resumeList(@Query("limit") limit: Int = 50): ApiEnvelope<List<PlayerResumeDto>>
}

/** Movies and series identified by the server (ported from the TV app). */
interface LibraryApi {

    @GET("api/v1/library/stats")
    suspend fun stats(): ApiEnvelope<LibraryStatsDto>

    @GET("api/v1/library/items")
    suspend fun items(
        @Query("kind") kind: String? = null,
        @Query("search") search: String? = null,
        @Query("sortBy") sortBy: String? = "title",
        @Query("sortDescending") sortDescending: Boolean = false,
        @Query("page") page: Int = 1,
        @Query("pageSize") pageSize: Int = 500
    ): ApiEnvelope<List<LibraryItemDto>>

    @GET("api/v1/library/recent")
    suspend fun recent(@Query("limit") limit: Int = 20): ApiEnvelope<List<LibraryItemDto>>

    @POST("api/v1/library/scan")
    suspend fun scan(@Body body: LibraryScanRequest): ApiEnvelope<JsonElement>

    @GET("api/v1/library/scan")
    suspend fun scanState(): ApiEnvelope<LibraryScanStateDto>

    @GET("api/v1/library/items/{id}")
    suspend fun item(@Path("id") id: String): ApiEnvelope<LibraryItemDetailDto>

    /** The sagas of the library, by name (`library.sagas`). */
    @GET("api/v1/library/collections")
    suspend fun sagas(): ApiEnvelope<List<com.mateof.tfm.data.model.SagaDto>>

    /** A saga with every movie of it. */
    @GET("api/v1/library/collections/{id}")
    suspend fun saga(@Path("id") id: String): ApiEnvelope<com.mateof.tfm.data.model.SagaDetailDto>

    /** The lists of the user, "Mi lista" first (`library.lists`). */
    @GET("api/v1/library/lists")
    suspend fun lists(): ApiEnvelope<List<com.mateof.tfm.data.model.LibraryListDto>>

    /** One list with its titles; `watchlist` is "Mi lista". */
    @GET("api/v1/library/lists/{id}")
    suspend fun list(@Path("id") id: String): ApiEnvelope<com.mateof.tfm.data.model.LibraryListDto>

    @POST("api/v1/library/lists")
    suspend fun createList(@Body body: com.mateof.tfm.data.model.LibraryListCreateRequest): ApiEnvelope<com.mateof.tfm.data.model.LibraryListDto>

    @PUT("api/v1/library/lists/{id}/items/{itemId}")
    suspend fun addToList(@Path("id") id: String, @Path("itemId") itemId: String): ApiEnvelope<kotlinx.serialization.json.JsonElement?>

    @DELETE("api/v1/library/lists/{id}/items/{itemId}")
    suspend fun removeFromList(@Path("id") id: String, @Path("itemId") itemId: String): ApiEnvelope<kotlinx.serialization.json.JsonElement?>

    @GET("api/v1/library/continue")
    suspend fun continueWatching(@Query("limit") limit: Int = 30): ApiEnvelope<List<LibraryFileDto>>

    @POST("api/v1/library/items/{id}/watched")
    suspend fun markItemWatched(@Path("id") id: String, @Body body: ItemWatchedRequest): ApiEnvelope<LibraryItemDetailDto>

    @DELETE("api/v1/library/items/{id}/watched")
    suspend fun markItemUnwatched(@Path("id") id: String): ApiEnvelope<LibraryItemDetailDto>

    @GET("api/v1/library/files")
    suspend fun files(
        @Query("status") status: String? = null,
        @Query("page") page: Int = 1,
        @Query("pageSize") pageSize: Int = 200
    ): ApiEnvelope<List<LibraryFileDto>>

    @GET("api/v1/library/providers/search")
    suspend fun searchProviders(
        @Query("q") q: String? = null,
        @Query("kind") kind: String? = null,
        @Query("imdbId") imdbId: String? = null
    ): ApiEnvelope<List<com.mateof.tfm.data.model.ProviderCandidateDto>>

    @PUT("api/v1/library/files/{channelId}/{fileId}/match")
    suspend fun matchFile(
        @Path("channelId") channelId: Long,
        @Path("fileId") fileId: String,
        @Body body: com.mateof.tfm.data.model.MatchFileRequest
    ): ApiEnvelope<LibraryFileDto>

    @POST("api/v1/library/files/{channelId}/{fileId}/ignore")
    suspend fun ignoreFile(@Path("channelId") channelId: Long, @Path("fileId") fileId: String): ApiEnvelope<LibraryFileDto>

    @PUT("api/v1/library/items/{id}/identify")
    suspend fun identifyItem(@Path("id") id: String, @Body body: com.mateof.tfm.data.model.IdentifyItemRequest): ApiEnvelope<LibraryItemDetailDto>

    // The watch endpoints work for any channel file, with the library on or off.
    @GET("api/v1/library/watch/{channelId}/{fileId}")
    suspend fun watch(@Path("channelId") channelId: Long, @Path("fileId") fileId: String): ApiEnvelope<WatchStateDto>

    @PUT("api/v1/library/watch/{channelId}/{fileId}")
    suspend fun updateWatch(
        @Path("channelId") channelId: Long,
        @Path("fileId") fileId: String,
        @Body body: WatchUpdateRequest
    ): ApiEnvelope<WatchStateDto>
}

/** Deletes that run in the background with progress (`files.deleteOperations`). */
/** Archives of the local files (`local.archives`). */
interface ArchivesApi {
    @GET("api/v1/local/archives/info")
    suspend fun info(): ApiEnvelope<com.mateof.tfm.data.model.ArchiveInfoDto>

    @POST("api/v1/local/archives/entries")
    suspend fun entries(@Body body: com.mateof.tfm.data.model.ArchiveEntriesRequest): ApiEnvelope<com.mateof.tfm.data.model.ArchiveListingDto>

    @POST("api/v1/local/archives/extract")
    suspend fun extract(@Body body: com.mateof.tfm.data.model.ExtractArchiveRequest): ApiEnvelope<com.mateof.tfm.data.model.DeleteOperationStartedDto>

    @POST("api/v1/local/archives/compress")
    suspend fun compress(@Body body: com.mateof.tfm.data.model.CompressRequest): ApiEnvelope<com.mateof.tfm.data.model.DeleteOperationStartedDto>

    @GET("api/v1/archive-operations")
    suspend fun list(): ApiEnvelope<List<com.mateof.tfm.data.model.ArchiveOperationDto>>

    @GET("api/v1/archive-operations/{id}")
    suspend fun get(@Path("id") id: String): ApiEnvelope<com.mateof.tfm.data.model.ArchiveOperationDto>

    @POST("api/v1/archive-operations/{id}/cancel")
    suspend fun cancel(@Path("id") id: String): ApiEnvelope<kotlinx.serialization.json.JsonElement>
}

interface DeleteOperationsApi {
    @POST("api/v1/channels/{channelId}/files/delete-operations")
    suspend fun startChannel(
        @Path("channelId") channelId: String,
        @Body body: com.mateof.tfm.data.model.IdsRequest
    ): ApiEnvelope<com.mateof.tfm.data.model.DeleteOperationStartedDto>

    @POST("api/v1/local/delete-operations")
    suspend fun startLocal(@Body body: com.mateof.tfm.data.model.LocalPathsRequest): ApiEnvelope<com.mateof.tfm.data.model.DeleteOperationStartedDto>

    @GET("api/v1/delete-operations/{id}")
    suspend fun get(@Path("id") id: String): ApiEnvelope<com.mateof.tfm.data.model.DeleteProgressEventDto>

    @POST("api/v1/delete-operations/{id}/cancel")
    suspend fun cancel(@Path("id") id: String): ApiEnvelope<kotlinx.serialization.json.JsonElement>
}

/** Server administration (`system.admin`): the web's System and Maintenance pages. */
interface AdminApi {
    @GET("api/v1/system/databases")
    suspend fun databases(): ApiEnvelope<List<com.mateof.tfm.data.model.ChannelDatabaseDto>>

    @GET("api/v1/system/databases/{channelId}/analysis")
    suspend fun analyze(@Path("channelId") channelId: String): ApiEnvelope<com.mateof.tfm.data.model.PathAnalysisDto>

    @POST("api/v1/system/databases/{channelId}/repair")
    suspend fun repair(@Path("channelId") channelId: String): ApiEnvelope<Int>

    @POST("api/v1/system/maintenance/cleanup-tasks")
    suspend fun cleanupTasks(): ApiEnvelope<JsonElement>

    @GET("api/v1/system/image-cache")
    suspend fun imageCache(): ApiEnvelope<com.mateof.tfm.data.model.ImageCacheInfoDto>

    @DELETE("api/v1/system/image-cache")
    suspend fun clearImageCache(): ApiEnvelope<com.mateof.tfm.data.model.ImageCacheInfoDto>

    @GET("api/v1/system/orphaned-favorites")
    suspend fun orphanedFavorites(): ApiEnvelope<List<Long>>

    @POST("api/v1/system/orphaned-favorites")
    suspend fun removeOrphanedFavorites(): ApiEnvelope<List<Long>>

    @GET("api/v1/system/ffmpeg")
    suspend fun ffmpeg(): ApiEnvelope<com.mateof.tfm.data.model.FfmpegInfoDto>

    @POST("api/v1/system/restart")
    suspend fun restart(): ApiEnvelope<JsonElement>

    @GET("api/v1/system/logs")
    suspend fun logs(
        @Query("level") level: String? = null,
        @Query("search") search: String? = null,
        @Query("page") page: Int = 1,
        @Query("pageSize") pageSize: Int = 50
    ): ApiEnvelope<List<com.mateof.tfm.data.model.LogEntryDto>>

    @DELETE("api/v1/system/logs")
    suspend fun deleteLogs(@Query("daysToKeep") daysToKeep: Int = 30): ApiEnvelope<JsonElement>

    /** The channel index as JSON, to import it on another server. */
    @retrofit2.http.Streaming
    @GET("api/v1/channels/{channelId}/files/export")
    suspend fun exportIndex(@Path("channelId") channelId: String): okhttp3.ResponseBody

    @retrofit2.http.Multipart
    @POST("api/v1/channels/{channelId}/files/import")
    suspend fun importIndex(
        @Path("channelId") channelId: String,
        @retrofit2.http.Part file: okhttp3.MultipartBody.Part
    ): ApiEnvelope<JsonElement>
}
