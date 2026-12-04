package com.mateof.tfm.data.offline

import android.content.Context
import android.net.Uri
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import java.io.File
import java.security.MessageDigest
import javax.inject.Inject
import javax.inject.Singleton

@Serializable
data class OfflineTrack(
    val key: String,
    val title: String,
    val artist: String? = null,
    val channelId: String? = null,
    val fileId: String? = null,
    val channelName: String? = null,
    val fileName: String? = null,
    val file: String,
    val size: Long = 0,
    val addedAt: Long = System.currentTimeMillis()
)

/**
 * Music kept on the phone for listening without a connection. Files live in
 * the app's private storage (they go away with the app) and an index.json
 * maps track keys to them.
 */
@Singleton
class OfflineStore @Inject constructor(@ApplicationContext private val context: Context) {
    private val json = Json { ignoreUnknownKeys = true }
    val dir: File = File(context.filesDir, "offline").apply { mkdirs() }
    private val indexFile = File(dir, "index.json")

    private val _tracks = MutableStateFlow(read())
    val tracks: StateFlow<Map<String, OfflineTrack>> = _tracks.asStateFlow()

    private fun read(): Map<String, OfflineTrack> = runCatching {
        json.decodeFromString(ListSerializer(OfflineTrack.serializer()), indexFile.readText())
            .filter { File(dir, it.file).exists() }
            .associateBy { it.key }
    }.getOrDefault(emptyMap())

    @Synchronized
    private fun write(map: Map<String, OfflineTrack>) {
        indexFile.writeText(json.encodeToString(ListSerializer(OfflineTrack.serializer()), map.values.toList()))
    }

    fun has(key: String) = key in _tracks.value

    /** file:// URI of a downloaded track, or null. */
    fun localUri(key: String): String? = _tracks.value[key]?.let { Uri.fromFile(File(dir, it.file)).toString() }

    /** Where a download of [key] is written; the name does not depend on the title. */
    fun fileFor(key: String, extension: String): File {
        val hash = MessageDigest.getInstance("SHA-1").digest(key.toByteArray()).joinToString("") { "%02x".format(it) }.take(24)
        return File(dir, "$hash.${extension.trimStart('.').ifBlank { "bin" }}")
    }

    @Synchronized
    fun add(track: OfflineTrack) {
        _tracks.update { it + (track.key to track) }
        write(_tracks.value)
    }

    @Synchronized
    fun remove(key: String) {
        _tracks.value[key]?.let { File(dir, it.file).delete() }
        _tracks.update { it - key }
        write(_tracks.value)
    }

    fun totalBytes(): Long = _tracks.value.values.sumOf { it.size }
}
