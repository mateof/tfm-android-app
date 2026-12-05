package com.mateof.tfm.data.api

import com.mateof.tfm.core.ApiEnvelope
import com.mateof.tfm.data.model.AudiobookBookmarkDto
import com.mateof.tfm.data.model.AudiobookBookmarkRequest
import com.mateof.tfm.data.model.AudiobookBookmarkUpdateRequest
import com.mateof.tfm.data.model.AudiobookDetailDto
import com.mateof.tfm.data.model.AudiobookDto
import com.mateof.tfm.data.model.AudiobookGroupDto
import com.mateof.tfm.data.model.AudiobookProgressDto
import com.mateof.tfm.data.model.AudiobookProgressRequest
import kotlinx.serialization.json.JsonElement
import retrofit2.http.Body
import retrofit2.http.DELETE
import retrofit2.http.GET
import retrofit2.http.PATCH
import retrofit2.http.POST
import retrofit2.http.PUT
import retrofit2.http.Path
import retrofit2.http.Query

interface AudiobooksApi {

    @GET("api/v1/audiobooks")
    suspend fun list(
        @Query("search") search: String? = null,
        @Query("author") author: String? = null,
        @Query("series") series: String? = null,
        @Query("progress") progress: String? = null,
        @Query("sortBy") sortBy: String? = null,
        @Query("sortDescending") sortDescending: Boolean = false,
        @Query("page") page: Int = 1,
        @Query("pageSize") pageSize: Int = 200
    ): ApiEnvelope<List<AudiobookDto>>

    @GET("api/v1/audiobooks/continue")
    suspend fun continueListening(@Query("limit") limit: Int = 20): ApiEnvelope<List<AudiobookDto>>

    @GET("api/v1/audiobooks/authors")
    suspend fun authors(): ApiEnvelope<List<AudiobookGroupDto>>

    @GET("api/v1/audiobooks/series")
    suspend fun series(): ApiEnvelope<List<AudiobookGroupDto>>

    @GET("api/v1/audiobooks/{id}")
    suspend fun get(@Path("id") id: String): ApiEnvelope<AudiobookDetailDto>

    @GET("api/v1/audiobooks/{id}/progress")
    suspend fun progress(@Path("id") id: String): ApiEnvelope<AudiobookProgressDto>

    @PUT("api/v1/audiobooks/{id}/progress")
    suspend fun setProgress(@Path("id") id: String, @Body body: AudiobookProgressRequest): ApiEnvelope<AudiobookProgressDto>

    @DELETE("api/v1/audiobooks/{id}/progress")
    suspend fun resetProgress(@Path("id") id: String): ApiEnvelope<JsonElement>

    @POST("api/v1/audiobooks/{id}/finished")
    suspend fun markFinished(@Path("id") id: String): ApiEnvelope<AudiobookProgressDto>

    @DELETE("api/v1/audiobooks/{id}/finished")
    suspend fun markNotFinished(@Path("id") id: String): ApiEnvelope<AudiobookProgressDto>

    @POST("api/v1/audiobooks/{id}/bookmarks")
    suspend fun addBookmark(@Path("id") id: String, @Body body: AudiobookBookmarkRequest): ApiEnvelope<AudiobookBookmarkDto>

    @PATCH("api/v1/audiobooks/{id}/bookmarks/{bookmarkId}")
    suspend fun updateBookmark(
        @Path("id") id: String,
        @Path("bookmarkId") bookmarkId: String,
        @Body body: AudiobookBookmarkUpdateRequest
    ): ApiEnvelope<AudiobookBookmarkDto>

    @DELETE("api/v1/audiobooks/{id}/bookmarks/{bookmarkId}")
    suspend fun deleteBookmark(@Path("id") id: String, @Path("bookmarkId") bookmarkId: String): ApiEnvelope<JsonElement>
}
