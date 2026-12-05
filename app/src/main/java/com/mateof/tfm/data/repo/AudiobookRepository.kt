package com.mateof.tfm.data.repo

import android.content.Context
import com.mateof.tfm.core.ApiException
import com.mateof.tfm.core.apiCall
import com.mateof.tfm.core.apiCallNullable
import com.mateof.tfm.core.apiCallPaged
import com.mateof.tfm.data.api.AudiobooksApi
import com.mateof.tfm.data.model.AudiobookBookmarkDto
import com.mateof.tfm.data.model.AudiobookBookmarkRequest
import com.mateof.tfm.data.model.AudiobookBookmarkUpdateRequest
import com.mateof.tfm.data.model.AudiobookDetailDto
import com.mateof.tfm.data.model.AudiobookDto
import com.mateof.tfm.data.model.AudiobookGroupDto
import com.mateof.tfm.data.model.AudiobookProgressDto
import com.mateof.tfm.data.model.AudiobookProgressRequest
import com.mateof.tfm.data.model.Feature
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

object AudiobookErrors {
    const val DISABLED = "audiobooks_disabled"
    const val DISABLED_MESSAGE =
        "Los audiolibros están desactivados en el servidor. Actívalos en los ajustes de la web y escanea los canales."
    const val MISSING_MESSAGE = "El servidor no tiene audiolibros. Actualízalo a la última versión."

    fun unavailableMessage(e: Throwable): String? = when {
        e !is ApiException -> null
        e.code == DISABLED -> DISABLED_MESSAGE
        e.httpStatus == 404 -> MISSING_MESSAGE
        else -> null
    }
}

@Singleton
class AudiobookRepository @Inject constructor(
    private val api: AudiobooksApi,
    private val capabilities: ServerCapabilities
) {
    val supported: Boolean get() = capabilities.has(Feature.AUDIOBOOKS)

    /** Every book matching the filters, page by page. */
    suspend fun list(
        search: String? = null,
        author: String? = null,
        series: String? = null,
        progress: String? = null,
        sortBy: String? = null,
        descending: Boolean = false
    ): List<AudiobookDto> = withContext(Dispatchers.IO) {
        val out = mutableListOf<AudiobookDto>()
        var page = 1
        while (page <= MAX_PAGES) {
            val paged = apiCallPaged {
                api.list(
                    search = search?.trim()?.takeIf { it.isNotEmpty() },
                    author = author, series = series, progress = progress,
                    sortBy = sortBy, sortDescending = descending,
                    page = page, pageSize = PAGE_SIZE
                )
            }
            out += paged.items
            if (paged.page?.hasNext != true) break
            page++
        }
        out
    }

    suspend fun continueListening(): List<AudiobookDto> = io { apiCall { api.continueListening() } }
    suspend fun authors(): List<AudiobookGroupDto> = io { apiCall { api.authors() } }
    suspend fun series(): List<AudiobookGroupDto> = io { apiCall { api.series() } }
    suspend fun get(id: String): AudiobookDetailDto = io { apiCall { api.get(id) } }
    suspend fun progress(id: String): AudiobookProgressDto? = io { apiCallNullable { api.progress(id) } }

    suspend fun saveProgress(id: String, body: AudiobookProgressRequest): AudiobookProgressDto? =
        io { apiCallNullable { api.setProgress(id, body) } }

    suspend fun resetProgress(id: String) { io { apiCallNullable { api.resetProgress(id) } } }
    suspend fun setFinished(id: String, finished: Boolean): AudiobookProgressDto? = io {
        apiCallNullable { if (finished) api.markFinished(id) else api.markNotFinished(id) }
    }

    suspend fun addBookmark(id: String, positionMs: Long, note: String?): AudiobookBookmarkDto =
        io { apiCall { api.addBookmark(id, AudiobookBookmarkRequest(positionMs, note?.trim()?.takeIf { it.isNotEmpty() })) } }

    suspend fun updateBookmark(id: String, bookmarkId: String, note: String?): AudiobookBookmarkDto =
        io { apiCall { api.updateBookmark(id, bookmarkId, AudiobookBookmarkUpdateRequest(note?.trim()?.takeIf { it.isNotEmpty() })) } }

    suspend fun deleteBookmark(id: String, bookmarkId: String) { io { apiCallNullable { api.deleteBookmark(id, bookmarkId) } } }

    private suspend fun <T> io(block: suspend () -> T): T = withContext(Dispatchers.IO) { block() }

    private companion object {
        const val PAGE_SIZE = 200
        const val MAX_PAGES = 50
    }
}

/**
 * Positions that could not reach the server yet, one per book. The newest
 * one wins over the server's when the book is opened again, and they are
 * sent again on the next sync.
 */
@Singleton
class PendingBookProgress @Inject constructor(@ApplicationContext context: Context) {
    private val prefs = context.getSharedPreferences("audiobook_pending_progress", Context.MODE_PRIVATE)

    data class Entry(val positionMs: Long, val durationMs: Long?, val speed: Double?, val finished: Boolean?, val at: Long)

    fun put(bookId: String, e: Entry) {
        prefs.edit().putString(bookId, listOf(e.positionMs, e.durationMs ?: "", e.speed ?: "", e.finished ?: "", e.at).joinToString("|")).apply()
    }

    fun get(bookId: String): Entry? = prefs.getString(bookId, null)?.let(::parse)

    fun all(): Map<String, Entry> = prefs.all.mapNotNull { (k, v) -> (v as? String)?.let(::parse)?.let { k to it } }.toMap()

    /** Removes the entry only if it is still the one that was sent. */
    fun remove(bookId: String, sent: Entry? = null) {
        if (sent == null || get(bookId) == sent) prefs.edit().remove(bookId).apply()
    }

    private fun parse(s: String): Entry? {
        val p = s.split('|')
        if (p.size < 5) return null
        return Entry(
            positionMs = p[0].toLongOrNull() ?: return null,
            durationMs = p[1].toLongOrNull(),
            speed = p[2].toDoubleOrNull(),
            finished = p[3].toBooleanStrictOrNull(),
            at = p[4].toLongOrNull() ?: 0
        )
    }
}
