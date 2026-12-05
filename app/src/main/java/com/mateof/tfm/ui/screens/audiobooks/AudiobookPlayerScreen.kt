package com.mateof.tfm.ui.screens.audiobooks

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.List
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.outlined.AutoStories
import androidx.compose.material.icons.outlined.Bedtime
import androidx.compose.material.icons.outlined.BookmarkAdd
import androidx.compose.material.icons.outlined.Bookmarks
import androidx.compose.material.icons.outlined.Forward30
import androidx.compose.material.icons.outlined.Replay
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material3.AssistChip
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import com.mateof.tfm.core.Format
import com.mateof.tfm.core.userMessage
import com.mateof.tfm.playback.AudiobookSession
import com.mateof.tfm.playback.BookChapters
import com.mateof.tfm.playback.BookProgressRules
import com.mateof.tfm.playback.ChapterSpan
import com.mateof.tfm.playback.PlayerConnection
import com.mateof.tfm.ui.components.AuroraBackground
import com.mateof.tfm.ui.components.EmptyState
import com.mateof.tfm.ui.components.RemoteImage
import com.mateof.tfm.ui.components.ScreenHeader
import com.mateof.tfm.ui.screens.channels.rememberMediaUrls
import com.mateof.tfm.ui.theme.TfmTheme
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.launch
import java.util.Locale
import javax.inject.Inject

@HiltViewModel
class AudiobookPlayerViewModel @Inject constructor(
    val session: AudiobookSession,
    connection: PlayerConnection
) : ViewModel() {
    val state = session.state
    val sleepAt = connection.sleepAt
}

private val SPEED_PRESETS = listOf(0.75f, 1f, 1.25f, 1.5f, 1.75f, 2f, 2.5f, 3f)
private val SLEEP_MINUTES = listOf(5, 10, 15, 30, 45, 60, 90)

private fun speedLabel(s: Float) = String.format(Locale.ROOT, "%.2f", s).trimEnd('0').trimEnd('.') + "×"

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun AudiobookPlayerScreen(navController: NavHostController, vm: AudiobookPlayerViewModel = hiltViewModel()) {
    val state by vm.state.collectAsStateWithLifecycle()
    val sleepAt by vm.sleepAt.collectAsStateWithLifecycle()
    val urls = rememberMediaUrls()
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    var sheet by remember { mutableStateOf<String?>(null) }
    var addingBookmark by remember { mutableStateOf(false) }
    var dragging by remember { mutableStateOf(false) }
    var dragValue by remember { mutableFloatStateOf(0f) }
    val session = vm.session

    val book = state.book
    AuroraBackground(Modifier.fillMaxSize()) {
        if (book == null) {
            Column(Modifier.fillMaxSize()) {
                ScreenHeader(title = "Audiolibro", onBack = { navController.popBackStack() })
                EmptyState("No hay ningún audiolibro sonando")
            }
            return@AuroraBackground
        }
        val chapters = remember(book.id, book.chapters) { book.chapters.map { ChapterSpan(it.startMs, it.endMs) } }
        val total = book.totalMs
        val chapter = book.chapters.getOrNull(state.chapterIndex)
        // The seek bar covers the current chapter when there is one, else the whole book.
        val barStart = chapter?.startMs ?: 0L
        val barEnd = chapter?.endMs?.takeIf { it > barStart } ?: total
        val barLength = (barEnd - barStart).coerceAtLeast(1)
        val inBar = (state.positionMs - barStart).coerceIn(0, barLength)

        Column(
            Modifier.fillMaxSize().navigationBarsPadding().verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            ScreenHeader(title = "", onBack = { navController.popBackStack() }) {
                IconButton(onClick = { sheet = "chapters" }, enabled = book.chapters.isNotEmpty()) {
                    Icon(Icons.AutoMirrored.Outlined.List, "Capítulos")
                }
                IconButton(onClick = { sheet = "bookmarks" }) { Icon(Icons.Outlined.Bookmarks, "Marcadores") }
            }
            RemoteImage(
                url = urls.absolute(book.coverUrl),
                fallbackIcon = Icons.Outlined.AutoStories,
                tint = TfmTheme.colors.audio,
                shape = MaterialTheme.shapes.large,
                modifier = Modifier.padding(horizontal = 40.dp).widthIn(max = 360.dp).fillMaxWidth().aspectRatio(1f)
            )
            Spacer(Modifier.height(18.dp))
            Text(
                book.title,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold,
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = 24.dp)
            )
            Text(
                state.chapterTitle ?: book.authors.joinToString(", "),
                style = MaterialTheme.typography.bodyMedium,
                color = TfmTheme.colors.audio,
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = 24.dp, vertical = 4.dp)
            )

            Slider(
                value = if (dragging) dragValue else inBar.toFloat() / barLength,
                onValueChange = { dragging = true; dragValue = it },
                onValueChangeFinished = {
                    session.seekTo(barStart + (dragValue * barLength).toLong())
                    dragging = false
                },
                modifier = Modifier.padding(horizontal = 20.dp).fillMaxWidth()
            )
            Row(Modifier.fillMaxWidth().padding(horizontal = 24.dp)) {
                val shown = if (dragging) (dragValue * barLength).toLong() else inBar
                Text(Format.duration(shown), style = MaterialTheme.typography.labelSmall)
                Spacer(Modifier.weight(1f))
                Text("-" + Format.duration(barLength - shown), style = MaterialTheme.typography.labelSmall)
            }
            if (total > 0) Text(
                "Libro: ${Format.duration(state.positionMs)} de ${Format.duration(total)} · " +
                    "${(BookProgressRules.fraction(state.positionMs, total) * 100).toInt()} %" +
                    (if (state.speed != 1f) " · quedan ${Format.duration(((total - state.positionMs) / state.speed).toLong())}" else ""),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 4.dp)
            )

            Row(
                Modifier.fillMaxWidth().padding(top = 16.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = session::previousChapter) { Icon(Icons.Filled.SkipPrevious, "Capítulo anterior") }
                IconButton(onClick = { session.skip(-15_000) }) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(Icons.Outlined.Replay, "Retroceder 15 segundos", Modifier.size(34.dp))
                        Text("15", style = MaterialTheme.typography.labelSmall)
                    }
                }
                FilledIconButton(
                    onClick = session::togglePlayPause,
                    modifier = Modifier.size(72.dp),
                    shape = CircleShape,
                    colors = IconButtonDefaults.filledIconButtonColors(containerColor = TfmTheme.colors.audio)
                ) {
                    if (state.buffering && !state.isPlaying) CircularProgressIndicator(Modifier.size(28.dp), strokeWidth = 3.dp)
                    else Icon(
                        if (state.isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                        if (state.isPlaying) "Pausa" else "Reproducir",
                        Modifier.size(38.dp)
                    )
                }
                IconButton(onClick = { session.skip(30_000) }) {
                    Icon(Icons.Outlined.Forward30, "Avanzar 30 segundos", Modifier.size(34.dp))
                }
                IconButton(
                    onClick = session::nextChapter,
                    enabled = BookChapters.nextTarget(chapters, state.positionMs) != null
                ) { Icon(Icons.Filled.SkipNext, "Capítulo siguiente") }
            }

            Row(
                Modifier.fillMaxWidth().padding(top = 16.dp, bottom = 24.dp),
                horizontalArrangement = Arrangement.SpaceEvenly
            ) {
                AssistChip(
                    onClick = { sheet = "speed" },
                    label = { Text(speedLabel(state.speed)) },
                    leadingIcon = { Icon(Icons.Outlined.Speed, null, Modifier.size(18.dp)) }
                )
                AssistChip(
                    onClick = { sheet = "sleep" },
                    label = {
                        Text(
                            when {
                                state.sleepAtChapterEnd -> "Fin del capítulo"
                                sleepAt != null -> "Dormir · ${Format.duration((sleepAt!! - System.currentTimeMillis()).coerceAtLeast(0))}"
                                else -> "Dormir"
                            }
                        )
                    },
                    leadingIcon = { Icon(Icons.Outlined.Bedtime, null, Modifier.size(18.dp)) }
                )
                AssistChip(
                    onClick = { addingBookmark = true },
                    label = { Text("Marcador") },
                    leadingIcon = { Icon(Icons.Outlined.BookmarkAdd, null, Modifier.size(18.dp)) }
                )
            }
        }
        SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter))

        when (sheet) {
            "speed" -> ModalBottomSheet(onDismissRequest = { sheet = null }) {
                Column(Modifier.padding(horizontal = 20.dp).padding(bottom = 24.dp)) {
                    Text("Velocidad · ${speedLabel(state.speed)}", style = MaterialTheme.typography.titleMedium)
                    Slider(
                        value = state.speed,
                        onValueChange = { session.setSpeed((Math.round(it * 20) / 20f)) },
                        valueRange = AudiobookSession.MIN_SPEED..AudiobookSession.MAX_SPEED,
                        steps = 49
                    )
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        SPEED_PRESETS.forEach { s ->
                            FilterChip(selected = state.speed == s, onClick = { session.setSpeed(s) }, label = { Text(speedLabel(s)) })
                        }
                    }
                }
            }
            "sleep" -> ModalBottomSheet(onDismissRequest = { sheet = null }) {
                Column(Modifier.padding(bottom = 24.dp)) {
                    Text("Temporizador", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(horizontal = 20.dp))
                    ListItem(
                        headlineContent = { Text("Al final del capítulo") },
                        modifier = Modifier.clickableRow { session.sleepAtChapterEnd(); sheet = null }
                    )
                    SLEEP_MINUTES.forEach { m ->
                        ListItem(
                            headlineContent = { Text("$m minutos") },
                            modifier = Modifier.clickableRow { session.setSleepMinutes(m); sheet = null }
                        )
                    }
                    if (sleepAt != null || state.sleepAtChapterEnd) ListItem(
                        headlineContent = { Text("Cancelar temporizador", color = MaterialTheme.colorScheme.error) },
                        modifier = Modifier.clickableRow { session.cancelSleep(); sheet = null }
                    )
                }
            }
            "chapters" -> ModalBottomSheet(onDismissRequest = { sheet = null }) {
                val listState = rememberLazyListState(initialFirstVisibleItemIndex = state.chapterIndex.coerceAtLeast(0))
                LazyColumn(state = listState, modifier = Modifier.padding(bottom = 24.dp)) {
                    itemsIndexed(book.chapters) { i, ch ->
                        val current = i == state.chapterIndex
                        ListItem(
                            headlineContent = {
                                Text(
                                    ch.title.ifBlank { "Capítulo ${i + 1}" },
                                    color = if (current) TfmTheme.colors.audio else MaterialTheme.colorScheme.onSurface,
                                    fontWeight = if (current) FontWeight.SemiBold else null
                                )
                            },
                            supportingContent = { Text(Format.duration(ch.startMs)) },
                            trailingContent = { Text(Format.duration((ch.endMs - ch.startMs).coerceAtLeast(0))) },
                            modifier = Modifier.clickableRow { session.seekTo(ch.startMs); sheet = null }
                        )
                    }
                }
            }
            "bookmarks" -> ModalBottomSheet(onDismissRequest = { sheet = null }) {
                LazyColumn(Modifier.padding(bottom = 24.dp)) {
                    item {
                        Row(Modifier.padding(horizontal = 20.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text("Marcadores", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                            TextButton(onClick = { sheet = null; addingBookmark = true }) { Text("Añadir aquí") }
                        }
                    }
                    if (book.bookmarks.isEmpty()) item {
                        Text(
                            "Sin marcadores todavía",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(20.dp)
                        )
                    }
                    items(book.bookmarks, key = { it.id }) { b ->
                        BookmarkRow(
                            bookmark = b,
                            chapterTitle = book.chapters.getOrNull(BookChapters.indexAt(chapters, b.positionMs))?.title,
                            onPlay = { session.seekTo(b.positionMs); sheet = null }
                        )
                    }
                }
            }
        }
    }

    if (addingBookmark) {
        BookmarkNoteDialog(
            title = "Marcador en ${Format.duration(session.currentPosition())}",
            onConfirm = { note ->
                scope.launch {
                    runCatching { session.addBookmark(note) }
                        .onSuccess { snackbar.showSnackbar("Marcador guardado") }
                        .onFailure { snackbar.showSnackbar(it.userMessage()) }
                }
            },
            onDismiss = { addingBookmark = false }
        )
    }
}

private fun Modifier.clickableRow(onClick: () -> Unit): Modifier =
    this.clickable(onClick = onClick)
