package com.mateof.tfm.cast

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.outlined.Cast
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Tv
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class CastUiState(
    val searching: Boolean = false,
    val devices: List<CastDevice> = emptyList(),
    val active: CastDevice? = null,
    val playing: Boolean = false,
    val busy: Boolean = false,
    val message: String? = null
)

/**
 * Sends the video to a television over DLNA. The TV fetches it straight from
 * the server (the URL already carries the API key), so the phone can sleep.
 */
@HiltViewModel
class CastViewModel @Inject constructor(private val upnp: UpnpClient) : ViewModel() {
    private val _state = MutableStateFlow(CastUiState())
    val state = _state.asStateFlow()

    fun discover() {
        if (_state.value.searching) return
        _state.update { it.copy(searching = true, message = null) }
        viewModelScope.launch {
            val found = upnp.discover()
            _state.update {
                it.copy(searching = false, devices = found,
                    message = if (found.isEmpty()) "No se encontró ninguna tele. Prueba con su dirección IP." else null)
            }
        }
    }

    fun addManual(address: String) {
        viewModelScope.launch {
            _state.update { it.copy(searching = true) }
            val d = upnp.describeManual(address)
            _state.update { s ->
                s.copy(searching = false, devices = if (d != null) (s.devices + d).distinctBy { it.controlUrl } else s.devices,
                    message = if (d == null) "No hay un reproductor DLNA en $address" else null)
            }
        }
    }

    fun cast(device: CastDevice, url: String, title: String, startMs: Long, onStarted: () -> Unit) {
        _state.update { it.copy(busy = true, message = null) }
        viewModelScope.launch {
            val mime = Dlna.mimeOf(title)
            upnp.play(device, CastSource(url, mime, Dlna.FILE_FEATURES, CastSource.ROUTE_DIRECT), title)
                .onSuccess {
                    if (startMs > 5_000) upnp.seek(device, startMs)
                    _state.update { it.copy(busy = false, active = device, playing = true) }
                    onStarted()
                }
                .onFailure { e -> _state.update { it.copy(busy = false, message = "${device.name} no lo aceptó: ${e.message}") } }
        }
    }

    fun togglePause() {
        val d = _state.value.active ?: return
        viewModelScope.launch {
            val playing = _state.value.playing
            (if (playing) upnp.pause(d) else upnp.resume(d)).onSuccess { _state.update { it.copy(playing = !playing) } }
        }
    }

    fun stop() {
        val d = _state.value.active ?: return
        viewModelScope.launch {
            upnp.stop(d)
            _state.update { it.copy(active = null, playing = false) }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CastSheet(vm: CastViewModel, onPick: (CastDevice) -> Unit, onDismiss: () -> Unit) {
    val state by vm.state.collectAsStateWithLifecycle()
    var manual by remember { mutableStateOf("") }
    LaunchedEffect(Unit) { if (state.devices.isEmpty()) vm.discover() }
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.padding(horizontal = 20.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Enviar a la tele", style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
                if (state.searching) CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp)
                else IconButton(onClick = vm::discover) { Icon(Icons.Outlined.Refresh, "Buscar otra vez") }
            }
            Text("Televisiones y reproductores DLNA de tu red WiFi", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(8.dp))
            state.devices.forEach { d ->
                Row(
                    Modifier.fillMaxWidth().clickable(enabled = !state.busy) { onPick(d) }.padding(vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Outlined.Tv, null, tint = MaterialTheme.colorScheme.primary)
                    Column(Modifier.padding(start = 14.dp)) {
                        Text(d.name, style = MaterialTheme.typography.bodyLarge)
                        Text(d.model ?: d.host, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            state.message?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(vertical = 8.dp)) }
            Row(verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(manual, { manual = it }, label = { Text("IP de la tele (opcional)") }, singleLine = true, modifier = Modifier.weight(1f))
                TextButton(onClick = { vm.addManual(manual) }, enabled = manual.isNotBlank()) { Text("Añadir") }
            }
            Spacer(Modifier.height(28.dp))
        }
    }
}

/** Shown over the video while it plays on a television. */
@Composable
fun CastingBar(vm: CastViewModel, modifier: Modifier = Modifier) {
    val state by vm.state.collectAsStateWithLifecycle()
    val d = state.active ?: return
    Surface(color = Color.Black.copy(alpha = 0.75f), shape = MaterialTheme.shapes.large, modifier = modifier.padding(16.dp)) {
        Row(Modifier.padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Outlined.Cast, null, tint = Color.White)
            Text("En ${d.name}", color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(horizontal = 12.dp).weight(1f, fill = false))
            IconButton(onClick = vm::togglePause) {
                Icon(if (state.playing) Icons.Filled.Pause else Icons.Filled.PlayArrow, if (state.playing) "Pausar en la tele" else "Seguir en la tele", tint = Color.White)
            }
            IconButton(onClick = vm::stop) { Icon(Icons.Filled.Stop, "Dejar de enviar", tint = Color.White) }
        }
    }
}
