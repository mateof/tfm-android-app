package com.mateof.tfm.data.prefs

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.mateof.tfm.data.model.RefreshChannelRequest
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.runBlocking
import javax.inject.Inject
import javax.inject.Singleton

private val Context.dataStore by preferencesDataStore(name = "server_prefs")

data class ServerConfig(
    val baseUrl: String = "",
    val apiKey: String = "",
    val configured: Boolean = false
) {
    /** Base url guaranteed to end without trailing slash, e.g. `http://host:5257`. */
    val normalizedBaseUrl: String get() = baseUrl.trimEnd('/')
}

/**
 * Which app plays video files. Any other value is the package name of an
 * installed player (VLC, MX Player, …).
 */
object VideoPlayerChoice {
    const val INTERNAL = "internal"
    const val ASK = "ask"
    const val SYSTEM = "system"
}

data class BackupSettings(
    val enabled: Boolean = false,
    val channelId: String? = null,
    val channelName: String? = null,
    val path: String = "/",
    val wifiOnly: Boolean = true,
    val chargingOnly: Boolean = false,
    val videos: Boolean = true,
    // MediaStore DATE_ADDED (ms) of the last item copied; newer ones go next.
    val since: Long = 0,
    val lastRun: Long = 0,
    val lastCount: Int = 0
)

@Singleton
class ServerPreferences @Inject constructor(
    @ApplicationContext private val context: Context
) {
    private object Keys {
        val BASE_URL = stringPreferencesKey("base_url")
        val API_KEY = stringPreferencesKey("api_key")
        val CONFIGURED = booleanPreferencesKey("configured")
        val VIDEO_PLAYER = stringPreferencesKey("video_player")
        val SCAN_DOCUMENTS = booleanPreferencesKey("scan_documents")
        val SCAN_AUDIO = booleanPreferencesKey("scan_audio")
        val SCAN_VIDEO = booleanPreferencesKey("scan_video")
        val SCAN_PHOTOS = booleanPreferencesKey("scan_photos")
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val DYNAMIC_COLOR = booleanPreferencesKey("dynamic_color")
        val SERVER_NOTIFICATIONS = booleanPreferencesKey("server_notifications")
        val REMEMBER_PROFILE = booleanPreferencesKey("remember_profile")
        val FILES_GRID = booleanPreferencesKey("files_grid")
        val BACKUP_ENABLED = booleanPreferencesKey("backup_enabled")
        val BACKUP_CHANNEL = stringPreferencesKey("backup_channel")
        val BACKUP_CHANNEL_NAME = stringPreferencesKey("backup_channel_name")
        val BACKUP_PATH = stringPreferencesKey("backup_path")
        val BACKUP_WIFI = booleanPreferencesKey("backup_wifi")
        val BACKUP_CHARGING = booleanPreferencesKey("backup_charging")
        val BACKUP_VIDEOS = booleanPreferencesKey("backup_videos")
        val BACKUP_SINCE = androidx.datastore.preferences.core.longPreferencesKey("backup_since")
        val BACKUP_LAST_RUN = androidx.datastore.preferences.core.longPreferencesKey("backup_last_run")
        val BACKUP_LAST_COUNT = androidx.datastore.preferences.core.intPreferencesKey("backup_last_count")
        val OFFLINE_MP3 = booleanPreferencesKey("offline_mp3")
        val APP_LOCK = booleanPreferencesKey("app_lock")
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    val configFlow: Flow<ServerConfig> = context.dataStore.data.map { p ->
        ServerConfig(
            baseUrl = p[Keys.BASE_URL] ?: "",
            apiKey = p[Keys.API_KEY] ?: "",
            configured = p[Keys.CONFIGURED] ?: false
        )
    }

    /**
     * Hot cached config so interceptors and URL builders can read it synchronously
     * on the request path without blocking.
     */
    val config: StateFlow<ServerConfig> = configFlow.stateIn(
        scope,
        SharingStarted.Eagerly,
        runBlocking { ServerConfig() }
    )

    val current: ServerConfig get() = config.value

    val videoPlayer: StateFlow<String> = context.dataStore.data
        .map { it[Keys.VIDEO_PLAYER] ?: VideoPlayerChoice.INTERNAL }
        .stateIn(scope, SharingStarted.Eagerly, VideoPlayerChoice.INTERNAL)

    suspend fun save(baseUrl: String, apiKey: String) {
        context.dataStore.edit { p ->
            p[Keys.BASE_URL] = baseUrl.trimEnd('/')
            p[Keys.API_KEY] = apiKey
            p[Keys.CONFIGURED] = true
        }
    }

    suspend fun saveVideoPlayer(value: String) {
        context.dataStore.edit { p -> p[Keys.VIDEO_PLAYER] = value }
    }

    /**
     * Media types picked the last time a channel was scanned, so the dialog
     * opens with the user's usual choice. `force` is never remembered: a full
     * rescan has to be asked for explicitly every time.
     */
    val scanOptions: StateFlow<RefreshChannelRequest> = context.dataStore.data
        .map { p ->
            RefreshChannelRequest(
                includeDocuments = p[Keys.SCAN_DOCUMENTS] ?: true,
                includeAudio = p[Keys.SCAN_AUDIO] ?: true,
                includeVideo = p[Keys.SCAN_VIDEO] ?: true,
                includePhotos = p[Keys.SCAN_PHOTOS] ?: true
            )
        }
        .stateIn(scope, SharingStarted.Eagerly, RefreshChannelRequest())

    suspend fun saveScanOptions(options: RefreshChannelRequest) {
        context.dataStore.edit { p ->
            p[Keys.SCAN_DOCUMENTS] = options.includeDocuments
            p[Keys.SCAN_AUDIO] = options.includeAudio
            p[Keys.SCAN_VIDEO] = options.includeVideo
            p[Keys.SCAN_PHOTOS] = options.includePhotos
        }
    }

    /** `system`, `dark` or `light` (see [com.mateof.tfm.ui.theme.ThemeMode]). */
    val themeMode: StateFlow<String> = context.dataStore.data
        .map { it[Keys.THEME_MODE] ?: "dark" }
        .stateIn(scope, SharingStarted.Eagerly, "dark")

    val dynamicColor: StateFlow<Boolean> = context.dataStore.data
        .map { it[Keys.DYNAMIC_COLOR] ?: false }
        .stateIn(scope, SharingStarted.Eagerly, false)

    /** Show the server's notifications (downloads finished, errors…) as snackbars. */
    val serverNotifications: StateFlow<Boolean> = context.dataStore.data
        .map { it[Keys.SERVER_NOTIFICATIONS] ?: true }
        .stateIn(scope, SharingStarted.Eagerly, true)

    /** Photos and videos of a folder as a grid of thumbnails instead of a list. */
    val filesGrid: StateFlow<Boolean> = context.dataStore.data
        .map { it[Keys.FILES_GRID] ?: false }
        .stateIn(scope, SharingStarted.Eagerly, false)

    suspend fun saveThemeMode(value: String) {
        context.dataStore.edit { it[Keys.THEME_MODE] = value }
    }

    suspend fun saveDynamicColor(value: Boolean) {
        context.dataStore.edit { it[Keys.DYNAMIC_COLOR] = value }
    }

    suspend fun saveServerNotifications(value: Boolean) {
        context.dataStore.edit { it[Keys.SERVER_NOTIFICATIONS] = value }
    }

    /** "Recordar este perfil": the app opens with the last profile instead of asking. */
    suspend fun awaitRememberProfile(): Boolean = context.dataStore.data.first()[Keys.REMEMBER_PROFILE] ?: false

    suspend fun saveRememberProfile(value: Boolean) {
        context.dataStore.edit { it[Keys.REMEMBER_PROFILE] = value }
    }

    suspend fun saveFilesGrid(value: Boolean) {
        context.dataStore.edit { it[Keys.FILES_GRID] = value }
    }

    // ---------------------------------------------------------- camera backup

    private fun backupOf(p: androidx.datastore.preferences.core.Preferences) = BackupSettings(
        enabled = p[Keys.BACKUP_ENABLED] ?: false,
        channelId = p[Keys.BACKUP_CHANNEL],
        channelName = p[Keys.BACKUP_CHANNEL_NAME],
        path = p[Keys.BACKUP_PATH] ?: "/",
        wifiOnly = p[Keys.BACKUP_WIFI] ?: true,
        chargingOnly = p[Keys.BACKUP_CHARGING] ?: false,
        videos = p[Keys.BACKUP_VIDEOS] ?: true,
        since = p[Keys.BACKUP_SINCE] ?: 0L,
        lastRun = p[Keys.BACKUP_LAST_RUN] ?: 0L,
        lastCount = p[Keys.BACKUP_LAST_COUNT] ?: 0
    )

    val backup: StateFlow<BackupSettings> = context.dataStore.data
        .map { backupOf(it) }
        .stateIn(scope, SharingStarted.Eagerly, BackupSettings())

    /** The stored settings now, not the cached StateFlow (which can lag a write). */
    suspend fun readBackup(): BackupSettings = backupOf(context.dataStore.data.first())

    suspend fun saveBackup(transform: (BackupSettings) -> BackupSettings) {
        // Read inside the edit: the StateFlow can lag behind a write made a moment before.
        context.dataStore.edit { p ->
            val b = transform(backupOf(p))
            p[Keys.BACKUP_ENABLED] = b.enabled
            b.channelId?.let { p[Keys.BACKUP_CHANNEL] = it }
            b.channelName?.let { p[Keys.BACKUP_CHANNEL_NAME] = it }
            p[Keys.BACKUP_PATH] = b.path
            p[Keys.BACKUP_WIFI] = b.wifiOnly
            p[Keys.BACKUP_CHARGING] = b.chargingOnly
            p[Keys.BACKUP_VIDEOS] = b.videos
            p[Keys.BACKUP_SINCE] = b.since
            p[Keys.BACKUP_LAST_RUN] = b.lastRun
            p[Keys.BACKUP_LAST_COUNT] = b.lastCount
        }
    }

    /** Offline music saved as MP3 (server-side conversion) instead of the original file. */
    val offlineMp3: StateFlow<Boolean> = context.dataStore.data
        .map { it[Keys.OFFLINE_MP3] ?: false }
        .stateIn(scope, SharingStarted.Eagerly, false)

    suspend fun saveOfflineMp3(value: Boolean) { context.dataStore.edit { it[Keys.OFFLINE_MP3] = value } }

    /** Ask for the fingerprint (or the screen lock) when opening the app. */
    val appLock: StateFlow<Boolean> = context.dataStore.data
        .map { it[Keys.APP_LOCK] ?: false }
        .stateIn(scope, SharingStarted.Eagerly, false)

    suspend fun saveAppLock(value: Boolean) { context.dataStore.edit { it[Keys.APP_LOCK] = value } }

    suspend fun awaitLoaded(): ServerConfig = configFlow.first()
}
