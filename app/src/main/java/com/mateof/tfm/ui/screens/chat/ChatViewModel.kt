package com.mateof.tfm.ui.screens.chat

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.mateof.tfm.core.apiCall
import com.mateof.tfm.core.userMessage
import com.mateof.tfm.data.api.ChannelsApi
import com.mateof.tfm.data.api.TransfersApi
import com.mateof.tfm.data.model.ChannelMessageDto
import com.mateof.tfm.data.model.ChatTopicDto
import com.mateof.tfm.data.model.ChatWindowDto
import com.mateof.tfm.data.model.DownloadMessagesRequest
import com.mateof.tfm.data.model.Feature
import com.mateof.tfm.data.model.MessageCountsDto
import com.mateof.tfm.data.repo.MediaUrls
import com.mateof.tfm.data.repo.ServerCapabilities
import com.mateof.tfm.playback.PlayerConnection
import com.mateof.tfm.ui.screens.files.PlayAction
import com.mateof.tfm.util.VideoPlayers
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

enum class ChatView { MESSAGES, MEDIA }

/** Kinds of `messages/search?kind=`, in the order the media browser shows them. */
enum class MediaKind(val kind: String, val label: String, val grid: Boolean) {
    PHOTOS("photos", "Fotos", true),
    VIDEOS("videos", "Vídeos", true),
    AUDIO("audio", "Audio", false),
    VOICE("voice", "Voz", false),
    DOCUMENTS("documents", "Documentos", false),
    GIFS("gifs", "GIF", true),
    LINKS("links", "Enlaces", false);

    fun count(c: MessageCountsDto): Long = when (this) {
        PHOTOS -> c.photos
        VIDEOS -> c.videos
        AUDIO -> c.audio
        VOICE -> c.voice
        DOCUMENTS -> c.documents
        GIFS -> c.gifs
        LINKS -> c.links
    }
}

data class ChatUiState(
    val channelName: String = "",
    // Set when the chat shows one topic of a group with topics.
    val topicTitle: String? = null,
    // Non-null while a group with topics shows its topic list instead of the history.
    val topics: List<ChatTopicDto>? = null,
    val view: ChatView = ChatView.MESSAGES,
    // Oldest first.
    val messages: List<ChannelMessageDto> = emptyList(),
    val hasOlder: Boolean = false,
    val hasNewer: Boolean = false,
    val loading: Boolean = true,
    val loadingOlder: Boolean = false,
    val loadingNewer: Boolean = false,
    val error: String? = null,
    val highlightId: Long? = null,
    // Search: ids of the matches, newest first, and the one being shown.
    val searchOpen: Boolean = false,
    val query: String = "",
    val searching: Boolean = false,
    val results: List<Long> = emptyList(),
    val resultIndex: Int = -1,
    val resultTotal: Long = 0,
    val selection: Set<Long> = emptySet(),
    val canPlay: Boolean = false,
    val canBrowse: Boolean = false,
    // Media browser.
    val counts: MessageCountsDto? = null,
    val mediaKind: MediaKind? = null,
    val media: List<ChannelMessageDto> = emptyList(),
    val mediaNext: Long? = null,
    val mediaLoading: Boolean = false,
    val snackbar: String? = null
)

/** A request to bring a message into view; the nonce makes repeats count. */
data class ScrollRequest(val messageId: Long, val nonce: Int)

@HiltViewModel
class ChatViewModel @Inject constructor(
    savedState: SavedStateHandle,
    private val api: ChannelsApi,
    private val transfersApi: TransfersApi,
    private val capabilities: ServerCapabilities,
    private val mediaUrls: MediaUrls,
    private val player: PlayerConnection,
    private val videoPlayers: VideoPlayers
) : ViewModel() {

    val channelId: String = savedState.get<String>("channelId") ?: ""
    /** The topic shown, in a group with topics; null is the whole chat. */
    val topicId: Int? = savedState.get<String>("topic")?.toIntOrNull()
    private val startAt: Long? = savedState.get<String>("message")?.toLongOrNull()
    // A message to show or a topic already chosen skip the topic list; so does
    // a channel known not to be a group with topics (or opened as a whole group).
    private val mayListTopics = topicId == null && startAt == null &&
        savedState.get<String>("forum")?.toBooleanStrictOrNull() != false
    private var topicsChecked = false
    private var oldestId: Long? = null
    private var newestId: Long? = null
    private var nonce = 0
    private var searchNext: Long? = null
    private var searchJob: Job? = null

    private val _state = MutableStateFlow(
        ChatUiState(
            channelName = savedState.get<String>("name") ?: "",
            topicTitle = savedState.get<String>("topicTitle")?.takeIf { topicId != null && it.isNotBlank() }
        )
    )
    val state = _state.asStateFlow()

    private val _scroll = MutableSharedFlow<ScrollRequest>(extraBufferCapacity = 4)
    val scroll = _scroll.asSharedFlow()

    init {
        viewModelScope.launch {
            val f = capabilities.refresh()
            _state.update { it.copy(canPlay = Feature.MESSAGES_CONTENT in f, canBrowse = Feature.MESSAGES_BROWSE in f) }
            if (mayListTopics) listTopicsOrLoad(f)
        }
        if (!mayListTopics) {
            if (startAt != null) loadAround(startAt) else loadLatest()
        }
    }

    // ----------------------------------------------------------------- topics

    /** A group with topics opens on its topic list; any other chat (empty list) on its history. */
    private fun listTopicsOrLoad(features: Set<String>) {
        if (Feature.MESSAGES_TOPICS !in features) {
            topicsChecked = true
            loadLatest()
            return
        }
        _state.update { it.copy(loading = true, error = null) }
        viewModelScope.launch {
            runCatching { apiCall { api.topics(channelId) } }
                .onSuccess { topics ->
                    topicsChecked = true
                    if (topics.isEmpty()) loadLatest()
                    else _state.update { it.copy(topics = topics, loading = false, error = null) }
                }
                .onFailure { e -> _state.update { it.copy(loading = false, error = e.userMessage()) } }
        }
    }

    fun retry() {
        if (mayListTopics && !topicsChecked) listTopicsOrLoad(capabilities.features.value) else loadLatest()
    }

    // ---------------------------------------------------------------- history

    private fun apply(window: ChatWindowDto, replace: Boolean, older: Boolean) {
        val incoming = window.items.reversed()
        _state.update { s ->
            val merged = when {
                replace -> incoming
                older -> incoming + s.messages
                else -> s.messages + incoming
            }.distinctBy { it.id }
            s.copy(
                messages = merged,
                hasOlder = if (replace || older) window.hasOlder else s.hasOlder,
                hasNewer = if (replace || !older) window.hasNewer else s.hasNewer,
                loading = false, loadingOlder = false, loadingNewer = false, error = null
            )
        }
        if (replace || older) window.oldestId?.let { oldestId = it }
        if (replace || !older) window.newestId?.let { newestId = it }
    }

    fun loadLatest() {
        _state.update { it.copy(loading = true, error = null, highlightId = null) }
        viewModelScope.launch {
            runCatching { apiCall { api.messagesWindow(channelId, topicId = topicId) } }
                .onSuccess { w ->
                    apply(w, replace = true, older = false)
                    w.items.firstOrNull()?.let { _scroll.tryEmit(ScrollRequest(it.id, ++nonce)) }
                }
                .onFailure { e -> _state.update { it.copy(loading = false, error = e.userMessage()) } }
        }
    }

    private fun loadAround(id: Long) {
        _state.update { it.copy(loading = it.messages.isEmpty(), error = null) }
        viewModelScope.launch {
            runCatching { apiCall { api.messagesWindow(channelId, around = id, topicId = topicId) } }
                .onSuccess { w ->
                    apply(w, replace = true, older = false)
                    _state.update { it.copy(highlightId = id) }
                    _scroll.tryEmit(ScrollRequest(id, ++nonce))
                }
                .onFailure { e -> _state.update { it.copy(loading = false, error = e.userMessage()) } }
        }
    }

    fun loadOlder() {
        val s = _state.value
        val before = oldestId ?: return
        if (!s.hasOlder || s.loadingOlder || s.loading) return
        _state.update { it.copy(loadingOlder = true) }
        viewModelScope.launch {
            runCatching { apiCall { api.messagesWindow(channelId, before = before, topicId = topicId) } }
                .onSuccess { apply(it, replace = false, older = true) }
                .onFailure { _state.update { it.copy(loadingOlder = false) } }
        }
    }

    fun loadNewer() {
        val s = _state.value
        val after = newestId ?: return
        if (!s.hasNewer || s.loadingNewer || s.loading) return
        _state.update { it.copy(loadingNewer = true) }
        viewModelScope.launch {
            runCatching { apiCall { api.messagesWindow(channelId, after = after, topicId = topicId) } }
                .onSuccess { apply(it, replace = false, older = false) }
                .onFailure { _state.update { it.copy(loadingNewer = false) } }
        }
    }

    /** Brings a message into view, loading the part of the history around it if needed. */
    fun goTo(id: Long) {
        _state.update { it.copy(view = ChatView.MESSAGES, highlightId = id) }
        if (_state.value.messages.any { it.id == id }) _scroll.tryEmit(ScrollRequest(id, ++nonce))
        else loadAround(id)
    }

    fun goToLatest() {
        if (_state.value.hasNewer) loadLatest()
        else _state.value.messages.lastOrNull()?.let { _scroll.tryEmit(ScrollRequest(it.id, ++nonce)) }
    }

    // ----------------------------------------------------------------- search

    fun setSearchOpen(open: Boolean) {
        _state.update {
            if (open) it.copy(searchOpen = true)
            else it.copy(searchOpen = false, query = "", results = emptyList(), resultIndex = -1, resultTotal = 0)
        }
    }

    fun setQuery(q: String) = _state.update { it.copy(query = q) }

    fun search() {
        val q = _state.value.query.trim()
        if (q.isEmpty()) return
        searchJob?.cancel()
        _state.update { it.copy(searching = true, results = emptyList(), resultIndex = -1) }
        searchJob = viewModelScope.launch {
            runCatching { apiCall { api.searchMessages(channelId, q = q, topicId = topicId) } }
                .onSuccess { page ->
                    searchNext = page.nextOffsetId
                    val ids = page.items.map { it.id }
                    _state.update {
                        it.copy(searching = false, results = ids, resultTotal = page.total, resultIndex = if (ids.isEmpty()) -1 else 0,
                            snackbar = if (ids.isEmpty()) "Sin resultados" else null)
                    }
                    ids.firstOrNull()?.let { goTo(it) }
                }
                .onFailure { e -> _state.update { it.copy(searching = false, snackbar = e.userMessage()) } }
        }
    }

    /** Older match (results are newest first). */
    fun nextResult() {
        val s = _state.value
        val i = s.resultIndex + 1
        if (i < s.results.size) {
            _state.update { it.copy(resultIndex = i) }
            goTo(s.results[i])
            return
        }
        val offset = searchNext ?: return
        viewModelScope.launch {
            runCatching { apiCall { api.searchMessages(channelId, q = s.query.trim(), offsetId = offset, topicId = topicId) } }
                .onSuccess { page ->
                    searchNext = page.nextOffsetId
                    val more = page.items.map { it.id }
                    if (more.isEmpty()) return@onSuccess
                    _state.update { it.copy(results = it.results + more, resultIndex = i) }
                    goTo(more.first())
                }
        }
    }

    fun previousResult() {
        val s = _state.value
        val i = s.resultIndex - 1
        if (i < 0) return
        _state.update { it.copy(resultIndex = i) }
        goTo(s.results[i])
    }

    // -------------------------------------------------------------- selection

    fun toggleSelection(m: ChannelMessageDto) {
        if (!m.hasMedia) return
        _state.update { s -> s.copy(selection = if (m.id in s.selection) s.selection - m.id else s.selection + m.id) }
    }

    fun selectAllLoaded() = _state.update { s -> s.copy(selection = s.messages.filter { it.hasMedia }.map { it.id }.toSet()) }

    fun clearSelection() = _state.update { it.copy(selection = emptySet()) }

    /** Ask "extract when finished?" first: the server can do it and some attachment is an archive. */
    fun asksAutoExtract(ids: Collection<Long>): Boolean {
        if (!capabilities.has(com.mateof.tfm.data.model.Feature.AUTO_EXTRACT)) return false
        return _state.value.messages.any { it.id in ids && com.mateof.tfm.data.repo.ArchiveOperations.isArchiveName(it.fileName) }
    }

    fun download(ids: Collection<Long>, autoExtract: com.mateof.tfm.ui.components.AutoExtractChoice? = null) {
        val chatId = channelId.toLongOrNull() ?: return
        if (ids.isEmpty()) return
        viewModelScope.launch {
            runCatching {
                apiCall {
                    transfersApi.downloadMessages(
                        DownloadMessagesRequest(
                            chatId = chatId,
                            messageIds = ids.toList(),
                            extractArchives = autoExtract?.extract?.takeIf { it },
                            deleteArchivesAfterExtract = autoExtract?.deleteAfter?.takeIf { autoExtract.extract },
                            archivePassword = autoExtract?.password?.takeIf { autoExtract.extract }
                        )
                    )
                }
            }.onSuccess {
                _state.update { it.copy(selection = emptySet(), snackbar = "${ids.size} ficheros enviados a las descargas del servidor") }
            }.onFailure { e -> _state.update { it.copy(snackbar = e.userMessage()) } }
        }
    }

    // ------------------------------------------------------------------ media

    fun setView(view: ChatView) {
        _state.update { it.copy(view = view) }
        if (view == ChatView.MEDIA && _state.value.counts == null) loadCounts()
    }

    private fun loadCounts() {
        viewModelScope.launch {
            runCatching { apiCall { api.messageCounts(channelId, topicId) } }
                .onSuccess { c ->
                    val first = MediaKind.entries.firstOrNull { it.count(c) > 0 } ?: MediaKind.PHOTOS
                    _state.update { it.copy(counts = c) }
                    setKind(first)
                }
                .onFailure { e -> _state.update { it.copy(snackbar = e.userMessage()) } }
        }
    }

    fun setKind(kind: MediaKind) {
        _state.update { it.copy(mediaKind = kind, media = emptyList(), mediaNext = null) }
        loadMedia(reset = true)
    }

    fun loadMedia(reset: Boolean = false) {
        val s = _state.value
        val kind = s.mediaKind ?: return
        if (s.mediaLoading || (!reset && s.mediaNext == null)) return
        _state.update { it.copy(mediaLoading = true) }
        viewModelScope.launch {
            runCatching { apiCall { api.searchMessages(channelId, kind = kind.kind, offsetId = if (reset) null else s.mediaNext, limit = 60, topicId = topicId) } }
                .onSuccess { page ->
                    _state.update {
                        if (it.mediaKind != kind) it
                        else it.copy(mediaLoading = false, media = (if (reset) page.items else it.media + page.items).distinctBy { m -> m.id }, mediaNext = page.nextOffsetId)
                    }
                }
                .onFailure { e -> _state.update { it.copy(mediaLoading = false, snackbar = e.userMessage()) } }
        }
    }

    // ------------------------------------------------------------------- open

    fun open(message: ChannelMessageDto, siblings: List<ChannelMessageDto>): PlayAction {
        if (!_state.value.canPlay || !message.hasMedia) return PlayAction.None
        val name = message.fileName ?: message.title ?: "Mensaje ${message.id}"
        return when (message.mediaType?.lowercase()) {
            "audio" -> {
                val audios = siblings.filter { it.mediaType.equals("audio", true) }
                val tracks = audios.mapNotNull { mediaUrls.messageTrack(it, channelId, _state.value.channelName) }
                player.playQueue(tracks, audios.indexOfFirst { it.id == message.id }.coerceAtLeast(0))
                PlayAction.AudioStarted
            }
            "video" -> {
                val url = mediaUrls.messageContent(channelId, message.id) ?: return PlayAction.None
                if (videoPlayers.launchExternal(url, name)) PlayAction.HandedOff else PlayAction.OpenVideo(url, name)
            }
            "photo" -> {
                com.mateof.tfm.ui.screens.image.ImageGallery.set(
                    siblings.filter { it.mediaType.equals("photo", true) }.mapNotNull { p ->
                        mediaUrls.messageContent(channelId, p.id)?.let { com.mateof.tfm.ui.screens.image.ImageGallery.Photo(it, p.fileName ?: "Foto ${p.id}") }
                    }
                )
                mediaUrls.messageContent(channelId, message.id)?.let { PlayAction.OpenImage(it, name) } ?: PlayAction.None
            }
            else -> PlayAction.None
        }
    }

    /** t.me link of a message; private channels use the id without the -100 prefix. */
    fun telegramLink(message: ChannelMessageDto): String {
        val internal = channelId.removePrefix("-100").removePrefix("-")
        return "https://t.me/c/$internal/${message.id}"
    }

    fun snackbarShown() = _state.update { it.copy(snackbar = null) }
}
