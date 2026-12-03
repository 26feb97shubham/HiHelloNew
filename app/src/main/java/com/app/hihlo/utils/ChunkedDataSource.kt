package com.app.hihlo.utils

import android.net.Uri
import android.util.Log
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.HttpDataSource
import androidx.media3.datasource.TransferListener

/**
 * Instagram-style byte-range loading.
 *
 * A normal progressive download opens ONE HTTP request ("Range: bytes=0-") and keeps reading
 * the whole file on that connection. This wrapper instead asks the server for the video in
 * fixed-size pieces ("Range: bytes=0-1048575", then "bytes=1048576-2097151", ...), opening the
 * next piece only when the player actually needs more data. Combined with the small rolling
 * buffer in [MediaStreaming.chunkedLoadControl], a reel you swipe past after 2 seconds costs
 * one or two chunks instead of the whole file, and each chunk lands in the disk cache.
 *
 * If the server does not support ranges (no Content-Range in the reply), it falls back to a
 * single streaming request so playback never breaks.
 */
@OptIn(UnstableApi::class)
class ChunkedDataSource(
    private val upstream: HttpDataSource,
    private val chunkBytes: Long
) : DataSource {

    class Factory(
        private val upstreamFactory: HttpDataSource.Factory,
        private val chunkBytes: Long
    ) : DataSource.Factory {
        override fun createDataSource(): DataSource =
            ChunkedDataSource(upstreamFactory.createDataSource(), chunkBytes)
    }

    private var spec: DataSpec? = null
    private var position = 0L           // absolute position of the next byte to read
    private var endExclusive = C.LENGTH_UNSET.toLong() // absolute end, when known
    private var chunkBounded = false     // true while the open request is a bounded range
    private var opened = false

    override fun addTransferListener(transferListener: TransferListener) {
        upstream.addTransferListener(transferListener)
    }

    override fun open(dataSpec: DataSpec): Long {
        spec = dataSpec
        position = dataSpec.position
        endExclusive = if (dataSpec.length != C.LENGTH_UNSET.toLong()) {
            dataSpec.position + dataSpec.length
        } else C.LENGTH_UNSET.toLong()

        openChunk(first = true)
        opened = true

        return if (endExclusive != C.LENGTH_UNSET.toLong()) endExclusive - position
        else C.LENGTH_UNSET.toLong()
    }

    /** Opens the next range request starting at [position]. */
    private fun openChunk(first: Boolean): Long {
        val base = spec ?: throw IllegalStateException("not opened")
        val remaining = if (endExclusive != C.LENGTH_UNSET.toLong()) endExclusive - position
        else Long.MAX_VALUE
        val length = minOf(chunkBytes, remaining)
        val chunkSpec = base.buildUpon()
            .setPosition(position)
            .setLength(length)
            // gzip and byte ranges don't mix
            .setFlags(base.flags and DataSpec.FLAG_ALLOW_GZIP.inv())
            .build()
        val opened = upstream.open(chunkSpec)

        val contentRange = upstream.responseHeaders.entries
            .firstOrNull { it.key.equals("Content-Range", ignoreCase = true) }
            ?.value?.firstOrNull()
        if (contentRange == null) {
            // Server ignored the Range header and is sending the whole body: stream it in one go
            // instead of re-downloading from the start for every chunk.
            // (If the whole body already fits in this first response, keep it - e.g. playlists.)
            if (first && (opened == C.LENGTH_UNSET.toLong() || opened >= length)) {
                upstream.close()
                upstream.open(
                    base.buildUpon().setPosition(position)
                        .setLength(
                            if (endExclusive != C.LENGTH_UNSET.toLong()) endExclusive - position
                            else C.LENGTH_UNSET.toLong()
                        ).build()
                )
                Log.w(TAG, "No range support for ${base.uri}; streaming normally")
            }
            chunkBounded = false
            return opened
        }
        chunkBounded = true
        // "bytes 0-1048575/12345678" -> learn the full size so we know when to stop.
        if (endExclusive == C.LENGTH_UNSET.toLong()) {
            contentRange.substringAfter('/', "").trim().toLongOrNull()?.let { endExclusive = it }
        }
        return opened
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        if (length == 0) return 0
        while (true) {
            if (endExclusive != C.LENGTH_UNSET.toLong() && position >= endExclusive) {
                return C.RESULT_END_OF_INPUT
            }
            val read = upstream.read(buffer, offset, length)
            if (read != C.RESULT_END_OF_INPUT) {
                position += read
                return read
            }
            // Current chunk finished.
            if (!chunkBounded) return C.RESULT_END_OF_INPUT
            if (endExclusive != C.LENGTH_UNSET.toLong() && position >= endExclusive) {
                return C.RESULT_END_OF_INPUT
            }
            upstream.close()
            try {
                openChunk(first = false)
            } catch (e: HttpDataSource.InvalidResponseCodeException) {
                if (e.responseCode == 416) return C.RESULT_END_OF_INPUT // past the end
                throw e
            }
        }
    }

    override fun getUri(): Uri? = upstream.uri

    override fun getResponseHeaders(): Map<String, List<String>> = upstream.responseHeaders

    override fun close() {
        if (opened) {
            opened = false
            spec = null
        }
        upstream.close()
    }

    companion object {
        private const val TAG = "ChunkedDataSource"
    }
}
