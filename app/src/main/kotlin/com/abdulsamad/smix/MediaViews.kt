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

private fun part(line: LyricLine, pos: Long, end: Long): Int {
    val at = ((pos - line.startMillis).toFloat() / (end - line.startMillis).coerceAtLeast(1)).coerceIn(0f, 1f)
    val index = (line.text.length * at).toInt()
    return line.text.indexOf(' ', index).let { if (it < 0) line.text.length else it }
}

@Composable fun Words(d: Desk, close: (() -> Unit)? = null) {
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
            Key(Mark.Down, "Close lyrics") { close?.invoke() ?: d.back() }
            Text("Now playing", Modifier.weight(1f), textAlign = TextAlign.Center, fontSize = 19.sp, fontWeight = FontWeight.Bold)
            Key(Mark.More, "Lyrics settings") {
                close?.invoke()
                d.go(Page.LyricsOptions)
            }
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
