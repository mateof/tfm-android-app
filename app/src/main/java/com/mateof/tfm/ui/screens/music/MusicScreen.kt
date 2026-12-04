package com.mateof.tfm.ui.screens.music

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.OfflinePin
import androidx.compose.material.icons.outlined.LibraryMusic
import androidx.compose.material.icons.outlined.QueueMusic
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.TrendingUp
import androidx.compose.material.icons.outlined.Update
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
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
import com.mateof.tfm.data.model.PlayerTrackDto
import com.mateof.tfm.data.repo.MediaUrls
import com.mateof.tfm.data.repo.PlayerDataRepository
import com.mateof.tfm.playback.PlayerConnection
import com.mateof.tfm.ui.components.ConfirmDialog
import com.mateof.tfm.ui.components.EmptyState
import com.mateof.tfm.ui.components.EqualizerBars
import com.mateof.tfm.ui.components.ErrorState
import com.mateof.tfm.ui.components.IconTile
import com.mateof.tfm.ui.components.InputDialog
import com.mateof.tfm.ui.components.ProgressLine
import com.mateof.tfm.ui.components.ScreenHeader
import com.mateof.tfm.ui.components.AuroraBackground
import com.mateof.tfm.ui.components.SkeletonList
import com.mateof.tfm.ui.components.pressScale
import com.mateof.tfm.ui.components.rememberInteraction
import com.mateof.tfm.ui.nav.Routes
import com.mateof.tfm.ui.screens.playlists.PlaylistsViewModel
import com.mateof.tfm.ui.theme.TfmTheme
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

enum class MusicTab(val label: String) {
    PLAYLISTS("Listas"), FAVORITES("Favoritas"), OFFLINE("En el móvil"), RECENT("Recientes"), TOP("Más escuchadas"), RESUME("Continuar")
}

/** A track of the shared player data with what the row shows. */
data class MusicTrack(
    val track: PlayerTrackDto,
    val subtitle: String,
    val progress: Float? = null,
    val positionSeconds: Double? = null
)

data class MusicUiState(
    val tab: MusicTab = MusicTab.PLAYLISTS,
    val loading: Boolean = false,
    val refreshing: Boolean = false,
    val error: String? = null,
    val supported: Boolean = true,
    val favorites: List<MusicTrack> = emptyList(),
    val recent: List<MusicTrack> = emptyList(),
    val top: List<MusicTrack> = emptyList(),
    val resume: List<MusicTrack> = emptyList(),
    val snackbar: String? = null
)

@HiltViewModel
class MusicViewModel @Inject constructor(
    private val playerData: PlayerDataRepository,
    private val mediaUrls: MediaUrls,
    private val player: PlayerConnection,
    private val offline: com.mateof.tfm.data.offline.OfflineDownloads
) : ViewModel() {

    val offlineTracks = offline.store.tracks

    /** The saved tracks as rows; they play from the phone (PlayerConnection swaps in the file). */
    fun offlineRows(map: Map<String, com.mateof.tfm.data.offline.OfflineTrack>): List<MusicTrack> =
        map.values.sortedByDescending { it.addedAt }.map { o ->
            val ch = com.mateof.tfm.data.repo.TrackKeys.parseChannel(o.key)
            val local = com.mateof.tfm.data.repo.TrackKeys.parseLocal(o.key)
            MusicTrack(
                PlayerTrackDto(
                    key = o.key, channelId = ch?.first, fileId = ch?.second, isLocalFile = local != null, filePath = local,
                    fileName = o.fileName, channelName = o.channelName, title = o.title, artist = o.artist, fileSize = o.size
                ),
                listOfNotNull(o.artist ?: o.channelName, com.mateof.tfm.core.Format.bytes(o.size)).joinToString(" · ")
            )
        }

    fun removeOffline(key: String) = offline.store.remove(key)

    fun saveOffline(list: List<MusicTrack>) {
        val n = offline.save(list.mapNotNull { mediaUrls.playerTrack(it.track) })
        _state.update { it.copy(snackbar = if (n == 0) "Ya está todo en el móvil" else "$n pistas guardándose en el móvil") }
    }


    private val _state = MutableStateFlow(MusicUiState())
    val state = _state.asStateFlow()
    val favoriteKeys = playerData.favoriteKeys
    val nowPlaying = player.nowPlaying

    init {
        viewModelScope.launch { playerData.changes.collect { load(refresh = true) } }
    }

    fun setTab(tab: MusicTab) {
        _state.update { it.copy(tab = tab) }
        if (tab != MusicTab.PLAYLISTS && tab != MusicTab.OFFLINE) load()
    }

    fun load(refresh: Boolean = false) {
        if (!playerData.supported) {
            _state.update { it.copy(supported = false, loading = false, refreshing = false) }
            return
        }
        _state.update {
            it.copy(
                supported = true, error = null, refreshing = refresh,
                loading = !refresh && it.favorites.isEmpty() && it.recent.isEmpty()
            )
        }
        viewModelScope.launch {
            runCatching {
                coroutineScope {
                    val fav = async { playerData.favorites() }
                    val rec = async { playerData.history(150) }
                    val top = async { playerData.top(50) }
                    val res = async { runCatching { playerData.resumeList() }.getOrDefault(emptyList()) }
                    MusicUiState(
                        tab = _state.value.tab,
                        favorites = fav.await().map { f ->
                            MusicTrack(f.toTrack(), listOfNotNull(f.artist, f.channelName ?: if (f.isLocalFile) "Local" else null).joinToString(" · "))
                        },
                        // One row per track: the history repeats them on every play.
                        recent = rec.await().distinctBy { it.track.key }.map { h ->
                            MusicTrack(h.track, listOfNotNull(h.track.channelName ?: if (h.track.isLocalFile) "Local" else null, Format.date(h.playedAt)).joinToString(" · "))
                        },
                        top = top.await().map { t ->
                            MusicTrack(t.track, "${t.playCount} reproducciones" + (t.track.channelName?.let { " · $it" } ?: ""))
                        },
                        resume = res.await().map { r ->
                            MusicTrack(
                                r.track,
                                "${Format.duration((r.positionSeconds * 1000).toLong())} de ${Format.duration((r.durationSeconds * 1000).toLong())}",
                                progress = if (r.durationSeconds > 0) (r.positionSeconds / r.durationSeconds).toFloat() else null,
                                positionSeconds = r.positionSeconds
                            )
                        }
                    )
                }
            }.onSuccess { s ->
                _state.update { it.copy(loading = false, refreshing = false, favorites = s.favorites, recent = s.recent, top = s.top, resume = s.resume) }
            }.onFailure { e ->
                _state.update { it.copy(loading = false, refreshing = false, error = e.userMessage()) }
            }
        }
    }

    fun play(list: List<MusicTrack>, index: Int, shuffle: Boolean = false) {
        val tracks = list.mapNotNull { mediaUrls.playerTrack(it.track) }
        if (tracks.isEmpty()) {
            _state.update { it.copy(snackbar = "No se pudo reproducir") }
            return
        }
        val ordered = if (shuffle) tracks.shuffled() else tracks
        player.playQueue(ordered, if (shuffle) 0 else index.coerceIn(0, ordered.size - 1))
    }

    fun toggleFavorite(track: PlayerTrackDto) {
        viewModelScope.launch { playerData.toggleFavorite(track) }
    }

    fun snackbarShown() = _state.update { it.copy(snackbar = null) }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MusicScreen(
    navController: NavHostController,
    vm: MusicViewModel = hiltViewModel(),
    playlistsVm: PlaylistsViewModel = hiltViewModel()
) {
    val state by vm.state.collectAsStateWithLifecycle()
    val playlists by playlistsVm.state.collectAsStateWithLifecycle()
    val favoriteKeys by vm.favoriteKeys.collectAsStateWithLifecycle()
    val nowPlaying by vm.nowPlaying.collectAsStateWithLifecycle()
    val offlineMap by vm.offlineTracks.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    var showCreate by rememberSaveable { mutableStateOf(false) }
    var deleteFor by remember { mutableStateOf<com.mateof.tfm.data.model.PlaylistDto?>(null) }

    LaunchedEffect(Unit) {
        playlistsVm.load()
        if (state.tab != MusicTab.PLAYLISTS) vm.load(refresh = true)
    }
    LaunchedEffect(state.snackbar, playlists.snackbar) {
        (state.snackbar ?: playlists.snackbar)?.let {
            snackbar.showSnackbar(it)
            vm.snackbarShown(); playlistsVm.snackbarShown()
        }
    }

    Scaffold(
        containerColor = Color.Transparent,
        snackbarHost = { SnackbarHost(snackbar) },
        floatingActionButton = {
            if (state.tab == MusicTab.PLAYLISTS) {
                ExtendedFloatingActionButton(
                    onClick = { showCreate = true },
                    icon = { Icon(Icons.Filled.Add, null) },
                    text = { Text("Lista") }
                )
            }
        }
    ) { padding ->
        AuroraBackground(Modifier.fillMaxSize().padding(padding)) {
            Column(Modifier.fillMaxSize()) {
                ScreenHeader("Música", subtitle = "Listas, favoritas e historial") {
                    IconButton(onClick = { navController.navigate(Routes.SEARCH) }) {
                        Icon(Icons.Outlined.Search, "Buscar")
                    }
                    IconButton(onClick = { navController.navigate(Routes.SETTINGS) }) {
                        Icon(Icons.Outlined.Settings, "Ajustes")
                    }
                }
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(MusicTab.entries.filter { it != MusicTab.RESUME || state.resume.isNotEmpty() }) { t ->
                        FilterChip(
                            selected = state.tab == t,
                            onClick = { vm.setTab(t) },
                            label = { Text(t.label) },
                            leadingIcon = {
                                Icon(
                                    when (t) {
                                        MusicTab.PLAYLISTS -> Icons.Outlined.QueueMusic
                                        MusicTab.FAVORITES -> Icons.Filled.Favorite
                                        MusicTab.OFFLINE -> Icons.Outlined.OfflinePin
                                        MusicTab.RECENT -> Icons.Outlined.History
                                        MusicTab.TOP -> Icons.Outlined.TrendingUp
                                        MusicTab.RESUME -> Icons.Outlined.Update
                                    },
                                    null,
                                    Modifier.size(18.dp)
                                )
                            }
                        )
                    }
                }
                Spacer(Modifier.height(4.dp))
                AnimatedContent(
                    targetState = state.tab,
                    transitionSpec = { fadeIn() togetherWith fadeOut() },
                    label = "musicTab",
                    modifier = Modifier.fillMaxSize()
                ) { tab ->
                    when {
                        tab == MusicTab.OFFLINE -> {
                            val rows = vm.offlineRows(offlineMap)
                            if (rows.isEmpty()) EmptyState("Nada guardado en el móvil.\nUsa «Guardar sin conexión» en una canción, una carpeta o una lista.")
                            else TrackList(
                                list = rows,
                                favoriteKeys = favoriteKeys,
                                playingKey = nowPlaying.mediaId,
                                isPlaying = nowPlaying.isPlaying,
                                onPlay = { i -> vm.play(rows, i) },
                                onShuffle = { vm.play(rows, 0, shuffle = true) },
                                onFavorite = { vm.toggleFavorite(it.track) },
                                onRemove = { it.track.key?.let(vm::removeOffline) },
                                header = "${rows.size} pistas · ${com.mateof.tfm.core.Format.bytes(offlineMap.values.sumOf { it.size })}"
                            )
                        }
                        tab == MusicTab.PLAYLISTS -> PlaylistsBody(
                            loading = playlists.loading,
                            error = playlists.error,
                            items = playlists.playlists,
                            onRetry = playlistsVm::load,
                            onOpen = { navController.navigate(Routes.playlist(it.id)) },
                            onDelete = { deleteFor = it }
                        )
                        !state.supported -> EmptyState(
                            "Este servidor no guarda favoritas ni historial.\nActualiza TelegramFileManager para compartirlos con la web."
                        )
                        state.loading -> SkeletonList()
                        state.error != null -> ErrorState(state.error!!, onRetry = { vm.load() })
                        else -> {
                            val list = when (tab) {
                                MusicTab.FAVORITES -> state.favorites
                                MusicTab.RECENT -> state.recent
                                MusicTab.TOP -> state.top
                                else -> state.resume
                            }
                            PullToRefreshBox(
                                isRefreshing = state.refreshing,
                                onRefresh = { vm.load(refresh = true) },
                                modifier = Modifier.fillMaxSize()
                            ) {
                                if (list.isEmpty()) {
                                    EmptyState(
                                        when (tab) {
                                            MusicTab.FAVORITES -> "Aún no tienes favoritas.\nPulsa el corazón en el reproductor."
                                            MusicTab.RECENT, MusicTab.TOP -> "Todavía no has escuchado nada."
                                            else -> "Nada a medias."
                                        }
                                    )
                                } else {
                                    TrackList(
                                        list = list,
                                        favoriteKeys = favoriteKeys,
                                        playingKey = nowPlaying.mediaId,
                                        isPlaying = nowPlaying.isPlaying,
                                        onPlay = { i -> vm.play(list, i) },
                                        onShuffle = { vm.play(list, 0, shuffle = true) },
                                        onFavorite = { vm.toggleFavorite(it.track) },
                                        onSaveOffline = if (tab == MusicTab.FAVORITES) ({ vm.saveOffline(list) }) else null,
                                        offlineKeys = offlineMap.keys
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showCreate) {
        InputDialog(
            title = "Nueva lista",
            label = "Nombre",
            confirmLabel = "Crear",
            onConfirm = playlistsVm::create,
            onDismiss = { showCreate = false }
        )
    }
    deleteFor?.let { pl ->
        ConfirmDialog(
            title = "Eliminar «${pl.name}»",
            text = "La lista se eliminará del servidor.",
            confirmLabel = "Eliminar",
            destructive = true,
            onConfirm = { playlistsVm.delete(pl) },
            onDismiss = { deleteFor = null }
        )
    }
}

@Composable
private fun PlaylistsBody(
    loading: Boolean,
    error: String?,
    items: List<com.mateof.tfm.data.model.PlaylistDto>,
    onRetry: () -> Unit,
    onOpen: (com.mateof.tfm.data.model.PlaylistDto) -> Unit,
    onDelete: (com.mateof.tfm.data.model.PlaylistDto) -> Unit
) {
    when {
        loading && items.isEmpty() -> SkeletonList()
        error != null -> ErrorState(error, onRetry = onRetry)
        items.isEmpty() -> EmptyState("No hay listas todavía.\nCrea una con el botón +.")
        else -> LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 96.dp)) {
            itemsIndexed(items, key = { _, it -> it.id }) { i, pl ->
                val interaction = rememberInteraction()
                val tints = listOf(TfmTheme.colors.audio, TfmTheme.colors.photo, TfmTheme.colors.video, TfmTheme.colors.archive)
                Row(
                    Modifier
                        .fillMaxWidth()
                        .animateItem()
                        .padding(horizontal = 8.dp, vertical = 2.dp)
                        .pressScale(interaction, 0.98f)
                        .clip(MaterialTheme.shapes.medium)
                        .clickable(interactionSource = interaction, indication = ripple()) { onOpen(pl) }
                        .padding(horizontal = 8.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconTile(Icons.Outlined.LibraryMusic, tints[i % tints.size], size = 56.dp, iconSize = 28.dp)
                    Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
                        Text(pl.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(
                            "${pl.trackCount} pistas · ${Format.date(pl.dateModified).substringBefore(' ')}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    IconButton(onClick = { onDelete(pl) }) {
                        Icon(Icons.Outlined.Delete, "Eliminar", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}

@Composable
private fun TrackList(
    list: List<MusicTrack>,
    favoriteKeys: Set<String>,
    playingKey: String?,
    isPlaying: Boolean,
    onPlay: (Int) -> Unit,
    onShuffle: () -> Unit,
    onFavorite: (MusicTrack) -> Unit,
    onSaveOffline: (() -> Unit)? = null,
    onRemove: ((MusicTrack) -> Unit)? = null,
    offlineKeys: Set<String> = emptySet(),
    header: String? = null
) {
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp)) {
        if (header != null) item(key = "header") {
            Text(header, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp))
        }
        item(key = "actions") {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (onSaveOffline != null) {
                    IconButton(onClick = onSaveOffline) { Icon(Icons.Outlined.OfflinePin, "Guardar todas en el móvil") }
                }
                FilledTonalButton(onClick = { onPlay(0) }) {
                    Icon(Icons.Filled.PlayArrow, null, Modifier.size(18.dp))
                    Text("Reproducir", Modifier.padding(start = 6.dp))
                }
                FilledTonalButton(onClick = onShuffle) {
                    Icon(Icons.Filled.Shuffle, null, Modifier.size(18.dp))
                    Text("Aleatorio", Modifier.padding(start = 6.dp))
                }
            }
        }
        itemsIndexed(list, key = { i, t -> "${t.track.key}:$i" }) { i, t ->
            val key = t.track.key
            val playing = key != null && key == playingKey
            val interaction = rememberInteraction()
            Row(
                Modifier
                    .fillMaxWidth()
                    .animateItem()
                    .padding(horizontal = 8.dp, vertical = 1.dp)
                    .pressScale(interaction, 0.98f)
                    .clip(MaterialTheme.shapes.medium)
                    .background(if (playing) MaterialTheme.colorScheme.primary.copy(alpha = 0.1f) else Color.Transparent)
                    .clickable(interactionSource = interaction, indication = ripple()) { onPlay(i) }
                    .padding(horizontal = 8.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(contentAlignment = Alignment.Center) {
                    IconTile(Icons.Outlined.LibraryMusic, TfmTheme.colors.audio, size = 46.dp)
                    if (playing) {
                        Box(
                            Modifier.size(46.dp).clip(MaterialTheme.shapes.small).background(Color.Black.copy(alpha = 0.45f)),
                            contentAlignment = Alignment.Center
                        ) { EqualizerBars(color = Color.White, animate = isPlaying) }
                    }
                }
                Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
                    Text(
                        t.track.title?.takeIf { it.isNotBlank() } ?: t.track.fileName ?: "Pista",
                        style = MaterialTheme.typography.bodyLarge,
                        color = if (playing) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        t.subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    t.progress?.let { ProgressLine(it, Modifier.padding(top = 6.dp), track = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.1f)) }
                }
                if (key != null && key in offlineKeys && onRemove == null) {
                    Icon(Icons.Outlined.OfflinePin, "En el móvil", tint = TfmTheme.colors.success, modifier = Modifier.size(16.dp))
                }
                if (onRemove != null) {
                    IconButton(onClick = { onRemove(t) }) { Icon(Icons.Outlined.Delete, "Quitar del móvil", tint = MaterialTheme.colorScheme.onSurfaceVariant) }
                }
                val fav = key != null && key in favoriteKeys
                IconButton(onClick = { onFavorite(t) }) {
                    Icon(
                        if (fav) Icons.Filled.Favorite else androidx.compose.material.icons.Icons.Filled.Favorite,
                        if (fav) "Quitar de favoritas" else "Añadir a favoritas",
                        tint = if (fav) Color(0xFFFF5C8A) else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f),
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }
    }
}
