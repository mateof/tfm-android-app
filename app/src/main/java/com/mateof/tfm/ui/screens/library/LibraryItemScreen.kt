package com.mateof.tfm.ui.screens.library

import androidx.compose.material.icons.automirrored.outlined.PlaylistAdd
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Movie
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Tv
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Text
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
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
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
import com.mateof.tfm.data.model.LibraryEpisodeDto
import com.mateof.tfm.data.model.LibraryFileDto
import com.mateof.tfm.data.model.LibraryItemDetailDto
import com.mateof.tfm.data.repo.LibraryRepository
import com.mateof.tfm.ui.components.ErrorState
import com.mateof.tfm.ui.components.ProgressLine
import com.mateof.tfm.ui.components.RemoteImage
import com.mateof.tfm.ui.components.SkeletonList
import com.mateof.tfm.ui.components.pressScale
import com.mateof.tfm.ui.components.rememberInteraction
import com.mateof.tfm.ui.nav.Routes
import com.mateof.tfm.ui.screens.channels.rememberMediaUrls
import com.mateof.tfm.ui.screens.files.PlayAction
import com.mateof.tfm.ui.theme.TfmTheme
import com.mateof.tfm.util.MediaLauncher
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.Locale
import javax.inject.Inject

data class LibraryItemUiState(
    val loading: Boolean = true,
    val error: String? = null,
    val item: LibraryItemDetailDto? = null,
    val season: Int? = null,
    val busy: Boolean = false,
    val message: String? = null,
    /** The user's own lists, to put the title in (`library.lists`). */
    val lists: List<com.mateof.tfm.data.model.LibraryListDto> = emptyList()
) {
    val episodes: List<LibraryEpisodeDto>
        get() = item?.seasons?.firstOrNull { it.number == season }?.episodes.orEmpty()
}

@HiltViewModel
class LibraryItemViewModel @Inject constructor(
    savedState: SavedStateHandle,
    private val repo: LibraryRepository,
    private val launcher: MediaLauncher
) : ViewModel() {

    private val itemId: String = savedState.get<String>("id") ?: ""

    private val _state = MutableStateFlow(LibraryItemUiState())
    val state = _state.asStateFlow()

    fun load() {
        _state.update { it.copy(loading = it.item == null, error = null) }
        viewModelScope.launch {
            runCatching { repo.item(itemId) }
                .onSuccess { detail ->
                    _state.update { s ->
                        val season = s.season?.takeIf { n -> detail.seasons.any { it.number == n } }
                            ?: detail.nextUp?.season
                            ?: detail.seasons.firstOrNull()?.number
                        s.copy(loading = false, item = detail, season = season)
                    }
                    // A server with lists says where the title is
                    if (detail.inLists != null) runCatching { repo.lists() }.onSuccess { all ->
                        _state.update { it.copy(lists = all.filter { l -> l.manual && !l.isWatchlist }) }
                    }
                }
                .onFailure { e -> _state.update { it.copy(loading = false, error = e.userMessage()) } }
        }
    }

    fun selectSeason(number: Int) = _state.update { it.copy(season = number) }

    /** What "Reproducir" starts: the half-watched file, else the next episode or the movie. */
    fun primaryFile(): LibraryFileDto? {
        val item = _state.value.item ?: return null
        item.resume?.let { return it }
        if (item.isSeries) {
            val episode = item.nextUp ?: item.seasons.firstOrNull()?.episodes?.firstOrNull() ?: return null
            return episode.files.firstOrNull()
        }
        return item.files.firstOrNull()
    }

    fun titleFor(file: LibraryFileDto): String {
        val item = _state.value.item
        return when {
            item == null -> file.fileName
            item.isSeries && file.episode != null -> "${item.title} · T${file.season ?: 1} E${file.episode}"
            else -> item.title
        }
    }

    fun play(file: LibraryFileDto): PlayAction =
        launcher.video(file.file, file.channelId.toString(), titleFor(file))

    /** Puts the title in "Mi lista" or takes it out. */
    fun toggleWatchlist() {
        val item = _state.value.item ?: return
        setInList("watchlist", !item.inWatchlist, if (item.inWatchlist) "Quitado de Mi lista" else "Añadido a Mi lista")
    }

    /** Puts the title in one of the user's lists or takes it out. */
    fun toggleList(list: com.mateof.tfm.data.model.LibraryListDto) {
        val item = _state.value.item ?: return
        val inside = item.inLists.orEmpty().contains(list.id)
        setInList(list.id, !inside, if (inside) "Quitado de ${list.title}" else "Añadido a ${list.title}")
    }

    /** Makes a list with this title in it. */
    fun newListWithItem(name: String) {
        val item = _state.value.item ?: return
        if (name.isBlank()) return
        viewModelScope.launch {
            runCatching { repo.createList(name).also { repo.setInList(it.id, item.id, true) } }
                .onSuccess { list -> _state.update { it.copy(message = "Añadido a ${list.title}") }; load() }
                .onFailure { e -> _state.update { it.copy(message = e.userMessage()) } }
        }
    }

    private fun setInList(listId: String, inList: Boolean, done: String) {
        val item = _state.value.item ?: return
        viewModelScope.launch {
            runCatching { repo.setInList(listId, item.id, inList) }
                .onSuccess { _state.update { it.copy(message = done) }; load() }
                .onFailure { e -> _state.update { it.copy(message = e.userMessage()) } }
        }
    }

    fun toggleWatched() {
        val item = _state.value.item ?: return
        _state.update { it.copy(busy = true, message = null) }
        viewModelScope.launch {
            runCatching { repo.setItemWatched(item.id, !item.watch.completed) }
                .onSuccess { updated ->
                    _state.update { it.copy(busy = false, item = updated ?: it.item) }
                    if (updated == null) load()
                }
                .onFailure { e -> _state.update { it.copy(busy = false, message = e.userMessage()) } }
        }
    }
}

@Composable
fun LibraryItemScreen(navController: NavHostController, vm: LibraryItemViewModel = hiltViewModel()) {
    val state by vm.state.collectAsStateWithLifecycle()
    val urls = rememberMediaUrls()
    val snackbar = remember { SnackbarHostState() }
    var identify by remember { mutableStateOf<IdentifyTarget?>(null) }
    var listsOpen by remember { mutableStateOf(false) }

    // Reload on every visit: coming back from the player changes the progress.
    LaunchedEffect(Unit) { vm.load() }
    LaunchedEffect(state.message) { state.message?.let { snackbar.showSnackbar(it) } }

    val open: (LibraryFileDto) -> Unit = { file ->
        when (val a = vm.play(file)) {
            is PlayAction.OpenVideo -> navController.navigate(Routes.video(a.url, a.title, a.channelId, a.fileId))
            else -> Unit
        }
    }

    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        val item = state.item
        when {
            state.loading -> SkeletonList(Modifier.statusBarsPadding().padding(top = 56.dp))
            state.error != null && item == null -> ErrorState(state.error!!, onRetry = vm::load)
            item != null -> LazyColumn(Modifier.fillMaxSize()) {
                item(key = "hero") { Hero(item, urls.absolute(item.backdropUrl), urls.absolute(item.posterUrl)) }
                item(key = "actions") {
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        val primary = vm.primaryFile()
                        val resume = item.resume?.watch?.takeIf { it.inProgress }
                        Box(
                            Modifier
                                .weight(1f)
                                .height(48.dp)
                                .shadow(12.dp, RoundedCornerShape(24.dp), ambientColor = MaterialTheme.colorScheme.primary)
                                .clip(RoundedCornerShape(24.dp))
                                .background(TfmTheme.colors.brand)
                                .clickable(enabled = primary != null) { primary?.let(open) },
                            contentAlignment = Alignment.Center
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Filled.PlayArrow, null, tint = Color.White)
                                Text(
                                    when {
                                        resume != null -> "Continuar · ${Format.duration(resume.positionMs)}"
                                        item.isSeries && item.nextUp != null ->
                                            "Reproducir T${item.nextUp.season} E${item.nextUp.number}"
                                        else -> "Reproducir"
                                    },
                                    color = Color.White,
                                    style = MaterialTheme.typography.labelLarge,
                                    modifier = Modifier.padding(start = 6.dp)
                                )
                            }
                        }
                        OutlinedButton(onClick = vm::toggleWatched, enabled = !state.busy) {
                            Icon(
                                if (item.watch.completed) Icons.Filled.CheckCircle else Icons.Outlined.CheckCircle,
                                null,
                                tint = if (item.watch.completed) TfmTheme.colors.success else MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(if (item.watch.completed) "Vista" else "Marcar vista", Modifier.padding(start = 6.dp))
                        }
                        // Lists of the user (servers with `library.lists` say where the title is)
                        if (item.inLists != null) {
                            androidx.compose.material3.IconButton(onClick = vm::toggleWatchlist) {
                                Icon(
                                    if (item.inWatchlist) Icons.Filled.Bookmark else Icons.Outlined.BookmarkBorder,
                                    if (item.inWatchlist) "Quitar de Mi lista" else "Añadir a Mi lista",
                                    tint = if (item.inWatchlist) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                                )
                            }
                            androidx.compose.material3.IconButton(onClick = { listsOpen = true }) {
                                Icon(Icons.AutoMirrored.Outlined.PlaylistAdd, "Añadir a una lista")
                            }
                        }
                    }
                }
                if (item.genres.isNotEmpty()) {
                    item(key = "genres") {
                        LazyRow(
                            contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 20.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            items(item.genres) { g -> SuggestionChip(onClick = {}, label = { Text(g) }) }
                        }
                    }
                }
                if (!item.overview.isNullOrBlank()) {
                    item(key = "overview") { Overview(item.overview) }
                }
                if (item.isSeries && item.seasons.isNotEmpty()) {
                    item(key = "seasons") {
                        LazyRow(
                            contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 20.dp, vertical = 8.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            items(item.seasons, key = { it.number }) { s ->
                                FilterChip(
                                    selected = state.season == s.number,
                                    onClick = { vm.selectSeason(s.number) },
                                    label = {
                                        Text(
                                            (s.name ?: "Temporada ${s.number}") +
                                                if (s.episodes.isNotEmpty()) " · ${s.episodesWatched}/${s.episodes.size}" else ""
                                        )
                                    }
                                )
                            }
                        }
                    }
                    items(state.episodes, key = { "e${it.season}:${it.number}" }) { e ->
                        EpisodeRow(
                            episode = e,
                            stillUrl = urls.absolute(e.stillUrl) ?: e.files.firstOrNull()?.file?.let { urls.thumbnail(it) },
                            isNext = item.nextUp?.let { it.season == e.season && it.number == e.number } == true,
                            modifier = Modifier.animateItem(),
                            onClick = { e.files.firstOrNull()?.let(open) }
                        )
                    }
                } else if (item.files.size > 1) {
                    item(key = "versions") {
                        Text(
                            "Versiones",
                            style = MaterialTheme.typography.titleMedium,
                            modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp)
                        )
                    }
                    items(item.files, key = { "${it.channelId}:${it.fileId}" }) { f ->
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clickable { open(f) }
                                .padding(horizontal = 20.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Filled.PlayArrow, null, tint = MaterialTheme.colorScheme.primary)
                            Column(Modifier.padding(start = 12.dp).weight(1f)) {
                                Text(f.fileName, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(
                                    f.sizeText ?: Format.bytes(f.size),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
                item { Spacer(Modifier.height(32.dp)) }
            }
        }
        IconButton(
            onClick = { navController.popBackStack() },
            modifier = Modifier
                .statusBarsPadding()
                .padding(8.dp)
                .clip(CircleShape)
                .background(Color.Black.copy(alpha = 0.35f))
        ) {
            Icon(Icons.AutoMirrored.Filled.ArrowBack, "Atrás", tint = Color.White)
        }
        if (com.mateof.tfm.ui.LocalSessionUser.current.isAdmin) state.item?.let { item ->
            IconButton(
                onClick = {
                    identify = IdentifyTarget(itemId = item.id, kind = item.kind, query = item.title, label = item.title)
                },
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .statusBarsPadding()
                    .padding(8.dp)
                    .clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.35f))
            ) {
                Icon(androidx.compose.material.icons.Icons.Outlined.Edit, "Corregir la identificación", tint = Color.White)
            }
        }
        SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter))
        if (listsOpen) state.item?.let { item ->
            ListsSheet(
                lists = state.lists,
                inLists = item.inLists.orEmpty().toSet(),
                onToggle = vm::toggleList,
                onNew = { name -> vm.newListWithItem(name); listsOpen = false },
                onDismiss = { listsOpen = false }
            )
        }
    }

    identify?.let { t ->
        IdentifySheet(t, onDismiss = { identify = null }, onDone = { identify = null; vm.load() })
    }
}

@Composable
private fun Hero(item: LibraryItemDetailDto, backdropUrl: String?, posterUrl: String?) {
    val bg = MaterialTheme.colorScheme.background
    Box(Modifier.fillMaxWidth()) {
        RemoteImage(
            url = backdropUrl ?: posterUrl,
            fallbackIcon = if (item.isSeries) Icons.Outlined.Tv else Icons.Outlined.Movie,
            tint = TfmTheme.colors.video,
            shape = RoundedCornerShape(0.dp),
            modifier = Modifier.fillMaxWidth().aspectRatio(16f / 10f)
        )
        Box(
            Modifier
                .matchParentSize()
                .background(Brush.verticalGradient(0f to bg.copy(alpha = 0.2f), 0.6f to bg.copy(alpha = 0.55f), 1f to bg))
        )
        Row(
            Modifier
                .align(Alignment.BottomStart)
                .padding(horizontal = 20.dp)
                .offset(y = 36.dp),
            verticalAlignment = Alignment.Bottom
        ) {
            RemoteImage(
                url = posterUrl,
                fallbackIcon = if (item.isSeries) Icons.Outlined.Tv else Icons.Outlined.Movie,
                tint = TfmTheme.colors.video,
                shape = MaterialTheme.shapes.medium,
                modifier = Modifier
                    .width(110.dp)
                    .aspectRatio(2f / 3f)
                    .shadow(16.dp, MaterialTheme.shapes.medium)
            )
            Column(Modifier.padding(start = 16.dp, bottom = 40.dp)) {
                Text(
                    item.title,
                    style = MaterialTheme.typography.headlineSmall,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis
                )
                val meta = listOfNotNull(
                    if (item.isDocumentary) "Documental" else null,
                    item.year?.toString(),
                    item.runtime?.takeIf { it > 0 }?.let { "${it / 60}h ${it % 60}min".removePrefix("0h ") },
                    if (item.isSeries && item.seasonCount > 0) "${item.seasonCount} temporadas" else null
                ).joinToString(" · ")
                Row(verticalAlignment = Alignment.CenterVertically) {
                    item.rating?.takeIf { it > 0 }?.let { r ->
                        Icon(Icons.Filled.Star, null, tint = Color(0xFFFFC24D), modifier = Modifier.size(16.dp))
                        Text(
                            String.format(Locale.ROOT, "%.1f  ", r),
                            style = MaterialTheme.typography.labelLarge
                        )
                    }
                    Text(meta, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                item.tagline?.takeIf { it.isNotBlank() }?.let {
                    Text(
                        it,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
    Spacer(Modifier.height(40.dp))
}

@Composable
private fun Overview(text: String) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    Text(
        text,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = if (expanded) Int.MAX_VALUE else 4,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier
            .fillMaxWidth()
            .animateContentSize()
            .clickable { expanded = !expanded }
            .padding(horizontal = 20.dp, vertical = 10.dp)
    )
}

@Composable
private fun EpisodeRow(
    episode: LibraryEpisodeDto,
    stillUrl: String?,
    isNext: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val interaction = rememberInteraction()
    val watch = episode.watch
    Row(
        modifier
            .fillMaxWidth()
            .pressScale(interaction, 0.98f)
            .clickable(interactionSource = interaction, indication = androidx.compose.material3.ripple(), enabled = episode.files.isNotEmpty(), onClick = onClick)
            .background(if (isNext) MaterialTheme.colorScheme.primary.copy(alpha = 0.08f) else Color.Transparent)
            .padding(horizontal = 20.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        RemoteImage(
            url = stillUrl,
            fallbackIcon = Icons.Outlined.Tv,
            tint = TfmTheme.colors.video,
            modifier = Modifier.width(132.dp).aspectRatio(16f / 9f)
        ) {
            if (episode.completed) {
                Icon(
                    Icons.Filled.CheckCircle,
                    "Visto",
                    tint = TfmTheme.colors.success,
                    modifier = Modifier.align(Alignment.TopEnd).padding(4.dp).size(18.dp)
                )
            }
            if (watch?.inProgress == true) {
                ProgressLine(
                    watch.progress.toFloat(),
                    Modifier.align(Alignment.BottomCenter).padding(6.dp)
                )
            }
            if (episode.files.isEmpty()) {
                Box(Modifier.matchParentSize().background(Color.Black.copy(alpha = 0.55f)))
            }
        }
        Column(Modifier.padding(start = 14.dp).weight(1f)) {
            Text(
                "${episode.number}. ${episode.title ?: "Episodio ${episode.number}"}",
                style = MaterialTheme.typography.titleSmall,
                color = if (isNext) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                when {
                    episode.files.isEmpty() -> "No disponible"
                    isNext -> "Siguiente"
                    else -> listOfNotNull(
                        episode.runtime?.takeIf { it > 0 }?.let { "$it min" },
                        Format.date(episode.airDate).substringBefore(' ').takeIf { it.isNotBlank() }
                    ).joinToString(" · ")
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

/** The user's own lists: tick to put the title in, or make a new one with it. */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
private fun ListsSheet(
    lists: List<com.mateof.tfm.data.model.LibraryListDto>,
    inLists: Set<String>,
    onToggle: (com.mateof.tfm.data.model.LibraryListDto) -> Unit,
    onNew: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var name by remember { mutableStateOf("") }
    androidx.compose.material3.ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.padding(horizontal = 20.dp).padding(bottom = 24.dp)) {
            Text("Añadir a una lista", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(bottom = 8.dp))
            lists.forEach { list ->
                val inside = list.id in inLists
                androidx.compose.material3.ListItem(
                    headlineContent = { Text(list.title) },
                    leadingContent = { androidx.compose.material3.Checkbox(checked = inside, onCheckedChange = { onToggle(list) }) },
                    modifier = Modifier.clickable { onToggle(list) }
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 8.dp)) {
                androidx.compose.material3.OutlinedTextField(
                    value = name,
                    onValueChange = { name = it.take(60) },
                    label = { Text("Nueva lista") },
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
                androidx.compose.material3.TextButton(onClick = { onNew(name) }, enabled = name.isNotBlank()) { Text("Crear") }
            }
        }
    }
}

