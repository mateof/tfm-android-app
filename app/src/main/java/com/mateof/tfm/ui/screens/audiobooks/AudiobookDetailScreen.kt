package com.mateof.tfm.ui.screens.audiobooks

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.outlined.AutoStories
import androidx.compose.material.icons.outlined.Bookmark
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Replay
import androidx.compose.material.icons.outlined.RemoveDone
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.navigation.NavHostController
import com.mateof.tfm.core.Format
import com.mateof.tfm.core.userMessage
import com.mateof.tfm.data.model.AudiobookBookmarkDto
import com.mateof.tfm.data.model.AudiobookDetailDto
import com.mateof.tfm.data.repo.AudiobookRepository
import com.mateof.tfm.playback.AudiobookSession
import com.mateof.tfm.playback.BookChapters
import com.mateof.tfm.playback.BookProgressRules
import com.mateof.tfm.playback.ChapterSpan
import com.mateof.tfm.ui.components.AuroraBackground
import com.mateof.tfm.ui.components.ConfirmDialog
import com.mateof.tfm.ui.components.ErrorState
import com.mateof.tfm.ui.components.LoadingBox
import com.mateof.tfm.ui.components.ProgressLine
import com.mateof.tfm.ui.components.RemoteImage
import com.mateof.tfm.ui.components.ScreenHeader
import com.mateof.tfm.ui.components.SectionTitle
import com.mateof.tfm.ui.nav.Routes
import com.mateof.tfm.ui.screens.channels.rememberMediaUrls
import com.mateof.tfm.ui.theme.TfmTheme
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class AudiobookDetailUiState(
    val loading: Boolean = true,
    val error: String? = null,
    val book: AudiobookDetailDto? = null,
    val busy: Boolean = false
)

@HiltViewModel
class AudiobookDetailViewModel @Inject constructor(
    savedState: SavedStateHandle,
    private val repo: AudiobookRepository,
    private val session: AudiobookSession
) : ViewModel() {

    private val bookId: String = savedState.get<String>("id") ?: ""

    private val _state = MutableStateFlow(AudiobookDetailUiState())
    val state = _state.asStateFlow()

    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val messages = _messages.asSharedFlow()

    /** Emits when playback started, so the screen opens the player. */
    private val _opened = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    val opened = _opened.asSharedFlow()

    val playback = session.state

    fun load() {
        _state.update { it.copy(loading = it.book == null, error = null) }
        viewModelScope.launch {
            runCatching { repo.get(bookId) }
                .onSuccess { b -> _state.update { it.copy(loading = false, book = b) } }
                .onFailure { e -> _state.update { it.copy(loading = false, error = e.userMessage()) } }
        }
    }

    fun resumePosition(book: AudiobookDetailDto): Long =
        if (session.isCurrent(book.id)) session.currentPosition() else session.resumePosition(book)

    fun play(fromMs: Long? = null) {
        val book = _state.value.book ?: return
        // The book is already playing: just jump (or go to the player).
        if (session.isCurrent(book.id)) {
            if (fromMs != null) session.seekTo(fromMs)
            if (!session.state.value.isPlaying) session.togglePlayPause()
            _opened.tryEmit(Unit)
            return
        }
        viewModelScope.launch {
            if (session.start(book, fromMs ?: session.resumePosition(book))) _opened.tryEmit(Unit)
            else _messages.tryEmit("No se pudo iniciar el reproductor")
        }
    }

    fun toggleFinished() {
        val book = _state.value.book ?: return
        val finished = book.progress?.finished != true
        act {
            val p = repo.setFinished(book.id, finished)
            _state.update { s -> s.copy(book = s.book?.copy(progress = p)) }
            _messages.tryEmit(if (finished) "Marcado como terminado" else "Marcado como no terminado")
        }
    }

    fun updateBookmark(b: AudiobookBookmarkDto, note: String) = act {
        val updated = repo.updateBookmark(bookId, b.id, note)
        changeBookmarks { list -> list.map { if (it.id == b.id) updated else it } }
    }

    fun deleteBookmark(b: AudiobookBookmarkDto) = act {
        repo.deleteBookmark(bookId, b.id)
        changeBookmarks { list -> list.filterNot { it.id == b.id } }
    }

    private fun changeBookmarks(change: (List<AudiobookBookmarkDto>) -> List<AudiobookBookmarkDto>) {
        _state.update { s -> s.copy(book = s.book?.let { it.copy(bookmarks = change(it.bookmarks)) }) }
        session.replaceBookmarks(bookId, change)
    }

    private fun act(block: suspend () -> Unit) {
        _state.update { it.copy(busy = true) }
        viewModelScope.launch {
            runCatching { block() }.onFailure { _messages.tryEmit(it.userMessage()) }
            _state.update { it.copy(busy = false) }
        }
    }
}

@Composable
fun AudiobookDetailScreen(navController: NavHostController, vm: AudiobookDetailViewModel = hiltViewModel()) {
    val state by vm.state.collectAsStateWithLifecycle()
    val playback by vm.playback.collectAsStateWithLifecycle()
    val urls = rememberMediaUrls()
    val snackbar = remember { SnackbarHostState() }
    var editing by remember { mutableStateOf<AudiobookBookmarkDto?>(null) }
    var deleting by remember { mutableStateOf<AudiobookBookmarkDto?>(null) }
    var descriptionExpanded by rememberSaveable { mutableStateOf(false) }

    // Reload on every visit: the player may have moved the progress.
    LaunchedEffect(Unit) { vm.load() }
    LaunchedEffect(Unit) { vm.messages.collect { snackbar.showSnackbar(it) } }
    LaunchedEffect(Unit) { vm.opened.collect { navController.navigate(Routes.AUDIOBOOK_PLAYER) } }

    AuroraBackground(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            ScreenHeader(title = state.book?.title ?: "Audiolibro", onBack = { navController.popBackStack() })
            val book = state.book
            when {
                state.loading -> LoadingBox()
                state.error != null && book == null -> ErrorState(state.error!!, onRetry = vm::load)
                book != null -> {
                    val isCurrent = playback.book?.id == book.id
                    val chapters = remember(book.id, book.chapters) { book.chapters.map { ChapterSpan(it.startMs, it.endMs) } }
                    val resumeAt = if (isCurrent) playback.positionMs else vm.resumePosition(book)
                    val currentChapter = BookChapters.indexAt(chapters, resumeAt)
                    LazyColumn(Modifier.fillMaxSize()) {
                        item(key = "head") {
                            Header(book, urls.absolute(book.coverUrl), resumeAt)
                        }
                        item(key = "actions") {
                            Column(Modifier.padding(horizontal = 20.dp, vertical = 8.dp)) {
                                val started = resumeAt > 0
                                Button(
                                    onClick = { vm.play() },
                                    enabled = book.tracks.isNotEmpty(),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Icon(Icons.Filled.PlayArrow, null)
                                    Spacer(Modifier.width(6.dp))
                                    Text(
                                        when {
                                            isCurrent && playback.isPlaying -> "Abrir el reproductor"
                                            started -> "Continuar · ${Format.duration(resumeAt)}"
                                            else -> "Reproducir"
                                        }
                                    )
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 8.dp)) {
                                    if (started) OutlinedButton(
                                        onClick = { vm.play(0) },
                                        enabled = book.tracks.isNotEmpty(),
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Icon(Icons.Outlined.Replay, null, Modifier.size(18.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text("Empezar desde el principio", maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    }
                                    val finished = book.progress?.finished == true
                                    OutlinedButton(onClick = vm::toggleFinished, enabled = !state.busy, modifier = Modifier.weight(1f)) {
                                        Icon(if (finished) Icons.Outlined.RemoveDone else Icons.Outlined.CheckCircle, null, Modifier.size(18.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text(
                                            if (finished) "Marcar como no terminado" else "Marcar como terminado",
                                            maxLines = 1, overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                                if (book.tracks.isEmpty()) Text(
                                    "El servidor no ha devuelto pistas para este libro.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.error,
                                    modifier = Modifier.padding(top = 6.dp)
                                )
                            }
                        }
                        book.description?.takeIf { it.isNotBlank() }?.let { d ->
                            item(key = "description") {
                                Text(
                                    d.trim(),
                                    style = MaterialTheme.typography.bodyMedium,
                                    maxLines = if (descriptionExpanded) Int.MAX_VALUE else 6,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier
                                        .clickable { descriptionExpanded = !descriptionExpanded }
                                        .padding(horizontal = 20.dp, vertical = 8.dp)
                                )
                            }
                        }
                        if (book.bookmarks.isNotEmpty()) {
                            item(key = "bookmarksTitle") { SectionTitle("Marcadores") }
                            items(book.bookmarks.sortedBy { it.positionMs }, key = { "b:" + it.id }) { b ->
                                BookmarkRow(
                                    bookmark = b,
                                    chapterTitle = book.chapters.getOrNull(BookChapters.indexAt(chapters, b.positionMs))?.title,
                                    onPlay = { vm.play(b.positionMs) },
                                    onEdit = { editing = b },
                                    onDelete = { deleting = b }
                                )
                            }
                        }
                        if (book.chapters.isNotEmpty()) {
                            item(key = "chaptersTitle") { SectionTitle("Capítulos · ${book.chapters.size}") }
                            items(book.chapters, key = { "ch:" + it.index + ":" + it.startMs }) { ch ->
                                val i = book.chapters.indexOf(ch)
                                ChapterRow(
                                    number = i + 1,
                                    title = ch.title.ifBlank { "Capítulo ${i + 1}" },
                                    startMs = ch.startMs,
                                    lengthMs = (ch.endMs - ch.startMs).coerceAtLeast(0),
                                    current = i == currentChapter && resumeAt > 0,
                                    onClick = { vm.play(ch.startMs) }
                                )
                            }
                        }
                        item(key = "bottom") { Spacer(Modifier.height(24.dp)) }
                    }
                }
            }
        }
        SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter))
    }

    editing?.let { b ->
        BookmarkNoteDialog(
            title = "Editar marcador",
            initial = b.note.orEmpty(),
            onConfirm = { vm.updateBookmark(b, it) },
            onDismiss = { editing = null }
        )
    }
    deleting?.let { b ->
        ConfirmDialog(
            title = "Borrar marcador",
            text = "¿Borrar el marcador en ${Format.duration(b.positionMs)}?",
            confirmLabel = "Borrar",
            destructive = true,
            onConfirm = { vm.deleteBookmark(b) },
            onDismiss = { deleting = null }
        )
    }
}

@Composable
private fun Header(book: AudiobookDetailDto, coverUrl: String?, positionMs: Long) {
    Row(Modifier.padding(horizontal = 20.dp, vertical = 8.dp)) {
        RemoteImage(
            url = coverUrl,
            fallbackIcon = Icons.Outlined.AutoStories,
            tint = TfmTheme.colors.audio,
            shape = MaterialTheme.shapes.medium,
            modifier = Modifier.width(140.dp).aspectRatio(1f)
        )
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            Text(book.title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
            book.subtitle?.takeIf { it.isNotBlank() }?.let {
                Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (book.authors.isNotEmpty()) Text(
                book.authors.joinToString(", "),
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.padding(top = 4.dp)
            )
            if (book.narrators.isNotEmpty()) Text(
                "Narrado por ${book.narrators.joinToString(", ")}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            book.series.forEach { s ->
                Text(
                    if (s.sequence.isNullOrBlank()) s.name else "${s.name} · Libro ${s.sequence}",
                    style = MaterialTheme.typography.bodySmall,
                    color = TfmTheme.colors.audio
                )
            }
            Text(
                listOfNotNull(
                    book.totalMs.takeIf { it > 0 }?.let { Format.duration(it) },
                    book.year?.toString(),
                    book.chapters.size.takeIf { it > 0 }?.let { "$it capítulos" }
                ).joinToString(" · "),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 6.dp)
            )
            val total = book.totalMs
            val finished = book.progress?.finished == true
            if (finished) {
                Text("Terminado", style = MaterialTheme.typography.labelMedium, color = TfmTheme.colors.success, modifier = Modifier.padding(top = 6.dp))
            } else if (positionMs > 0 && total > 0) {
                ProgressLine(BookProgressRules.fraction(positionMs, total), Modifier.padding(top = 8.dp), height = 4.dp)
                Text(
                    "Quedan ${Format.duration(total - positionMs)}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 4.dp)
                )
            }
        }
    }
}

@Composable
private fun ChapterRow(number: Int, title: String, startMs: Long, lengthMs: Long, current: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 20.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            number.toString(),
            style = MaterialTheme.typography.labelMedium,
            color = if (current) TfmTheme.colors.audio else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.width(32.dp)
        )
        Column(Modifier.weight(1f)) {
            Text(
                title,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = if (current) FontWeight.SemiBold else null,
                color = if (current) TfmTheme.colors.audio else MaterialTheme.colorScheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                Format.duration(startMs),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        if (lengthMs > 0) Text(
            Format.duration(lengthMs),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
    HorizontalDivider(Modifier.padding(start = 52.dp), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.3f))
}

@Composable
fun BookmarkRow(
    bookmark: AudiobookBookmarkDto,
    chapterTitle: String?,
    onPlay: () -> Unit,
    onEdit: (() -> Unit)? = null,
    onDelete: (() -> Unit)? = null
) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onPlay).padding(start = 20.dp, end = 8.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(Icons.Outlined.Bookmark, null, tint = TfmTheme.colors.audio, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                bookmark.note?.takeIf { it.isNotBlank() } ?: Format.duration(bookmark.positionMs),
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                listOfNotNull(
                    Format.duration(bookmark.positionMs).takeIf { !bookmark.note.isNullOrBlank() },
                    chapterTitle?.takeIf { it.isNotBlank() }
                ).joinToString(" · "),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        onEdit?.let { IconButton(onClick = it) { Icon(Icons.Outlined.Edit, "Editar nota") } }
        onDelete?.let { IconButton(onClick = it) { Icon(Icons.Outlined.Delete, "Borrar marcador") } }
    }
}

/** Note of a bookmark; empty is allowed. */
@Composable
fun BookmarkNoteDialog(title: String, initial: String = "", onConfirm: (String) -> Unit, onDismiss: () -> Unit) {
    var value by rememberSaveable { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(
                value = value,
                onValueChange = { value = it },
                label = { Text("Nota (opcional)") },
                modifier = Modifier.fillMaxWidth()
            )
        },
        confirmButton = { TextButton(onClick = { onConfirm(value.trim()); onDismiss() }) { Text("Guardar") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } }
    )
}
