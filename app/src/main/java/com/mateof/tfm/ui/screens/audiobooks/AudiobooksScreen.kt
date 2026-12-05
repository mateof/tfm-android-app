package com.mateof.tfm.ui.screens.audiobooks

import androidx.activity.compose.BackHandler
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.outlined.AutoStories
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.navigation.NavHostController
import com.mateof.tfm.core.Format
import com.mateof.tfm.core.userMessage
import com.mateof.tfm.data.model.AudiobookDto
import com.mateof.tfm.data.model.AudiobookGroupDto
import com.mateof.tfm.data.model.AudiobookProgressFilter
import com.mateof.tfm.data.model.AudiobookSort
import com.mateof.tfm.data.repo.AudiobookErrors
import com.mateof.tfm.data.repo.AudiobookRepository
import com.mateof.tfm.ui.components.AuroraBackground
import com.mateof.tfm.ui.components.Chiplet
import com.mateof.tfm.ui.components.EmptyState
import com.mateof.tfm.ui.components.ErrorState
import com.mateof.tfm.ui.components.ProgressLine
import com.mateof.tfm.ui.components.RemoteImage
import com.mateof.tfm.ui.components.ScreenHeader
import com.mateof.tfm.ui.components.SkeletonCards
import com.mateof.tfm.ui.components.pressScale
import com.mateof.tfm.ui.components.rememberInteraction
import com.mateof.tfm.ui.nav.Routes
import com.mateof.tfm.ui.screens.channels.rememberMediaUrls
import com.mateof.tfm.ui.theme.TfmTheme
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

enum class BooksTab(val label: String) {
    ALL("Todos"), AUTHORS("Autores"), SERIES("Series"), FINISHED("Terminados")
}

/** An author or a series opened from its tab. */
data class BookGroup(val tab: BooksTab, val name: String)

data class AudiobooksUiState(
    val loading: Boolean = true,
    val refreshing: Boolean = false,
    val error: String? = null,
    val unavailable: String? = null,
    val tab: BooksTab = BooksTab.ALL,
    val books: List<AudiobookDto> = emptyList(),
    val finished: List<AudiobookDto> = emptyList(),
    val authors: List<AudiobookGroupDto> = emptyList(),
    val series: List<AudiobookGroupDto> = emptyList(),
    val continueListening: List<AudiobookDto> = emptyList(),
    val group: BookGroup? = null,
    val groupBooks: List<AudiobookDto> = emptyList(),
    val groupLoading: Boolean = false,
    val search: String = ""
) {
    private fun matches(b: AudiobookDto, q: String) =
        b.title.contains(q, true) || b.authors.any { it.contains(q, true) } ||
            b.narrators.any { it.contains(q, true) } || b.series.any { it.name.contains(q, true) }

    val visibleBooks: List<AudiobookDto>
        get() {
            val list = when {
                group != null -> groupBooks
                tab == BooksTab.FINISHED -> finished
                else -> books
            }
            val q = search.trim()
            return if (q.isEmpty()) list else list.filter { matches(it, q) }
        }

    val visibleGroups: List<AudiobookGroupDto>
        get() {
            val list = if (tab == BooksTab.SERIES) series else authors
            val q = search.trim()
            return if (q.isEmpty()) list else list.filter { it.name.contains(q, true) }
        }

    val showsGroups: Boolean get() = group == null && (tab == BooksTab.AUTHORS || tab == BooksTab.SERIES)
}

@HiltViewModel
class AudiobooksViewModel @Inject constructor(
    private val repo: AudiobookRepository
) : ViewModel() {

    private val _state = MutableStateFlow(AudiobooksUiState())
    val state = _state.asStateFlow()
    private var groupJob: Job? = null

    init { load() }

    fun setTab(tab: BooksTab) = _state.update { it.copy(tab = tab, group = null, groupBooks = emptyList()) }
    fun setSearch(value: String) = _state.update { it.copy(search = value) }

    fun openGroup(tab: BooksTab, name: String) {
        _state.update { it.copy(group = BookGroup(tab, name), groupBooks = emptyList(), groupLoading = true) }
        groupJob?.cancel()
        groupJob = viewModelScope.launch {
            runCatching {
                if (tab == BooksTab.SERIES) repo.list(series = name, sortBy = AudiobookSort.SERIES)
                else repo.list(author = name, sortBy = AudiobookSort.AUTHOR)
            }.onSuccess { list -> _state.update { it.copy(groupBooks = list, groupLoading = false) } }
                .onFailure { e -> _state.update { it.copy(groupLoading = false, error = e.userMessage()) } }
        }
    }

    fun closeGroup() = _state.update { it.copy(group = null, groupBooks = emptyList()) }

    fun load(refresh: Boolean = false) {
        _state.update {
            it.copy(loading = !refresh && it.books.isEmpty(), refreshing = refresh, error = null)
        }
        viewModelScope.launch {
            runCatching {
                coroutineScope {
                    val books = async { repo.list(sortBy = AudiobookSort.TITLE) }
                    val finished = async { repo.list(progress = AudiobookProgressFilter.FINISHED, sortBy = AudiobookSort.LAST_PLAYED, descending = true) }
                    val authors = async { runCatching { repo.authors() }.getOrDefault(emptyList()) }
                    val series = async { runCatching { repo.series() }.getOrDefault(emptyList()) }
                    val cont = async { runCatching { repo.continueListening() }.getOrDefault(emptyList()) }
                    AudiobooksUiState(
                        books = books.await(), finished = finished.await(), authors = authors.await(),
                        series = series.await(), continueListening = cont.await()
                    )
                }
            }.onSuccess { loaded ->
                _state.update {
                    it.copy(
                        loading = false, refreshing = false, unavailable = null,
                        books = loaded.books, finished = loaded.finished, authors = loaded.authors,
                        series = loaded.series, continueListening = loaded.continueListening
                    )
                }
                _state.value.group?.let { g -> openGroup(g.tab, g.name) }
            }.onFailure { e ->
                val unavailable = AudiobookErrors.unavailableMessage(e)
                _state.update {
                    it.copy(
                        loading = false, refreshing = false, unavailable = unavailable,
                        error = if (unavailable == null) e.userMessage() else null
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AudiobooksScreen(navController: NavHostController, vm: AudiobooksViewModel = hiltViewModel()) {
    val state by vm.state.collectAsStateWithLifecycle()
    var searching by rememberSaveable { mutableStateOf(false) }
    val urls = rememberMediaUrls()

    // Back to the list after listening: progress and "Seguir escuchando" change.
    LaunchedEffect(Unit) { if (!state.loading) vm.load(refresh = true) }
    BackHandler(enabled = state.group != null) { vm.closeGroup() }

    AuroraBackground(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            val group = state.group
            ScreenHeader(
                title = group?.name ?: "Audiolibros",
                subtitle = when {
                    group != null -> if (group.tab == BooksTab.SERIES) "Serie" else "Autor"
                    state.books.isNotEmpty() -> "${state.books.size} libros"
                    else -> null
                },
                onBack = if (group != null) vm::closeGroup else null
            ) {
                IconButton(onClick = { searching = !searching; if (!searching) vm.setSearch("") }) {
                    Icon(Icons.Outlined.Search, "Buscar audiolibros")
                }
                IconButton(onClick = { navController.navigate(Routes.SETTINGS) }) {
                    Icon(Icons.Outlined.Settings, "Ajustes")
                }
            }
            AnimatedVisibility(searching) {
                OutlinedTextField(
                    value = state.search,
                    onValueChange = vm::setSearch,
                    placeholder = { Text("Título, autor, narrador o serie…") },
                    singleLine = true,
                    shape = MaterialTheme.shapes.large,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)
                )
            }
            if (group == null) {
                ScrollableTabRow(
                    selectedTabIndex = BooksTab.entries.indexOf(state.tab),
                    edgePadding = 8.dp,
                    containerColor = Color.Transparent,
                    divider = {}
                ) {
                    BooksTab.entries.forEach { t ->
                        Tab(selected = state.tab == t, onClick = { vm.setTab(t) }, text = { Text(t.label) })
                    }
                }
            }
            when {
                state.loading -> SkeletonCards(aspect = 1f)
                state.unavailable != null -> EmptyState(state.unavailable!!)
                state.error != null -> ErrorState(state.error!!, onRetry = { vm.load() })
                else -> PullToRefreshBox(
                    isRefreshing = state.refreshing,
                    onRefresh = { vm.load(refresh = true) },
                    modifier = Modifier.fillMaxSize()
                ) {
                    LazyVerticalGrid(
                        columns = GridCells.Adaptive(if (state.showsGroups) 150.dp else 120.dp),
                        contentPadding = PaddingValues(start = 14.dp, end = 14.dp, bottom = 24.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                        modifier = Modifier.fillMaxSize()
                    ) {
                        val showContinue = group == null && state.tab == BooksTab.ALL &&
                            state.search.isBlank() && state.continueListening.isNotEmpty()
                        if (showContinue) {
                            item(span = { GridItemSpan(maxLineSpan) }, key = "continue") {
                                Column {
                                    Text(
                                        "Seguir escuchando",
                                        style = MaterialTheme.typography.titleMedium,
                                        modifier = Modifier.padding(start = 4.dp, top = 12.dp, bottom = 8.dp)
                                    )
                                    LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                        items(state.continueListening, key = { "c:" + it.id }) { b ->
                                            BookCard(
                                                book = b,
                                                coverUrl = urls.absolute(b.coverUrl),
                                                modifier = Modifier.width(132.dp),
                                                showRemaining = true,
                                                onClick = { navController.navigate(Routes.audiobook(b.id)) }
                                            )
                                        }
                                    }
                                    if (state.books.isNotEmpty()) Text(
                                        "Biblioteca",
                                        style = MaterialTheme.typography.titleMedium,
                                        modifier = Modifier.padding(start = 4.dp, top = 16.dp)
                                    )
                                }
                            }
                        }
                        if (state.showsGroups) {
                            if (state.visibleGroups.isEmpty()) emptyItem(this, state.search.isNotBlank())
                            items(state.visibleGroups, key = { "g:" + it.name }) { g ->
                                GroupCard(
                                    group = g,
                                    coverUrl = urls.absolute(g.coverUrl),
                                    isAuthor = state.tab == BooksTab.AUTHORS,
                                    onClick = { vm.openGroup(state.tab, g.name) }
                                )
                            }
                        } else {
                            if (group != null && state.groupLoading) {
                                item(span = { GridItemSpan(maxLineSpan) }, key = "groupLoading") {
                                    Box(Modifier.height(240.dp)) { com.mateof.tfm.ui.components.LoadingBox() }
                                }
                            } else if (state.visibleBooks.isEmpty()) emptyItem(this, state.search.isNotBlank(), state.tab == BooksTab.FINISHED)
                            items(state.visibleBooks, key = { it.id }) { b ->
                                BookCard(
                                    book = b,
                                    coverUrl = urls.absolute(b.coverUrl),
                                    modifier = Modifier.animateItem(),
                                    seriesLabel = group?.takeIf { it.tab == BooksTab.SERIES }?.let { g ->
                                        b.series.firstOrNull { it.name == g.name }?.sequence?.let { "Libro $it" }
                                    },
                                    onClick = { navController.navigate(Routes.audiobook(b.id)) }
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun emptyItem(scope: androidx.compose.foundation.lazy.grid.LazyGridScope, searching: Boolean, finishedTab: Boolean = false) {
    scope.item(span = { GridItemSpan(maxLineSpan) }, key = "empty") {
        Box(Modifier.height(240.dp)) {
            EmptyState(
                when {
                    searching -> "Sin resultados"
                    finishedTab -> "Aún no has terminado ningún libro"
                    else -> "Todavía no hay audiolibros.\nEscanéalos desde la web del servidor."
                }
            )
        }
    }
}

@Composable
fun BookCard(
    book: AudiobookDto,
    coverUrl: String?,
    modifier: Modifier = Modifier,
    showRemaining: Boolean = false,
    seriesLabel: String? = null,
    onClick: () -> Unit
) {
    val interaction = rememberInteraction()
    val progress = book.progress
    Column(
        modifier
            .pressScale(interaction)
            .clip(MaterialTheme.shapes.medium)
            .clickable(interactionSource = interaction, indication = ripple(), onClick = onClick)
    ) {
        RemoteImage(
            url = coverUrl,
            fallbackIcon = Icons.Outlined.AutoStories,
            tint = TfmTheme.colors.audio,
            shape = MaterialTheme.shapes.medium,
            modifier = Modifier.fillMaxWidth().aspectRatio(1f)
        ) {
            if (progress?.finished == true) {
                Icon(
                    Icons.Filled.CheckCircle, "Terminado",
                    tint = TfmTheme.colors.success,
                    modifier = Modifier.align(Alignment.TopEnd).padding(6.dp).size(20.dp)
                        .clip(CircleShape).background(Color.Black.copy(alpha = 0.5f))
                )
            } else if (showRemaining && progress != null && progress.durationMs > 0) {
                Chiplet(
                    "Quedan ${Format.duration(progress.durationMs - progress.positionMs)}",
                    Modifier.align(Alignment.TopEnd).padding(6.dp)
                )
            }
            seriesLabel?.let { Chiplet(it, Modifier.align(Alignment.TopStart).padding(6.dp)) }
            if (book.inProgress) {
                ProgressLine(
                    progress = progress!!.progress.toFloat(),
                    modifier = Modifier.align(Alignment.BottomCenter).padding(8.dp)
                )
            }
        }
        Text(
            book.title,
            style = MaterialTheme.typography.labelLarge,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 6.dp, start = 2.dp)
        )
        Text(
            book.authors.joinToString(", ").ifBlank { Format.duration(book.durationMs) },
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(start = 2.dp, bottom = 2.dp)
        )
    }
}

@Composable
private fun GroupCard(group: AudiobookGroupDto, coverUrl: String?, isAuthor: Boolean, onClick: () -> Unit) {
    val interaction = rememberInteraction()
    Row(
        Modifier
            .pressScale(interaction)
            .clip(MaterialTheme.shapes.medium)
            .background(MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.6f))
            .clickable(interactionSource = interaction, indication = ripple(), onClick = onClick)
            .padding(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        RemoteImage(
            url = coverUrl,
            fallbackIcon = if (isAuthor) Icons.Outlined.Person else Icons.Outlined.AutoStories,
            tint = TfmTheme.colors.audio,
            shape = if (isAuthor) CircleShape else MaterialTheme.shapes.small,
            modifier = Modifier.size(48.dp)
        )
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(group.name, style = MaterialTheme.typography.labelLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(
                if (group.count == 1) "1 libro" else "${group.count} libros",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
