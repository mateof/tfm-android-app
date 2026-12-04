package com.mateof.tfm.ui.screens.library

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Movie
import androidx.compose.material.icons.outlined.Tv
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.navigation.NavHostController
import com.mateof.tfm.core.userMessage
import com.mateof.tfm.data.model.IdentifyItemRequest
import com.mateof.tfm.data.model.LibraryFileDto
import com.mateof.tfm.data.model.LibraryFileStatus
import com.mateof.tfm.data.model.LibraryKind
import com.mateof.tfm.data.model.MatchFileRequest
import com.mateof.tfm.data.model.ProviderCandidateDto
import com.mateof.tfm.data.repo.LibraryRepository
import com.mateof.tfm.ui.components.AuroraBackground
import com.mateof.tfm.ui.components.EmptyState
import com.mateof.tfm.ui.components.ErrorState
import com.mateof.tfm.ui.components.RemoteImage
import com.mateof.tfm.ui.components.ScreenHeader
import com.mateof.tfm.ui.components.SkeletonList
import com.mateof.tfm.ui.screens.channels.rememberMediaUrls
import com.mateof.tfm.ui.theme.TfmTheme
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.Locale
import javax.inject.Inject

/** What is being identified: one file, or a whole item (all its files move to the new title). */
data class IdentifyTarget(
    val channelId: Long? = null,
    val fileId: String? = null,
    val itemId: String? = null,
    val kind: String = LibraryKind.MOVIE,
    val query: String = "",
    val season: Int? = null,
    val episode: Int? = null,
    val label: String = ""
) {
    val isFile: Boolean get() = channelId != null && fileId != null

    companion object {
        fun of(f: LibraryFileDto) = IdentifyTarget(
            channelId = f.channelId,
            fileId = f.fileId,
            kind = f.kind ?: if (f.parsed.isSeries) LibraryKind.SERIES else LibraryKind.MOVIE,
            query = f.parsed.title.ifBlank { f.fileName.substringBeforeLast('.') },
            season = f.season ?: f.parsed.season,
            episode = f.episode ?: f.parsed.episode,
            label = f.fileName
        )
    }
}

data class ReviewUiState(
    val status: String = LibraryFileStatus.REVIEW,
    val loading: Boolean = true,
    val refreshing: Boolean = false,
    val error: String? = null,
    val files: List<LibraryFileDto> = emptyList(),
    val snackbar: String? = null
)

@HiltViewModel
class LibraryReviewViewModel @Inject constructor(private val repo: LibraryRepository) : ViewModel() {
    private val _state = MutableStateFlow(ReviewUiState())
    val state = _state.asStateFlow()

    init { load() }

    fun setStatus(status: String) {
        _state.update { it.copy(status = status, files = emptyList()) }
        load()
    }

    fun load(refresh: Boolean = false) {
        _state.update { it.copy(loading = !refresh, refreshing = refresh, error = null) }
        viewModelScope.launch {
            runCatching { repo.files(_state.value.status) }
                .onSuccess { list -> _state.update { it.copy(loading = false, refreshing = false, files = list) } }
                .onFailure { e -> _state.update { it.copy(loading = false, refreshing = false, error = LibraryErrors.unavailableMessage(e) ?: e.userMessage()) } }
        }
    }

    fun done(message: String) {
        _state.update { it.copy(snackbar = message) }
        load(refresh = true)
    }

    fun snackbarShown() = _state.update { it.copy(snackbar = null) }
}

private typealias LibraryErrors = com.mateof.tfm.data.repo.LibraryErrors

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LibraryReviewScreen(navController: NavHostController, vm: LibraryReviewViewModel = hiltViewModel()) {
    val state by vm.state.collectAsStateWithLifecycle()
    val urls = rememberMediaUrls()
    val snackbar = remember { SnackbarHostState() }
    var identify by remember { mutableStateOf<IdentifyTarget?>(null) }

    LaunchedEffect(state.snackbar) { state.snackbar?.let { snackbar.showSnackbar(it); vm.snackbarShown() } }

    Scaffold(
        containerColor = Color.Transparent,
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            ScreenHeader("Revisar biblioteca", subtitle = "Ficheros que no se reconocieron con seguridad", onBack = { navController.popBackStack() })
        }
    ) { padding ->
        AuroraBackground(Modifier.fillMaxSize().padding(padding)) {
            Column(Modifier.fillMaxSize()) {
                Row(Modifier.padding(horizontal = 16.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(LibraryFileStatus.REVIEW to "Por revisar", LibraryFileStatus.UNMATCHED to "Sin identificar", LibraryFileStatus.IGNORED to "Ignorados").forEach { (v, l) ->
                        FilterChip(selected = state.status == v, onClick = { vm.setStatus(v) }, label = { Text(l) })
                    }
                }
                when {
                    state.loading -> SkeletonList(leadingSize = 56.dp)
                    state.error != null -> ErrorState(state.error!!, onRetry = { vm.load() })
                    else -> PullToRefreshBox(isRefreshing = state.refreshing, onRefresh = { vm.load(refresh = true) }, modifier = Modifier.fillMaxSize()) {
                        if (state.files.isEmpty()) EmptyState("Nada que revisar aquí.")
                        else LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp)) {
                            items(state.files, key = { "${it.channelId}:${it.fileId}" }) { f ->
                                Row(
                                    Modifier
                                        .fillMaxWidth()
                                        .animateItem()
                                        .clickable { identify = IdentifyTarget.of(f) }
                                        .padding(horizontal = 16.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    RemoteImage(
                                        url = urls.absolute(f.item?.posterUrl) ?: urls.thumbnail(f.file),
                                        fallbackIcon = if (f.kind == LibraryKind.SERIES || f.parsed.isSeries) Icons.Outlined.Tv else Icons.Outlined.Movie,
                                        tint = TfmTheme.colors.video,
                                        modifier = Modifier.width(48.dp).aspectRatio(2f / 3f)
                                    )
                                    Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                                        Text(f.fileName, style = MaterialTheme.typography.bodyLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                        Text(
                                            listOfNotNull(
                                                f.item?.title?.let { "Parece: $it" } ?: f.parsed.title.takeIf { it.isNotBlank() }?.let { "Leído: $it" },
                                                f.parsed.year?.toString(),
                                                f.episode?.let { "T${f.season ?: 1} E$it" },
                                                if (f.confidence > 0) String.format(Locale.ROOT, "%.0f%%", f.confidence * 100) else null
                                            ).joinToString(" · "),
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 2
                                        )
                                    }
                                    TextButton(onClick = { identify = IdentifyTarget.of(f) }) { Text("Identificar") }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    identify?.let { t ->
        IdentifySheet(target = t, onDismiss = { identify = null }, onDone = { msg -> identify = null; vm.done(msg) })
    }
}

// ---------------------------------------------------------------- identify

data class IdentifyUiState(
    val query: String = "",
    val kind: String = LibraryKind.MOVIE,
    val season: String = "",
    val episode: String = "",
    val searching: Boolean = false,
    val searched: Boolean = false,
    val results: List<ProviderCandidateDto> = emptyList(),
    val busy: Boolean = false,
    val error: String? = null
)

@HiltViewModel
class IdentifyViewModel @Inject constructor(private val repo: LibraryRepository) : ViewModel() {
    private val _state = MutableStateFlow(IdentifyUiState())
    val state = _state.asStateFlow()
    private val _done = MutableSharedFlow<String>(extraBufferCapacity = 1)
    val done = _done.asSharedFlow()
    private var target = IdentifyTarget()
    private var job: Job? = null
    private var startedFor: IdentifyTarget? = null

    fun start(t: IdentifyTarget) {
        if (startedFor == t) return
        startedFor = t
        target = t
        _state.value = IdentifyUiState(query = t.query, kind = t.kind, season = t.season?.toString() ?: "1", episode = t.episode?.toString().orEmpty())
        search()
    }

    fun setQuery(v: String) { _state.update { it.copy(query = v) }; search(debounce = true) }
    fun setKind(k: String) { _state.update { it.copy(kind = k) }; search() }
    fun setSeason(v: String) = _state.update { it.copy(season = v.filter(Char::isDigit)) }
    fun setEpisode(v: String) = _state.update { it.copy(episode = v.filter(Char::isDigit)) }

    fun search(debounce: Boolean = false) {
        job?.cancel()
        val q = _state.value.query.trim()
        if (q.isBlank()) return
        job = viewModelScope.launch {
            if (debounce) delay(600)
            _state.update { it.copy(searching = true, error = null) }
            runCatching { repo.searchProviders(q, _state.value.kind) }
                .onSuccess { r -> _state.update { it.copy(searching = false, searched = true, results = r) } }
                .onFailure { e -> _state.update { it.copy(searching = false, searched = true, error = e.userMessage()) } }
        }
    }

    fun choose(c: ProviderCandidateDto) {
        val s = _state.value
        val season = s.season.toIntOrNull()
        val episode = s.episode.toIntOrNull()
        val series = s.kind == LibraryKind.SERIES
        if (target.isFile && series && (season == null || episode == null)) {
            _state.update { it.copy(error = "Indica temporada y episodio para asignar un fichero de serie") }
            return
        }
        _state.update { it.copy(busy = true, error = null) }
        viewModelScope.launch {
            runCatching {
                if (target.isFile) repo.matchFile(
                    target.channelId!!, target.fileId!!,
                    MatchFileRequest(c.provider, c.providerId, s.kind, if (series) season else null, if (series) episode else null)
                ) else repo.identifyItem(target.itemId!!, IdentifyItemRequest(c.provider, c.providerId, s.kind))
            }.onSuccess { _done.tryEmit("Identificado como «${c.title}»") }
                .onFailure { e -> _state.update { it.copy(busy = false, error = e.userMessage()) } }
        }
    }

    fun ignore() {
        if (!target.isFile) return
        _state.update { it.copy(busy = true) }
        viewModelScope.launch {
            runCatching { repo.ignoreFile(target.channelId!!, target.fileId!!) }
                .onSuccess { _done.tryEmit("Fichero fuera de la biblioteca") }
                .onFailure { e -> _state.update { it.copy(busy = false, error = e.userMessage()) } }
        }
    }
}

/** Search TMDB/OMDb through the server and assign the result to a file or an item. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun IdentifySheet(target: IdentifyTarget, onDismiss: () -> Unit, onDone: (String) -> Unit, vm: IdentifyViewModel = hiltViewModel(key = "identify:${target.channelId}:${target.fileId}:${target.itemId}")) {
    val state by vm.state.collectAsStateWithLifecycle()
    val urls = rememberMediaUrls()
    LaunchedEffect(target) { vm.start(target) }
    LaunchedEffect(Unit) { vm.done.collect { onDone(it) } }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.padding(horizontal = 20.dp)) {
            Text("Identificar", style = MaterialTheme.typography.titleLarge)
            if (target.label.isNotBlank()) {
                Text(target.label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2)
            }
            OutlinedTextField(
                value = state.query,
                onValueChange = vm::setQuery,
                label = { Text("Título o id de IMDb (tt…)") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().padding(top = 12.dp)
            )
            Row(Modifier.padding(vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                FilterChip(selected = state.kind == LibraryKind.MOVIE, onClick = { vm.setKind(LibraryKind.MOVIE) }, label = { Text("Película") })
                FilterChip(selected = state.kind == LibraryKind.SERIES, onClick = { vm.setKind(LibraryKind.SERIES) }, label = { Text("Serie") })
                if (target.isFile && state.kind == LibraryKind.SERIES) {
                    OutlinedTextField(state.season, vm::setSeason, label = { Text("T") }, singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.width(64.dp))
                    OutlinedTextField(state.episode, vm::setEpisode, label = { Text("E") }, singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.width(64.dp))
                }
            }
            state.error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
            if (state.searching || state.busy) CircularProgressIndicator(Modifier.padding(16.dp).size(28.dp).align(Alignment.CenterHorizontally))
            LazyColumn(Modifier.fillMaxWidth().heightIn(max = 420.dp)) {
                if (state.searched && state.results.isEmpty() && !state.searching) item {
                    Text("Sin resultados en los proveedores", color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(vertical = 12.dp))
                }
                items(state.results, key = { "${it.provider}:${it.providerId}" }) { c ->
                    Row(
                        Modifier.fillMaxWidth().clickable(enabled = !state.busy) { vm.choose(c) }.padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RemoteImage(
                            url = urls.absolute(c.posterUrl),
                            fallbackIcon = if (c.kind == LibraryKind.SERIES) Icons.Outlined.Tv else Icons.Outlined.Movie,
                            tint = TfmTheme.colors.video,
                            modifier = Modifier.width(46.dp).aspectRatio(2f / 3f)
                        )
                        Column(Modifier.weight(1f).padding(start = 12.dp)) {
                            Text(c.title + (c.year?.let { " ($it)" } ?: ""), style = MaterialTheme.typography.titleSmall)
                            Text(
                                c.overview?.take(140) ?: c.provider.uppercase(),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
            if (target.isFile) {
                TextButton(onClick = vm::ignore, enabled = !state.busy) {
                    Icon(Icons.Outlined.VisibilityOff, null, Modifier.size(18.dp))
                    Text("No es una película ni una serie: ignorar", Modifier.padding(start = 6.dp))
                }
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}
