package com.mateof.tfm.ui.screens.library

import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.material.icons.outlined.CollectionsBookmark
import androidx.compose.material.icons.outlined.Bookmarks
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.Movie
import androidx.compose.material.icons.outlined.VideoLibrary
import androidx.compose.material.icons.outlined.FactCheck
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Tv
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.navigation.NavHostController
import com.mateof.tfm.core.userMessage
import com.mateof.tfm.data.model.LibraryFileDto
import com.mateof.tfm.data.model.LibraryItemDto
import com.mateof.tfm.data.model.Feature
import com.mateof.tfm.data.model.LibraryKind
import com.mateof.tfm.data.repo.LibraryErrors
import com.mateof.tfm.data.repo.LibraryRepository
import com.mateof.tfm.data.repo.MediaUrls
import com.mateof.tfm.data.repo.ServerCapabilities
import com.mateof.tfm.ui.components.AuroraBackground
import com.mateof.tfm.ui.components.Chiplet
import com.mateof.tfm.ui.components.EmptyState
import com.mateof.tfm.ui.components.ErrorState
import com.mateof.tfm.ui.components.ProgressLine
import com.mateof.tfm.ui.components.RemoteImage
import com.mateof.tfm.ui.components.ScreenHeader
import com.mateof.tfm.ui.components.SectionTitle
import com.mateof.tfm.ui.components.SkeletonCards
import com.mateof.tfm.ui.components.pressScale
import com.mateof.tfm.ui.components.rememberInteraction
import com.mateof.tfm.ui.nav.Routes
import com.mateof.tfm.ui.screens.channels.rememberMediaUrls
import com.mateof.tfm.ui.screens.files.PlayAction
import com.mateof.tfm.ui.theme.TfmTheme
import com.mateof.tfm.util.MediaLauncher
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.Locale
import javax.inject.Inject

data class LibraryUiState(
    val loading: Boolean = true,
    val refreshing: Boolean = false,
    val error: String? = null,
    // Library switched off or missing on the server: a message, not an error.
    val unavailable: String? = null,
    val kind: String = LibraryKind.MOVIE,
    val movies: List<LibraryItemDto> = emptyList(),
    val series: List<LibraryItemDto> = emptyList(),
    /** Documentaries, only on servers with `library.documentaries`. */
    val documentaries: List<LibraryItemDto> = emptyList(),
    /** The server has the documentaries section (`library.documentaries`). */
    val hasDocumentaries: Boolean = false,
    val continueWatching: List<LibraryFileDto> = emptyList(),
    /** "Mi lista" and the user's lists that have titles, with them (`library.lists`). */
    val lists: List<com.mateof.tfm.data.model.LibraryListDto> = emptyList(),
    /** The sagas of the library (`library.sagas`). */
    val sagas: List<com.mateof.tfm.data.model.SagaDto> = emptyList(),
    val search: String = ""
) {
    val visible: List<LibraryItemDto>
        get() {
            val list = itemsOf(kind)
            val q = search.trim()
            return if (q.isEmpty()) list else list.filter { it.title.contains(q, ignoreCase = true) }
        }

    /** The titles of one kind chip; lists and sagas have their own rows. */
    fun itemsOf(kind: String): List<LibraryItemDto> = when (kind) {
        LibraryKind.MOVIE -> movies
        LibraryKind.SERIES -> series
        LibraryKind.DOCUMENTARY -> documentaries
        else -> emptyList()
    }

    /** "12 películas · 3 series · 4 documentales", documentaries only when the server has them. */
    val summary: String?
        get() {
            if (movies.isEmpty() && series.isEmpty() && documentaries.isEmpty()) return null
            return listOfNotNull(
                "${movies.size} películas",
                "${series.size} series",
                if (hasDocumentaries) "${documentaries.size} documentales" else null
            ).joinToString(" · ")
        }
}

/** The chip to open on: the first of movies, series and documentaries with titles, else [current]. */
fun firstKindWithItems(
    current: String,
    movies: List<LibraryItemDto>,
    series: List<LibraryItemDto>,
    documentaries: List<LibraryItemDto>
): String = when {
    movies.isNotEmpty() -> current
    series.isNotEmpty() -> if (current == LibraryKind.MOVIE) LibraryKind.SERIES else current
    documentaries.isNotEmpty() -> if (current == LibraryKind.MOVIE) LibraryKind.DOCUMENTARY else current
    else -> current
}

@HiltViewModel
class LibraryViewModel @Inject constructor(
    private val repo: LibraryRepository,
    private val launcher: MediaLauncher,
    private val capabilities: ServerCapabilities
) : ViewModel() {

    private val _state = MutableStateFlow(LibraryUiState())
    val state = _state.asStateFlow()

    init { load() }

    fun setKind(kind: String) = _state.update { it.copy(kind = kind) }
    fun setSearch(value: String) = _state.update { it.copy(search = value) }

    fun load(refresh: Boolean = false) {
        _state.update { it.copy(loading = !refresh && it.movies.isEmpty() && it.series.isEmpty() && it.documentaries.isEmpty(), refreshing = refresh, error = null) }
        viewModelScope.launch {
            // Never throws: a server without capabilities has no documentaries section.
            val hasDocs = Feature.LIBRARY_DOCUMENTARIES in capabilities.refresh()
            runCatching {
                val stats = repo.stats()
                if (!stats.enabled) {
                    _state.update { it.copy(loading = false, refreshing = false, unavailable = LibraryErrors.DISABLED_MESSAGE) }
                    return@launch
                }
                coroutineScope {
                    val movies = async { repo.items(LibraryKind.MOVIE) }
                    val docs = async { if (hasDocs) repo.items(LibraryKind.DOCUMENTARY) else emptyList() }
                    val series = async { repo.items(LibraryKind.SERIES) }
                    val cont = async { runCatching { repo.continueWatching() }.getOrDefault(emptyList()) }
                    // Servers without lists answer 404: no lists
                    val lists = async {
                        runCatching {
                            repo.lists().filter { it.count > 0 }.take(MAX_LISTS)
                                .map { repo.list(if (it.isWatchlist) "watchlist" else it.id) }
                        }.getOrDefault(emptyList())
                    }
                    val sagas = async { runCatching { repo.sagas() }.getOrDefault(emptyList()) }
                    Triple(movies.await(), series.await(), cont.await()) to Triple(lists.await(), sagas.await(), docs.await())
                }
            }.onSuccess { (loaded, extra) ->
                val (movies, series, cont) = loaded
                val (lists, sagas, docs) = extra
                _state.update {
                    it.copy(
                        loading = false, refreshing = false, unavailable = null,
                        movies = movies, series = series, continueWatching = cont, lists = lists, sagas = sagas,
                        documentaries = docs, hasDocumentaries = hasDocs,
                        kind = firstKindWithItems(
                            // A server without the section does not leave its chip selected.
                            if (it.kind == LibraryKind.DOCUMENTARY && !hasDocs) LibraryKind.MOVIE else it.kind,
                            movies, series, docs
                        )
                    )
                }
            }.onFailure { e ->
                val unavailable = LibraryErrors.unavailableMessage(e)
                _state.update {
                    it.copy(
                        loading = false, refreshing = false,
                        unavailable = unavailable,
                        error = if (unavailable == null) e.userMessage() else null
                    )
                }
            }
        }
    }

    fun play(file: LibraryFileDto): PlayAction =
        launcher.video(file.file, file.channelId.toString(), file.displayTitle())
}

/** The kind chip that shows the user's lists instead of movies or series. */
const val LISTS = "lists"
/** The kind chip that shows the sagas. */
const val SAGAS = "sagas"
private const val MAX_LISTS = 10

fun LibraryFileDto.displayTitle(): String {
    val title = item?.title ?: parsed.title.ifBlank { fileName }
    return if (episode != null) "$title · T${season ?: 1} E$episode" else title
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LibraryScreen(navController: NavHostController, vm: LibraryViewModel = hiltViewModel()) {
    val state by vm.state.collectAsStateWithLifecycle()
    var searching by rememberSaveable { mutableStateOf(false) }
    val urls = rememberMediaUrls()

    LaunchedEffect(Unit) { if (!state.loading) vm.load(refresh = true) }

    AuroraBackground(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            ScreenHeader(
                title = "Biblioteca",
                subtitle = state.summary
            ) {
                IconButton(onClick = { searching = !searching; if (!searching) vm.setSearch("") }) {
                    Icon(Icons.Outlined.Search, "Buscar en la biblioteca")
                }
                // Identifying files is the administrator's
                if (com.mateof.tfm.ui.LocalSessionUser.current.isAdmin) IconButton(onClick = { navController.navigate(Routes.LIBRARY_REVIEW) }) {
                    Icon(Icons.Outlined.FactCheck, "Revisar la biblioteca")
                }
                IconButton(onClick = { navController.navigate(Routes.SETTINGS) }) {
                    Icon(Icons.Outlined.Settings, "Ajustes")
                }
            }
            AnimatedVisibility(searching) {
                OutlinedTextField(
                    value = state.search,
                    onValueChange = vm::setSearch,
                    placeholder = { Text("Título…") },
                    singleLine = true,
                    shape = MaterialTheme.shapes.large,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)
                )
            }
            when {
                state.loading -> SkeletonCards()
                state.unavailable != null -> EmptyState(state.unavailable!!)
                state.error != null -> ErrorState(state.error!!, onRetry = { vm.load() })
                else -> PullToRefreshBox(
                    isRefreshing = state.refreshing,
                    onRefresh = { vm.load(refresh = true) },
                    modifier = Modifier.fillMaxSize()
                ) {
                    LazyVerticalGrid(
                        columns = GridCells.Adaptive(112.dp),
                        contentPadding = PaddingValues(start = 14.dp, end = 14.dp, bottom = 24.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                        modifier = Modifier.fillMaxSize()
                    ) {
                        if (state.continueWatching.isNotEmpty() && state.search.isBlank()) {
                            item(span = { GridItemSpan(maxLineSpan) }, key = "continue") {
                                Column {
                                    Text(
                                        "Continuar viendo",
                                        style = MaterialTheme.typography.titleMedium,
                                        modifier = Modifier.padding(start = 4.dp, top = 12.dp, bottom = 8.dp)
                                    )
                                    LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                        items(state.continueWatching, key = { "${it.channelId}:${it.fileId}" }) { f ->
                                            ContinueCard(f, urls) {
                                                when (val a = vm.play(f)) {
                                                    is PlayAction.OpenVideo -> navController.navigate(
                                                        Routes.video(a.url, a.title, a.channelId, a.fileId)
                                                    )
                                                    else -> Unit
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                        item(span = { GridItemSpan(maxLineSpan) }, key = "kinds") {
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                // Movies, series, documentaries, sagas and lists may not fit a narrow phone
                                modifier = Modifier.padding(top = 8.dp).horizontalScroll(rememberScrollState())
                            ) {
                                FilterChip(
                                    selected = state.kind == LibraryKind.MOVIE,
                                    onClick = { vm.setKind(LibraryKind.MOVIE) },
                                    label = { Text("Películas · ${state.movies.size}") },
                                    leadingIcon = { Icon(Icons.Outlined.Movie, null, Modifier.size(18.dp)) }
                                )
                                FilterChip(
                                    selected = state.kind == LibraryKind.SERIES,
                                    onClick = { vm.setKind(LibraryKind.SERIES) },
                                    label = { Text("Series · ${state.series.size}") },
                                    leadingIcon = { Icon(Icons.Outlined.Tv, null, Modifier.size(18.dp)) }
                                )
                                if (state.hasDocumentaries) FilterChip(
                                    selected = state.kind == LibraryKind.DOCUMENTARY,
                                    onClick = { vm.setKind(LibraryKind.DOCUMENTARY) },
                                    label = { Text("Documentales · ${state.documentaries.size}") },
                                    leadingIcon = { Icon(Icons.Outlined.VideoLibrary, null, Modifier.size(18.dp)) }
                                )
                                if (state.sagas.isNotEmpty()) FilterChip(
                                    selected = state.kind == SAGAS,
                                    onClick = { vm.setKind(SAGAS) },
                                    label = { Text("Sagas · ${state.sagas.size}") },
                                    leadingIcon = { Icon(Icons.Outlined.CollectionsBookmark, null, Modifier.size(18.dp)) }
                                )
                                if (state.lists.isNotEmpty()) FilterChip(
                                    selected = state.kind == LISTS,
                                    onClick = { vm.setKind(LISTS) },
                                    label = { Text("Listas · ${state.lists.size}") },
                                    leadingIcon = { Icon(Icons.Outlined.Bookmarks, null, Modifier.size(18.dp)) }
                                )
                            }
                        }
                        if (state.kind == SAGAS) {
                            val q = state.search.trim()
                            items(state.sagas.filter { q.isEmpty() || it.name.contains(q, ignoreCase = true) }, key = { "saga-${it.id}" }) { saga ->
                                SagaCard(saga, urls.absolute(saga.posterUrl)) { navController.navigate(Routes.librarySaga(saga.id)) }
                            }
                        }
                        if (state.kind == LISTS) {
                            state.lists.forEach { list ->
                                item(span = { GridItemSpan(maxLineSpan) }, key = "list-${list.id}") {
                                    Column {
                                        Text(
                                            list.title,
                                            style = MaterialTheme.typography.titleMedium,
                                            modifier = Modifier.padding(start = 4.dp, top = 12.dp, bottom = 8.dp)
                                        )
                                        LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                            items(list.items.orEmpty(), key = { it.id }) { item ->
                                                PosterCard(
                                                    item = item,
                                                    posterUrl = urls.absolute(item.posterUrl),
                                                    modifier = Modifier.width(112.dp),
                                                    onClick = { navController.navigate(Routes.libraryItem(item.id)) }
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                        if (state.visible.isEmpty() && state.kind != LISTS && state.kind != SAGAS) {
                            item(span = { GridItemSpan(maxLineSpan) }, key = "empty") {
                                Box(Modifier.height(240.dp)) {
                                    EmptyState(
                                        if (state.search.isNotBlank()) "Sin resultados"
                                        else "Todavía no hay nada aquí.\nEscanea la biblioteca desde la web."
                                    )
                                }
                            }
                        }
                        items(state.visible, key = { it.id }) { item ->
                            PosterCard(
                                item = item,
                                posterUrl = urls.absolute(item.posterUrl),
                                modifier = Modifier.animateItem(),
                                onClick = { navController.navigate(Routes.libraryItem(item.id)) }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun PosterCard(
    item: LibraryItemDto,
    posterUrl: String?,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val interaction = rememberInteraction()
    Column(
        modifier
            .pressScale(interaction)
            .clip(MaterialTheme.shapes.medium)
            .clickable(interactionSource = interaction, indication = ripple(), onClick = onClick)
    ) {
        RemoteImage(
            url = posterUrl,
            fallbackIcon = if (item.kind == LibraryKind.SERIES) Icons.Outlined.Tv else Icons.Outlined.Movie,
            tint = TfmTheme.colors.video,
            shape = MaterialTheme.shapes.medium,
            modifier = Modifier.fillMaxWidth().aspectRatio(2f / 3f)
        ) {
            item.rating?.takeIf { it > 0 }?.let { r ->
                Row(
                    Modifier
                        .align(Alignment.TopStart)
                        .padding(6.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(Color.Black.copy(alpha = 0.6f))
                        .padding(horizontal = 5.dp, vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Filled.Star, null, tint = Color(0xFFFFC24D), modifier = Modifier.size(11.dp))
                    Text(
                        String.format(Locale.ROOT, "%.1f", r),
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White,
                        modifier = Modifier.padding(start = 2.dp)
                    )
                }
            }
            if (item.watch.completed) {
                Icon(
                    Icons.Filled.CheckCircle,
                    "Vista",
                    tint = TfmTheme.colors.success,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(6.dp)
                        .size(20.dp)
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.5f))
                )
            }
            if (item.watch.inProgress && item.watch.progress > 0) {
                ProgressLine(
                    progress = item.watch.progress.toFloat(),
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(8.dp)
                )
            }
        }
        Text(
            item.title,
            style = MaterialTheme.typography.labelLarge,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 6.dp, start = 2.dp)
        )
        Text(
            listOfNotNull(
                // Mostly useful in lists and sagas, where documentaries mix with the rest.
                if (item.isDocumentary) "Documental" else null,
                item.year?.toString(),
                if (item.kind == LibraryKind.SERIES && item.seasonCount > 0) "${item.seasonCount} temp." else null
            ).joinToString(" · "),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 2.dp, bottom = 2.dp)
        )
    }
}

@Composable
private fun ContinueCard(file: LibraryFileDto, urls: MediaUrls, onClick: () -> Unit) {
    val interaction = rememberInteraction()
    val item = file.item
    Column(
        Modifier
            .width(220.dp)
            .pressScale(interaction)
            .clip(MaterialTheme.shapes.medium)
            .clickable(interactionSource = interaction, indication = ripple(), onClick = onClick)
    ) {
        RemoteImage(
            url = urls.absolute(item?.backdropUrl ?: item?.posterUrl) ?: urls.thumbnail(file.file),
            fallbackIcon = Icons.Outlined.Movie,
            tint = TfmTheme.colors.video,
            shape = MaterialTheme.shapes.medium,
            modifier = Modifier.fillMaxWidth().aspectRatio(16f / 9f)
        ) {
            Box(
                Modifier
                    .fillMaxSize()
                    .background(Brush.verticalGradient(0.5f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.7f)))
            )
            Box(
                Modifier
                    .align(Alignment.Center)
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.45f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Filled.PlayArrow, null, tint = Color.White)
            }
            file.watch?.let { w ->
                if (w.durationMs > 0) {
                    Chiplet(
                        "Quedan ${com.mateof.tfm.core.Format.duration(w.durationMs - w.positionMs)}",
                        Modifier.align(Alignment.TopEnd).padding(6.dp)
                    )
                }
                ProgressLine(
                    progress = w.progress.toFloat(),
                    modifier = Modifier.align(Alignment.BottomCenter).padding(8.dp)
                )
            }
        }
        Text(
            file.displayTitle(),
            style = MaterialTheme.typography.labelLarge,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 6.dp, start = 2.dp)
        )
        Spacer(Modifier.height(2.dp))
    }
}
