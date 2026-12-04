package com.mateof.tfm.data.repo

import android.util.Log
import com.mateof.tfm.core.apiCall
import com.mateof.tfm.data.api.FilesApi
import com.mateof.tfm.data.api.LocalApi
import com.mateof.tfm.data.model.ApiFileDto
import com.mateof.tfm.data.model.AudioInfoDto
import com.mateof.tfm.data.model.AudioInfoRequest
import com.mateof.tfm.data.model.CueSheetDto
import com.mateof.tfm.data.model.Feature
import com.mateof.tfm.playback.QueueTrack
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import javax.inject.Inject
import javax.inject.Singleton

/**
 * The title, performer, duration and cover that Telegram keeps for audio
 * documents (`files.audioInfo`), asked in batches when a folder is listed and
 * kept for the session, so lists and the queue show real song names before a
 * byte of the file is read.
 */
@Singleton
class AudioDetails @Inject constructor(
    private val filesApi: FilesApi,
    private val capabilities: ServerCapabilities
) {
    private val _info = MutableStateFlow<Map<String, AudioInfoDto>>(emptyMap())
    /** By [key] (channel + file id). */
    val info: StateFlow<Map<String, AudioInfoDto>> = _info.asStateFlow()
    private val asked = HashSet<String>()

    fun key(channelId: String, fileId: String) = "$channelId:$fileId"

    operator fun get(channelId: String, fileId: String): AudioInfoDto? = _info.value[key(channelId, fileId)]

    /** Asks for the audio files of [files] not asked yet. Failures are ignored. */
    suspend fun load(channelId: String, files: List<ApiFileDto>, collectionId: String? = null) {
        if (!capabilities.has(Feature.AUDIO_INFO)) return
        val ids = synchronized(asked) {
            files.filter { it.isFile && it.category.equals("Audio", true) }
                .map { it.id }
                .filter { asked.add(key(channelId, it)) }
        }
        for (batch in ids.chunked(BATCH)) {
            runCatching { apiCall { filesApi.audioInfo(channelId, AudioInfoRequest(batch, collectionId)) } }
                .onSuccess { list ->
                    val useful = list.filter { it.title != null || it.performer != null || it.duration != null || it.hasCover }
                    if (useful.isNotEmpty()) _info.update { m -> m + useful.associateBy { key(channelId, it.fileId) } }
                }
                .onFailure {
                    Log.w(TAG, "audio-info: ${it.message}")
                    synchronized(asked) { batch.forEach { id -> asked.remove(key(channelId, id)) } }
                }
        }
    }

    /** A channel track with Telegram's names and cover, when it has them. */
    fun enrich(track: QueueTrack, mediaUrls: MediaUrls): QueueTrack {
        val ch = track.channelId ?: return track
        val id = track.fileId ?: return track
        val i = get(ch, id) ?: return track
        return track.copy(
            title = i.title ?: track.title,
            artist = i.performer ?: track.artist,
            artworkUrl = if (i.hasCover) mediaUrls.withKey(i.coverUrl) ?: track.artworkUrl else track.artworkUrl
        )
    }

    /** "Performer – Title · 3:45", or null when Telegram knows nothing of the file. */
    fun describe(channelId: String, fileId: String): String? {
        val i = get(channelId, fileId) ?: return null
        val name = listOfNotNull(i.performer, i.title).joinToString(" – ").ifBlank { null }
        val duration = i.duration?.let { com.mateof.tfm.core.Format.duration(it * 1000L) }
        return listOfNotNull(name, duration).joinToString("  ·  ").ifBlank { null }
    }

    private companion object {
        const val TAG = "AudioDetails"
        const val BATCH = 200
    }
}

/** Cue sheets: an album ripped to one file, split into tracks by a `.cue` next to it. */
@Singleton
class CueSheets @Inject constructor(
    private val filesApi: FilesApi,
    private val localApi: LocalApi,
    private val capabilities: ServerCapabilities,
    private val mediaUrls: MediaUrls,
    private val audioDetails: AudioDetails
) {
    val supported: Boolean get() = capabilities.has(Feature.CUE)

    suspend fun channel(channelId: String, fileId: String, collectionId: String? = null): CueSheetDto =
        apiCall { filesApi.cue(channelId, fileId, collectionId) }

    suspend fun local(path: String): CueSheetDto = apiCall { localApi.cue(path) }

    /**
     * One queue entry per track whose file was found: the file clipped to the
     * track, named after the track. [channelId] null means local storage.
     */
    fun tracks(sheet: CueSheetDto, channelId: String?, channelName: String?): List<QueueTrack> {
        val cueKey = if (channelId != null) TrackKeys.channel(channelId, sheet.id) else TrackKeys.local(sheet.id)
        return sheet.tracks.mapNotNull { t ->
            val file = t.file ?: return@mapNotNull null
            val base = (if (channelId != null) mediaUrls.channelTrack(file, channelId, channelName) else mediaUrls.localTrack(file))
                ?: return@mapNotNull null
            val withCover = if (channelId != null) audioDetails.enrich(base, mediaUrls) else base
            base.copy(
                title = t.title ?: "Pista ${t.number}",
                artist = t.performer ?: sheet.performer ?: base.artist,
                album = sheet.title,
                artworkUrl = withCover.artworkUrl,
                mediaId = TrackKeys.cue(cueKey, t.number),
                clipStartMs = (t.start * 1000).toLong(),
                clipEndMs = t.end?.let { (it * 1000).toLong() }
            )
        }
    }

    companion object {
        fun isCue(file: ApiFileDto): Boolean = file.isFile && file.name.endsWith(".cue", ignoreCase = true)
    }
}
