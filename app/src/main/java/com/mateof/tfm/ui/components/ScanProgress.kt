package com.mateof.tfm.ui.components

import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.HourglassTop
import androidx.compose.material.icons.outlined.Sync
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.unit.dp
import com.mateof.tfm.data.model.ChannelRefreshProgressDto
import com.mateof.tfm.data.model.RefreshFilterProgressDto
import com.mateof.tfm.ui.theme.TfmTheme
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween

private fun typeLabel(type: String?) = when (type?.lowercase()) {
    "documents" -> "Documentos"
    "audio" -> "Audio"
    "video", "videos" -> "Vídeos"
    "photos" -> "Fotos"
    else -> type ?: "—"
}

/**
 * The running scan of a channel: one bar per media type, the phase and a
 * cancel button. Without detail (older servers) it shows an indeterminate bar.
 */
@Composable
fun ScanProgressCard(
    progress: ChannelRefreshProgressDto?,
    onCancel: (() -> Unit)?,
    modifier: Modifier = Modifier
) {
    val spin = rememberInfiniteTransition(label = "scanSpin").animateFloat(
        0f, 360f, infiniteRepeatable(tween(1400, easing = LinearEasing), RepeatMode.Restart), label = "spin"
    )
    Card(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 6.dp)
            .animateContentSize(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f)),
        shape = MaterialTheme.shapes.large
    ) {
        Column(Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    Icons.Outlined.Sync,
                    null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp).rotate(-spin.value)
                )
                Column(Modifier.weight(1f).padding(start = 10.dp)) {
                    Text(
                        when {
                            progress?.cancelRequested == true -> "Cancelando el escaneo…"
                            progress?.phase == "indexing" -> "Guardando lo nuevo en el índice"
                            progress?.phase == "done" -> "Terminando…"
                            else -> "Escaneando el canal en Telegram"
                        },
                        style = MaterialTheme.typography.titleSmall
                    )
                    val counts = progress?.let {
                        buildString {
                            if (it.newFiles > 0) append("${it.newFiles} nuevos")
                            if (it.indexed > 0) append(if (isNotEmpty()) " · " else "").append("${it.indexed} guardados")
                        }
                    }
                    Text(
                        counts?.takeIf { it.isNotBlank() } ?: "La lista se irá actualizando sola",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (onCancel != null && progress?.cancelRequested != true) {
                    TextButton(onClick = onCancel) { Text("Cancelar") }
                }
            }
            val filters = progress?.filters.orEmpty()
            if (filters.isEmpty()) {
                LinearProgressIndicator(Modifier.fillMaxWidth().padding(top = 10.dp))
            } else {
                filters.forEach { FilterLine(it) }
            }
        }
    }
}

@Composable
private fun FilterLine(f: RefreshFilterProgressDto) {
    val fraction = when {
        f.done -> 1f
        f.total != null && f.total > 0 -> (f.fetched.toFloat() / f.total).coerceIn(0f, 1f)
        else -> null
    }
    val animated by animateFloatAsState(fraction ?: 0f, label = "filter")
    Row(Modifier.fillMaxWidth().padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(typeLabel(f.type), style = MaterialTheme.typography.labelMedium, modifier = Modifier.width(92.dp))
        when {
            f.pending -> Text(
                "En espera",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f)
            )
            fraction == null -> LinearProgressIndicator(Modifier.weight(1f))
            else -> LinearProgressIndicator(
                progress = { animated },
                color = if (f.done) TfmTheme.colors.success else MaterialTheme.colorScheme.primary,
                modifier = Modifier.weight(1f)
            )
        }
        when {
            f.done -> Icon(
                Icons.Outlined.CheckCircle, "Hecho",
                tint = TfmTheme.colors.success,
                modifier = Modifier.padding(start = 8.dp).size(16.dp)
            )
            f.waitUntil != null -> Icon(
                Icons.Outlined.HourglassTop, "Telegram pide esperar",
                tint = TfmTheme.colors.warning,
                modifier = Modifier.padding(start = 8.dp).size(16.dp)
            )
            else -> Text(
                if (f.total != null) "${f.fetched}/${f.total}" else "${f.fetched}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 8.dp)
            )
        }
    }
}
