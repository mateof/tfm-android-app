package com.mateof.tfm.data.repo

import com.mateof.tfm.core.apiCall
import com.mateof.tfm.data.api.SystemApi
import com.mateof.tfm.data.prefs.ServerPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import javax.inject.Inject
import javax.inject.Singleton

/**
 * What the configured server can do, from `GET /api/mobile/capabilities`.
 * Servers older than that endpoint answer 404 and get an empty set, so every
 * feature gated on it simply stays hidden.
 */
@Singleton
class ServerCapabilities @Inject constructor(
    private val api: SystemApi,
    private val prefs: ServerPreferences
) {
    private val mutex = Mutex()
    private var loadedFor: String? = null

    private val _features = MutableStateFlow<Set<String>>(emptySet())
    val features: StateFlow<Set<String>> = _features.asStateFlow()

    private val _serverVersion = MutableStateFlow<String?>(null)
    val serverVersion: StateFlow<String?> = _serverVersion.asStateFlow()

    fun has(feature: String): Boolean = feature in _features.value

    /** Loads once per server; [force] asks again (after changing the server). */
    suspend fun refresh(force: Boolean = false): Set<String> = mutex.withLock {
        val base = prefs.current.normalizedBaseUrl
        if (base.isBlank()) return@withLock emptySet()
        if (!force && loadedFor == base) return@withLock _features.value
        val caps = runCatching { apiCall { api.capabilities() } }.getOrNull()
        if (caps != null) {
            _features.value = caps.features.toSet()
            _serverVersion.value = caps.serverVersion
            loadedFor = base
        } else if (loadedFor != base) {
            _features.value = emptySet()
        }
        _features.value
    }
}
