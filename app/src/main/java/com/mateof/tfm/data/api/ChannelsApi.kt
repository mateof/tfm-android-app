package com.mateof.tfm.data.api

import com.mateof.tfm.core.ApiEnvelope
import com.mateof.tfm.data.model.ApiFileDto
import com.mateof.tfm.data.model.ChannelDto
import com.mateof.tfm.data.model.ChannelFoldersDto
import com.mateof.tfm.data.model.ChannelMessageDto
import com.mateof.tfm.data.model.ChannelRefreshProgressDto
import com.mateof.tfm.data.model.ChannelRefreshResultDto
import com.mateof.tfm.data.model.MessagesPageDto
import com.mateof.tfm.data.model.PreloadRequest
import com.mateof.tfm.data.model.CopyMoveRequest
import com.mateof.tfm.data.model.CreateChannelRequest
import com.mateof.tfm.data.model.CreateFolderRequest
import com.mateof.tfm.data.model.FolderContentsDto
import com.mateof.tfm.data.model.FolderStatsDto
import com.mateof.tfm.data.model.IdsRequest
import com.mateof.tfm.data.model.InvitationDto
import com.mateof.tfm.data.model.LeaveChannelRequest
import com.mateof.tfm.data.model.OperationResultDto
import com.mateof.tfm.data.model.RefreshChannelRequest
import com.mateof.tfm.data.model.RenameFileRequest
import okhttp3.MultipartBody
import okhttp3.RequestBody
import retrofit2.http.Body
import retrofit2.http.DELETE
import retrofit2.http.GET
import retrofit2.http.Multipart
import retrofit2.http.POST
import retrofit2.http.PUT
import retrofit2.http.Part
import retrofit2.http.Path
import retrofit2.http.Query

interface ChannelsApi {

    @GET("api/v1/channels")
    suspend fun list(
        @Query("onlySaved") onlySaved: Boolean = false,
        @Query("favoritesOnly") favoritesOnly: Boolean = false,
        // Hidden channels are filtered out server-side according to the global
        // "show hidden channels" setting; this forces them in regardless.
        @Query("includeHidden") includeHidden: Boolean = false,
        @Query("search") search: String? = null,
        @Query("sortBy") sortBy: String? = null,
        @Query("sortDescending") sortDescending: Boolean = false,
        @Query("page") page: Int = 1,
        @Query("pageSize") pageSize: Int = 50
    ): ApiEnvelope<List<ChannelDto>>

    @GET("api/v1/channels/folders")
    suspend fun folders(): ApiEnvelope<ChannelFoldersDto>

    @GET("api/v1/channels/{id}")
    suspend fun details(@Path("id") id: String): ApiEnvelope<ChannelDto>

    @POST("api/v1/channels")
    suspend fun create(@Body body: CreateChannelRequest): ApiEnvelope<ChannelDto>

    @POST("api/v1/channels/{id}/favorite")
    suspend fun addFavorite(@Path("id") id: String): ApiEnvelope<Unit>

    @DELETE("api/v1/channels/{id}/favorite")
    suspend fun removeFavorite(@Path("id") id: String): ApiEnvelope<Unit>

    /** Hidden channels, listed regardless of the "show hidden" setting. */
    @GET("api/v1/channels/hidden")
    suspend fun hidden(): ApiEnvelope<List<ChannelDto>>

    @POST("api/v1/channels/{id}/hidden")
    suspend fun addHidden(@Path("id") id: String): ApiEnvelope<Unit>

    @DELETE("api/v1/channels/{id}/hidden")
    suspend fun removeHidden(@Path("id") id: String): ApiEnvelope<Unit>

    @POST("api/v1/channels/{id}/database")
    suspend fun createDatabase(@Path("id") id: String): ApiEnvelope<Unit>

    @DELETE("api/v1/channels/{id}/database")
    suspend fun dropDatabase(@Path("id") id: String): ApiEnvelope<Unit>

    @POST("api/v1/channels/{id}/leave")
    suspend fun leave(@Path("id") id: String, @Body body: LeaveChannelRequest): ApiEnvelope<Unit>

    // 202 Accepted with an empty payload: the scan runs in the background and
    // its state is polled through [isRefreshing].
    @POST("api/v1/channels/{id}/refresh")
    suspend fun refresh(@Path("id") id: String, @Body body: RefreshChannelRequest): ApiEnvelope<Unit>

    @GET("api/v1/channels/{id}/refresh")
    suspend fun isRefreshing(@Path("id") id: String): ApiEnvelope<Boolean>

    // Null payload until the channel is scanned at least once since the server
    // started: the result is a report on that run, not stored history.
    @GET("api/v1/channels/{id}/refresh/result")
    suspend fun refreshResult(@Path("id") id: String): ApiEnvelope<ChannelRefreshResultDto?>

    // Null while nothing runs. Server 4.x only (404 before).
    @GET("api/v1/channels/{id}/refresh/progress")
    suspend fun refreshProgress(@Path("id") id: String): ApiEnvelope<ChannelRefreshProgressDto?>

    // 202 when a cancel was requested, 404 when nothing runs.
    @DELETE("api/v1/channels/{id}/refresh")
    suspend fun cancelRefresh(@Path("id") id: String): ApiEnvelope<Unit>

    /** Telegram-side search over the whole chat, indexed or not (`messages.browse`). */
    @GET("api/v1/channels/{id}/messages/search")
    suspend fun searchMessages(
        @Path("id") id: String,
        @Query("q") q: String? = null,
        @Query("kind") kind: String? = null,
        @Query("offsetId") offsetId: Long? = null,
        @Query("limit") limit: Int = 50,
        // Only that topic of a group with topics (`messages.topics`).
        @Query("topicId") topicId: Int? = null
    ): ApiEnvelope<MessagesPageDto>

    /** History before/after/around a message; no anchor = the newest messages. */
    @GET("api/v1/channels/{id}/messages/window")
    suspend fun messagesWindow(
        @Path("id") id: String,
        @Query("before") before: Long? = null,
        @Query("after") after: Long? = null,
        @Query("around") around: Long? = null,
        @Query("limit") limit: Int = 50,
        @Query("topicId") topicId: Int? = null
    ): ApiEnvelope<com.mateof.tfm.data.model.ChatWindowDto>

    @GET("api/v1/channels/{id}/messages/counts")
    suspend fun messageCounts(
        @Path("id") id: String,
        @Query("topicId") topicId: Int? = null
    ): ApiEnvelope<com.mateof.tfm.data.model.MessageCountsDto>

    /** Topics of a group with topics, pinned first, then by latest message; empty for any other chat. */
    @GET("api/v1/channels/{id}/topics")
    suspend fun topics(@Path("id") id: String): ApiEnvelope<List<com.mateof.tfm.data.model.ChatTopicDto>>

    @GET("api/v1/channels/{id}/messages")
    suspend fun messages(
        @Path("id") id: String,
        @Query("limit") limit: Int = 30,
        @Query("offset") offset: Int = 0,
        @Query("onlyMedia") onlyMedia: Boolean = false
    ): ApiEnvelope<List<ChannelMessageDto>>

    @GET("api/v1/channels/{id}/invitation")
    suspend fun invitation(@Path("id") id: String): ApiEnvelope<InvitationDto>

    // Joining answers with a message only, not with the joined channel.
    @POST("api/v1/channels/join")
    suspend fun join(@Query("hash") hash: String): ApiEnvelope<Unit>
}

interface FilesApi {

    @GET("api/v1/channels/{channelId}/files")
    suspend fun browse(
        @Path("channelId") channelId: String,
        @Query("path") path: String? = null,
        @Query("folderId") folderId: String? = null,
        @Query("filter") filter: String? = null,
        @Query("search") search: String? = null,
        @Query("filesOnly") filesOnly: Boolean = false,
        @Query("sortBy") sortBy: String? = null,
        @Query("sortDescending") sortDescending: Boolean = false,
        @Query("page") page: Int = 1,
        @Query("pageSize") pageSize: Int = 100,
        // Reads an imported shared collection instead of the channel's own index.
        @Query("collectionId") collectionId: String? = null
    ): ApiEnvelope<FolderContentsDto>

    @GET("api/v1/channels/{channelId}/files/search")
    suspend fun search(
        @Path("channelId") channelId: String,
        @Query("q") q: String,
        @Query("path") path: String? = null,
        @Query("filter") filter: String? = null,
        @Query("page") page: Int = 1,
        @Query("pageSize") pageSize: Int = 100,
        @Query("collectionId") collectionId: String? = null
    ): ApiEnvelope<List<ApiFileDto>>

    @GET("api/v1/channels/{channelId}/files/{fileId}")
    suspend fun get(
        @Path("channelId") channelId: String,
        @Path("fileId") fileId: String
    ): ApiEnvelope<ApiFileDto>

    @GET("api/v1/channels/{channelId}/files/stats")
    suspend fun stats(
        @Path("channelId") channelId: String,
        @Query("path") path: String? = null
    ): ApiEnvelope<FolderStatsDto>

    @POST("api/v1/channels/{channelId}/files/folders")
    suspend fun createFolder(
        @Path("channelId") channelId: String,
        @Body body: CreateFolderRequest
    ): ApiEnvelope<ApiFileDto>

    @PUT("api/v1/channels/{channelId}/files/{fileId}/name")
    suspend fun rename(
        @Path("channelId") channelId: String,
        @Path("fileId") fileId: String,
        @Body body: RenameFileRequest
    ): ApiEnvelope<ApiFileDto>

    @POST("api/v1/channels/{channelId}/files/delete")
    suspend fun delete(
        @Path("channelId") channelId: String,
        @Body body: IdsRequest
    ): ApiEnvelope<OperationResultDto>

    @POST("api/v1/channels/{channelId}/files/copy")
    suspend fun copy(
        @Path("channelId") channelId: String,
        @Body body: CopyMoveRequest
    ): ApiEnvelope<OperationResultDto>

    @POST("api/v1/channels/{channelId}/files/move")
    suspend fun move(
        @Path("channelId") channelId: String,
        @Body body: CopyMoveRequest
    ): ApiEnvelope<OperationResultDto>

    // 202 Accepted: the files are pulled into the server's streaming cache.
    @GET("api/v1/channels/{channelId}/files/{fileId}/cue")
    suspend fun cue(
        @Path("channelId") channelId: String,
        @Path("fileId") fileId: String,
        @Query("collectionId") collectionId: String? = null
    ): ApiEnvelope<com.mateof.tfm.data.model.CueSheetDto>

    @POST("api/v1/channels/{channelId}/files/audio-info")
    suspend fun audioInfo(
        @Path("channelId") channelId: String,
        @Body body: com.mateof.tfm.data.model.AudioInfoRequest
    ): ApiEnvelope<List<com.mateof.tfm.data.model.AudioInfoDto>>

    @POST("api/v1/channels/{channelId}/files/preload")
    suspend fun preload(
        @Path("channelId") channelId: String,
        @Body body: PreloadRequest
    ): ApiEnvelope<kotlinx.serialization.json.JsonElement>

    // 202 Accepted: the bytes are staged server-side and the upload continues
    // as a managed transfer, so there is no payload to read here.
    @Multipart
    @POST("api/v1/channels/{channelId}/files/upload")
    suspend fun upload(
        @Path("channelId") channelId: String,
        @Part file: MultipartBody.Part,
        @Part("path") path: RequestBody? = null
    ): ApiEnvelope<Unit>
}
