package com.mateof.tfm.ui.screens.channels

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.mateof.tfm.core.ApiException
import com.mateof.tfm.core.apiCall
import com.mateof.tfm.core.apiCallNullable
import com.mateof.tfm.core.apiCallPaged
import com.mateof.tfm.core.userMessage
import com.mateof.tfm.data.api.ChannelsApi
import com.mateof.tfm.data.api.SharesApi
import com.mateof.tfm.data.api.TransfersApi
import com.mateof.tfm.data.model.ChannelDto
import com.mateof.tfm.data.model.ChannelFoldersDto
import com.mateof.tfm.data.model.ChannelRefreshResultDto
import com.mateof.tfm.data.model.CreateChannelRequest
import com.mateof.tfm.data.model.LeaveChannelRequest
import com.mateof.tfm.data.model.RefreshChannelRequest
import com.mateof.tfm.data.model.SharedCollectionDto
import com.mateof.tfm.data.model.StartDownloadsRequest
import com.mateof.tfm.data.prefs.ServerPreferences
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch
import javax.inject.Inject

enum class ChannelsTab(val label: String) {
    MINE("Míos"),
    ALL("Todos"),
    FAVORITES("Favoritos"),
    // Groups and supergroups, with topics or not.
    GROUPS("Grupos"),
    FOLDERS("Carpetas"),
    HIDDEN("Ocultos"),
    SHARED("Compartidos");

    /** The server cannot filter these tabs, so the whole list is read and filtered here. */
    val filtersLocally: Boolean get() = this == MINE || this == GROUPS

    /** What the tab keeps of the channel list. */
    fun keep(items: List<ChannelDto>): List<ChannelDto> = when (this) {
        MINE -> items.filter { it.isOwner }
        GROUPS -> items.filter { it.type == "group" }
        else -> items
    }
}

/** A finished scan, ready to be shown to whoever asked for it. */
data class ScanSummary(val channelName: String, val result: ChannelRefreshResultDto)

data class ChannelsUiState(
    val loading: Boolean = false,
    val loadingMore: Boolean = false,
    val error: String? = null,
    val channels: List<ChannelDto> = emptyList(),
    val folders: ChannelFoldersDto? = null,
    val shares: List<SharedCollectionDto> = emptyList(),
    val tab: ChannelsTab = ChannelsTab.MINE,
    val search: String = "",
    val page: Int = 1,
    val hasNext: Boolean = false,
    val busy: Boolean = false,
    val snackbar: String? = null,
    val details: ChannelDto? = null,
    // Ids of folders currently expanded in the "Carpetas" tab. Ungrouped
    // section uses the sentinel id 0L.
    val expandedFolders: Set<Long> = emptySet(),
    // Ids of channels that have a local index. Populated on every load and
    // used to mark rows with the "indexed" badge — the server's plain
    // channels list does not carry that flag.
    val savedIds: Set<Long> = emptySet(),
    // Media types picked the last time the user scanned a channel.
    val scanOptions: RefreshChannelRequest = RefreshChannelRequest(),
    // Server-wide setting: when off, hidden channels are filtered out of every
    // list (the server does the filtering). Null until the config is read.
    val showHidden: Boolean? = null,
    // Channels whose scan we are waiting on, so a second tap does not start a
    // second watcher for the same channel.
    val scanning: Set<Long> = emptySet(),
    // Set when a watched scan finishes, and shown as the summary dialog.
    val scanSummary: ScanSummary? = null,
    // The last scan of the channel open in the details dialog, if any.
    val detailsScan: ChannelRefreshResultDto? = null
)

// The scan has no push channel, so its end is found by polling.
private const val SCAN_POLL_INTERVAL_MS = 3_000L
private const val SCAN_WATCH_TIMEOUT_MS = 30 * 60 * 1000L
private const val SCAN_POLL_MAX_FAILURES = 5

@OptIn(FlowPreview::class)
@HiltViewModel
class ChannelsViewModel @Inject constructor(
    private val api: ChannelsApi,
    private val sharesApi: SharesApi,
    private val transfersApi: TransfersApi,
    private val configApi: com.mateof.tfm.data.api.ConfigApi,
    private val prefs: ServerPreferences,
    private val session: com.mateof.tfm.data.repo.UserSession,
    events: com.mateof.tfm.data.signalr.EventsHubClient,
    @dagger.hilt.android.qualifiers.ApplicationContext private val appContext: android.content.Context
) : ViewModel() {

    init {
        // An imported share shows up once its import ends.
        viewModelScope.launch {
            events.imports.collect { e ->
                if (e.done && e.kind == "share") {
                    _state.value = _state.value.copy(
                        snackbar = if (e.error != null) "La importación falló: ${e.error}" else "Colección importada"
                    )
                    if (_state.value.tab == ChannelsTab.SHARED) load()
                }
            }
        }
    }

    /**
     * Imports a share file picked on the device: the JSON of an export (as the
     * app saves it) or the `.tfm` archive the web exports.
     */
    fun importShare(uri: android.net.Uri) {
        viewModelScope.launch {
            _state.value = _state.value.copy(busy = true)
            runCatching {
                val picked = com.mateof.tfm.util.Uploads.describe(appContext, uri)
                val head = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                    appContext.contentResolver.openInputStream(uri)?.use { s -> ByteArray(1).also { s.read(it) } }
                }
                if (head != null && head[0] == '{'.code.toByte()) {
                    val text = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                        appContext.contentResolver.openInputStream(uri)!!.bufferedReader().use { it.readText() }
                    }
                    val json = kotlinx.serialization.json.Json.parseToJsonElement(text) as kotlinx.serialization.json.JsonObject
                    // Our own exports are the bare model; the API wants it under "share".
                    val body = if (json.containsKey("share")) json
                    else kotlinx.serialization.json.JsonObject(mapOf("share" to json))
                    com.mateof.tfm.core.apiCallNullable { sharesApi.importJson(body) }
                } else {
                    com.mateof.tfm.core.apiCallNullable { sharesApi.importFile(com.mateof.tfm.util.Uploads.filePart(appContext, picked)) }
                }
            }.onSuccess {
                _state.value = _state.value.copy(busy = false, snackbar = "Importando la colección… aparecerá en Compartidos")
            }.onFailure { e ->
                _state.value = _state.value.copy(busy = false, snackbar = e.userMessage())
            }
        }
    }

    /** Scans running on the server right now, by channel id (pushed by /hubs/events). */
    val liveScans = events.refreshProgress

    private val _state = MutableStateFlow(ChannelsUiState())
    val state = _state.asStateFlow()

    private val searchInput = MutableStateFlow("")
    private var loadJob: Job? = null

    /** A user (not the administrator) only lists the channels it was given. */
    val isAdmin: Boolean get() = session.user.value.isAdmin

    init {
        if (!isAdmin) _state.value = _state.value.copy(tab = ChannelsTab.ALL)
        load()
        viewModelScope.launch {
            searchInput.drop(1).debounce(400).distinctUntilChanged().collect { load() }
        }
        viewModelScope.launch {
            prefs.scanOptions.collect { options ->
                _state.value = _state.value.copy(scanOptions = options)
            }
        }
    }

    private fun loadShowHidden() {
        if (!isAdmin) return
        viewModelScope.launch {
            runCatching { apiCall { configApi.get() } }
                .onSuccess { c ->
                    val show = c.showHiddenChannels ?: false
                    _state.value = _state.value.copy(showHidden = show)
                    // The setting can be switched off from Ajustes or the web
                    // while the Ocultos tab is open; that tab is then gone.
                    if (!show && _state.value.tab == ChannelsTab.HIDDEN) {
                        setTab(ChannelsTab.MINE)
                    }
                }
        }
    }

    /** Hides the channel from the lists, or brings it back. */
    fun toggleHidden(channel: ChannelDto) {
        val hide = !channel.isHidden
        viewModelScope.launch {
            _state.value = _state.value.copy(busy = true)
            runCatching {
                apiCallNullable {
                    if (hide) api.addHidden(channel.id.toString())
                    else api.removeHidden(channel.id.toString())
                }
            }.onSuccess {
                _state.value = _state.value.copy(
                    busy = false,
                    snackbar = if (hide) {
                        "«${channel.name}» oculto" +
                            if (_state.value.showHidden == true) "" else " (ya no aparece en las listas)"
                    } else {
                        "«${channel.name}» visible de nuevo"
                    }
                )
                load()
            }.onFailure { e ->
                _state.value = _state.value.copy(busy = false, snackbar = e.userMessage())
            }
        }
    }

    fun setTab(tab: ChannelsTab) {
        if (_state.value.tab == tab) return
        _state.value = _state.value.copy(tab = tab)
        load()
    }

    fun setSearch(text: String) {
        _state.value = _state.value.copy(search = text)
        searchInput.value = text
    }

    fun load(more: Boolean = false) {
        val s = _state.value
        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            _state.value = s.copy(
                loading = !more,
                loadingMore = more,
                error = if (more) s.error else null
            )
            if (!more) {
                refreshSavedIds()
                // The setting is server-wide and can change from Settings or
                // from the web, so re-read it whenever the list reloads.
                loadShowHidden()
            }
            when (s.tab) {
                ChannelsTab.FOLDERS -> loadFolders(s)
                ChannelsTab.SHARED -> loadShares(s)
                ChannelsTab.HIDDEN -> loadHidden(s)
                else -> loadChannelList(s, more)
            }
        }
    }

    /**
     * Fetches the set of channels that already have a local index. The plain
     * `/channels` endpoint doesn't populate the `hasDatabase` flag, so we
     * cross-reference against this set to badge rows correctly.
     */
    private suspend fun refreshSavedIds() {
        runCatching {
            // includeHidden so a hidden channel still gets its "indexed" badge
            // in the Ocultos tab.
            apiCall { api.list(onlySaved = true, includeHidden = true, pageSize = 500) }
        }.onSuccess { list ->
            _state.value = _state.value.copy(savedIds = list.map { it.id }.toSet())
        }
    }

    private fun markIndexed(list: List<ChannelDto>): List<ChannelDto> {
        val ids = _state.value.savedIds
        if (ids.isEmpty()) return list
        return list.map { if (it.hasDatabase || it.id !in ids) it else it.copy(hasDatabase = true) }
    }

    private suspend fun loadChannelList(s: ChannelsUiState, more: Boolean) {
        // "Míos" and "Grupos" have no server-side filter, so every page is
        // pulled and filtered locally; paging is disabled for them.
        val local = s.tab.filtersLocally
        val page = if (more) s.page + 1 else 1
        runCatching {
            if (!local) {
                apiCallPaged {
                    api.list(
                        favoritesOnly = s.tab == ChannelsTab.FAVORITES,
                        search = s.search.ifBlank { null },
                        page = page,
                        pageSize = 50
                    )
                }
            } else {
                val all = ArrayList<ChannelDto>()
                var p = 1
                // 500 is the server's largest page; the cap only guards against a runaway loop.
                while (p <= 20) {
                    val got = apiCallPaged { api.list(search = s.search.ifBlank { null }, page = p, pageSize = 500) }
                    all += got.items
                    if (got.page?.hasNext != true) break
                    p++
                }
                com.mateof.tfm.core.Paged(all.toList(), null)
            }
        }.onSuccess { paged ->
            val items = markIndexed(s.tab.keep(paged.items))
            _state.value = _state.value.copy(
                loading = false,
                loadingMore = false,
                channels = if (more) _state.value.channels + items else items,
                page = page,
                hasNext = !local && paged.page?.hasNext == true
            )
        }.onFailure { e ->
            if (e is kotlinx.coroutines.CancellationException) return@onFailure
            _state.value = _state.value.copy(
                loading = false, loadingMore = false, error = e.userMessage()
            )
        }
    }

    private suspend fun loadFolders(s: ChannelsUiState) {
        runCatching { apiCall { api.folders() } }
            .onSuccess { data ->
                val enriched = data.copy(
                    folders = data.folders.map { f -> f.copy(channels = markIndexed(f.channels)) },
                    ungrouped = markIndexed(data.ungrouped)
                )
                val query = s.search.trim()
                val filtered = if (query.isBlank()) enriched else filterFolders(enriched, query)
                _state.value = _state.value.copy(
                    loading = false,
                    loadingMore = false,
                    folders = filtered,
                    hasNext = false
                )
            }
            .onFailure { e ->
                if (e is kotlinx.coroutines.CancellationException) return@onFailure
                _state.value = _state.value.copy(
                    loading = false, loadingMore = false, error = e.userMessage()
                )
            }
    }

    private fun filterFolders(data: ChannelFoldersDto, query: String): ChannelFoldersDto {
        fun match(c: ChannelDto) = c.name?.contains(query, ignoreCase = true) == true
        val folders = data.folders.map { f ->
            f.copy(
                channels = f.channels.filter(::match),
                channelCount = f.channels.count(::match)
            )
        }.filter { it.channels.isNotEmpty() }
        val ungrouped = data.ungrouped.filter(::match)
        return data.copy(
            folders = folders,
            ungrouped = ungrouped,
            totalChannels = folders.sumOf { it.channelCount } + ungrouped.size
        )
    }

    /**
     * The hidden channels, from the dedicated endpoint so they can be unhidden
     * even while the "show hidden channels" setting keeps them out of every
     * other list. Filtering is local: the endpoint takes no search parameter.
     */
    private suspend fun loadHidden(s: ChannelsUiState) {
        runCatching { apiCall { api.hidden() } }
            .onSuccess { list ->
                val query = s.search.trim()
                val items = markIndexed(
                    if (query.isBlank()) list
                    else list.filter { it.name?.contains(query, ignoreCase = true) == true }
                )
                _state.value = _state.value.copy(
                    loading = false,
                    loadingMore = false,
                    channels = items,
                    page = 1,
                    hasNext = false
                )
            }
            .onFailure { e ->
                if (e is kotlinx.coroutines.CancellationException) return@onFailure
                _state.value = _state.value.copy(
                    loading = false, loadingMore = false, error = e.userMessage()
                )
            }
    }

    private suspend fun loadShares(s: ChannelsUiState) {
        runCatching {
            apiCallPaged {
                sharesApi.list(filter = s.search.ifBlank { null }, pageSize = 100)
            }
        }.onSuccess { paged ->
            _state.value = _state.value.copy(
                loading = false,
                loadingMore = false,
                shares = paged.items,
                hasNext = false
            )
        }.onFailure { e ->
            if (e is kotlinx.coroutines.CancellationException) return@onFailure
            _state.value = _state.value.copy(
                loading = false, loadingMore = false, error = e.userMessage()
            )
        }
    }

    fun toggleFavorite(channel: ChannelDto) {
        viewModelScope.launch {
            runCatching {
                if (channel.isFavorite) apiCallNullable { api.removeFavorite(channel.id.toString()) }
                else apiCallNullable { api.addFavorite(channel.id.toString()) }
            }.onSuccess {
                _state.value = _state.value.copy(
                    channels = _state.value.channels.map {
                        if (it.id == channel.id) it.copy(isFavorite = !channel.isFavorite) else it
                    }
                )
            }.onFailure { e ->
                _state.value = _state.value.copy(snackbar = e.userMessage())
            }
        }
    }

    /**
     * Asks the server to scan the channel on Telegram and index the selected
     * media types. Creates the local index first when the channel has none, so
     * a single action covers both "save this channel" and "look for new files".
     */
    fun scanChannel(channel: ChannelDto, options: RefreshChannelRequest) {
        viewModelScope.launch {
            _state.value = _state.value.copy(busy = true)
            prefs.saveScanOptions(options)
            if (!channel.hasDatabase) {
                // Ignore "already exists": we only want to guarantee the index.
                runCatching { apiCallNullable { api.createDatabase(channel.id.toString()) } }
            }
            // What the previous scan left behind. The server starts the scan
            // asynchronously, so the first poll can land before the channel is
            // flagged as refreshing; without this the old summary would be read
            // as if it were this run's.
            val previous = lastScanFinishedAt(channel.id)
            runCatching { apiCallNullable { api.refresh(channel.id.toString(), options) } }
                .onSuccess {
                    _state.value = _state.value.copy(
                        busy = false,
                        snackbar = "Indexando «${channel.name}» en segundo plano"
                    )
                    watchScan(channel, previous)
                    load()
                }
                .onFailure { e ->
                    val running = (e as? ApiException)?.code == "already_running"
                    _state.value = _state.value.copy(
                        busy = false,
                        snackbar = if (running) {
                            "«${channel.name}» ya se está indexando"
                        } else {
                            e.userMessage()
                        }
                    )
                    if (running) {
                        watchScan(channel, previous)
                        load()
                    }
                }
        }
    }

    private suspend fun lastScanFinishedAt(id: Long): String? =
        runCatching { apiCallNullable { api.refreshResult(id.toString()) } }
            .getOrNull()?.finishedAt

    /**
     * Waits for a background scan to end and then reports what it indexed.
     * There is no push for this, so the refreshing flag is polled; a server
     * without the result endpoint simply yields no summary.
     */
    private fun watchScan(channel: ChannelDto, previous: String?) {
        val id = channel.id
        if (id in _state.value.scanning) return
        _state.value = _state.value.copy(scanning = _state.value.scanning + id)
        viewModelScope.launch {
            val deadline = System.currentTimeMillis() + SCAN_WATCH_TIMEOUT_MS
            var summary: ChannelRefreshResultDto? = null
            var failures = 0
            try {
                while (System.currentTimeMillis() < deadline) {
                    delay(SCAN_POLL_INTERVAL_MS)
                    val running = runCatching { apiCall { api.isRefreshing(id.toString()) } }
                        .getOrNull()
                    // A dropped poll is a blip, not a finished scan; only give
                    // up once they keep failing.
                    if (running == null) {
                        failures++
                        if (failures >= SCAN_POLL_MAX_FAILURES) break
                        continue
                    }
                    failures = 0
                    if (running) continue

                    val result = runCatching { apiCallNullable { api.refreshResult(id.toString()) } }
                        .getOrNull()
                    // Older servers have no result endpoint: stop quietly rather
                    // than poll to the deadline for something that never comes.
                    if (result == null) break
                    if (result.finishedAt != previous) {
                        summary = result
                        break
                    }
                }
            } finally {
                _state.value = _state.value.copy(
                    scanning = _state.value.scanning - id,
                    scanSummary = summary?.let { ScanSummary(channel.name ?: "", it) }
                        ?: _state.value.scanSummary
                )
                load()
            }
        }
    }

    fun dismissScanSummary() {
        _state.value = _state.value.copy(scanSummary = null)
    }

    fun createChannel(title: String) {
        viewModelScope.launch {
            _state.value = _state.value.copy(busy = true)
            runCatching { apiCall { api.create(CreateChannelRequest(title = title)) } }
                .onSuccess {
                    _state.value = _state.value.copy(busy = false, snackbar = "Canal creado")
                    load()
                }
                .onFailure { e ->
                    _state.value = _state.value.copy(busy = false, snackbar = e.userMessage())
                }
        }
    }

    fun joinByHash(hash: String) {
        val clean = hash.trim()
            .removePrefix("https://t.me/+")
            .removePrefix("https://t.me/joinchat/")
            .removePrefix("t.me/+")
        viewModelScope.launch {
            _state.value = _state.value.copy(busy = true)
            runCatching { apiCallNullable { api.join(clean) } }
                .onSuccess {
                    _state.value = _state.value.copy(busy = false, snackbar = "Unido al canal")
                    load()
                }
                .onFailure { e ->
                    _state.value = _state.value.copy(busy = false, snackbar = e.userMessage())
                }
        }
    }

    fun leave(channel: ChannelDto, deleteDb: Boolean, deleteOnTelegram: Boolean) {
        viewModelScope.launch {
            _state.value = _state.value.copy(busy = true)
            runCatching {
                apiCallNullable {
                    api.leave(
                        channel.id.toString(),
                        LeaveChannelRequest(deleteDb, deleteOnTelegram)
                    )
                }
            }.onSuccess {
                _state.value = _state.value.copy(busy = false, snackbar = "Canal abandonado")
                load()
            }.onFailure { e ->
                _state.value = _state.value.copy(busy = false, snackbar = e.userMessage())
            }
        }
    }

    fun showDetails(channel: ChannelDto) {
        viewModelScope.launch {
            runCatching { apiCall { api.details(channel.id.toString()) } }
                .onSuccess { d ->
                    _state.value = _state.value.copy(details = d, detailsScan = null)
                    // Best effort: an older server has no result endpoint, and a
                    // channel not scanned since startup has no result at all.
                    runCatching { apiCallNullable { api.refreshResult(channel.id.toString()) } }
                        .getOrNull()
                        ?.let { r ->
                            if (_state.value.details?.id == channel.id) {
                                _state.value = _state.value.copy(detailsScan = r)
                            }
                        }
                }
                .onFailure { e -> _state.value = _state.value.copy(snackbar = e.userMessage()) }
        }
    }

    fun dismissDetails() {
        _state.value = _state.value.copy(details = null, detailsScan = null)
    }

    fun toggleFolder(id: Long) {
        val cur = _state.value.expandedFolders
        _state.value = _state.value.copy(
            expandedFolders = if (id in cur) cur - id else cur + id
        )
    }

    // ------------------------------------------------------------------ shares

    fun downloadSharedToServer(share: SharedCollectionDto) {
        val channelId = share.channelId ?: return
        viewModelScope.launch {
            _state.value = _state.value.copy(busy = true)
            runCatching {
                apiCall {
                    transfersApi.startDownloads(
                        StartDownloadsRequest(
                            channelId = channelId,
                            fileIds = emptyList(),
                            sharedCollectionId = share.collectionId ?: share.id
                        )
                    )
                }
            }.onSuccess { r ->
                _state.value = _state.value.copy(
                    busy = false,
                    snackbar = "Descarga iniciada (${r.accepted ?: 0} elementos). Mira Transfers"
                )
            }.onFailure { e ->
                _state.value = _state.value.copy(busy = false, snackbar = e.userMessage())
            }
        }
    }

    fun deleteShare(share: SharedCollectionDto) {
        viewModelScope.launch {
            _state.value = _state.value.copy(busy = true)
            runCatching { apiCallNullable { sharesApi.delete(share.id) } }
                .onSuccess {
                    _state.value = _state.value.copy(
                        busy = false,
                        snackbar = "Colección eliminada",
                        shares = _state.value.shares.filterNot { it.id == share.id }
                    )
                }
                .onFailure { e ->
                    _state.value = _state.value.copy(busy = false, snackbar = e.userMessage())
                }
        }
    }

    fun snackbarShown() {
        _state.value = _state.value.copy(snackbar = null)
    }
}
