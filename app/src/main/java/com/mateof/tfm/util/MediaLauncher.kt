package com.mateof.tfm.util

import com.mateof.tfm.data.model.ApiFileDto
import com.mateof.tfm.data.repo.MediaUrls
import com.mateof.tfm.ui.screens.files.PlayAction
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Opens a channel video or photo the way the user chose in Settings: the
 * internal player (which keeps the watch position on the server) or an
 * external app.
 */
@Singleton
class MediaLauncher @Inject constructor(
    private val mediaUrls: MediaUrls,
    private val videoPlayers: VideoPlayers
) {
    fun video(file: ApiFileDto, channelId: String, title: String = file.name): PlayAction {
        val url = mediaUrls.withKey(file.streamUrl ?: file.contentUrl) ?: return PlayAction.None
        return if (videoPlayers.launchExternal(url, title)) PlayAction.HandedOff
        else PlayAction.OpenVideo(url, title, channelId, file.id)
    }

    fun photo(file: ApiFileDto): PlayAction {
        val url = mediaUrls.withKey(file.contentUrl ?: file.streamUrl ?: file.downloadUrl) ?: return PlayAction.None
        return PlayAction.OpenImage(url, file.name)
    }
}
