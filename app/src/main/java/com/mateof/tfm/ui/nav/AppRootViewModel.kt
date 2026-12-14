package com.mateof.tfm.ui.nav

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.mateof.tfm.data.model.NotificationEventDto
import com.mateof.tfm.data.prefs.ServerPreferences
import com.mateof.tfm.data.repo.ServerCapabilities
import com.mateof.tfm.data.signalr.EventsHubClient
import com.mateof.tfm.data.signalr.TransfersHubClient
import com.mateof.tfm.playback.PlaybackTracker
import com.mateof.tfm.playback.PlayerConnection
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class AppRootViewModel @Inject constructor(
    private val hub: TransfersHubClient,
    private val events: EventsHubClient,
    private val capabilities: ServerCapabilities,
    private val prefs: ServerPreferences,
    private val player: PlayerConnection,
    private val session: com.mateof.tfm.data.repo.UserSession,
    tracker: PlaybackTracker
) : ViewModel() {

    val summary = hub.summary
    val nowPlaying = player.nowPlaying
    val controller = player.controller
    val telegramLoggedIn = events.telegramLoggedIn
    val features = capabilities.features

    /** Server notifications the user wants to see, plus the player's own notices. */
    val notifications: Flow<NotificationEventDto> = events.notifications
        .filter { prefs.serverNotifications.value && !it.message.isNullOrBlank() }
        // The preloads the player asks for are noise.
        .filter { !(it.title ?: "").contains("preload", ignoreCase = true) }
    val playerNotices = tracker.notices

    init {
        // Known to be a user (the gate asks): no live transfers nor events for it
        viewModelScope.launch {
            // Back to the administrator from a profile: they come back.
            session.user.collect {
                if (!it.isAdmin) { hub.disconnect(); events.disconnect() }
                else if (prefs.current.configured) { hub.connect(); events.connect() }
            }
        }
        // Changing server (or its key) in Setup/Settings reconnects everything.
        viewModelScope.launch {
            prefs.config
                .map { it.normalizedBaseUrl to it.apiKey }
                .distinctUntilChanged()
                .drop(1)
                .collect {
                    if (prefs.current.configured) {
                        capabilities.refresh(force = true)
                        session.load()
                        hub.disconnect()
                        // The live transfers and events are the administrator's
                        if (session.user.value.isAdmin) {
                            hub.connect()
                            events.restart()
                        }
                    }
                }
        }
    }

    fun onAppVisible() {
        if (!prefs.current.configured || !session.user.value.isAdmin) return
        hub.connect()
        events.connect()
        viewModelScope.launch { capabilities.refresh() }
    }

    fun togglePlayPause() = player.togglePlayPause()
    fun next() = player.next()
    fun previous() = player.previous()
    fun stopPlayback() = player.stopAndClear()
}
