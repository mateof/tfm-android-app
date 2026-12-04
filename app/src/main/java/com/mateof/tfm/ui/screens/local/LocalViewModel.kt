package com.mateof.tfm.ui.screens.local

import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.mateof.tfm.core.apiCall
import com.mateof.tfm.core.apiCallNullable
import com.mateof.tfm.core.apiCallPaged
import com.mateof.tfm.core.userMessage
import com.mateof.tfm.data.api.LocalApi
import com.mateof.tfm.data.api.TransfersApi
import com.mateof.tfm.data.model.ApiFileDto
import com.mateof.tfm.data.model.ChannelDto
import com.mateof.tfm.data.model.CreateFolderRequest
import com.mateof.tfm.data.model.FolderContentsDto
import com.mateof.tfm.data.model.LocalDeleteRequest
import com.mateof.tfm.data.model.LocalRenameRequest
import com.mateof.tfm.data.model.StartUploadsRequest
import com.mateof.tfm.data.repo.MediaUrls
import com.mateof.tfm.playback.PlayerConnection
import com.mateof.tfm.playback.QueueTrack
import com.mateof.tfm.ui.screens.files.PlayAction
import com.mateof.tfm.util.DeviceDownloader
import com.mateof.tfm.util.ExternalOpener
import com.mateof.tfm.util.Uploads
import com.mateof.tfm.util.VideoPlayers
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import javax.inject.Inject

data class LocalUiState(
    val loading: Boolean = true,
    val loadingMore: Boolean = false,
    val error: String? = null,
    val contents: FolderContentsDto? = null,
    val items: List<ApiFileDto> = emptyList(),
    val page: Int = 1,
    val hasNext: Boolean = false,
    val filter: String = "all",
    val path: String = "",
    val selection: Set<String> = emptySet(),
    val busy: Boolean = false,
    val snackbar: String? = null
)

@HiltViewModel
class LocalViewModel @Inject constructor(
    private val localApi: LocalApi,
    private val transfersApi: TransfersApi,
    private val mediaUrls: MediaUrls,
    private val player: PlayerConnection,
    private val downloader: DeviceDownloader,
    private val externalOpener: ExternalOpener,
    private val videoPlayers: VideoPlayers,
    private val deleteOps: com.mateof.tfm.data.repo.DeleteOperations,
    private val cueSheets: com.mateof.tfm.data.repo.CueSheets,
    private val archiveOps: com.mateof.tfm.data.repo.ArchiveOperations,
    @ApplicationContext private val appContext: Context
) : ViewModel() {

    /** The cue sheet being shown, if any. */
    val cue = com.mateof.tfm.ui.components.CueController(viewModelScope, cueSheets, player, null, null)
    val cueSupported: Boolean get() = cueSheets.supported

    val nowPlaying = player.nowPlaying

    private val _state = MutableStateFlow(LocalUiState())
    val state = _state.asStateFlow()

    private val uploadScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var loadJob: Job? = null

    init {
        viewModelScope.launch {
            deleteOps.finished.collect { op ->
                if (!(op.kind == "local")) return@collect
                notify(
                    when (op.phase) {
                        "cancelled" -> "Borrado cancelado · ${op.processedFiles} ficheros eliminados"
                        "failed" -> "El borrado falló" + (op.error?.let { ": $it" } ?: "")
                        else -> "${op.processedFiles} ficheros y ${op.processedFolders} carpetas eliminados" +
                            (if (op.failedCount > 0) " · ${op.failedCount} fallidos" else "")
                    }
                )
                load()
            }
        }
        viewModelScope.launch {
            archiveOps.finished.collect { op ->
                notify(
                    when (op.phase) {
                        "cancelled" -> if (op.kind == "compress") "Compresión cancelada" else "Descompresión cancelada"
                        "failed" -> com.mateof.tfm.data.repo.ArchiveOperations.errorText(op.errorCode, op.error)
                        else -> (if (op.kind == "compress") "Creado /${op.destination}" else "Descomprimido en /${op.destination}") +
                            (if (op.failedCount > 0) " · ${op.failedCount} entradas con errores" else "")
                    }
                )
                load()
            }
        }
        archiveOps.refresh()
        if (archiveOps.supported) {
            viewModelScope.launch { runCatching { archiveOps.info() }.onSuccess { _archiveFormats.value = it.createFormats } }
        }
        load()
    }

    // -------------------------------------------------------------- archives

    /** Extractions and compressions, also the automatic ones after a download. */
    val archives = archiveOps.ops
    val archivesSupported: Boolean get() = archiveOps.supported

    private val _archiveFormats = MutableStateFlow(listOf("zip", "tar.gz"))
    /** Formats this server can create (7z only with 7-Zip). */
    val archiveFormats = _archiveFormats.asStateFlow()

    fun isArchive(file: ApiFileDto) = file.isFile && com.mateof.tfm.data.repo.ArchiveOperations.isArchiveName(file.name)

    suspend fun archiveEntries(path: String, password: String?) = archiveOps.entries(path, password)

    fun extract(request: com.mateof.tfm.data.model.ExtractArchiveRequest) {
        viewModelScope.launch {
            runCatching { archiveOps.extract(request) }.onFailure { e -> notify(e.userMessage()) }
        }
    }

    fun compress(request: com.mateof.tfm.data.model.CompressRequest) {
        viewModelScope.launch {
            runCatching { archiveOps.compress(request) }
                .onSuccess { clearSelection() }
                .onFailure { e -> notify(e.userMessage()) }
        }
    }

    fun cancelArchive(id: String) = archiveOps.cancel(id)
    fun dismissArchive(id: String) = archiveOps.dismiss(id)

    /** Proposed archive name: the item's (without extension), or the folder's for several. */
    fun compressName(paths: List<String>): String {
        val single = paths.singleOrNull()
        if (single != null) {
            val name = single.substringAfterLast('/')
            val item = _state.value.items.firstOrNull { it.id == single }
            return if (item?.isFile == true && name.contains('.')) name.substringBeforeLast('.') else name
        }
        return _state.value.path.substringAfterLast('/').ifBlank { "Comprimido" }
    }

    fun navigateTo(path: String) {
        _state.value = _state.value.copy(path = path.trim('/'), selection = emptySet())
        load()
    }

    fun navigateUp(): Boolean {
        val p = _state.value.path
        if (p.isBlank()) return false
        val parent = p.substringBeforeLast('/', "")
        navigateTo(parent)
        return true
    }

    fun load(more: Boolean = false) {
        val s = _state.value
        val page = if (more) s.page + 1 else 1
        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            _state.value = s.copy(loading = !more, loadingMore = more, error = null)
            runCatching {
                apiCallPaged {
                    localApi.browse(
                        path = s.path.ifBlank { null },
                        filter = s.filter.takeIf { it != "all" },
                        page = page
                    )
                }
            }.onSuccess { paged ->
                _state.value = _state.value.copy(
                    loading = false,
                    loadingMore = false,
                    contents = paged.items,
                    items = if (more) _state.value.items + paged.items.items else paged.items.items,
                    page = page,
                    hasNext = paged.page?.hasNext == true
                )
            }.onFailure { e ->
                if (e is kotlinx.coroutines.CancellationException) return@onFailure
                _state.value = _state.value.copy(
                    loading = false, loadingMore = false, error = e.userMessage()
                )
            }
        }
    }

    fun setFilter(filter: String) {
        _state.value = _state.value.copy(filter = filter)
        load()
    }

    fun toggleSelection(file: ApiFileDto) {
        val sel = _state.value.selection.toMutableSet()
        if (!sel.remove(file.id)) sel.add(file.id)
        _state.value = _state.value.copy(selection = sel)
    }

    fun clearSelection() {
        _state.value = _state.value.copy(selection = emptySet())
    }

    // --------------------------------------------------------------- actions

    /** Background deletes of this place, shown as progress cards. */
    val deletes = deleteOps.ops

    fun cancelDelete(id: String) = deleteOps.cancel(id)
    fun dismissDelete(id: String) = deleteOps.dismiss(id)

    fun delete(paths: List<String>) {
        viewModelScope.launch {
            _state.value = _state.value.copy(busy = true)
            // Server 4.x deletes in the background (and frees the Telegram messages).
            val opId = runCatching { deleteOps.startLocal(paths) }.getOrNull()
            if (opId != null) {
                _state.value = _state.value.copy(busy = false)
                clearSelection()
                return@launch
            }
            runCatching { apiCall { localApi.delete(LocalDeleteRequest(paths)) } }
                .onSuccess { r ->
                    _state.value = _state.value.copy(busy = false)
                    notify("${r.accepted ?: 0} elementos eliminados")
                    clearSelection()
                    load()
                }
                .onFailure { e ->
                    _state.value = _state.value.copy(busy = false)
                    notify(e.userMessage())
                }
        }
    }

    fun rename(file: ApiFileDto, newName: String) {
        viewModelScope.launch {
            runCatching { apiCall { localApi.rename(LocalRenameRequest(file.id, newName)) } }
                .onSuccess { load() }
                .onFailure { e -> notify(e.userMessage()) }
        }
    }

    fun createFolder(name: String) {
        viewModelScope.launch {
            runCatching {
                apiCall { localApi.createFolder(CreateFolderRequest(_state.value.path, name)) }
            }.onSuccess { load() }
                .onFailure { e -> notify(e.userMessage()) }
        }
    }

    fun downloadToDevice(file: ApiFileDto) {
        val url = file.downloadUrl ?: return notify("Sin URL de descarga")
        if (downloader.download(url, file.name)) {
            notify("Descargando «${file.name}» en el dispositivo")
        }
    }

    fun openWithSystem(file: ApiFileDto) {
        _state.value = _state.value.copy(busy = true)
        viewModelScope.launch {
            val result = externalOpener.open(
                url = file.downloadUrl ?: file.streamUrl,
                fileName = file.name,
                extensionHint = file.type
            )
            _state.value = _state.value.copy(busy = false)
            when (result) {
                ExternalOpener.Result.Success -> Unit
                ExternalOpener.Result.NoUrl -> notify("Sin URL de descarga")
                ExternalOpener.Result.NoAppFound -> notify("No hay ninguna app que pueda abrir este tipo de fichero")
                is ExternalOpener.Result.Failed -> notify("No se pudo abrir: ${result.message}")
            }
        }
    }

    /** Each file goes as a background upload with its own notification; it survives closing the app. */
    fun uploadFromDevice(uris: List<Uri>) {
        if (uris.isEmpty()) return
        com.mateof.tfm.work.UploadWorker.enqueue(appContext, uris, com.mateof.tfm.work.UploadTarget(null, _state.value.path, "Almacenamiento local"))
        notify("${uris.size} fichero(s) en cola de subida; sigue el progreso en las notificaciones")
    }

    // ------------------------------------------------------ upload to channel

    /** Upload awaiting confirmation, with what the server says it would do. */
    data class PendingUpload(
        val paths: List<String>,
        val channel: ChannelDto,
        val targetPath: String,
        val preview: com.mateof.tfm.data.model.UploadPreviewDto
    )

    private val _pendingUpload = kotlinx.coroutines.flow.MutableStateFlow<PendingUpload?>(null)
    val pendingUpload = _pendingUpload.asStateFlow()

    /** Asks the server for a dry run first; older servers upload straight away. */
    fun prepareUpload(paths: List<String>, channel: ChannelDto, targetPath: String) {
        viewModelScope.launch {
            _state.value = _state.value.copy(busy = true)
            val preview = runCatching {
                apiCall {
                    transfersApi.previewUploads(
                        com.mateof.tfm.data.model.UploadPreviewRequest(channel.id.toString(), paths, targetPath, findDuplicates = true)
                    )
                }
            }.getOrNull()
            _state.value = _state.value.copy(busy = false)
            if (preview == null) uploadToChannel(paths, channel, targetPath)
            else _pendingUpload.value = PendingUpload(paths, channel, targetPath, preview)
        }
    }

    fun confirmUpload() {
        val p = _pendingUpload.value ?: return
        _pendingUpload.value = null
        uploadToChannel(p.paths, p.channel, p.targetPath)
    }

    fun cancelUpload() { _pendingUpload.value = null }

    fun copyOrMove(paths: List<String>, targetPath: String, move: Boolean) {
        viewModelScope.launch {
            _state.value = _state.value.copy(busy = true)
            runCatching {
                val body = com.mateof.tfm.data.model.LocalCopyMoveRequest(paths, targetPath.trim('/'))
                apiCall { if (move) localApi.move(body) else localApi.copy(body) }
            }.onSuccess { r ->
                _state.value = _state.value.copy(busy = false)
                val skipped = r.skipped.size
                notify((if (move) "Movidos " else "Copiados ") + "${r.accepted ?: paths.size} elementos" + if (skipped > 0) " · $skipped omitidos (ya existían)" else "")
                clearSelection()
                load()
            }.onFailure { e ->
                _state.value = _state.value.copy(busy = false)
                notify(e.userMessage())
            }
        }
    }

    fun uploadToChannel(paths: List<String>, channel: ChannelDto, targetPath: String) {
        viewModelScope.launch {
            runCatching {
                apiCall {
                    transfersApi.startUploads(
                        StartUploadsRequest(
                            channelId = channel.id.toString(),
                            localPaths = paths,
                            targetPath = targetPath
                        )
                    )
                }
            }.onSuccess {
                val where = if (targetPath == "/") "raíz" else targetPath
                notify("Subida a «${channel.name}» ($where) encolada (ver Transfers)")
                clearSelection()
            }.onFailure { e -> notify(e.userMessage()) }
        }
    }

    // -------------------------------------------------------------- playback

    fun play(file: ApiFileDto): PlayAction {
        return when (file.category?.lowercase()) {
            "audio" -> {
                val audios = _state.value.items.filter {
                    it.isFile && it.category.equals("Audio", true) && it.streamUrl != null
                }
                val index = audios.indexOfFirst { it.id == file.id }.coerceAtLeast(0)
                player.playQueue(audios.mapNotNull { mediaUrls.localTrack(it) }, index)
                PlayAction.AudioStarted
            }
            "video" -> {
                // Raw file, not the transcoding endpoint (403 when transcode disabled); FFmpeg decodes it.
                val url = mediaUrls.withKey(file.downloadUrl ?: file.streamUrl)
                when {
                    url == null -> PlayAction.None
                    videoPlayers.launchExternal(url, file.name) -> PlayAction.HandedOff
                    else -> PlayAction.OpenVideo(url, file.name)
                }
            }
            "photo" -> {
                val url = mediaUrls.withKey(file.downloadUrl ?: file.streamUrl)
                if (url != null) PlayAction.OpenImage(url, file.name) else PlayAction.None
            }
            else -> PlayAction.None
        }
    }

    fun clearStreamCache() {
        viewModelScope.launch {
            _state.value = _state.value.copy(busy = true)
            runCatching { apiCallNullable { localApi.clearCache() } }
                .onSuccess {
                    _state.value = _state.value.copy(busy = false)
                    notify("Caché de streaming vaciada")
                    load()
                }
                .onFailure { e ->
                    _state.value = _state.value.copy(busy = false)
                    notify(e.userMessage())
                }
        }
    }

    private fun notify(message: String) {
        _state.value = _state.value.copy(snackbar = message)
    }

    fun snackbarShown() {
        _state.value = _state.value.copy(snackbar = null)
    }
}
