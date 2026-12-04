package com.mateof.tfm.ui.screens.system

import android.content.Context
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.outlined.CleaningServices
import androidx.compose.material.icons.outlined.Dns
import androidx.compose.material.icons.outlined.ReceiptLong
import androidx.compose.material.icons.outlined.RestartAlt
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.text.font.FontFamily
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
import com.mateof.tfm.data.api.AdminApi
import com.mateof.tfm.data.api.SystemApi
import com.mateof.tfm.data.model.ChannelDatabaseDto
import com.mateof.tfm.data.model.FfmpegInfoDto
import com.mateof.tfm.data.model.ImageCacheInfoDto
import com.mateof.tfm.data.model.LogEntryDto
import com.mateof.tfm.data.model.PathAnalysisDto
import com.mateof.tfm.data.model.SystemMetricsDto
import com.mateof.tfm.data.signalr.EventsHubClient
import com.mateof.tfm.ui.components.ConfirmDialog
import com.mateof.tfm.ui.components.ScreenHeader
import com.mateof.tfm.ui.components.SectionTitle
import com.mateof.tfm.ui.theme.TfmTheme
import com.mateof.tfm.util.Uploads
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

data class SystemUiState(
    val metrics: SystemMetricsDto? = null,
    val ffmpeg: FfmpegInfoDto? = null,
    val databases: List<ChannelDatabaseDto>? = null,
    val imageCache: ImageCacheInfoDto? = null,
    val orphaned: List<Long>? = null,
    val logLevel: String? = "Error",
    val logs: List<LogEntryDto>? = null,
    val logsError: String? = null,
    val analysis: Pair<ChannelDatabaseDto, PathAnalysisDto>? = null,
    val busy: Boolean = false,
    val snackbar: String? = null
)

@HiltViewModel
class SystemViewModel @Inject constructor(
    private val admin: AdminApi,
    private val system: SystemApi,
    private val events: EventsHubClient,
    @ApplicationContext private val context: Context
) : ViewModel() {
    private val _state = MutableStateFlow(SystemUiState())
    val state = _state.asStateFlow()

    init {
        load()
        viewModelScope.launch { events.metrics.collect { m -> _state.update { it.copy(metrics = m) } } }
        // Without the hub, poll the same numbers.
        viewModelScope.launch {
            while (true) {
                if (!events.isConnected) runCatching { apiCall { system.metrics() } }.onSuccess { m -> _state.update { it.copy(metrics = m) } }
                delay(3_000)
            }
        }
    }

    fun setMetrics(on: Boolean) = events.subscribeMetrics(on)

    fun load() {
        viewModelScope.launch { runCatching { apiCall { admin.ffmpeg() } }.onSuccess { f -> _state.update { it.copy(ffmpeg = f) } } }
        viewModelScope.launch { runCatching { apiCall { admin.databases() } }.onSuccess { d -> _state.update { it.copy(databases = d.sortedByDescending { x -> x.sizeInBytes }) } } }
        viewModelScope.launch { runCatching { apiCall { admin.imageCache() } }.onSuccess { c -> _state.update { it.copy(imageCache = c) } } }
        viewModelScope.launch { runCatching { apiCall { admin.orphanedFavorites() } }.onSuccess { o -> _state.update { it.copy(orphaned = o) } } }
        loadLogs()
    }

    fun setLogLevel(level: String?) {
        _state.update { it.copy(logLevel = level) }
        loadLogs()
    }

    private fun loadLogs() {
        viewModelScope.launch {
            runCatching { apiCall { admin.logs(level = _state.value.logLevel) } }
                .onSuccess { l -> _state.update { it.copy(logs = l, logsError = null) } }
                .onFailure { e -> _state.update { it.copy(logs = emptyList(), logsError = e.userMessage()) } }
        }
    }

    private fun run(done: String, action: suspend () -> Unit) {
        viewModelScope.launch {
            _state.update { it.copy(busy = true) }
            runCatching { action() }
                .onSuccess { _state.update { it.copy(busy = false, snackbar = done) }; load() }
                .onFailure { e -> _state.update { it.copy(busy = false, snackbar = e.userMessage()) } }
        }
    }

    fun analyze(db: ChannelDatabaseDto) {
        viewModelScope.launch {
            _state.update { it.copy(busy = true) }
            runCatching { apiCall { admin.analyze(db.channelId) } }
                .onSuccess { a -> _state.update { it.copy(busy = false, analysis = db to a) } }
                .onFailure { e -> _state.update { it.copy(busy = false, snackbar = e.userMessage()) } }
        }
    }

    fun repair(db: ChannelDatabaseDto) {
        _state.update { it.copy(analysis = null) }
        viewModelScope.launch {
            _state.update { it.copy(busy = true) }
            runCatching { apiCall { admin.repair(db.channelId) } }
                .onSuccess { n -> _state.update { it.copy(busy = false, snackbar = "$n entradas reparadas en ${db.channelName ?: db.channelId}") } }
                .onFailure { e -> _state.update { it.copy(busy = false, snackbar = e.userMessage()) } }
        }
    }

    fun dismissAnalysis() = _state.update { it.copy(analysis = null) }
    fun cleanupTasks() = run("Tareas atascadas eliminadas") { apiCallNullable { admin.cleanupTasks() } }
    fun clearImageCache() = run("Caché de imágenes vaciada") { apiCall { admin.clearImageCache() }; Unit }
    fun removeOrphaned() = run("Favoritos huérfanos quitados") { apiCall { admin.removeOrphanedFavorites() }; Unit }
    fun deleteOldLogs() = run("Registros de más de 30 días borrados") { apiCallNullable { admin.deleteLogs(30) } }
    fun restart() = run("El servidor se está reiniciando") { apiCallNullable { admin.restart() } }

    fun exportIndex(db: ChannelDatabaseDto, uri: Uri) = run("Índice de ${db.channelName ?: db.channelId} exportado") {
        withContext(Dispatchers.IO) {
            admin.exportIndex(db.channelId).use { body ->
                context.contentResolver.openOutputStream(uri)?.use { out -> body.byteStream().copyTo(out) }
                    ?: throw java.io.IOException("No se pudo escribir el fichero")
            }
        }
    }

    fun importIndex(db: ChannelDatabaseDto, uri: Uri) = run("Importando el índice; el progreso llega como aviso del servidor") {
        val picked = Uploads.describe(context, uri)
        apiCallNullable { admin.importIndex(db.channelId, Uploads.filePart(context, picked)) }
    }

    fun snackbarShown() = _state.update { it.copy(snackbar = null) }
}

@Composable
fun SystemScreen(navController: NavHostController, vm: SystemViewModel = hiltViewModel()) {
    val state by vm.state.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    var confirmRestart by remember { mutableStateOf(false) }
    var exportFor by remember { mutableStateOf<ChannelDatabaseDto?>(null) }
    var importFor by remember { mutableStateOf<ChannelDatabaseDto?>(null) }
    val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        val db = exportFor; exportFor = null
        if (uri != null && db != null) vm.exportIndex(db, uri)
    }
    val import = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        val db = importFor; importFor = null
        if (uri != null && db != null) vm.importIndex(db, uri)
    }

    DisposableEffect(Unit) {
        vm.setMetrics(true)
        onDispose { vm.setMetrics(false) }
    }
    LaunchedEffect(state.snackbar) { state.snackbar?.let { snackbar.showSnackbar(it); vm.snackbarShown() } }

    Scaffold(
        containerColor = Color.Transparent,
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = { ScreenHeader("Sistema", subtitle = "Estado y mantenimiento del servidor", onBack = { navController.popBackStack() }) }
    ) { padding ->
        LazyColumn(Modifier.fillMaxSize().padding(padding), contentPadding = PaddingValues(bottom = 32.dp)) {
            item {
                val m = state.metrics
                Row(Modifier.fillMaxWidth().padding(16.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
                    Gauge("CPU", (m?.cpuUsagePercent ?: 0.0).toFloat() / 100f, m?.cpuUsagePercent?.let { "${it.toInt()}%" } ?: "—")
                    Gauge("Memoria", ratio(m?.memoryUsedBytes, m?.memoryTotalBytes), Format.bytes(m?.memoryUsedBytes))
                    Gauge("Disco", ratio(m?.diskUsedBytes, m?.diskTotalBytes), m?.diskFreeBytes?.let { Format.bytes(it) + " libres" } ?: "—")
                }
            }
            item {
                Panel(Icons.Outlined.Speed, "Servidor") {
                    val f = state.ffmpeg
                    Line("FFmpeg", when {
                        f == null -> "—"
                        !f.available -> "No disponible (imagen -lite)"
                        else -> (f.version ?: "Disponible") + if (f.transcodingEnabled) " · transcodificación activa" else ""
                    })
                    OutlinedButton(onClick = { confirmRestart = true }, modifier = Modifier.padding(top = 8.dp)) {
                        Icon(Icons.Outlined.RestartAlt, null, Modifier.size(18.dp))
                        Text("Reiniciar el servidor", Modifier.padding(start = 6.dp))
                    }
                }
            }
            item {
                Panel(Icons.Outlined.CleaningServices, "Limpieza") {
                    CleanRow("Tareas atascadas", "Quita las tareas persistidas fallidas o paradas") { vm.cleanupTasks() }
                    CleanRow(
                        "Caché de imágenes",
                        state.imageCache?.let { "${it.sizeText ?: Format.bytes(it.sizeInBytes)} · ${it.thumbnails} miniaturas · ${it.channelImages} avatares · ${it.libraryImages} pósters" } ?: "—"
                    ) { vm.clearImageCache() }
                    CleanRow(
                        "Favoritos huérfanos",
                        state.orphaned?.let { if (it.isEmpty()) "Ninguno" else "${it.size} canales a los que ya no tienes acceso" } ?: "—",
                        enabled = state.orphaned?.isNotEmpty() == true
                    ) { vm.removeOrphaned() }
                }
            }
            item { SectionTitle("Índices de canales") }
            val dbs = state.databases
            if (dbs == null) item { Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() } }
            else items(dbs, key = { it.channelId }) { db ->
                var menu by remember { mutableStateOf(false) }
                Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp, top = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Outlined.Dns, null, tint = TfmTheme.colors.folder)
                    Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                        Text(db.channelName ?: db.channelId, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text("${db.sizeText ?: Format.bytes(db.sizeInBytes)} · ${db.documentCount} entradas", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Box {
                        IconButton(onClick = { menu = true }) { Icon(Icons.Filled.MoreVert, "Acciones del índice") }
                        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                            DropdownMenuItem(text = { Text("Analizar rutas") }, onClick = { menu = false; vm.analyze(db) })
                            DropdownMenuItem(text = { Text("Exportar índice…") }, onClick = {
                                menu = false; exportFor = db
                                export.launch("${(db.channelName ?: db.channelId).replace(Regex("[^\\w.-]+"), "_")}-index.json")
                            })
                            DropdownMenuItem(text = { Text("Importar índice…") }, onClick = {
                                menu = false; importFor = db; import.launch(arrayOf("application/json", "*/*"))
                            })
                        }
                    }
                }
            }
            item {
                SectionTitle("Registros") {
                    OutlinedButton(onClick = vm::deleteOldLogs) { Text("Borrar > 30 días") }
                }
                Row(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("Error" to "Errores", "Warning" to "Avisos", null to "Todos").forEach { (v, l) ->
                        FilterChip(selected = state.logLevel == v, onClick = { vm.setLogLevel(v) }, label = { Text(l) })
                    }
                }
            }
            state.logsError?.let { e -> item { Text(e, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(20.dp)) } }
            items(state.logs.orEmpty(), key = { "log:${it.id}" }) { log -> LogRow(log) }
            if (state.logs?.isEmpty() == true && state.logsError == null) item {
                Text("Sin registros de este nivel", color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(20.dp))
            }
        }
    }

    if (confirmRestart) {
        ConfirmDialog(
            title = "Reiniciar el servidor",
            text = "El servidor se detiene y Docker o systemd lo vuelve a arrancar. Las transferencias en curso se cortan.",
            confirmLabel = "Reiniciar",
            destructive = true,
            onConfirm = vm::restart,
            onDismiss = { confirmRestart = false }
        )
    }
    state.analysis?.let { (db, a) ->
        androidx.compose.material3.AlertDialog(
            onDismissRequest = vm::dismissAnalysis,
            title = { Text(db.channelName ?: db.channelId) },
            text = {
                Column {
                    a.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                    Text("${a.totalItems} entradas analizadas")
                    if (a.hasIssues) {
                        Text("${a.itemsWithIssues} con rutas rotas", color = TfmTheme.colors.warning)
                        Text("Carpeta: ${a.filterPathIssues} · id de carpeta: ${a.filterIdIssues} · ruta: ${a.filePathIssues}", style = MaterialTheme.typography.bodySmall)
                    } else Text("Todo en orden", color = TfmTheme.colors.success)
                }
            },
            confirmButton = {
                if (a.hasIssues) androidx.compose.material3.TextButton(onClick = { vm.repair(db) }) { Text("Reparar") }
                else androidx.compose.material3.TextButton(onClick = vm::dismissAnalysis) { Text("Cerrar") }
            },
            dismissButton = { if (a.hasIssues) androidx.compose.material3.TextButton(onClick = vm::dismissAnalysis) { Text("Cancelar") } }
        )
    }
    if (state.busy) com.mateof.tfm.ui.components.FullScreenSpinnerOverlay(true)
}

private fun ratio(used: Long?, total: Long?): Float =
    if (used != null && total != null && total > 0) used.toFloat() / total else 0f

@Composable
private fun Gauge(label: String, value: Float, caption: String) {
    val animated by animateFloatAsState(value.coerceIn(0f, 1f), label = "gauge")
    val c = TfmTheme.colors
    val color = when {
        animated > 0.9f -> c.danger
        animated > 0.7f -> c.warning
        else -> MaterialTheme.colorScheme.primary
    }
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(contentAlignment = Alignment.Center) {
            CircularProgressIndicator(
                progress = { animated },
                modifier = Modifier.size(86.dp),
                color = color,
                strokeWidth = 8.dp,
                trackColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f),
                strokeCap = StrokeCap.Round
            )
            Text("${(animated * 100).toInt()}%", style = MaterialTheme.typography.titleMedium)
        }
        Text(label, style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(top = 6.dp))
        Text(caption, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun Panel(icon: androidx.compose.ui.graphics.vector.ImageVector, title: String, content: @Composable () -> Unit) {
    Card(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)
    ) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(icon, null, tint = MaterialTheme.colorScheme.primary)
                Text(title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(start = 8.dp))
            }
            Spacer(Modifier.height(8.dp))
            content()
        }
    }
}

@Composable
private fun Line(label: String, value: String) {
    Row(Modifier.padding(vertical = 2.dp)) {
        Text(label, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(0.35f))
        Text(value, modifier = Modifier.weight(0.65f))
    }
}

@Composable
private fun CleanRow(title: String, subtitle: String, enabled: Boolean = true, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        OutlinedButton(onClick = onClick, enabled = enabled) { Text("Limpiar") }
    }
}

@Composable
private fun LogRow(log: LogEntryDto) {
    var open by remember { mutableStateOf(false) }
    val c = TfmTheme.colors
    Column(
        Modifier
            .fillMaxWidth()
            .clickable { open = !open }
            .animateContentSize()
            .padding(horizontal = 20.dp, vertical = 8.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                Icons.Outlined.ReceiptLong, null,
                tint = when (log.level) { "Error", "Fatal" -> c.danger; "Warning" -> c.warning; else -> MaterialTheme.colorScheme.onSurfaceVariant },
                modifier = Modifier.size(18.dp)
            )
            Text(
                "${Format.date(log.timestamp)} · ${log.logger?.substringAfterLast('.') ?: ""}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 6.dp)
            )
        }
        Text(log.message ?: "", style = MaterialTheme.typography.bodySmall, maxLines = if (open) Int.MAX_VALUE else 2, overflow = TextOverflow.Ellipsis)
        if (open && !log.exception.isNullOrBlank()) {
            Text(log.exception, style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace), color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp))
        }
    }
}
