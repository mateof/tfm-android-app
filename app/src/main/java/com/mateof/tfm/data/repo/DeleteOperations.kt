package com.mateof.tfm.data.repo

import com.mateof.tfm.core.apiCall
import com.mateof.tfm.core.apiCallNullable
import com.mateof.tfm.data.api.DeleteOperationsApi
import com.mateof.tfm.data.model.DeleteProgressEventDto
import com.mateof.tfm.data.model.Feature
import com.mateof.tfm.data.model.IdsRequest
import com.mateof.tfm.data.model.LocalPathsRequest
import com.mateof.tfm.data.signalr.EventsHubClient
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Background deletes (server 4.x): they also free the Telegram messages, can
 * take minutes on a big folder and can be cancelled. Progress comes from
 * `DeleteProgress` on the events hub, or from polling when it is not connected.
 */
@Singleton
class DeleteOperations @Inject constructor(
    private val api: DeleteOperationsApi,
    private val events: EventsHubClient,
    private val capabilities: ServerCapabilities
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _ops = MutableStateFlow<Map<String, DeleteProgressEventDto>>(emptyMap())
    val ops: StateFlow<Map<String, DeleteProgressEventDto>> = _ops.asStateFlow()

    /** Emits an operation once, when it ends. */
    private val _finished = MutableSharedFlow<DeleteProgressEventDto>(extraBufferCapacity = 8)
    val finished: SharedFlow<DeleteProgressEventDto> = _finished.asSharedFlow()

    val supported: Boolean get() = capabilities.has(Feature.DELETE_OPERATIONS)

    init {
        scope.launch { events.deletes.collect { update(it) } }
    }

    private fun update(op: DeleteProgressEventDto) {
        val id = op.id ?: return
        val wasRunning = _ops.value[id]?.finished == false
        _ops.update { it + (id to op) }
        if (op.finished && wasRunning) {
            _finished.tryEmit(op)
            scope.launch { delay(6_000); dismiss(id) }
        }
    }

    /** Null when the server cannot do it, so the caller deletes the old way. */
    suspend fun startChannel(channelId: String, ids: List<String>): String? {
        if (!supported) return null
        val id = apiCall { api.startChannel(channelId, IdsRequest(ids)) }.operationId ?: return null
        track(id, channelId)
        return id
    }

    suspend fun startLocal(paths: List<String>): String? {
        if (!supported) return null
        val id = apiCall { api.startLocal(LocalPathsRequest(paths)) }.operationId ?: return null
        track(id, null)
        return id
    }

    private fun track(id: String, channelId: String?) {
        _ops.update { it + (id to DeleteProgressEventDto(id = id, kind = if (channelId != null) "channel" else "local", channelId = channelId, phase = "counting")) }
        scope.launch {
            while (_ops.value[id]?.finished == false) {
                delay(1_000)
                if (events.isConnected) continue
                runCatching { apiCall { api.get(id) } }.onSuccess { update(it) }
            }
        }
    }

    fun cancel(id: String) {
        scope.launch {
            runCatching { apiCallNullable { api.cancel(id) } }
            _ops.update { m -> m[id]?.let { m + (id to it.copy(cancelRequested = true)) } ?: m }
        }
    }

    fun dismiss(id: String) = _ops.update { it - id }
}
