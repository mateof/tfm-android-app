package com.mateof.tfm.ui.screens.transfers

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Upload
import androidx.compose.material.icons.outlined.Cancel
import androidx.compose.material.icons.outlined.ClearAll
import androidx.compose.material.icons.outlined.Pause
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Stop
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Settings
import com.mateof.tfm.ui.components.ScreenHeader
import com.mateof.tfm.ui.nav.Routes
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.navigation.NavHostController
import com.mateof.tfm.core.Format
import com.mateof.tfm.core.apiCall
import com.mateof.tfm.core.apiCallNullable
import com.mateof.tfm.core.userMessage
import com.mateof.tfm.data.api.TransfersApi
import com.mateof.tfm.data.model.TransferDto
import com.mateof.tfm.data.model.TransfersSnapshotDto
import com.mateof.tfm.data.signalr.HubState
import com.mateof.tfm.data.signalr.TransfersHubClient
import com.mateof.tfm.ui.components.EmptyState
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * The subsets the "limpiar" action can remove. `states` is the filter the API
 * takes; null means every finished entry, queued and paused ones included.
 */
enum class ClearScope(val label: String, val states: String?, val done: String) {
    COMPLETED("Solo completadas", "completed", "Completadas eliminadas"),
    FAILED("Solo fallidas", "failed", "Fallidas eliminadas"),
    COMPLETED_AND_FAILED(
        "Completadas y fallidas",
        "completed,failed",
        "Completadas y fallidas eliminadas"
    ),
    ALL_FINISHED("Todas las terminadas", null, "Lista de terminadas vaciada")
}

@HiltViewModel
class TransfersViewModel @Inject constructor(
    private val hub: TransfersHubClient,
    private val api: TransfersApi
) : ViewModel() {

    // The REST snapshot fills the screen until (or while) the hub is not connected.
    private val rest = MutableStateFlow<TransfersSnapshotDto?>(null)
    val snapshot = kotlinx.coroutines.flow.combine(hub.snapshot, rest, hub.state) { h, r, st ->
        if (st == HubState.CONNECTED && h != null) h else r ?: h
    }.stateIn(viewModelScope, kotlinx.coroutines.flow.SharingStarted.Eagerly, null)
    val summary = kotlinx.coroutines.flow.combine(hub.summary, rest, hub.state) { h, r, st ->
        if (st == HubState.CONNECTED && h != null) h else r?.summary ?: h
    }.stateIn(viewModelScope, kotlinx.coroutines.flow.SharingStarted.Eagerly, null)
    val hubState = hub.state

    private val _snackbar = MutableStateFlow<String?>(null)
    val snackbar = _snackbar.asStateFlow()

    init {
        hub.connect()
        // Fetch an initial snapshot over REST in parallel with the hub handshake,
        // so the screen paints immediately even if the socket takes a moment.
        viewModelScope.launch {
            while (true) {
                if (hub.state.value != HubState.CONNECTED || rest.value == null) refreshRest()
                kotlinx.coroutines.delay(5_000)
            }
        }
    }

    private suspend fun refreshRest() {
        runCatching { apiCall { api.snapshot() } }.onSuccess { rest.value = it }
    }

    private fun <T> exec(action: suspend () -> T) {
        viewModelScope.launch {
            runCatching { action() }
                .onFailure { e -> _snackbar.value = e.userMessage() }
            if (hub.state.value != HubState.CONNECTED) refreshRest()
        }
    }

    fun pauseAll() = exec { apiCall { api.pauseDownloads() } }
    fun resumeAll() = exec { apiCall { api.resumeDownloads() } }
    fun stopAll() = exec { apiCall { api.stopDownloads() } }
    fun clear(scope: ClearScope) {
        viewModelScope.launch {
            runCatching { apiCall { api.clear("all", scope.states) } }
                .onSuccess { _snackbar.value = scope.done }
                .onFailure { e -> _snackbar.value = e.userMessage() }
        }
    }
    fun pause(t: TransferDto) { t.id?.let { id -> exec { apiCallNullable { api.pause(id) } } } }
    fun cancel(t: TransferDto) { t.id?.let { id -> exec { apiCallNullable { api.cancel(id) } } } }
    fun retry(t: TransferDto) { t.id?.let { id -> exec { apiCallNullable { api.retry(id) } } } }
    fun remove(t: TransferDto) { t.id?.let { id -> exec { apiCallNullable { api.remove(id) } } } }

    fun snackbarShown() {
        _snackbar.value = null
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TransfersScreen(navController: NavHostController, vm: TransfersViewModel = hiltViewModel()) {
    val snapshot by vm.snapshot.collectAsStateWithLifecycle()
    val summary by vm.summary.collectAsStateWithLifecycle()
    val hubState by vm.hubState.collectAsStateWithLifecycle()
    val snackbar by vm.snackbar.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(snackbar) {
        snackbar?.let {
            snackbarHostState.showSnackbar(it)
            vm.snackbarShown()
        }
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        containerColor = androidx.compose.ui.graphics.Color.Transparent,
        topBar = {
            ScreenHeader(
                title = "Transferencias",
                subtitle = if (hubState == HubState.CONNECTED) "En tiempo real" else null
            ) {
                    if (summary?.downloadsPaused == true) {
                        IconButton(onClick = vm::resumeAll) {
                            Icon(Icons.Outlined.PlayArrow, "Reanudar descargas")
                        }
                    } else {
                        IconButton(onClick = vm::pauseAll) {
                            Icon(Icons.Outlined.Pause, "Pausar descargas")
                        }
                    }
                    IconButton(onClick = vm::stopAll) {
                        Icon(Icons.Outlined.Stop, "Detener todo")
                    }
                    Box {
                        var clearMenu by remember { mutableStateOf(false) }
                        IconButton(onClick = { clearMenu = true }) {
                            Icon(Icons.Outlined.ClearAll, "Limpiar terminadas")
                        }
                        DropdownMenu(
                            expanded = clearMenu,
                            onDismissRequest = { clearMenu = false }
                        ) {
                            ClearScope.entries.forEach { scope ->
                                // The catch-all sits apart: it also takes
                                // the paused and queued entries with it.
                                if (scope == ClearScope.ALL_FINISHED) HorizontalDivider()
                                DropdownMenuItem(
                                    text = { Text(scope.label) },
                                    onClick = {
                                        clearMenu = false
                                        vm.clear(scope)
                                    }
                                )
                            }
                        }
                    }
                    IconButton(onClick = { navController.navigate(Routes.SETTINGS) }) {
                        Icon(Icons.Outlined.Settings, "Ajustes")
                    }
            }
        }
    ) { padding ->
        Column(modifier = Modifier.fillMaxSize().padding(padding)) {

            // Speed header
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                shape = MaterialTheme.shapes.extraLarge,
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
                )
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly
                ) {
                    SpeedStat(
                        icon = { Icon(Icons.Filled.Download, null, tint = MaterialTheme.colorScheme.primary) },
                        label = summary?.downloadSpeed
                            ?: Format.speed(summary?.downloadBytesPerSecond),
                        sub = "${summary?.activeDownloads ?: 0} activas · ${summary?.queuedDownloads ?: 0} en cola"
                    )
                    SpeedStat(
                        icon = { Icon(Icons.Filled.Upload, null, tint = MaterialTheme.colorScheme.secondary) },
                        label = summary?.uploadSpeed
                            ?: Format.speed(summary?.uploadBytesPerSecond),
                        sub = "${summary?.activeUploads ?: 0} activas · ${summary?.queuedUploads ?: 0} en cola"
                    )
                }
            }

            if (hubState != HubState.CONNECTED) {
                Text(
                    text = when (hubState) {
                        HubState.CONNECTING -> "Conectando con el hub en tiempo real…"
                        else -> "Sin conexión en tiempo real; reintentando…"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.tertiary,
                    modifier = Modifier.padding(horizontal = 20.dp)
                )
            }

            val snap = snapshot
            val sections = buildList {
                if (snap != null) {
                    if (snap.downloads.isNotEmpty()) add("Descargas" to snap.downloads)
                    if (snap.queuedDownloads.isNotEmpty()) add("Descargas en cola" to snap.queuedDownloads)
                    if (snap.uploads.isNotEmpty()) add("Subidas" to snap.uploads)
                    if (snap.queuedUploads.isNotEmpty()) add("Subidas en cola" to snap.queuedUploads)
                    if (snap.tasks.isNotEmpty()) add("Tareas" to snap.tasks)
                }
            }

            if (sections.isEmpty()) {
                EmptyState("No hay transferencias.\nLas descargas y subidas aparecerán aquí en tiempo real.")
            } else {
                LazyColumn(modifier = Modifier.fillMaxSize()) {
                    sections.forEach { (title, list) ->
                        item(key = "header_$title") {
                            Text(
                                title,
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp)
                            )
                        }
                        items(list, key = { "${title}_${it.id}" }) { t ->
                            TransferCard(
                                transfer = t,
                                onPause = { vm.pause(t) },
                                onCancel = { vm.cancel(t) },
                                onRetry = { vm.retry(t) },
                                onRemove = { vm.remove(t) },
                                modifier = Modifier.animateItem()
                            )
                        }
                    }
                    item { Spacer(Modifier.height(24.dp)) }
                }
            }
        }
    }
}

@Composable
private fun SpeedStat(icon: @Composable () -> Unit, label: String, sub: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            icon()
            Text(
                label.ifBlank { "0 KB/s" },
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(start = 8.dp)
            )
        }
        Text(
            sub,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun TransferCard(
    transfer: TransferDto,
    onPause: () -> Unit,
    onCancel: () -> Unit,
    onRetry: () -> Unit,
    onRemove: () -> Unit,
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp),
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        transfer.name ?: "(sin nombre)",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        buildString {
                            transfer.channelName?.let { append(it) }
                            transfer.state?.let {
                                if (isNotEmpty()) append(" · ")
                                append(it)
                            }
                            if (transfer.kind == "task" && transfer.totalItems != null) {
                                append(" · ${transfer.executedItems ?: 0}/${transfer.totalItems}")
                            }
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                val state = transfer.state?.lowercase()
                if (state == "working" || state == "pending") {
                    if (transfer.kind == "download") {
                        IconButton(onClick = onPause) {
                            Icon(Icons.Outlined.Pause, "Pausar")
                        }
                    }
                    IconButton(onClick = onCancel) {
                        Icon(Icons.Outlined.Cancel, "Cancelar")
                    }
                } else if (state == "paused" || state == "canceled" || state == "error") {
                    IconButton(onClick = onRetry) {
                        Icon(Icons.Outlined.Refresh, "Reintentar")
                    }
                }
                if (state != "working") {
                    IconButton(onClick = onRemove) {
                        Icon(Icons.Outlined.Close, "Quitar de la lista", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            val progress = (transfer.progress ?: 0).coerceIn(0, 100)
            val c = com.mateof.tfm.ui.theme.TfmTheme.colors
            val animated by androidx.compose.animation.core.animateFloatAsState(progress / 100f, label = "transfer")
            com.mateof.tfm.ui.components.ProgressLine(
                progress = animated,
                height = 6.dp,
                track = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f),
                brush = when (transfer.state?.lowercase()) {
                    "completed" -> androidx.compose.ui.graphics.SolidColor(c.success)
                    "error" -> androidx.compose.ui.graphics.SolidColor(c.danger)
                    "paused", "canceled" -> androidx.compose.ui.graphics.SolidColor(c.warning)
                    else -> c.brand
                },
                modifier = Modifier.padding(vertical = 8.dp)
            )
            Text(
                "${transfer.transmittedText ?: Format.bytes(transfer.transmitted)} / " +
                    "${transfer.sizeText ?: Format.bytes(transfer.size)}  ·  $progress%",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
