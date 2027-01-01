/* Copyright (C) 2026 Abdul Samad. SPDX-License-Identifier: GPL-3.0-only */

package com.abdulsamad.smix

import android.net.Uri
import androidx.media3.common.C
import androidx.media3.datasource.*
import androidx.media3.datasource.okhttp.OkHttpDataSource
import com.metrolist.innertubex.extraction.PlayableStream
import java.io.*
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import okhttp3.OkHttpClient

/** One pipe per Media3 loader. Resolution, segment reads and reconnects stay off the UI thread. */
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
class StreamPipe(private val app: Smix, private val http: OkHttpClient, private val movie: Movie? = null, private val soundtrack: Boolean = false) : BaseDataSource(true) {
    private var current: Uri? = null
    private var upstream: DataSource? = null
    private var rest = -1L
    private var offset = 0L
    private var portion = -1L
    private var direct: PlayableStream.Direct? = null
    private var feed: Channel<ByteArray>? = null
    private var producer: Job? = null
    private var packet = ByteArray(0)
    private var cursor = 0
    private var started = false
    override fun getUri() = current

    override fun open(spec: DataSpec): Long {
        transferInitializing(spec)
        current = spec.uri
        val id = spec.uri.lastPathSegment ?: throw IOException("Missing track")
        offset = spec.position
        return io {
            val grant = movie?.grant ?: runBlocking { app.source.resolve(id, app.shelf.data.value.economy) }
            val total = (if (movie != null && !soundtrack) grant.stream.videoContentLengthBytes else grant.stream.contentLengthBytes)?.takeIf { it > 0 }
            rest = when {
                total == null -> spec.length
                spec.length < 0 -> (total - offset).coerceAtLeast(0)
                else -> minOf(spec.length, (total - offset).coerceAtLeast(0))
            }
            when (grant) {
                is PlayableStream.Direct -> {
                    direct = grant
                    if (rest != 0L) openRange(grant)
                }

                is PlayableStream.Sabr -> {
                    val requests = Channel<ByteArray>(2)
                    feed = requests
                    val target = offset
                    producer = CoroutineScope(Dispatchers.IO).launch {
                        try {
                            var at = target
                            (if (movie != null && !soundtrack) grant.video() else grant.audio()).collect { chunk ->
                                if (chunk.endRangeExclusive > at) {
                                    if (chunk.startRange > at) throw IOException("Missing audio segment")
                                    val skip = (at - chunk.startRange).toInt()
                                    requests.send(if (skip == 0) chunk.data else chunk.data.copyOfRange(skip, chunk.data.size))
                                    at = chunk.endRangeExclusive
                                }
                            }
                            requests.close()
                        } catch (e: Exception) {
                            requests.close(e)
                        }
                    }
                }

                is PlayableStream.Hls -> throw IOException("Live broadcasts are not songs")
            }
            started = true
            transferStarted(spec)
            rest
        }
    }
    private fun openRange(grant: PlayableStream.Direct) {
        val meta = grant.stream
        portion = if ((meta.requireBoundedRange || meta.useRangeChunks) && rest > 0) {
            minOf(rest, meta.rangeChunkSizeBytes.takeIf { it > 0 } ?: 524288L)
        } else {
            rest
        }
        val source = OkHttpDataSource.Factory(http).setDefaultRequestProperties(meta.headers).createDataSource()
        upstream = source
        val available = source.open(DataSpec.Builder().setUri(if (movie != null && !soundtrack) grant.videoUrl ?: grant.audioUrl else grant.audioUrl).setPosition(offset).setLength(portion).build())
        if (rest < 0 && available >= 0) {
            rest = available
            portion = available
        }
    }
    override fun read(buffer: ByteArray, at: Int, length: Int): Int = io {
        if (length == 0) return@io 0
        if (rest == 0L) return@io C.RESULT_END_OF_INPUT
        val cap = if (rest < 0) length else minOf(rest, length.toLong()).toInt()
        val stream = direct
        val count = if (stream != null) {
            if (portion == 0L) {
                upstream?.close()
                openRange(stream)
            }
            upstream!!.read(buffer, at, if (portion > 0) minOf(cap.toLong(), portion).toInt() else cap)
        } else {
            while (cursor >= packet.size) {
                val next = runBlocking { withTimeout(24000) { feed!!.receiveCatching() } }
                next.exceptionOrNull()?.let { throw IOException("Audio interrupted", it) }
                packet = next.getOrNull() ?: if (rest > 0) throw EOFException() else return@io C.RESULT_END_OF_INPUT
                cursor = 0
            }
            val n = minOf(cap, packet.size - cursor)
            packet.copyInto(buffer, at, cursor, cursor + n)
            cursor += n
            n
        }
        if (count < 0 && rest > 0) throw EOFException()
        if (count > 0) {
            if (rest > 0) rest -= count
            if (portion > 0) portion -= count
            offset += count
            bytesTransferred(count)
        }
        count
    }
    private inline fun <T> io(action: () -> T): T = try {
        action()
    } catch (e: Exception) {
        if (e is InterruptedException) throw InterruptedIOException()
        if (e is IOException) throw e
        throw IOException("Unable to load track", e)
    }
    override fun close() {
        producer?.cancel()
        feed?.cancel()
        producer = null
        feed = null
        packet = ByteArray(0)
        cursor = 0
        direct = null
        current = null
        portion = -1L
        try {
            upstream?.close()
        } finally {
            upstream = null
            if (started) {
                started = false
                transferEnded()
            }
        }
    }
}
