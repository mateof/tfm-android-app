package com.mateof.tfm.data.api

import com.mateof.tfm.core.ApiEnvelope
import com.mateof.tfm.data.model.CreateStrmRequest
import com.mateof.tfm.data.model.SharedCollectionDto
import retrofit2.http.Body
import retrofit2.http.DELETE
import retrofit2.http.GET
import retrofit2.http.POST
import retrofit2.http.Path
import retrofit2.http.Query

interface SharesApi {

    @GET("api/v1/shares")
    suspend fun list(
        @Query("filter") filter: String? = null,
        @Query("page") page: Int = 1,
        @Query("pageSize") pageSize: Int = 100
    ): ApiEnvelope<List<SharedCollectionDto>>

    /** A portable description of a channel (or one folder): import it on another server. */
    @GET("api/v1/shares/export")
    suspend fun export(
        @Query("channelId") channelId: String,
        @Query("folderId") folderId: String? = null,
        @Query("name") name: String? = null
    ): ApiEnvelope<kotlinx.serialization.json.JsonObject>

    // 202 { importId, kind }; progress arrives as ImportProgress on /hubs/events.
    @POST("api/v1/shares/import")
    suspend fun importJson(@Body body: kotlinx.serialization.json.JsonObject): ApiEnvelope<kotlinx.serialization.json.JsonElement>

    @retrofit2.http.Multipart
    @POST("api/v1/shares/import")
    suspend fun importFile(@retrofit2.http.Part file: okhttp3.MultipartBody.Part): ApiEnvelope<kotlinx.serialization.json.JsonElement>

    @DELETE("api/v1/shares/{id}")
    suspend fun delete(@Path("id") id: String): ApiEnvelope<Unit>

    /**
     * Builds .strm files for a channel folder.
     *
     * With [CreateStrmRequest.destinationFolder] the files are written under
     * the server local root and the response echoes that folder. Without it,
     * the response carries a relative URL to a downloadable ZIP archive.
     */
    @POST("api/v1/shares/strm")
    suspend fun createStrm(
        @Query("channelId") channelId: String,
        @Body body: CreateStrmRequest
    ): ApiEnvelope<String>
}
