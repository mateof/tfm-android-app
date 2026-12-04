package com.mateof.tfm.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.outlined.Album
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.mateof.tfm.core.Format
import com.mateof.tfm.data.model.CueSheetDto
import com.mateof.tfm.data.model.CueTrackDto
import com.mateof.tfm.data.repo.CueSheets
import com.mateof.tfm.playback.PlayerConnection
import com.mateof.tfm.playback.QueueTrack
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** The cue sheet being shown: loading, loaded, or failed. */
data class CueUi(
    val name: String,
    val loading: Boolean = true,
    val sheet: CueSheetDto? = null,
    val tracks: List<QueueTrack> = emptyList(),
    val error: String? = null
)

/**
 * Opens a cue sheet of a channel ([channelId] set) or of the local storage,
 * and plays its tracks. Shared by the channel files and local screens.
 */
class CueController(
    private val scope: CoroutineScope,
    private val cueSheets: CueSheets,
    private val player: PlayerConnection,
    private val channelId: String?,
    private val channelName: String?,
    private val collectionId: String? = null
) {
    private val _state = MutableStateFlow<CueUi?>(null)
    val state = _state.asStateFlow()

    fun open(id: String, name: String) {
        _state.value = CueUi(name)
        scope.launch {
            runCatching {
                if (channelId != null) cueSheets.channel(channelId, id, collectionId) else cueSheets.local(id)
            }.onSuccess { sheet ->
                _state.value = CueUi(name, loading = false, sheet = sheet, tracks = cueSheets.tracks(sheet, channelId, channelName))
            }.onFailure { e ->
                _state.value = CueUi(name, loading = false, error = e.message ?: "No se pudo leer la hoja CUE")
            }
        }
    }

    fun close() { _state.value = null }

    /** Plays from the track with this number (or the first one). */
    fun play(number: Int? = null) {
        val tracks = _state.value?.tracks ?: return
        if (tracks.isEmpty()) return
        val index = number?.let { n -> tracks.indexOfFirst { it.mediaId.endsWith("#$n") } }?.takeIf { it >= 0 } ?: 0
        player.playQueue(tracks, index)
        close()
    }

    fun enqueue() {
        val tracks = _state.value?.tracks ?: return
        player.enqueue(tracks)
        close()
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CueSheetSheet(controller: CueController, ui: CueUi) {
    ModalBottomSheet(onDismissRequest = controller::close) {
        Column(Modifier.padding(horizontal = 20.dp)) {
            val sheet = ui.sheet
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconTile(Icons.Outlined.Album, MaterialTheme.colorScheme.primary, size = 52.dp)
                Column(Modifier.padding(start = 14.dp).weight(1f)) {
                    Text(
                        sheet?.title ?: ui.name.removeSuffix(".cue").removeSuffix(".CUE"),
                        style = MaterialTheme.typography.titleLarge, maxLines = 2, overflow = TextOverflow.Ellipsis
                    )
                    val sub = listOfNotNull(sheet?.performer, sheet?.date, sheet?.genre).joinToString("  ·  ")
                    if (sub.isNotBlank()) Text(sub, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            Spacer(Modifier.height(12.dp))
            when {
                ui.loading -> Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
                ui.error != null -> Text(ui.error, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(vertical = 16.dp))
                sheet != null -> {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Button(onClick = { controller.play() }, enabled = ui.tracks.isNotEmpty()) {
                            Icon(Icons.Filled.PlayArrow, null)
                            Spacer(Modifier.width(6.dp))
                            Text("Reproducir")
                        }
                        OutlinedButton(onClick = controller::enqueue, enabled = ui.tracks.isNotEmpty()) {
                            Icon(Icons.AutoMirrored.Filled.PlaylistAdd, null)
                            Spacer(Modifier.width(6.dp))
                            Text("A la cola")
                        }
                    }
                    if (sheet.missingFiles.isNotEmpty()) {
                        Text(
                            "No está en la carpeta: ${sheet.missingFiles.joinToString(", ")}",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error,
                            modifier = Modifier.padding(top = 10.dp)
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    LazyColumn(Modifier.heightIn(max = 460.dp)) {
                        itemsIndexed(sheet.tracks, key = { i, t -> "$i-${t.number}" }) { _, t -> CueTrackRow(t) { controller.play(t.number) } }
                    }
                }
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
private fun CueTrackRow(track: CueTrackDto, onPlay: () -> Unit) {
    val available = track.file != null
    val alpha = if (available) 1f else 0.45f
    Row(
        Modifier.fillMaxWidth().clickable(enabled = available, onClick = onPlay).padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            track.number.toString().padStart(2, '0'),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary.copy(alpha = alpha),
            modifier = Modifier.size(width = 32.dp, height = 20.dp)
        )
        Column(Modifier.weight(1f).padding(horizontal = 8.dp)) {
            Text(
                track.title ?: "Pista ${track.number}", fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = alpha)
            )
            track.performer?.let {
                Text(it, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = alpha))
            }
        }
        val length = track.end?.let { ((it - track.start) * 1000).toLong() }
        Text(
            when {
                !available -> "Falta"
                length != null -> Format.duration(length)
                else -> ""
            },
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}
