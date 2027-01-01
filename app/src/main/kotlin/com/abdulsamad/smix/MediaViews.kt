/* Copyright (C) 2026 Abdul Samad. SPDX-License-Identifier: GPL-3.0-only */
@file:OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)

package com.abdulsamad.smix

import android.os.Build
import android.os.PowerManager
import android.os.SystemClock
import android.view.TextureView
import androidx.activity.compose.BackHandler
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.*
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.*
import androidx.compose.ui.text.font.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.*
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.datasource.DataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.allowHardware
import coil3.toBitmap
import com.metrolist.innertubex.pages.LyricLine
import kotlin.math.*
import kotlinx.coroutines.*

internal val mediaHttp by lazy { okhttp3.OkHttpClient.Builder().connectTimeout(12, java.util.concurrent.TimeUnit.SECONDS).readTimeout(25, java.util.concurrent.TimeUnit.SECONDS).build() }

internal fun movingFrames(a: IntArray, b: IntArray): Boolean = a.indices.count { i ->
    val x = a[i]
    val y = b[i]
    abs((x shr 16 and 255) - (y shr 16 and 255)) + abs((x shr 8 and 255) - (y shr 8 and 255)) + abs((x and 255) - (y and 255)) > 55
} > a.size / 7

@Composable fun VideoWatch(d: Desk) {
    val online by d.app.net.status.collectAsStateWithLifecycle()
    val t = d.now
    val next = d.queue.getOrNull(d.index + 1)?.track()
    val owner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    val cache = remember { mutableMapOf<String, Pair<Long, Movie>>() }
    suspend fun lookup(song: Track): Movie? {
        val now = android.os.SystemClock.elapsedRealtime()
        cache[song.id]?.takeIf { now - it.first < 600000 }?.let { return it.second }
        return try {
            withTimeoutOrNull(35000) { d.app.source.movie(song) }?.also {
                if (cache.size >= 3) cache.remove(cache.keys.first())
                cache[song.id] = now to it
            }
        } catch (e: Exception) {
            currentCoroutineContext().ensureActive()
            null
        }
    }
    LaunchedEffect(next?.id, online, t?.id) {
        if (online && !d.testing && next != null && next.id != t?.id) {
            delay(2000)
            lookup(next)
        }
    }
    var probe by remember { mutableStateOf<TextureView?>(null) }
    if (t != null && online && !d.testing) AndroidView(factory = { TextureView(it).also { v -> probe = v } }, modifier = Modifier.size(104.dp, 60.dp).alpha(.01f))
    LaunchedEffect(t?.id, online, probe, owner) {
        d.video = false
        d.full = false
        d.videoSource = null
        val surface = probe ?: return@LaunchedEffect
        if (!online || t == null || d.testing) return@LaunchedEffect
        val m = lookup(t) ?: return@LaunchedEffect
        owner.lifecycle.repeatOnLifecycle(androidx.lifecycle.Lifecycle.State.STARTED) {
            val p = ExoPlayer.Builder(d.app).build()
            val audio = d.player
            val volume = audio?.volume ?: 1f
            var mix = 0f
            try {
                p.volume = 0f
                fun part(sound: Boolean) = ProgressiveMediaSource.Factory(DataSource.Factory { StreamPipe(d.app, mediaHttp, m, sound) }).createMediaSource(MediaItem.fromUri("smix://film/" + m.id))
                val separate = abs(m.extra) > 1
                val alignment = async { if (separate) withTimeoutOrNull(4000) { d.app.source.alignment(m) } else 0L }
                val source = if (separate) androidx.media3.exoplayer.source.MergingMediaSource(true, part(false), part(true)) else part(false)
                p.setVideoTextureView(surface)
                p.setMediaSource(source, (t.seconds * 310L).coerceAtLeast(0))
                p.prepare()
                p.play()
                val verified = withTimeoutOrNull(15000) {
                    var prev: IntArray? = null
                    var changes = 0
                    while (isActive && p.playerError == null && p.playbackState != Player.STATE_ENDED) {
                        delay(260)
                        if (!p.isPlaying || !surface.isAvailable || p.videoSize.width == 0) continue
                        val bmp = surface.getBitmap(24, 14) ?: continue
                        val pixels = IntArray(336)
                        bmp.getPixels(pixels, 0, 24, 0, 0, 24, 14)
                        bmp.recycle()
                        if (prev?.let { movingFrames(it, pixels) } == true) changes++
                        if (changes >= 2) return@withTimeoutOrNull true
                        prev = pixels
                    }
                    false
                } == true
                if (!verified) {
                    alignment.cancel()
                    return@repeatOnLifecycle
                }
                p.pause()
                p.clearVideoTextureView(surface)
                val offset = alignment.await() ?: m.extra.coerceAtLeast(0) * 500L
                fun target() = ((audio?.currentPosition ?: 0) + offset).coerceAtLeast(0)
                p.seekTo(target())
                d.moviePlayer = p
                var last = android.os.SystemClock.elapsedRealtime()
                val pm = d.app.getSystemService(PowerManager::class.java)
                while (isActive && p.playerError == null && p.playbackState != Player.STATE_ENDED) {
                    val stamp = android.os.SystemClock.elapsedRealtime()
                    val delta = (stamp - last).coerceIn(1, 50) / 210f
                    last = stamp
                    if (p.playbackState == Player.STATE_READY && d.videoSource == null) d.videoSource = m
                    val active = d.video && d.page == Page.Player && pm.isInteractive && audio?.currentMediaItem?.mediaId == t.id
                    val warm = active || mix > 0 || d.page == Page.Player && pm.isInteractive
                    val error = abs(p.currentPosition - target())
                    if (warm && error > 450 && p.playbackState == Player.STATE_READY) p.seekTo(target())
                    p.playWhenReady = warm && audio?.isPlaying == true
                    if (p.playbackParameters.speed != d.speed) p.setPlaybackSpeed(d.speed)
                    val blend = active && separate && p.isPlaying && p.audioFormat != null && error < 450 && audio.isCommandAvailable(Player.COMMAND_SET_VOLUME)
                    val newMix = if (blend) {
                        (mix + delta).coerceAtMost(1f)
                    } else if (!p.isPlaying) {
                        0f
                    } else {
                        (mix - delta).coerceAtLeast(0f)
                    }
                    if (newMix != mix) {
                        mix = newMix
                        audio?.volume = volume * (1f - mix)
                        p.volume = volume * mix
                    }
                    delay(
                        if (mix > 0f && mix < 1f) {
                            16
                        } else if (warm) {
                            75
                        } else {
                            350
                        }
                    )
                }
            } finally {
                if (mix > 0) audio?.volume = volume
                p.volume = 0f
                p.release()
                d.moviePlayer = null
                d.videoSource = null
                d.video = false
                d.full = false
            }
        }
    }
}

@Composable fun Film(d: Desk, m: Movie) {
    val p = d.moviePlayer
    if (d.videoSource == m && p != null) {
        Box(Modifier.fillMaxSize().background(Color.Black), contentAlignment = Alignment.Center) {
            AndroidView(factory = { TextureView(it) }, modifier = Modifier.aspectRatio(16 / 9f).fillMaxWidth(), update = { p.setVideoTextureView(it) }, onRelease = { if (d.moviePlayer === p) p.clearVideoTextureView(it) })
        }
    }
}
private fun part(line: LyricLine, pos: Long, end: Long): Int {
    val at = ((pos - line.startMillis).toFloat() / (end - line.startMillis).coerceAtLeast(1)).coerceIn(0f, 1f)
    val index = (line.text.length * at).toInt()
    return line.text.indexOf(' ', index).let { if (it < 0) line.text.length else it }
}

@Composable fun Words(d: Desk) {
    val t = d.now ?: return
    val simple = Simple.current
    val online by d.app.net.status.collectAsStateWithLifecycle()
    var retry by remember { mutableIntStateOf(0) }
    var list by remember(t.id) { mutableStateOf<List<LyricLine>?>(null) }
    var failed by remember { mutableStateOf(false) }
    val roman = d.opts.on("roman")
    LaunchedEffect(t.id, retry, online, roman) {
        failed = false
        if (d.testing) {
            list = emptyList()
            return@LaunchedEffect
        }
        if (!online) return@LaunchedEffect
        try {
            val lines = d.app.source.words(t.id)
            list = if (roman && Build.VERSION.SDK_INT >= 29) {
                withContext(Dispatchers.Default) {
                    val latin = android.icu.text.Transliterator.getInstance("Any-Latin")
                    lines.map { it.copy(text = latin.transliterate(it.text)) }
                }
            } else {
                lines
            }
        } catch (e: Exception) {
            ensureActive()
            failed = true
        }
    }
    val at = position(d, 120)
    val lyrics = list.orEmpty()
    val current = lyrics.indexOfLast { it.startMillis >= 0 && it.startMillis <= at }
    val scroll = rememberLazyListState()
    val density = LocalDensity.current
    LaunchedEffect(current, simple) {
        if (current >= 0) {
            val top = with(density) { -105.dp.roundToPx() }
            if (simple) scroll.scrollToItem(current, top) else scroll.animateScrollToItem(current, top)
        }
    }
    Column(Modifier.fillMaxSize().padding(horizontal = 20.dp)) {
        Row(Modifier.fillMaxWidth().heightIn(min = 56.dp), verticalAlignment = Alignment.CenterVertically) {
            Key(Mark.Down, "Close lyrics") { d.back() }
            Text("Now playing", Modifier.weight(1f), textAlign = TextAlign.Center, fontSize = 19.sp, fontWeight = FontWeight.Bold)
            Key(Mark.More, "Lyrics settings") { d.go(Page.LyricsOptions) }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Art(t, Modifier.size(64.dp))
            Column(Modifier.padding(start = 14.dp)) {
                Title(t.title, 21)
                Small(t.artist)
            }
        }
        Box(Modifier.weight(1f)) {
            when {
                !online && lyrics.isEmpty() -> Hint("Lyrics need an internet connection.")

                failed -> Blank(Mark.Note, "Lyrics couldn’t load", "Check the connection and try again.", "Retry") { retry++ }

                list == null -> Skeleton()

                lyrics.isEmpty() -> Hint("Lyrics aren’t available for this song.")

                else -> LazyColumn(state = scroll, contentPadding = PaddingValues(top = 24.dp, bottom = 120.dp)) {
                    itemsIndexed(lyrics) { i, line ->
                        val active = current == i
                        val end = line.endMillis.takeIf { it > line.startMillis } ?: lyrics.getOrNull(i + 1)?.startMillis ?: line.startMillis + 4000
                        val span = if (active) part(line, at, end) else 0
                        val accent = Accent.current
                        Text(
                            buildAnnotatedString {
                                append(line.text)
                                if (active && span > 0) addStyle(SpanStyle(color = accent), 0, span)
                            },
                            Modifier.fillMaxWidth().clickable(enabled = line.startMillis >= 0) { d.player?.seekTo(line.startMillis) }.padding(vertical = 12.dp),
                            color = if (active || line.startMillis < 0) Paper else Muted.copy(.64f),
                            fontSize = if (active) 29.sp else 25.sp,
                            lineHeight = 35.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }
        if (d.opts.on("translate") && lyrics.isNotEmpty()) {
            val target = d.opts.get("lyrics", "Original")
            TextButton(onClick = {
                val intent = android.content.Intent(android.content.Intent.ACTION_PROCESS_TEXT).setType("text/plain").putExtra(android.content.Intent.EXTRA_PROCESS_TEXT, lyrics[current.coerceAtLeast(0)].text).putExtra(android.content.Intent.EXTRA_PROCESS_TEXT_READONLY, true)
                d.external(android.content.Intent.createChooser(intent, "Translate line · " + target))
            }) { Text("Translate line · " + target) }
        }
        Wave(t)
        TransportButtons(d, false)
    }
}
