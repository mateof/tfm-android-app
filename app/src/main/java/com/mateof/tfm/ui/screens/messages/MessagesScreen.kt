package com.mateof.tfm.ui.screens.messages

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
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.InsertDriveFile
import androidx.compose.material.icons.automirrored.outlined.Message
import androidx.compose.material.icons.outlined.Audiotrack
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.CloudDownload
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.Movie
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.navigation.NavHostController
import com.mateof.tfm.core.Format
import com.mateof.tfm.core.apiCall
import com.mateof.tfm.core.userMessage
import com.mateof.tfm.data.api.ChannelsApi
import com.mateof.tfm.data.api.TransfersApi
import com.mateof.tfm.data.model.ChannelMessageDto
import com.mateof.tfm.data.model.DownloadMessagesRequest
import com.mateof.tfm.data.model.Feature
import com.mateof.tfm.data.repo.MediaUrls
import com.mateof.tfm.data.repo.ServerCapabilities
import com.mateof.tfm.playback.PlayerConnection
import com.mateof.tfm.ui.components.AuroraBackground
import com.mateof.tfm.ui.components.Chiplet
import com.mateof.tfm.ui.components.EmptyState
import com.mateof.tfm.ui.components.ErrorState
import com.mateof.tfm.ui.components.RemoteImage
import com.mateof.tfm.ui.components.SkeletonList
import com.mateof.tfm.ui.components.pressScale
import com.mateof.tfm.ui.components.rememberInteraction
import com.mateof.tfm.ui.nav.Routes
import com.mateof.tfm.ui.screens.files.PlayAction
import com.mateof.tfm.ui.theme.TfmTheme
import com.mateof.tfm.util.VideoPlayers
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

/** What the list shows: the plain recent history, or a Telegram search by kind. */
enum class MessageKind(val label: String, val kind: String?) {
    RECENT("Con adjuntos", null),
    ALL("Todos", null),
    MEDIA("Fotos y vídeos", "media"),
    AUDIO("Audio", "audio"),
    DOCUMENTS("Documentos", "documents"),
    VOICE("Notas de voz", "voice")
}

data class MessagesUiState(
    val loading: Boolean = true,
    val loadingMore: Boolean = false,
    val error: String? = null,
    val messages: List<ChannelMessageDto> = emptyList(),
    val kind: MessageKind = MessageKind.RECENT,
    val query: String = "",
    val nextOffsetId: Long? = null,
    val total: Long? = null,
    val hasMore: Boolean = false,
    val canSearch: Boolean = false,
    val canPlay: Boolean = false,
    val snackbar: String? = null,
    val channelName: String = ""
)

@HiltViewModel
class MessagesViewModel @Inject constructor(
    savedState: SavedStateHandle,
    private val channelsApi: ChannelsApi,
    private val transfersApi: TransfersApi,
    private val capabilities: ServerCapabilities,
    private val mediaUrls: MediaUrls,
    private val player: PlayerConnection,
    private val videoPlayers: VideoPlayers
) : ViewModel() {

    val channelId: String = savedState.get<String>("channelId") ?: ""

    private val _state = MutableStateFlow(
        MessagesUiState(channelName = savedState.get<String>("name") ?: "")
    )
    val state = _state.asStateFlow()

    init {
        viewModelScope.launch {
            val f = capabilities.refresh()
            _state.update { it.copy(canSearch = Feature.MESSAGES_BROWSE in f, canPlay = Feature.MESSAGES_CONTENT in f) }
        }
        load()
    }

    private val usesSearch: Boolean
        get() = _state.value.kind.kind != null || _state.value.query.isNotBlank()

    fun load(more: Boolean = false) {
        val s = _state.value
        if (more && !s.hasMore) return
        _state.update { it.copy(loading = !more, loadingMore = more, error = null) }
        viewModelScope.launch {
            runCatching {
                if (usesSearch) {
                    val page = apiCall {
                        channelsApi.searchMessages(
                            channelId,
                            q = s.query.trim().ifBlank { null },
                            kind = s.kind.kind,
                            offsetId = if (more) s.nextOffsetId else null
                        )
                    }
                    Triple(page.items, page.nextOffsetId, page.total)
                } else {
                    val list = apiCall {
                        channelsApi.messages(
                            channelId,
                            limit = 50,
                            offset = if (more) s.messages.size else 0,
                            onlyMedia = s.kind == MessageKind.RECENT
                        )
                    }
                    Triple(list, if (list.size >= 50) -1L else null, null)
                }
            }.onSuccess { (list, next, total) ->
                _state.update {
                    it.copy(
                        loading = false,
                        loadingMore = false,
                        messages = if (more) (it.messages + list).distinctBy { m -> m.id } else list,
                        nextOffsetId = next,
                        hasMore = next != null,
                        total = total
                    )
                }
            }.onFailure { e ->
                _state.update { it.copy(loading = false, loadingMore = false, error = e.userMessage()) }
            }
        }
    }

    fun setKind(kind: MessageKind) {
        _state.update { it.copy(kind = kind) }
        load()
    }

    fun setQuery(q: String) = _state.update { it.copy(query = q) }

    fun open(message: ChannelMessageDto): PlayAction {
        if (!_state.value.canPlay || !message.hasMedia) return PlayAction.None
        val name = message.fileName ?: message.title ?: "Mensaje ${message.id}"
        return when (message.mediaType?.lowercase()) {
            "audio" -> {
                val audios = _state.value.messages.filter { it.mediaType.equals("audio", true) }
                val tracks = audios.mapNotNull { mediaUrls.messageTrack(it, channelId, _state.value.channelName) }
                player.playQueue(tracks, audios.indexOfFirst { it.id == message.id }.coerceAtLeast(0))
                PlayAction.AudioStarted
            }
            "video" -> {
                val url = mediaUrls.messageContent(channelId, message.id) ?: return PlayAction.None
                if (videoPlayers.launchExternal(url, name)) PlayAction.HandedOff else PlayAction.OpenVideo(url, name)
            }
            "photo" -> mediaUrls.messageContent(channelId, message.id)?.let { PlayAction.OpenImage(it, name) } ?: PlayAction.None
            else -> PlayAction.None
        }
    }

    fun downloadMessage(message: ChannelMessageDto) {
        val chatId = channelId.toLongOrNull() ?: return
        viewModelScope.launch {
            runCatching {
                apiCall {
                    transfersApi.downloadMessages(DownloadMessagesRequest(chatId = chatId, messageIds = listOf(message.id)))
                }
            }.onSuccess {
                _state.update { it.copy(snackbar = "Descarga encolada (ver Transfers)") }
            }.onFailure { e ->
                _state.update { it.copy(snackbar = e.userMessage()) }
            }
        }
    }

    fun snackbarShown() = _state.update { it.copy(snackbar = null) }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MessagesScreen(navController: NavHostController, vm: MessagesViewModel = hiltViewModel()) {
    val state by vm.state.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    var searching by rememberSaveable { mutableStateOf(false) }
    val keyboard = LocalSoftwareKeyboardController.current
    val urls = com.mateof.tfm.ui.screens.channels.rememberMediaUrls()

    LaunchedEffect(state.snackbar) {
        state.snackbar?.let {
            snackbarHostState.showSnackbar(it)
            vm.snackbarShown()
        }
    }

    Scaffold(
        containerColor = Color.Transparent,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent),
                title = {
                    Column {
                        Text(
                            state.channelName.ifBlank { "Mensajes" },
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            style = MaterialTheme.typography.titleMedium
                        )
                        Text(
                            state.total?.let { "$it mensajes en Telegram" } ?: "Historial de Telegram",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                navigationIcon = {
                    IconButton(onClick = { navController.popBackStack() }) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, "Atrás")
                    }
                },
                actions = {
                    if (state.canSearch) {
                        IconButton(onClick = {
                            searching = !searching
                            if (!searching && state.query.isNotBlank()) { vm.setQuery(""); vm.load() }
                        }) {
                            Icon(if (searching) Icons.Outlined.Close else Icons.Outlined.Search, "Buscar en el chat")
                        }
                    }
                }
            )
        }
    ) { padding ->
        AuroraBackground(Modifier.fillMaxSize()) {
            Column(modifier = Modifier.fillMaxSize().padding(padding)) {
                if (searching) {
                    OutlinedTextField(
                        value = state.query,
                        onValueChange = vm::setQuery,
                        placeholder = { Text("Texto o nombre de fichero…") },
                        leadingIcon = { Icon(Icons.Outlined.Search, null) },
                        singleLine = true,
                        shape = MaterialTheme.shapes.extraLarge,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(onSearch = { keyboard?.hide(); vm.load() }),
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)
                    )
                }
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(MessageKind.entries.filter { it.kind == null || state.canSearch }) { k ->
                        FilterChip(selected = state.kind == k, onClick = { vm.setKind(k) }, label = { Text(k.label) })
                    }
                }

                when {
                    state.loading -> SkeletonList(rows = 8, leadingSize = 56.dp)
                    state.error != null -> ErrorState(state.error!!, onRetry = { vm.load() })
                    state.messages.isEmpty() -> EmptyState("Sin mensajes")
                    else -> LazyColumn(modifier = Modifier.fillMaxSize()) {
                        items(state.messages, key = { it.id }) { message ->
                            MessageRow(
                                message = message,
                                thumbnailUrl = if (state.canPlay && message.hasMedia && message.mediaType in setOf("photo", "video"))
                                    urls.messageThumbnail(vm.channelId, message.id) else null,
                                modifier = Modifier.animateItem(),
                                onOpen = {
                                    when (val a = vm.open(message)) {
                                        is PlayAction.OpenVideo -> navController.navigate(Routes.video(a.url, a.title))
                                        is PlayAction.OpenImage -> navController.navigate(Routes.image(a.url, a.title))
                                        else -> Unit
                                    }
                                },
                                onDownload = { vm.downloadMessage(message) }
                            )
                        }
                        if (state.hasMore) {
                            item {
                                TextButton(
                                    onClick = { vm.load(more = true) },
                                    enabled = !state.loadingMore,
                                    modifier = Modifier.fillMaxWidth().padding(8.dp)
                                ) {
                                    Text(if (state.loadingMore) "Cargando…" else "Cargar más")
                                }
                            }
                        }
                        item { Spacer(Modifier.height(24.dp)) }
                    }
                }
            }
        }
    }
}

@Composable
private fun MessageRow(
    message: ChannelMessageDto,
    thumbnailUrl: String?,
    modifier: Modifier = Modifier,
    onOpen: () -> Unit,
    onDownload: () -> Unit
) {
    val c = TfmTheme.colors
    val (icon, tint) = when (message.mediaType?.lowercase()) {
        "audio" -> Icons.Outlined.Audiotrack to c.audio
        "video" -> Icons.Outlined.Movie to c.video
        "photo" -> Icons.Outlined.Image to c.photo
        "document" -> Icons.AutoMirrored.Outlined.InsertDriveFile to c.archive
        else -> Icons.AutoMirrored.Outlined.Message to MaterialTheme.colorScheme.onSurfaceVariant
    }
    val interaction = rememberInteraction()
    Row(
        modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 2.dp)
            .pressScale(interaction, 0.98f)
            .clickable(interactionSource = interaction, indication = ripple(), onClick = onOpen)
            .padding(horizontal = 8.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        RemoteImage(
            url = thumbnailUrl,
            fallbackIcon = icon,
            tint = tint,
            modifier = Modifier.size(56.dp)
        ) {
            message.duration?.takeIf { it > 0 }?.let {
                Chiplet(
                    Format.duration(it * 1000L),
                    Modifier.align(Alignment.BottomEnd).padding(3.dp)
                )
            }
        }
        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
            val title = message.title?.takeIf { it.isNotBlank() }
                ?: message.fileName
                ?: message.text?.take(140)?.ifBlank { null }
                ?: "(mensaje)"
            Text(
                title,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                listOfNotNull(
                    message.performer?.takeIf { it.isNotBlank() },
                    Format.date(message.date),
                    message.fileSize?.let { Format.bytes(it) },
                    message.from
                ).joinToString(" · "),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if ((message.fileName != null || message.title != null) && !message.text.isNullOrBlank()) {
                Text(
                    message.text,
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 2.dp)
                )
            }
        }
        if (message.hasMedia) {
            Box {
                IconButton(onClick = onDownload) {
                    Icon(Icons.Outlined.CloudDownload, "Descargar al servidor", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}
