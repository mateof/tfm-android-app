package com.mateof.tfm.data.repo

import android.os.Build
import com.mateof.tfm.core.ApiException
import com.mateof.tfm.core.apiCall
import com.mateof.tfm.core.apiCallNullable
import com.mateof.tfm.data.api.WebAuthApi
import com.mateof.tfm.data.model.DeviceSignInRequest
import com.mateof.tfm.data.model.ProfilesDto
import com.mateof.tfm.data.model.SelectProfileRequest
import com.mateof.tfm.data.model.WebAuthStatusDto
import com.mateof.tfm.data.model.WebAuthUserDto
import com.mateof.tfm.data.prefs.ServerPreferences
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

/** What the person using the app may see. The administrator (or a server without users) sees everything. */
data class SessionUser(
    val name: String = "",
    val isAdmin: Boolean = true,
    val library: Boolean = true,
    val channels: Set<Long> = emptySet(),
    /** Every channel that is not hidden (the server filters the list). */
    val allChannels: Boolean = false
) {
    /** Channels it may browse: all of them for the administrator. */
    val hasChannels: Boolean get() = isAdmin || allChannels || channels.isNotEmpty()

    companion object {
        /** An app of the administrator whose profile was deleted: it sees nothing until it chooses one. */
        val NOBODY = SessionUser(name = "", isAdmin = false, library = false)

        /** Who the status says this app is. */
        fun of(status: WebAuthStatusDto): SessionUser =
            if (status.user == null && status.hasProfiles) NOBODY else of(status.user)

        fun of(user: WebAuthUserDto?): SessionUser =
            if (user == null || user.isAdmin) SessionUser(name = user?.name.orEmpty())
            else SessionUser(
                name = user.name,
                isAdmin = false,
                library = user.permissions?.sections?.contains("library") == true,
                channels = user.permissions?.channels.orEmpty().toSet(),
                allChannels = user.permissions?.allChannels == true
            )
    }
}

/**
 * The user the app is signed in as. With the server API key (or on a server
 * without users) it is the administrator; with a user key, what the
 * administrator gave that user.
 */
@Singleton
class UserSession @Inject constructor(
    private val api: WebAuthApi,
    private val prefs: ServerPreferences
) {
    private val _user = MutableStateFlow(SessionUser())
    val user: StateFlow<SessionUser> = _user.asStateFlow()

    /** The administrator's account has profiles, and the one in use (null: it has to choose). */
    data class Profiles(val available: Boolean = false, val activeId: String? = null)

    private val _profiles = MutableStateFlow(Profiles())
    val profiles: StateFlow<Profiles> = _profiles.asStateFlow()

    /** A profile was chosen since the app started: the gate does not ask again. */
    @Volatile
    private var chosenThisRun = false

    /** "¿Quién está viendo?" has to be shown before the app. */
    suspend fun mustChooseProfile(): Boolean {
        val p = _profiles.value
        return p.available && (p.activeId == null || (!chosenThisRun && !prefs.awaitRememberProfile()))
    }

    private fun apply(status: WebAuthStatusDto) {
        _user.value = SessionUser.of(status)
        _profiles.value = Profiles(status.hasProfiles, status.profileId)
    }

    /** The administrator and its profiles, to choose one. */
    suspend fun listProfiles(): ProfilesDto = withContext(Dispatchers.IO) { apiCall { api.profiles() } }

    /** Switches this app to a profile (asking for its PIN when it has one) and remembers the choice or not. */
    suspend fun selectProfile(id: String, pin: String?, remember: Boolean) = withContext(Dispatchers.IO) {
        val status = apiCall { api.selectProfile(SelectProfileRequest(id, pin?.takeIf { it.isNotEmpty() })) }
        prefs.saveRememberProfile(remember)
        chosenThisRun = true
        apply(status)
    }

    /** The app signed in with a name and password (its key is its own). */
    val signedInAsUser: Boolean get() = prefs.current.apiKey.startsWith(USER_KEY_PREFIX)

    /** Asks the server who this app is. A server too old to say is the administrator's. */
    suspend fun load() = withContext(Dispatchers.IO) {
        runCatching { apiCall { api.status() } }
            .onSuccess { apply(it) }
            .onFailure { e -> if (e is ApiException && e.httpStatus == 404) _user.value = SessionUser() }
    }

    /** Signs in with a name and password and keeps the key the server gives this device. */
    suspend fun signIn(baseUrl: String, username: String, password: String) = withContext(Dispatchers.IO) {
        // The key of before must not travel with the sign-in
        prefs.save(baseUrl, "")
        val token = apiCall {
            api.signIn(DeviceSignInRequest(username.trim(), password, deviceName = "${Build.MANUFACTURER} ${Build.MODEL}".trim()))
        }
        prefs.save(baseUrl, token.token)
        _user.value = SessionUser.of(token.user)
    }

    /** Revokes the key of this device (best effort) and forgets it. */
    suspend fun signOut() = withContext(Dispatchers.IO) {
        if (signedInAsUser) runCatching { apiCallNullable { api.signOut() } }
        prefs.save(prefs.current.baseUrl, "")
        // The next sign-in asks "¿Quién está viendo?" again.
        prefs.saveRememberProfile(false)
        chosenThisRun = false
        _user.value = SessionUser()
        _profiles.value = Profiles()
    }

    companion object {
        const val USER_KEY_PREFIX = "tfmu_"
    }
}
