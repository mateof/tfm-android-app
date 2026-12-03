package com.mateof.tfm.data.repo

import com.mateof.tfm.data.model.ApiFileDto
import com.mateof.tfm.data.model.ChannelMessageDto
import com.mateof.tfm.data.model.PlayerTrackDto
import com.mateof.tfm.data.prefs.ServerPreferences
import com.mateof.tfm.playback.QueueTrack
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Builds absolute, playable/downloadable URLs from the (sometimes relative)
 * URLs the API returns, appending the API key for consumers that cannot send
 * headers (media players, DownloadManager, `<img>`-style loads).
 */
@Singleton
class MediaUrls @Inject constructor(private val prefs: ServerPreferences) {

    fun absolute(url: String?): String? {
        if (url.isNullOrBlank()) return null
        val base = prefs.current.normalizedBaseUrl
        return if (url.startsWith("http://") || url.startsWith("https://")) url
        else base + (if (url.startsWith("/")) url else "/$url")
    }

    /** Absolute URL with the API key appended as query parameter. */
    fun withKey(url: String?): String? {
        val abs = absolute(url) ?: return null
        val key = prefs.current.apiKey
        if (key.isBlank()) return abs
        val sep = if (abs.contains('?')) '&' else '?'
        return "$abs${sep}apiKey=$key"
    }

    fun channelImage(channelId: Long): String? =
        withKey("/api/v1/channels/$channelId/image")

    fun localDownload(path: String): String? =
        withKey("/api/v1/local/download?path=" + java.net.URLEncoder.encode(path, "UTF-8"))

    /** Small JPEG of a photo/video entry (server 4.x); Coil sends the key as a header. */
    fun thumbnail(file: ApiFileDto): String? = absolute(file.thumbnailUrl)

    fun messageThumbnail(channelId: String, messageId: Long): String? =
        withKey("/api/v1/channels/$channelId/messages/$messageId/thumbnail")

    /** The attachment of any message, without indexing it (`messages.content`). */
    fun messageContent(channelId: String, messageId: Long): String? =
        withKey("/api/v1/channels/$channelId/messages/$messageId/content")

    fun fileContent(channelId: String, fileId: String): String? =
        withKey("/api/v1/channels/$channelId/files/$fileId/content")

    /** A channel audio file as a queue entry, with Telegram's thumbnail as its cover. */
    fun channelTrack(file: ApiFileDto, channelId: String, channelName: String?): QueueTrack? {
        val url = withKey(file.streamUrl ?: file.contentUrl) ?: return null
        return QueueTrack(
            url = url,
            title = file.name.substringBeforeLast('.').ifBlank { file.name },
            artist = channelName,
            artworkUrl = file.messageId?.let { messageThumbnail(channelId, it) },
            channelId = channelId,
            fileId = file.id,
            channelName = channelName,
            fileName = file.name,
            sizeBytes = file.size
        )
    }

    /** A local-storage audio file (its id is the path relative to the local root). */
    fun localTrack(file: ApiFileDto): QueueTrack? {
        val url = withKey(file.streamUrl ?: file.downloadUrl) ?: localDownload(file.id) ?: return null
        return QueueTrack(
            url = url,
            title = file.name.substringBeforeLast('.').ifBlank { file.name },
            artist = "Local",
            localPath = file.id,
            fileName = file.name,
            sizeBytes = file.size
        )
    }

    /** An audio message played straight from Telegram; not a server file, so not synced. */
    fun messageTrack(message: ChannelMessageDto, channelId: String, channelName: String?): QueueTrack? {
        val url = messageContent(channelId, message.id) ?: return null
        val title = message.title?.takeIf { it.isNotBlank() }
            ?: message.fileName?.substringBeforeLast('.')
            ?: "Audio ${message.id}"
        return QueueTrack(
            url = url,
            title = title,
            artist = message.performer?.takeIf { it.isNotBlank() } ?: channelName,
            artworkUrl = messageThumbnail(channelId, message.id),
            channelName = channelName,
            mediaId = "msg:$channelId:${message.id}"
        )
    }

    /** A favourite / history entry back into the queue. */
    fun playerTrack(track: PlayerTrackDto): QueueTrack? {
        val name = track.fileName ?: track.title ?: return null
        val title = track.title?.takeIf { it.isNotBlank() } ?: name.substringBeforeLast('.')
        return if (track.isLocalFile) {
            val path = track.filePath ?: return null
            QueueTrack(
                url = localDownload(path) ?: return null,
                title = title,
                artist = track.artist ?: "Local",
                localPath = path,
                fileName = name,
                sizeBytes = track.fileSize
            )
        } else {
            val ch = track.channelId ?: return null
            val id = track.fileId ?: return null
            QueueTrack(
                url = fileContent(ch, id) ?: return null,
                title = title,
                artist = track.artist ?: track.channelName,
                channelId = ch,
                fileId = id,
                channelName = track.channelName,
                fileName = name,
                sizeBytes = track.fileSize
            )
        }
    }
}
