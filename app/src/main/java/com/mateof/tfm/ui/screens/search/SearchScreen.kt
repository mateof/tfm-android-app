package com.mateof.tfm.ui.screens.search

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Storage
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.navigation.NavHostController
import com.mateof.tfm.core.Format
import com.mateof.tfm.core.apiCall
import com.mateof.tfm.core.userMessage
import com.mateof.tfm.data.api.SearchApi
import com.mateof.tfm.data.model.ApiFileDto
import com.mateof.tfm.data.model.Feature
import com.mateof.tfm.data.model.GlobalSearchDto
import com.mateof.tfm.data.repo.MediaUrls
import com.mateof.tfm.data.repo.ServerCapabilities
import com.mateof.tfm.playback.PlayerConnection
import com.mateof.tfm.ui.components.AuroraBackground
import com.mateof.tfm.ui.components.EmptyState
import com.mateof.tfm.ui.components.ErrorState
import com.mateof.tfm.ui.components.FileRow
import com.mateof.tfm.ui.components.RemoteImage
import com.mateof.tfm.ui.components.SkeletonList
import com.mateof.tfm.ui.nav.Routes
import com.mateof.tfm.ui.screens.channels.rememberMediaUrls
import com.mateof.tfm.ui.screens.files.PlayAction
import com.mateof.tfm.ui.theme.TfmTheme
import com.mateof.tfm.util.MediaLauncher
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

private val FILTERS = listOf(
    "all" to "Todo", "audio" to "Audio", "video" to "Vídeo",
    "photo" to "Fotos", "document" to "Documentos", "archive" to "Comprimidos"
)

data class SearchUiState(
    val query: String = "",
    val filter: String = "all",
    val loading: Boolean = false,
    val error: String? = null,
    val result: GlobalSearchDto? = null,
    val supported: Boolean = true
) {
    val total: Int get() = (result?.channels?.sumOf { it.files.size } ?: 0) + (result?.local?.size ?: 0)
}

@HiltViewModel
class SearchViewModel @Inject constructor(
    private val api: SearchApi,
    private val capabilities: ServerCapabilities,
    private val mediaUrls: MediaUrls,
    private val launcher: MediaLauncher,
    private val player: PlayerConnection
) : ViewModel() {

    private val _state = MutableStateFlow(SearchUiState())
    val state = _state.asStateFlow()
    private var job: Job? = null

    init {
        viewModelScope.launch {
            val features = capabilities.refresh()
            // An empty set means the server is too old to tell; the request will say.
            _state.update { it.copy(supported = features.isEmpty() || Feature.SEARCH in features) }
        }
    }

    fun setQuery(q: String) {
        _state.update { it.copy(query = q) }
        search(debounce = true)
    }

    fun setFilter(f: String) {
        _state.update { it.copy(filter = f) }
        search(debounce = false)
    }

    fun search(debounce: Boolean = false) {
        job?.cancel()
        val q = _state.value.query.trim()
        if (q.length < 2) {
            _state.update { it.copy(loading = false, result = null, error = null) }
            return
        }
        job = viewModelScope.launch {
            if (debounce) delay(400)
            _state.update { it.copy(loading = true, error = null) }
            runCatching { apiCall { api.search(q, _state.value.filter) } }
                .onSuccess { r -> _state.update { it.copy(loading = false, result = r) } }
                .onFailure { e -> _state.update { it.copy(loading = false, error = e.userMessage()) } }
        }
    }

    /** Audio plays with the other audio results of the same channel as its queue. */
    fun open(file: ApiFileDto, channelId: String?, channelName: String?): PlayAction {
        return when (file.category?.lowercase()) {
            "audio" -> {
                val siblings = if (channelId != null) {
                    _state.value.result?.channels?.firstOrNull { it.channelId == channelId }?.files.orEmpty()
                } else _state.value.result?.local.orEmpty()
                val audios = siblings.filter { it.category.equals("audio", true) }
                val tracks = audios.mapNotNull {
                    if (channelId != null) mediaUrls.channelTrack(it, channelId, channelName) else mediaUrls.localTrack(it)
                }
                if (tracks.isEmpty()) return PlayAction.None
                player.playQueue(tracks, audios.indexOfFirst { it.id == file.id }.coerceAtLeast(0))
                PlayAction.AudioStarted
            }
            "video" -> if (channelId != null) launcher.video(file, channelId) else {
                val url = mediaUrls.withKey(file.downloadUrl ?: file.streamUrl)
                if (url != null) PlayAction.OpenVideo(url, file.name) else PlayAction.None
            }
            "photo" -> launcher.photo(file)
            else -> PlayAction.None
        }
    }
}

@Composable
fun SearchScreen(navController: NavHostController, vm: SearchViewModel = hiltViewModel()) {
    val state by vm.state.collectAsStateWithLifecycle()
    val urls = rememberMediaUrls()
    val focus = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current

    LaunchedEffect(Unit) { focus.requestFocus() }

    val handle: (ApiFileDto, String?, String?) -> Unit = { file, channelId, channelName ->
        when (val a = vm.open(file, channelId, channelName)) {
            is PlayAction.OpenVideo -> navController.navigate(Routes.video(a.url, a.title, a.channelId, a.fileId))
            is PlayAction.OpenImage -> navController.navigate(Routes.image(a.url, a.title))
            PlayAction.None -> if (channelId != null) {
                // Anything else: open the folder that holds it.
                navController.navigate(Routes.files(channelId, channelName ?: "", file.path ?: "/"))
            } else navController.navigate(Routes.LOCAL)
            else -> Unit
        }
    }

    AuroraBackground(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            Row(
                Modifier.fillMaxWidth().padding(start = 4.dp, end = 12.dp, top = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = { navController.popBackStack() }) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, "Atrás")
                }
                OutlinedTextField(
                    value = state.query,
                    onValueChange = vm::setQuery,
                    placeholder = { Text("Buscar en todos los canales…") },
                    leadingIcon = { Icon(Icons.Outlined.Search, null) },
                    trailingIcon = {
                        if (state.query.isNotEmpty()) {
                            IconButton(onClick = { vm.setQuery("") }) { Icon(Icons.Outlined.Close, "Borrar") }
                        }
                    },
                    singleLine = true,
                    shape = MaterialTheme.shapes.extraLarge,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { keyboard?.hide(); vm.search() }),
                    modifier = Modifier.weight(1f).focusRequester(focus)
                )
            }
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(FILTERS) { (value, label) ->
                    FilterChip(selected = state.filter == value, onClick = { vm.setFilter(value) }, label = { Text(label) })
                }
            }
            val result = state.result
            when {
                !state.supported -> EmptyState("Este servidor no tiene búsqueda global.\nActualiza TelegramFileManager.")
                state.loading && result == null -> SkeletonList()
                state.error != null -> ErrorState(state.error!!, onRetry = { vm.search() })
                state.query.trim().length < 2 -> EmptyState("Escribe al menos dos letras para buscar\nen todos los canales y en el almacenamiento local.")
                result == null -> Unit
                state.total == 0 -> EmptyState("Sin resultados para «${state.query.trim()}»")
                else -> LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp)) {
                    item(key = "summary") {
                        Text(
                            "${state.total} resultados" + if (result.truncated) " (se muestran los primeros)" else "",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp)
                        )
                    }
                    result.channels.forEach { group ->
                        item(key = "h:${group.channelId}") {
                            GroupHeader(
                                title = group.channelName ?: group.channelId,
                                count = group.files.size,
                                imageUrl = group.channelId.toLongOrNull()?.let { urls.channelImage(it) }
                            )
                        }
                        items(group.files, key = { "${group.channelId}:${it.id}" }) { f ->
                            FileRow(
                                file = f,
                                subtitle = listOfNotNull(f.path?.takeIf { it != "/" }, f.sizeText ?: Format.bytes(f.size)).joinToString(" · "),
                                thumbnailUrl = urls.thumbnail(f),
                                onClick = { handle(f, group.channelId, group.channelName) }
                            )
                        }
                    }
                    if (result.local.isNotEmpty()) {
                        item(key = "h:local") { GroupHeader("Almacenamiento local", result.local.size, null, local = true) }
                        items(result.local, key = { "local:${it.id}" }) { f ->
                            FileRow(
                                file = f,
                                subtitle = f.id.substringBeforeLast('/', "").ifBlank { f.sizeText ?: "" },
                                onClick = { handle(f, null, null) }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun GroupHeader(title: String, count: Int, imageUrl: String?, local: Boolean = false) {
    Row(
        Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        RemoteImage(
            url = imageUrl,
            fallbackIcon = if (local) Icons.Outlined.Storage else Icons.Outlined.Search,
            tint = TfmTheme.colors.folder,
            shape = androidx.compose.foundation.shape.CircleShape,
            modifier = Modifier.size(28.dp)
        )
        Text(
            title,
            style = MaterialTheme.typography.titleSmall,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f).padding(horizontal = 10.dp)
        )
        Text("$count", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
