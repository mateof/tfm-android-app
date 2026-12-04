package com.mateof.tfm.data.repo

import android.util.Log
import com.mateof.tfm.core.apiCall
import com.mateof.tfm.data.api.PlayerApi
import com.mateof.tfm.data.model.Feature
import com.mateof.tfm.data.model.PlayerFavoriteDto
import com.mateof.tfm.data.model.PlayerHistoryEntryDto
import com.mateof.tfm.data.model.PlayerHistoryWriteRequest
import com.mateof.tfm.data.model.PlayerResumeDto
import com.mateof.tfm.data.model.PlayerResumeWriteRequest
import com.mateof.tfm.data.model.PlayerTopTrackDto
import com.mateof.tfm.data.model.PlayerTrackDto
import com.mateof.tfm.data.signalr.EventsHubClient
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

/** Track keys, the same on the server, the web player and TFMPlayer. */
object TrackKeys {
    fun channel(channelId: String, fileId: String) = "channel:$channelId:$fileId"

    fun local(path: String) = "local:" + path.replace('\\', '/').trim().trimStart('/')

    /** Channel id and file id of a channel key, null for anything else. */
    fun parseChannel(key: String): Pair<String, String>? {
        if (!key.startsWith("channel:")) return null
        val rest = key.removePrefix("channel:")
        val i = rest.lastIndexOf(':')
        if (i <= 0 || i == rest.length - 1) return null
        return rest.substring(0, i) to rest.substring(i + 1)
    }

    fun parseLocal(key: String): String? =
        if (key.startsWith("local:")) key.removePrefix("local:") else null

    /** A track of a cue sheet: the sheet's own key and the track number. */
    fun cue(cueKey: String, number: Int) = "cue:$cueKey#$number"

    fun isCue(key: String?) = key?.startsWith("cue:") == true
}

/**
 * Favourite tracks, play history and resume points kept on the server
 * (`/api/v1/player`, advertised as `player.sync`). Every write is best-effort:
 * playback never waits on it.
 */
@Singleton
class PlayerDataRepository @Inject constructor(
    private val api: PlayerApi,
    private val capabilities: ServerCapabilities,
    events: EventsHubClient
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _favoriteKeys = MutableStateFlow<Set<String>>(emptySet())
    val favoriteKeys: StateFlow<Set<String>> = _favoriteKeys.asStateFlow()

    /** Emits the kind (`favorites`, `history`, `resume`) whenever the data changed anywhere. */
    private val _changes = MutableSharedFlow<String>(extraBufferCapacity = 16)
    val changes: SharedFlow<String> = _changes.asSharedFlow()

    val supported: Boolean get() = capabilities.has(Feature.PLAYER_SYNC)

    init {
        scope.launch {
            events.playerData.collect { e ->
                if (e.kind == "favorites") loadFavoriteKeys()
                e.kind?.let { _changes.tryEmit(it) }
            }
        }
        scope.launch {
            capabilities.features.collect { if (Feature.PLAYER_SYNC in it) loadFavoriteKeys() }
        }
    }

    suspend fun loadFavoriteKeys() {
        if (!supported) return
        runCatching { apiCall { api.favoriteKeys() } }
            .onSuccess { _favoriteKeys.value = it.toSet() }
            .onFailure { Log.w(TAG, "favourite keys: ${it.message}") }
    }

    fun isFavorite(key: String) = key in _favoriteKeys.value

    /** Flips the favourite state; answers the new state, or null when it failed. */
    suspend fun toggleFavorite(track: PlayerTrackDto): Boolean? = withContext(Dispatchers.IO) {
        val key = track.key ?: return@withContext null
        val add = key !in _favoriteKeys.value
        // Optimistic, so the heart reacts at once; undone when the server refuses.
        _favoriteKeys.update { if (add) it + key else it - key }
        val ok = runCatching {
            if (add) apiCall { api.addFavorite(track) } else api.removeFavorite(key)
        }.isSuccess
        if (!ok) _favoriteKeys.update { if (add) it - key else it + key }
        if (ok) add else null
    }

    suspend fun favorites(): List<PlayerFavoriteDto> = withContext(Dispatchers.IO) {
        apiCall { api.favorites() }.items
    }

    suspend fun history(limit: Int = 100): List<PlayerHistoryEntryDto> = withContext(Dispatchers.IO) {
        apiCall { api.history(limit) }.items
    }

    suspend fun top(limit: Int = 30): List<PlayerTopTrackDto> = withContext(Dispatchers.IO) {
        apiCall { api.top(limit) }
    }

    suspend fun resumeList(): List<PlayerResumeDto> = withContext(Dispatchers.IO) {
        apiCall { api.resumeList() }
    }

    fun recordPlay(track: PlayerTrackDto, positionSeconds: Double, completed: Boolean) {
        if (!supported) return
        scope.launch {
            runCatching {
                apiCall { api.recordPlay(PlayerHistoryWriteRequest(track, positionSeconds, completed)) }
            }.onFailure { Log.w(TAG, "history: ${it.message}") }
        }
    }

    fun saveResume(track: PlayerTrackDto, positionSeconds: Double, durationSeconds: Double) {
        if (!supported) return
        scope.launch {
            runCatching {
                apiCall { api.saveResume(PlayerResumeWriteRequest(track, positionSeconds, durationSeconds)) }
            }.onFailure { Log.w(TAG, "resume: ${it.message}") }
        }
    }

    /** Saved position in seconds, or null (none, finished, or no server support). */
    suspend fun resumePosition(key: String): Double? = withContext(Dispatchers.IO) {
        if (!supported) return@withContext null
        runCatching { apiCall { api.resume(key) } }.getOrNull()
            ?.takeIf { !it.finished && it.positionSeconds > 0 }
            ?.positionSeconds
    }

    private companion object {
        const val TAG = "PlayerData"
    }
}
