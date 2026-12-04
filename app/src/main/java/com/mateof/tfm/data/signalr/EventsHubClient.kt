package com.mateof.tfm.data.signalr

import com.mateof.tfm.data.model.AuthStateEventDto
import com.mateof.tfm.data.model.ChannelRefreshProgressDto
import com.mateof.tfm.data.model.ChannelRefreshProgressEventDto
import com.mateof.tfm.data.model.ChannelRefreshedEventDto
import com.mateof.tfm.data.model.NotificationEventDto
import com.mateof.tfm.data.model.PlayerDataChangedEventDto
import com.mateof.tfm.data.prefs.ServerPreferences
import com.microsoft.signalr.HubConnection
import com.microsoft.signalr.HubConnectionBuilder
import com.microsoft.signalr.HubConnectionState
import io.reactivex.rxjava3.core.Single
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.rx3.await
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import javax.inject.Inject
import javax.inject.Singleton

/**
 * `/hubs/events` (server 4.x): notifications, channel refresh progress and
 * results, the Telegram session state and changes to the shared player data.
 * Same reconnect loop as [TransfersHubClient]; an older server without the hub
 * just keeps it in the backoff loop, and the screens fall back to polling.
 */
@Singleton
class EventsHubClient @Inject constructor(
    private val prefs: ServerPreferences
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val mutex = Mutex()

    private var hub: HubConnection? = null
    private var reconnectJob: Job? = null
    private var desired = false

    private val _state = MutableStateFlow(HubState.DISCONNECTED)
    val state: StateFlow<HubState> = _state.asStateFlow()

    private val _notifications = MutableSharedFlow<NotificationEventDto>(extraBufferCapacity = 32)
    val notifications: SharedFlow<NotificationEventDto> = _notifications.asSharedFlow()

    /** Refreshes running on the server, by channel id. */
    private val _refreshProgress = MutableStateFlow<Map<String, ChannelRefreshProgressDto>>(emptyMap())
    val refreshProgress: StateFlow<Map<String, ChannelRefreshProgressDto>> = _refreshProgress.asStateFlow()

    private val _refreshed = MutableSharedFlow<ChannelRefreshedEventDto>(extraBufferCapacity = 16)
    val refreshed: SharedFlow<ChannelRefreshedEventDto> = _refreshed.asSharedFlow()

    /** Null until the hub says; false when the server lost its Telegram session. */
    private val _telegramLoggedIn = MutableStateFlow<Boolean?>(null)
    val telegramLoggedIn: StateFlow<Boolean?> = _telegramLoggedIn.asStateFlow()

    private val _playerData = MutableSharedFlow<PlayerDataChangedEventDto>(extraBufferCapacity = 32)
    val playerData: SharedFlow<PlayerDataChangedEventDto> = _playerData.asSharedFlow()

    private val _imports = MutableSharedFlow<com.mateof.tfm.data.model.ImportProgressEventDto>(extraBufferCapacity = 32)
    val imports: SharedFlow<com.mateof.tfm.data.model.ImportProgressEventDto> = _imports.asSharedFlow()

    private val _deletes = MutableSharedFlow<com.mateof.tfm.data.model.DeleteProgressEventDto>(extraBufferCapacity = 64)
    val deletes: SharedFlow<com.mateof.tfm.data.model.DeleteProgressEventDto> = _deletes.asSharedFlow()

    private val _archives = MutableSharedFlow<com.mateof.tfm.data.model.ArchiveOperationDto>(extraBufferCapacity = 64)
    /** Extractions and compressions (`ArchiveProgress`), also the automatic ones after a download. */
    val archives: SharedFlow<com.mateof.tfm.data.model.ArchiveOperationDto> = _archives.asSharedFlow()

    private val _metrics = MutableSharedFlow<com.mateof.tfm.data.model.SystemMetricsDto>(extraBufferCapacity = 4)
    val metrics: SharedFlow<com.mateof.tfm.data.model.SystemMetricsDto> = _metrics.asSharedFlow()
    private var metricsWanted = false

    /** Live CPU/memory/disk every 2 s; the server only samples while someone listens. */
    fun subscribeMetrics(on: Boolean) {
        metricsWanted = on
        val h = hub ?: return
        if (h.connectionState == HubConnectionState.CONNECTED) {
            runCatching { h.send(if (on) "SubscribeMetrics" else "UnsubscribeMetrics") }
        }
    }

    val isConnected: Boolean get() = _state.value == HubState.CONNECTED

    fun connect() {
        desired = true
        if (reconnectJob?.isActive == true) return
        reconnectJob = scope.launch { maintainConnection() }
    }

    fun disconnect() {
        desired = false
        reconnectJob?.cancel()
        reconnectJob = null
        scope.launch { mutex.withLock { teardown() } }
    }

    /** Drops the connection and opens a new one, e.g. after changing server. */
    fun restart() {
        disconnect()
        _refreshProgress.value = emptyMap()
        _telegramLoggedIn.value = null
        connect()
    }

    private suspend fun maintainConnection() {
        var backoffMs = 2_000L
        while (scope.isActive && desired) {
            val connected = mutex.withLock {
                if (hub?.connectionState == HubConnectionState.CONNECTED) return@withLock true
                teardown()
                runCatching { startConnection() }.isSuccess
            }
            if (connected) {
                backoffMs = 2_000L
                while (desired && hub?.connectionState == HubConnectionState.CONNECTED) {
                    delay(2_000)
                }
                _state.value = HubState.DISCONNECTED
            } else {
                _state.value = HubState.DISCONNECTED
                delay(backoffMs)
                backoffMs = (backoffMs * 2).coerceAtMost(60_000L)
            }
        }
    }

    private suspend fun startConnection() {
        val cfg = prefs.current
        if (cfg.normalizedBaseUrl.isBlank()) throw IllegalStateException("Server not configured")
        _state.value = HubState.CONNECTING

        val connection = HubConnectionBuilder
            .create("${cfg.normalizedBaseUrl}/hubs/events")
            .withAccessTokenProvider(Single.defer { Single.just(cfg.apiKey) })
            .build()

        connection.on(
            "Notification",
            { n: NotificationEventDto -> _notifications.tryEmit(n) },
            NotificationEventDto::class.java
        )
        connection.on(
            "ChannelRefreshProgress",
            { e: ChannelRefreshProgressEventDto ->
                val id = e.channelId ?: return@on
                val progress = e.progress
                _refreshProgress.update { map ->
                    if (progress == null) map - id else map + (id to progress)
                }
            },
            ChannelRefreshProgressEventDto::class.java
        )
        connection.on(
            "ChannelRefreshed",
            { e: ChannelRefreshedEventDto ->
                e.channelId?.let { id -> _refreshProgress.update { it - id } }
                _refreshed.tryEmit(e)
            },
            ChannelRefreshedEventDto::class.java
        )
        connection.on(
            "AuthState",
            { e: AuthStateEventDto -> _telegramLoggedIn.value = e.telegramLoggedIn },
            AuthStateEventDto::class.java
        )
        connection.on(
            "PlayerDataChanged",
            { e: PlayerDataChangedEventDto -> _playerData.tryEmit(e) },
            PlayerDataChangedEventDto::class.java
        )
        connection.on(
            "ImportProgress",
            { e: com.mateof.tfm.data.model.ImportProgressEventDto -> _imports.tryEmit(e) },
            com.mateof.tfm.data.model.ImportProgressEventDto::class.java
        )
        connection.on(
            "DeleteProgress",
            { e: com.mateof.tfm.data.model.DeleteProgressEventDto -> _deletes.tryEmit(e) },
            com.mateof.tfm.data.model.DeleteProgressEventDto::class.java
        )
        connection.on(
            "ArchiveProgress",
            { e: com.mateof.tfm.data.model.ArchiveOperationDto -> _archives.tryEmit(e) },
            com.mateof.tfm.data.model.ArchiveOperationDto::class.java
        )
        connection.on(
            "Metrics",
            { m: com.mateof.tfm.data.model.SystemMetricsDto -> _metrics.tryEmit(m) },
            com.mateof.tfm.data.model.SystemMetricsDto::class.java
        )
        connection.onClosed { _state.value = HubState.DISCONNECTED }

        connection.start().await()
        hub = connection
        _state.value = HubState.CONNECTED
        if (metricsWanted) runCatching { connection.send("SubscribeMetrics") }
    }

    private fun teardown() {
        runCatching { hub?.stop() }
        hub = null
    }
}
