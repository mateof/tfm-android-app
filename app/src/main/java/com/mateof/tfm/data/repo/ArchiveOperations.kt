package com.mateof.tfm.data.repo

import com.mateof.tfm.core.apiCall
import com.mateof.tfm.core.apiCallNullable
import com.mateof.tfm.data.api.ArchivesApi
import com.mateof.tfm.data.model.ArchiveEntriesRequest
import com.mateof.tfm.data.model.ArchiveInfoDto
import com.mateof.tfm.data.model.ArchiveListingDto
import com.mateof.tfm.data.model.ArchiveOperationDto
import com.mateof.tfm.data.model.CompressRequest
import com.mateof.tfm.data.model.ExtractArchiveRequest
import com.mateof.tfm.data.model.Feature
import com.mateof.tfm.data.signalr.EventsHubClient
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Extractions and compressions of the server's local files (`local.archives`),
 * including the automatic ones the server starts when a download finishes
 * (`transfers.autoExtract`). They run on the server one at a time; progress
 * comes from `ArchiveProgress` on the events hub, or from polling when the
 * hub is not connected.
 */
@Singleton
class ArchiveOperations @Inject constructor(
    private val api: ArchivesApi,
    private val events: EventsHubClient,
    private val capabilities: ServerCapabilities
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _ops = MutableStateFlow<Map<String, ArchiveOperationDto>>(emptyMap())
    val ops: StateFlow<Map<String, ArchiveOperationDto>> = _ops.asStateFlow()

    /** Emits an operation once, when it ends. */
    private val _finished = MutableSharedFlow<ArchiveOperationDto>(extraBufferCapacity = 8)
    val finished: SharedFlow<ArchiveOperationDto> = _finished.asSharedFlow()

    private var info: ArchiveInfoDto? = null

    val supported: Boolean get() = capabilities.has(Feature.ARCHIVES)
    val autoExtractSupported: Boolean get() = capabilities.has(Feature.AUTO_EXTRACT)

    init {
        scope.launch { events.archives.collect { update(it) } }
    }

    private fun update(op: ArchiveOperationDto) {
        val id = op.id ?: return
        val previous = _ops.value[id]
        // A late message must not move a finished operation back
        if (previous?.finished == true && !op.finished) return
        _ops.update { it + (id to op) }
        if (op.finished && previous?.finished != true) {
            _finished.tryEmit(op)
            if (op.phase == "done" && op.failedCount == 0) scope.launch { delay(8_000); dismiss(id) }
        } else if (!op.finished) {
            poll(id)
        }
    }

    /**
     * Reads the operations the server is running (an automatic extraction
     * may have started while the app was elsewhere). Quiet on failures.
     */
    fun refresh() {
        if (!supported) return
        scope.launch {
            runCatching { apiCall { api.list() } }.onSuccess { list -> list.filter { !it.finished }.forEach { update(it) } }
        }
    }

    suspend fun info(): ArchiveInfoDto = info ?: apiCall { api.info() }.also { info = it }

    suspend fun entries(path: String, password: String?): ArchiveListingDto =
        apiCall { api.entries(ArchiveEntriesRequest(path, password?.ifBlank { null }, maxEntries = 300)) }

    suspend fun extract(request: ExtractArchiveRequest) {
        val id = apiCall { api.extract(request) }.operationId ?: return
        _ops.update { it + (id to ArchiveOperationDto(id = id, kind = "extract", source = request.path, phase = "queued")) }
        poll(id)
    }

    suspend fun compress(request: CompressRequest) {
        val id = apiCall { api.compress(request) }.operationId ?: return
        _ops.update { it + (id to ArchiveOperationDto(id = id, kind = "compress", source = request.paths.singleOrNull() ?: "${request.paths.size} elementos", phase = "queued")) }
        poll(id)
    }

    private val polling = HashSet<String>()

    /** Polls while the hub is down (or about to bring the first message). */
    private fun poll(id: String) {
        synchronized(polling) { if (!polling.add(id)) return }
        scope.launch {
            try {
                while (_ops.value[id]?.finished == false) {
                    delay(1_000)
                    if (events.isConnected && _ops.value[id]?.phase != "queued") continue
                    runCatching { apiCall { api.get(id) } }
                        .onSuccess { update(it) }
                        .onFailure { if ((it as? com.mateof.tfm.core.ApiException)?.httpStatus == 404) dismiss(id) }
                }
            } finally {
                synchronized(polling) { polling.remove(id) }
            }
        }
    }

    fun cancel(id: String) {
        scope.launch {
            runCatching { apiCallNullable { api.cancel(id) } }
            _ops.update { m -> m[id]?.let { m + (id to it.copy(cancelRequested = true)) } ?: m }
        }
    }

    fun dismiss(id: String) = _ops.update { it - id }

    companion object {
        private val SINGLE = Regex("""\.(zip|rar|7z|tar|tgz|tbz2?|txz|gz|bz2|xz|zst|cbz|cbr|cb7)$""", RegexOption.IGNORE_CASE)
        private val VOLUME = Regex("""(\.(7z|zip|rar|tar)\.\d{3}|\.r\d{2,3}|\.z\d{2})$""", RegexOption.IGNORE_CASE)

        /** Archives and volumes of multi-volume sets, as the server recognises them. */
        fun isArchiveName(name: String?): Boolean = name != null && (SINGLE.containsMatchIn(name) || VOLUME.containsMatchIn(name))

        /** "Peli.part1.rar" → "Peli", "src.tar.gz" → "src": the folder it is extracted into. */
        fun baseName(name: String): String = name
            .replace(Regex("""\.part\d+\.rar$""", RegexOption.IGNORE_CASE), "")
            .replace(Regex("""\.(7z|zip|rar|tar)\.\d{3}$""", RegexOption.IGNORE_CASE), "")
            .replace(Regex("""\.(r\d{2,3}|z\d{2})$""", RegexOption.IGNORE_CASE), "")
            .replace(Regex("""\.tar\.(gz|bz2|xz|zst)$""", RegexOption.IGNORE_CASE), "")
            .replace(SINGLE, "")

        /** The reason of a failed operation, in Spanish, from its code. */
        fun errorText(code: String?, fallback: String?): String = when (code) {
            "password_required" -> "El comprimido está protegido con contraseña"
            "wrong_password" -> "La contraseña no es correcta"
            "not_enough_space" -> "No hay espacio libre suficiente en el disco del servidor"
            "missing_volume" -> "Falta una parte del comprimido: pon todos los volúmenes en la misma carpeta"
            "unsupported" -> "Este formato de comprimido no está soportado"
            "corrupt" -> "El comprimido está dañado o incompleto"
            "not_found" -> "El fichero o la carpeta ya no existe"
            "tool_missing" -> "7-Zip no está instalado en el servidor"
            else -> fallback?.takeIf { it.isNotBlank() } ?: "La operación falló"
        }
    }
}
