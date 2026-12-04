package com.mateof.tfm.playback

import android.net.Uri
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.TransferListener

/**
 * Makes a file the server sends in pieces look like one stream.
 *
 * While a channel file is still coming from Telegram, the server answers each
 * request with a `206` of a couple of megabytes, and `Content-Range` carries the
 * real size (`bytes 0-524287/7340032`). Browsers and VLC ask for the next piece
 * on their own. ExoPlayer instead treats the first piece as the whole file: a
 * 3 minute song showed 15 seconds and skipped to the next track there.
 *
 * This source reports the real size taken from `Content-Range`, and when a piece
 * ends before that size it opens the next range and keeps reading.
 */
@UnstableApi
class StitchingDataSource(private val upstream: DataSource) : DataSource {

    private var spec: DataSpec? = null
    /** Bytes handed out since [open], relative to the spec's position. */
    private var read = 0L
    /** How many bytes the caller expects in total, or [C.LENGTH_UNSET]. */
    private var expected = C.LENGTH_UNSET.toLong()
    private var opened = false

    override fun addTransferListener(transferListener: TransferListener) = upstream.addTransferListener(transferListener)

    override fun open(dataSpec: DataSpec): Long {
        spec = dataSpec
        read = 0
        val upstreamLength = upstream.open(dataSpec)
        opened = true
        val total = documentSize()
        expected = when {
            dataSpec.length != C.LENGTH_UNSET.toLong() -> dataSpec.length
            total != null && total > dataSpec.position -> total - dataSpec.position
            else -> upstreamLength
        }
        return expected
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        if (length == 0) return 0
        val n = upstream.read(buffer, offset, length)
        if (n != C.RESULT_END_OF_INPUT) {
            read += n
            return n
        }
        // The piece ended early: ask for the rest, once per piece.
        val s = spec ?: return C.RESULT_END_OF_INPUT
        if (expected == C.LENGTH_UNSET.toLong() || read >= expected) return C.RESULT_END_OF_INPUT
        upstream.close()
        opened = false
        upstream.open(s.subrange(read))
        opened = true
        val more = upstream.read(buffer, offset, length)
        if (more == C.RESULT_END_OF_INPUT) return C.RESULT_END_OF_INPUT
        read += more
        return more
    }

    /** The total size from `Content-Range: bytes a-b/total`, when the server sent one. */
    private fun documentSize(): Long? = upstream.responseHeaders.entries
        .firstOrNull { it.key.equals("Content-Range", ignoreCase = true) }
        ?.value?.firstOrNull()
        ?.substringAfterLast('/')?.trim()?.toLongOrNull()

    override fun getUri(): Uri? = upstream.uri

    override fun getResponseHeaders(): Map<String, List<String>> = upstream.responseHeaders

    override fun close() {
        spec = null
        if (opened) {
            opened = false
            upstream.close()
        }
    }

    class Factory(private val upstream: DataSource.Factory) : DataSource.Factory {
        override fun createDataSource(): DataSource = StitchingDataSource(upstream.createDataSource())
    }
}
