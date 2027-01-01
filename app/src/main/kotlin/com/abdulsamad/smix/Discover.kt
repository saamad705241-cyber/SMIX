/* Copyright (C) 2026 Abdul Samad. SPDX-License-Identifier: GPL-3.0-only */
@file:OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)

package com.abdulsamad.smix

import android.os.Build
import android.os.SystemClock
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
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.*
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.datasource.DataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.allowHardware
import coil3.toBitmap
import kotlin.math.*
import kotlinx.coroutines.*

enum class Verdict { Like, Skip, Queue }
fun direction(x: Float, y: Float, threshold: Float): Verdict? = when {
    -y > threshold && -y > abs(x) -> Verdict.Queue
    abs(y) > abs(x) -> null
    x > threshold -> Verdict.Like
    x < -threshold -> Verdict.Skip
    else -> null
}
internal class Round(val d: Desk) {
    val resume = d.running
    val original = d.now?.id
    val decided = mutableStateListOf<Pair<Track, Verdict>>()
    val queued = mutableListOf<Track>()
    val seen = mutableSetOf<String>()
    var finished = false
    var preview: ExoPlayer? = null
    fun commit() {
        val liked = decided.filter { it.second == Verdict.Like }.map { it.first }
        val skipped = decided.filter { it.second == Verdict.Skip }.map { Listen(it.first, System.currentTimeMillis(), true) }
        queued += decided.filter { it.second == Verdict.Queue }.map { it.first }
        seen += decided.map { it.first.id }
        d.shelf.edit { it.copy(hearts = (liked + it.hearts).distinctBy { song -> song.id }, events = if (it.learn) (skipped + it.events).take(350) else it.events) }
        decided.clear()
    }
    fun finish(chosen: List<Track> = emptyList()) {
        if (finished) return
        finished = true
        preview?.pause()
        commit()
        if (chosen.isNotEmpty()) {
            d.back()
            d.play(chosen.first(), chosen + queued)
        } else {
            d.appendDiscover(queued, resume, original)
        }
    }
}

@Composable fun Discover(d: Desk) {
    val session = remember { d.discovery?.takeUnless { it.finished } ?: Round(d) }
    val online by d.app.net.status.collectAsStateWithLifecycle()
    val active = d.page == Page.Discover
    var batch by remember { mutableIntStateOf(0) }
    var list by remember { mutableStateOf(emptyList<Track>()) }
    var loading by remember { mutableStateOf(true) }
    val answers = session.decided
    val i = answers.size
    val current = list.getOrNull(i)
    val simple = Simple.current
    val owner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    val h = LocalHapticFeedback.current
    var attempt by remember { mutableIntStateOf(0) }
    var failed by remember { mutableStateOf(false) }
    var replay by remember { mutableStateOf(false) }
    var showLiked by remember { mutableStateOf(false) }
    var mood by remember { mutableStateOf("For you") }
    var progress by remember { mutableFloatStateOf(0f) }
    DisposableEffect(session) {
        d.discovery = session
        d.player?.pause()
        onDispose {
            if (d.page != Page.Discover) {
                session.finish()
                if (d.discovery === session) d.discovery = null
            }
        }
    }
    LaunchedEffect(active) { if (!active) session.finish() }
    LaunchedEffect(batch, online, mood) {
        if (!online || !active) return@LaunchedEffect
        loading = true
        val lib = d.shelf.data.value
        val seed = (lib.hearts + lib.recent).filter { lib.learn }.shuffled().firstOrNull() ?: d.now
        val candidates = d.app.station.value.toMutableList()
        if (!d.testing) {
            try {
                withTimeoutOrNull(7500) {
                    if (mood != "For you") {
                        candidates.addAll(0, d.app.source.search("$mood music", kind = "Songs").tracks)
                    } else if (seed != null) {
                        candidates.addAll(0, d.app.source.neighbors(seed.id))
                    } else if (candidates.isEmpty()) {
                        candidates += d.app.source.front()
                    }
                }
            } catch (e: Exception) {
                ensureActive()
            }
            if (candidates.distinctBy { it.id }.count { it.id !in session.seen } < 11) {
                try {
                    val alternate = candidates.shuffled().firstOrNull { it.id !in session.seen } ?: seed
                    if (alternate != null) candidates += d.app.source.neighbors(alternate.id)
                    if (candidates.distinctBy { it.id }.count { it.id !in session.seen } < 8) {
                        candidates += d.app.source.trending()
                    }
                } catch (e: Exception) {
                    ensureActive()
                }
            }
        }
        val exclude = session.seen + answers.map { it.first.id } + list.map { it.id } + setOfNotNull(session.original)
        val ranked = Taste.rank(candidates.shuffled(), lib, seed, exclude, .53f, 45, choices = d.opts.choices())
        val known = if (lib.learn) (lib.hearts + lib.recent).map { it.lead }.toSet() else emptySet()
        val fresh = ranked.filter { it.lead !in known }.distinctBy { it.lead }.take(3)
        val deck = ranked.filterNot { it in fresh }.toMutableList()
        fresh.forEachIndexed { n, t -> deck.add(min(deck.size, 2 + n * 3), t) }
        val incoming = deck.filterNot { it.id in exclude }.distinctBy { it.id }.take(10)
        list = (list + incoming).distinctBy { it.id }
        loading = false
    }
    LaunchedEffect(i, list.size, loading, active) {
        if (active && !loading && list.isNotEmpty() && list.size - i <= 3) {
            delay(180)
            batch++
        }
    }
    LaunchedEffect(current, attempt, active, online) {
        progress = 0f
        failed = false
        replay = false
        if (current == null || !active || !online || d.testing) return@LaunchedEffect
        owner.lifecycle.repeatOnLifecycle(androidx.lifecycle.Lifecycle.State.RESUMED) {
            val player = ExoPlayer.Builder(d.app).build()
            session.preview = player
            try {
                d.player?.pause()
                player.setAudioAttributes(androidx.media3.common.AudioAttributes.DEFAULT, true)
                player.setHandleAudioBecomingNoisy(true)
                val source = ProgressiveMediaSource.Factory(DataSource.Factory { SongData(d.app, mediaHttp) })
                val item = current.media().buildUpon().setClippingConfiguration(MediaItem.ClippingConfiguration.Builder().setEndPositionMs(15000).build()).build()
                player.setMediaSource(source.createMediaSource(item))
                player.prepare()
                player.play()
                var deadline = SystemClock.elapsedRealtime() + 25000
                while (isActive) {
                    if (player.playerError != null || SystemClock.elapsedRealtime() > deadline) {
                        failed = true
                        break
                    }
                    if (player.isPlaying) deadline = SystemClock.elapsedRealtime() + 25000
                    progress = (player.currentPosition / 15000f).coerceIn(0f, 1f)
                    if (player.playbackState == Player.STATE_ENDED || progress >= 1f) {
                        replay = true
                        progress = 1f
                        break
                    }
                    if (d.player?.isPlaying == true) {
                        player.pause()
                        replay = true
                        break
                    }
                    delay(70)
                }
            } catch (e: Exception) {
                ensureActive()
                failed = true
            } finally {
                session.preview = null
                player.release()
            }
        }
    }
    Column(Modifier.fillMaxSize().flight("discover").background(Ink), horizontalAlignment = Alignment.CenterHorizontally) {
        Top("Discover", back = true) {
            TextButton(onClick = { showLiked = true }) {
                Text("Liked (" + answers.count { it.second == Verdict.Like } + ")", color = Accent.current, maxLines = 1)
            }
        }
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 5.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("For you", "Party", "Chill", "Romance").forEach { choice ->
                FilterChip(
                    selected = mood == choice,
                    onClick = { if (mood != choice) { mood = choice; list = emptyList(); batch++ } },
                    label = { Text(choice) }
                )
            }
        }
        when {
            showLiked -> {
                val liked = answers.filter { it.second == Verdict.Like }.map { it.first }
                Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.weight(1f)) { Subhead("Liked this session") }
                    TextButton(onClick = { showLiked = false }) { Text("Back") }
                }
                LazyColumn(Modifier.weight(1f)) {
                    if (liked.isEmpty()) item { Hint("No likes yet. Swipe right on a song to save it here.") }
                    itemsIndexed(liked) { n, t -> Appear(n) { SongRow(t, onClick = { session.finish(listOf(t)) }, actions = { Glyph(Mark.Heart, Accent.current, 24.dp, true) }) } }
                }
                MainButton("Play all", enabled = liked.isNotEmpty()) { session.finish(liked) }
            }
            !online -> Blank(Mark.Cloud, "You’re offline", "Previews need an internet connection.", "View downloads") { d.downloadPage() }

            loading -> Skeleton()

            list.isEmpty() -> Blank(Mark.Wave, "No new previews", "Try another mix or check your connection.", "Try again") {
                session.seen.clear()
                batch++
            }

            current == null -> {
                Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                    if (loading) Skeleton() else {
                        Title("Finding more music", 22)
                        Hint("New picks are still being searched. Your session stays open.")
                        MainButton("Try again") { batch++ }
                    }
                }
            }

            else -> key(current.id) {
                val scope = rememberCoroutineScope()
                val a = Accent.current
                val offset = remember { Animatable(Offset.Zero, Offset.VectorConverter) }
                var drag by remember { mutableStateOf(Offset.Zero) }
                var animating by remember { mutableStateOf(false) }
                val threshold = with(LocalDensity.current) { 78.dp.toPx() }
                val hint = direction(drag.x, drag.y, threshold * .42f)
                val entrance = remember { Animatable(if (simple) 1f else .93f) }
                LaunchedEffect(current.id) { if (!simple) entrance.animateTo(1f, tween(195)) }
                val nextSize by animateFloatAsState(if (hint == null) .92f else .99f, if (simple) snap() else tween(185), label = "stack")
                fun decide(v: Verdict?) {
                    if (animating || session.finished) return
                    animating = true
                    scope.launch {
                        offset.snapTo(drag)
                        val target = when (v) {
                            Verdict.Like -> Offset(threshold * 7, drag.y)
                            Verdict.Skip -> Offset(-threshold * 7, drag.y)
                            Verdict.Queue -> Offset(0f, -threshold * 9)
                            null -> Offset.Zero
                        }
                        if (v != null && !simple && d.opts.on("haptic", true)) h.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        if (v != null) session.preview?.pause()
                        if (!simple) offset.animateTo(target, spring(.88f, 760f))
                        if (v != null) answers.add(current to v)
                        drag = Offset.Zero
                        animating = false
                    }
                }
                BoxWithConstraints(Modifier.fillMaxWidth().weight(1f).padding(22.dp, 10.dp), contentAlignment = Alignment.Center) {
                    val width = minOf(maxWidth, maxHeight, 450.dp)
                    list.getOrNull(i + 1)?.let { Art(it, Modifier.size(width).offset(y = 18.dp).scale(nextSize), ShapeCard, 480) }
                    Box(
                        Modifier.size(width).graphicsLayer {
                            val at = if (animating) offset.value else drag
                            scaleX = entrance.value
                            scaleY = entrance.value
                            translationX = at.x
                            translationY = at.y
                            rotationZ = if (simple) 0f else (at.x / threshold * 4).coerceIn(-10f, 10f)
                        }.clip(ShapeCard).pointerInput(current.id) {
                            detectDragGestures(onDragEnd = { decide(direction(drag.x, drag.y, threshold)) }, onDragCancel = { decide(null) }) { c, by ->
                                if (!animating) {
                                    c.consume()
                                    drag += by
                                }
                            }
                        }.clickable { if (!animating) session.finish(listOf(current)) }
                    ) {
                        Art(current, Modifier.fillMaxSize(), ShapeCard, 800)
                        Box(Modifier.align(Alignment.TopEnd).padding(16.dp).size(54.dp).background(Ink.copy(.85f), CircleShape), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator(progress = { progress }, modifier = Modifier.size(50.dp), color = a, trackColor = Glass, strokeWidth = 3.dp)
                            if (replay || failed) Key(Mark.Reset, "Replay") { attempt++ } else Text((15 - (15 * progress).toInt()).toString(), fontWeight = FontWeight.Bold)
                        }
                        if (hint != null) Box(Modifier.align(Alignment.Center).background(Ink.copy(.88f), CircleShape).padding(20.dp, 10.dp)) { Title(hint.name, 24) }
                    }
                }
                Title(current.title, 26, Modifier.padding(horizontal = 22.dp), 2)
                Small(current.artist)
                Hint("Because you played " + (d.now?.title ?: "similar music"))
                if (failed) {
                    AlertLine("Preview unavailable", "Retry") { attempt++ }
                } else {
                    Hint("Tap the cover to play the full song")
                }
                Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 13.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
                    listOf(Triple("Skip", Mark.Cross, Verdict.Skip), Triple("Queue", Mark.Queue, Verdict.Queue), Triple("Like", Mark.Heart, Verdict.Like)).forEach { (label, icon, v) ->
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Key(icon, label, if (v == Verdict.Like) Ink else Paper, if (v == Verdict.Like) a else Glass, 60.dp, 26.dp) { decide(v) }
                            Small(ui(label))
                        }
                    }
                }
                TextButton(onClick = { if (answers.isNotEmpty()) answers.removeAt(answers.lastIndex) }, enabled = i > 0 && !animating) {
                    Glyph(Mark.Reset, if (i > 0) a else Muted)
                    Text("  " + ui("Undo"))
                }
            }
        }
    }
}
