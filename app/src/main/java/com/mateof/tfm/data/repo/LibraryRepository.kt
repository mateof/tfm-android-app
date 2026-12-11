package com.mateof.tfm.data.repo

import com.mateof.tfm.core.ApiException
import com.mateof.tfm.core.apiCall
import com.mateof.tfm.core.apiCallNullable
import com.mateof.tfm.core.apiCallPaged
import com.mateof.tfm.data.api.LibraryApi
import com.mateof.tfm.data.model.ItemWatchedRequest
import com.mateof.tfm.data.model.LibraryFileDto
import com.mateof.tfm.data.model.LibraryItemDetailDto
import com.mateof.tfm.data.model.LibraryItemDto
import com.mateof.tfm.data.model.LibraryScanRequest
import com.mateof.tfm.data.model.LibraryScanStateDto
import com.mateof.tfm.data.model.LibraryStatsDto
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

/** Server answers for a library that is switched off, or a server too old to have one. */
object LibraryErrors {
    const val DISABLED = "library_disabled"

    const val DISABLED_MESSAGE =
        "La biblioteca está desactivada en el servidor. Actívala y añade la clave de un proveedor (TMDB u OMDb) en los ajustes de la web."
    const val MISSING_MESSAGE = "El servidor no tiene biblioteca. Actualízalo a la última versión."

    /** A message for the two "not available" cases, null for any other error. */
    fun unavailableMessage(e: Throwable): String? = when {
        e !is ApiException -> null
        e.code == DISABLED -> DISABLED_MESSAGE
        e.httpStatus == 404 -> MISSING_MESSAGE
        else -> null
    }
}

@Singleton
class LibraryRepository @Inject constructor(
    private val api: LibraryApi
) {
    suspend fun stats(): LibraryStatsDto = withContext(Dispatchers.IO) { apiCall { api.stats() } }

    /** Every item of one kind, page by page, like the channel list. */
    suspend fun items(kind: String): List<LibraryItemDto> = withContext(Dispatchers.IO) {
        val out = mutableListOf<LibraryItemDto>()
        var page = 1
        while (page <= MAX_PAGES) {
            val paged = apiCallPaged { api.items(kind = kind, page = page, pageSize = PAGE_SIZE) }
            out += paged.items
            if (paged.page?.hasNext != true) break
            page++
        }
        out
    }

    suspend fun item(id: String): LibraryItemDetailDto = withContext(Dispatchers.IO) {
        apiCall { api.item(id) }
    }

    suspend fun sagas(): List<com.mateof.tfm.data.model.SagaDto> = withContext(Dispatchers.IO) {
        apiCall { api.sagas() }
    }

    suspend fun saga(id: String): com.mateof.tfm.data.model.SagaDetailDto = withContext(Dispatchers.IO) {
        apiCall { api.saga(id) }
    }

    suspend fun lists(): List<com.mateof.tfm.data.model.LibraryListDto> = withContext(Dispatchers.IO) {
        apiCall { api.lists() }
    }

    suspend fun list(id: String): com.mateof.tfm.data.model.LibraryListDto = withContext(Dispatchers.IO) {
        apiCall { api.list(id) }
    }

    /** A new list of the user (by hand). */
    suspend fun createList(name: String): com.mateof.tfm.data.model.LibraryListDto = withContext(Dispatchers.IO) {
        apiCall { api.createList(com.mateof.tfm.data.model.LibraryListCreateRequest(name.trim())) }
    }

    /** Puts a title in a list, or takes it out. */
    suspend fun setInList(listId: String, itemId: String, inList: Boolean) = withContext(Dispatchers.IO) {
        com.mateof.tfm.core.apiCallNullable { if (inList) api.addToList(listId, itemId) else api.removeFromList(listId, itemId) }
    }

    /**
     * What was left half-watched, most recent first: one entry per title (the
     * last episode of a series, not every one with some progress).
     */
    suspend fun continueWatching(): List<LibraryFileDto> = withContext(Dispatchers.IO) {
        apiCall { api.continueWatching() }
            .distinctBy { it.itemId ?: "${it.channelId}:${it.fileId}" }
    }

    suspend fun recent(): List<LibraryItemDto> = withContext(Dispatchers.IO) {
        apiCall { api.recent() }
    }

    /** The review queue: files of one identification status (first 200). */
    suspend fun files(status: String): List<LibraryFileDto> = withContext(Dispatchers.IO) {
        apiCall { api.files(status = status) }
    }

    suspend fun searchProviders(q: String, kind: String?): List<com.mateof.tfm.data.model.ProviderCandidateDto> =
        withContext(Dispatchers.IO) {
            val imdb = q.trim().takeIf { it.matches(Regex("tt\\d{5,}")) }
            apiCall { api.searchProviders(q = if (imdb == null) q.trim() else null, kind = kind, imdbId = imdb) }
        }

    suspend fun matchFile(channelId: Long, fileId: String, body: com.mateof.tfm.data.model.MatchFileRequest): LibraryFileDto? =
        withContext(Dispatchers.IO) { apiCallNullable { api.matchFile(channelId, fileId, body) } }

    suspend fun ignoreFile(channelId: Long, fileId: String): LibraryFileDto? =
        withContext(Dispatchers.IO) { apiCallNullable { api.ignoreFile(channelId, fileId) } }

    suspend fun identifyItem(id: String, body: com.mateof.tfm.data.model.IdentifyItemRequest): LibraryItemDetailDto? =
        withContext(Dispatchers.IO) { apiCallNullable { api.identifyItem(id, body) } }

    suspend fun setItemWatched(id: String, watched: Boolean): LibraryItemDetailDto? =
        withContext(Dispatchers.IO) {
            apiCallNullable {
                if (watched) api.markItemWatched(id, ItemWatchedRequest()) else api.markItemUnwatched(id)
            }
        }

    /** Starts a scan of every indexed channel; false if one was already running. */
    suspend fun startScan(): Boolean = withContext(Dispatchers.IO) {
        try {
            apiCallNullable { api.scan(LibraryScanRequest()) }
            true
        } catch (e: ApiException) {
            if (e.code == "already_running") false else throw e
        }
    }

    suspend fun scanState(): LibraryScanStateDto? = withContext(Dispatchers.IO) {
        apiCallNullable { api.scanState() }
    }

    private companion object {
        const val PAGE_SIZE = 500
        const val MAX_PAGES = 20
    }
}
