package com.mateof.tfm.ui.screens.chat

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Chat
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.mateof.tfm.data.model.ChatTopicDto
import com.mateof.tfm.ui.components.IconTile
import java.time.Duration
import java.time.Instant
import java.time.LocalDateTime
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Labels of the topic list, kept apart from Compose so they can be tested. */
object TopicLabels {
    /** The "General" topic, which Telegram always numbers 1. */
    const val GENERAL_ID = 1

    /** What goes in the topic's circle: `#` for "General", else its first letter. */
    fun initial(topic: ChatTopicDto): String {
        if (topic.id == GENERAL_ID) return "#"
        val title = topic.title.trim()
        if (title.isEmpty()) return "?"
        return String(Character.toChars(title.codePointAt(0))).uppercase(Locale.ROOT)
    }

    /** `#rrggbb` as an opaque ARGB value, or null when it is not one. */
    fun color(hex: String?): Long? {
        val digits = hex?.trim()?.removePrefix("#") ?: return null
        if (digits.length != 6) return null
        return digits.toLongOrNull(16)?.let { 0xFF000000L or it }
    }

    /** How long ago [iso] was, in Spanish: "ahora", "hace 5 min", "ayer", "3 de marzo"... */
    fun ago(iso: String?, now: Instant = Instant.now(), zone: ZoneId = ZoneId.systemDefault()): String {
        val then = iso?.let(::parseInstant) ?: return ""
        val elapsed = Duration.between(then, now)
        val day = then.atZone(zone).toLocalDate()
        val today = now.atZone(zone).toLocalDate()
        return when {
            elapsed.toMinutes() < 1 -> "ahora"
            elapsed.toMinutes() < 60 -> "hace ${elapsed.toMinutes()} min"
            day == today -> "hace ${elapsed.toHours()} h"
            day == today.minusDays(1) -> "ayer"
            day.isAfter(today.minusDays(7)) -> "hace ${Duration.between(day.atStartOfDay(), today.atStartOfDay()).toDays()} días"
            day.year == today.year -> day.format(DateTimeFormatter.ofPattern("d 'de' MMMM", Locale("es")))
            else -> day.format(DateTimeFormatter.ofPattern("d 'de' MMMM 'de' yyyy", Locale("es")))
        }
    }

    // The server's dates are UTC; one without an offset is taken as UTC too.
    private fun parseInstant(iso: String): Instant? =
        runCatching { OffsetDateTime.parse(iso).toInstant() }.getOrNull()
            ?: runCatching { LocalDateTime.parse(iso).toInstant(ZoneOffset.UTC) }.getOrNull()
}

/** The topics of a group, then an entry for all of its messages together. */
@Composable
internal fun TopicList(
    topics: List<ChatTopicDto>,
    onTopic: (ChatTopicDto) -> Unit,
    onWholeGroup: () -> Unit
) {
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(vertical = 8.dp)) {
        items(topics, key = { it.id }) { t -> TopicRow(t, onClick = { onTopic(t) }) }
        item(key = "all") {
            HorizontalDivider(Modifier.padding(horizontal = 16.dp, vertical = 4.dp))
            Row(
                Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onWholeGroup)
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconTile(Icons.AutoMirrored.Outlined.Chat, MaterialTheme.colorScheme.primary, shape = CircleShape)
                Column(Modifier.padding(start = 14.dp)) {
                    Text("Todos los mensajes del grupo", style = MaterialTheme.typography.titleSmall)
                    Text(
                        "Los de todos los temas juntos",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

@Composable
private fun TopicRow(topic: ChatTopicDto, onClick: () -> Unit) {
    val tint = TopicLabels.color(topic.color)?.let { Color(it) } ?: MaterialTheme.colorScheme.primary
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            Modifier.size(44.dp).clip(CircleShape).background(tint),
            contentAlignment = Alignment.Center
        ) {
            Text(TopicLabels.initial(topic), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = Color.White)
        }
        Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    topic.title.ifBlank { "Tema ${topic.id}" },
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                if (topic.isPinned) {
                    Spacer(Modifier.width(6.dp))
                    Icon(Icons.Filled.PushPin, "Fijado", tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(14.dp))
                }
                if (topic.isClosed) {
                    Spacer(Modifier.width(6.dp))
                    Icon(Icons.Outlined.Lock, "Cerrado", tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(14.dp))
                }
            }
        }
        Text(
            TopicLabels.ago(topic.lastMessageDate),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}
