package com.mateof.tfm.data.api

import com.mateof.tfm.core.ApiEnvelope
import com.mateof.tfm.data.model.AppConfigDto
import com.mateof.tfm.data.model.AuthStatusDto
import com.mateof.tfm.data.model.LoginRequest
import com.mateof.tfm.data.model.QrPasswordRequest
import com.mateof.tfm.data.model.QrSessionDto
import com.mateof.tfm.data.model.SystemInfoDto
import com.mateof.tfm.data.model.SystemMetricsDto
import com.mateof.tfm.data.model.ServerVersionDto
import com.mateof.tfm.data.model.CapabilitiesDto
import com.mateof.tfm.data.model.DeviceSignInRequest
import com.mateof.tfm.data.model.DeviceTokenDto
import com.mateof.tfm.data.model.WebAuthStatusDto
import com.mateof.tfm.data.model.TelegramUserDto
import kotlinx.serialization.json.JsonObject
import retrofit2.http.Body
import retrofit2.http.DELETE
import retrofit2.http.GET
import retrofit2.http.Headers
import retrofit2.http.PATCH
import retrofit2.http.POST
import retrofit2.http.Path
import retrofit2.http.Query

interface SystemApi {
    @GET("api/v1/system/ping")
    suspend fun ping(): ApiEnvelope<String>

    @GET("api/v1/system/info")
    suspend fun info(): ApiEnvelope<SystemInfoDto>

    @GET("api/v1/system/metrics")
    suspend fun metrics(): ApiEnvelope<SystemMetricsDto>

    @GET("api/v1/system/version")
    suspend fun version(@Query("refresh") refresh: Boolean = false): ApiEnvelope<ServerVersionDto>

    // Lives in the legacy mobile API, but it is the one place that lists what the server can do.
    @GET("api/mobile/capabilities")
    suspend fun capabilities(): ApiEnvelope<CapabilitiesDto>
}

interface AuthApi {
    @GET("api/v1/auth/status")
    suspend fun status(): ApiEnvelope<AuthStatusDto>

    @POST("api/v1/auth/login")
    suspend fun login(@Body body: LoginRequest): ApiEnvelope<AuthStatusDto>

    @GET("api/v1/auth/me")
    suspend fun me(): ApiEnvelope<TelegramUserDto>

    @POST("api/v1/auth/logout")
    suspend fun logout(): ApiEnvelope<Unit>

    @POST("api/v1/auth/qr")
    suspend fun qrStart(@Query("logoutFirst") logoutFirst: Boolean = false): ApiEnvelope<QrSessionDto>

    @GET("api/v1/auth/qr/{sessionId}")
    suspend fun qrPoll(@Path("sessionId") sessionId: String): ApiEnvelope<QrSessionDto>

    @POST("api/v1/auth/qr/{sessionId}/password")
    suspend fun qrPassword(
        @Path("sessionId") sessionId: String,
        @Body body: QrPasswordRequest
    ): ApiEnvelope<QrSessionDto>

    @DELETE("api/v1/auth/qr/{sessionId}")
    suspend fun qrCancel(@Path("sessionId") sessionId: String): ApiEnvelope<Unit>
}

interface ConfigApi {
    @GET("api/v1/config")
    suspend fun get(): ApiEnvelope<AppConfigDto>

    @PATCH("api/v1/config")
    suspend fun patch(@Body body: JsonObject): ApiEnvelope<AppConfigDto>
}

/** The session of the app: who it is and its own key (`users`). */
interface WebAuthApi {
    @GET("api/v1/web-auth/status")
    suspend fun status(): ApiEnvelope<WebAuthStatusDto>

    /** Signs the app in with a name and password; the key is returned only once. */
    @Headers("X-Requested-With: tfm")
    @POST("api/v1/web-auth/devices")
    suspend fun signIn(@Body body: DeviceSignInRequest): ApiEnvelope<DeviceTokenDto>

    /** The profiles this app may switch to (only for an app of the administrator). */
    @GET("api/v1/web-auth/profiles")
    suspend fun profiles(): ApiEnvelope<com.mateof.tfm.data.model.ProfilesDto>

    /** Switches this app to a profile: `invalid_pin` (401) or `too_many_attempts` (429). */
    @Headers("X-Requested-With: tfm")
    @POST("api/v1/web-auth/profile")
    suspend fun selectProfile(@Body body: com.mateof.tfm.data.model.SelectProfileRequest): ApiEnvelope<WebAuthStatusDto>

    /** Signs this app out (revokes its key). */
    @DELETE("api/v1/web-auth/devices/current")
    suspend fun signOut(): ApiEnvelope<kotlinx.serialization.json.JsonElement?>
}
