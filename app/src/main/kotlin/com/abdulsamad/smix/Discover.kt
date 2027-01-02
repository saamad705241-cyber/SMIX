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
internal fun freshCards(ranked: List<Track>, deck: List<Track>, seen: Set<String>, titles: Set<String>): List<Track> {
    val ids = deck.mapTo(mutableSetOf()) { it.id }
    val keys = deck.mapTo(mutableSetOf()) { it.key }
    return ranked.filter { it.id !in seen && it.key !in titles && ids.add(it.id) && keys.add(it.key) }
}
internal class Round(val d: Desk) {
    val resume = d.running
    val original = d.now?.id
    val decided = mutableStateListOf<Pair<Track, Verdict>>()
    val queued = mutableListOf<Track>()
    val seen = mutableSetOf<String>()
    val titles = mutableSetOf<String>()
    val deck = mutableStateListOf<Track>()
    var mood by mutableStateOf("For you")
    val pages = mutableMapOf<String, com.metrolist.innertubex.pages.PageContinuation>()
    var page = 0
    fun rememberSong(t: Track) {
        seen += t.id
        titles += t.key
    }
    fun undo() {
        if (decided.isEmpty()) return
        val previous = decided.removeAt(decided.lastIndex).first
        deck.firstOrNull()?.let(::rememberSong)
        deck.add(0, previous)
    }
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
    val list = session.deck
    var showLikes by rememberSaveable { mutableStateOf(false) }
    val liked by remember(session) { derivedStateOf { session.decided.filter { it.second == Verdict.Like }.map { it.first } } }
    BackHandler(showLikes) { showLikes = false }
    var loading by remember { mutableStateOf(true) }
    val answers = session.decided
    val current = list.firstOrNull()
    val simple = Simple.current
    val owner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    val h = LocalHapticFeedback.current
    var attempt by remember { mutableIntStateOf(0) }
    var failed by remember { mutableStateOf(false) }
    var replay by remember { mutableStateOf(false) }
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
    val needsMore = list.size < 7
    val empty = list.isEmpty()
    LaunchedEffect(batch, online, session.mood, needsMore, active, empty) {
        if (!active || !online || !needsMore) return@LaunchedEffect
        val mood = session.mood
        loading = true
        var tries = 0
        while (list.size < 10 && tries++ < 4) {
            val base = d.shelf.data.value
            val signals = answers.takeLast(36).asReversed().filter { it.second != Verdict.Queue }.map { Listen(it.first, System.currentTimeMillis(), it.second == Verdict.Skip) }
            val lib = base.copy(events = signals + base.events, hearts = liked.takeLast(24) + base.hearts)
            val seed = liked.lastOrNull() ?: d.now ?: if (lib.learn) lib.recent.firstOrNull() else null
            val page = session.page++
            val pool = mutableListOf<Track>()
            if (mood == "For you" || d.testing) pool += d.app.station.value
            if (!d.testing) {
                val choice = d.opts.choices().filter { it in languages + genres }
                val topics = (choice + languages + genres).distinct()
                val topic = topics[page % topics.size]
                val query = if (mood == "For you") "$topic ${moods[(page / topics.size) % moods.size]} songs" else "$mood $topic songs"
                val results = async {
                    try {
                        withTimeoutOrNull(7000) {
                            val result = d.app.source.search(query, session.pages[query])
                            result.tail?.let { session.pages[query] = it } ?: session.pages.remove(query)
                            result.tracks
                        }.orEmpty()
                    } catch (e: Exception) {
                        ensureActive()
                        emptyList()
                    }
                }
                if (mood == "For you") {
                    val anchor = if (page % 2 == 0) seed else (liked.takeLast(6) + d.app.station.value).randomOrNull()
                    if (anchor != null) {
                        try {
                            pool += withTimeoutOrNull(6000) { d.app.source.neighbors(anchor.id) }.orEmpty()
                        } catch (e: Exception) {
                            ensureActive()
                        }
                    }
                }
                pool += results.await()
            }
            ensureActive()
            val excluded = d.opts.hiddenIds()+session.seen + list.map { it.id } + setOfNotNull(session.original)
            val keys = list.map { it.key }.toSet() + setOfNotNull(d.now?.key)
            val choices = d.opts.choices()
            val ranked = withContext(Dispatchers.Default) { Taste.rank(pool.shuffled(), lib, seed, excluded, .53f, 32, choices = choices) }
            list.addAll(freshCards(ranked, list, session.seen, session.titles + keys))
            if (d.testing) break
        }
        loading = false
    }
    LaunchedEffect(current, attempt, active, online, showLikes) {
        progress = 0f
        failed = false
        replay = false
        if (showLikes || current == null || !active || !online || d.testing) return@LaunchedEffect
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
            TextButton(onClick = { showLikes = !showLikes }) { Text(if (showLikes) "Back to cards" else "Liked (${liked.size})") }
        }
        if (!showLikes) {
            LazyRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(horizontal = 18.dp)) {
                items(listOf("For you", "Party", "Chill", "Romance")) { name ->
                    FilterChip(selected = name == session.mood, onClick = {
                        if (name != session.mood) {
                            current?.let(session::rememberSong)
                            list.clear()
                            session.mood = name
                            session.page = 0
                            loading = true
                        }
                    }, label = { Text(name) })
                }
            }
        }
        when {
            showLikes -> {
                LazyColumn(Modifier.weight(1f)) {
                    if (liked.isEmpty()) item { Hint("Like a song to keep it here.") }
                    items(liked) { t -> SongRow(t, onClick = { session.finish(listOf(t)) }, actions = { Glyph(Mark.Heart, Accent.current, 24.dp, true) }) }
                }
                Column(Modifier.padding(16.dp)) { MainButton("Play all", enabled = liked.isNotEmpty()) { session.finish(liked) } }
            }

            !online -> Blank(Mark.Cloud, "You’re offline", "Previews need an internet connection.", "View downloads") { d.downloadPage() }

            current == null && loading -> Skeleton()

            current == null -> {
                TextButton(onClick = { session.undo() }, enabled = answers.isNotEmpty()) { Text(ui("Undo")) }
                Blank(Mark.Wave, "Couldn’t load more songs", "Try again or choose a different mood.", "Try again") { batch++ }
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
                        if (v != null && list.firstOrNull() == current) {
                            session.rememberSong(current)
                            answers.add(current to v)
                            list.removeAt(0)
                            if (list.size > 2) {
                                val affinity = answers.takeLast(16).groupBy { it.first.lead }.mapValues { (_, votes) ->
                                    votes.sumOf {
                                        when (it.second) {
                                            Verdict.Like -> 3.0
                                            Verdict.Skip -> -3.0
                                            Verdict.Queue -> 1.0
                                        }
                                    }
                                }
                                val rest = list.drop(1).withIndex().sortedByDescending { (affinity[it.value.lead] ?: 0.0) - it.index * .65 }.map { it.value }
                                for (n in rest.indices)list[n + 1] = rest[n]
                            }
                        }
                        drag = Offset.Zero
                        animating = false
                    }
                }
                BoxWithConstraints(Modifier.fillMaxWidth().weight(1f).padding(22.dp, 10.dp), contentAlignment = Alignment.Center) {
                    val width = minOf(maxWidth, maxHeight, 450.dp)
                    list.getOrNull(1)?.let { Art(it, Modifier.size(width).offset(y = 18.dp).scale(nextSize), ShapeCard, 480) }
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
                if (failed) {
                    AlertLine("Preview unavailable", "Retry") { attempt++ }
                } else {
                    val inspiration = d.now ?: d.shelf.data.value.takeIf { it.learn }?.recent?.firstOrNull()
                    Text(inspiration?.let { "Because you played " + it.title } ?: "Based on your music taste", Modifier.padding(horizontal = 20.dp, vertical = 10.dp), maxLines = 1, overflow = TextOverflow.Ellipsis, color = Muted, fontSize = 14.sp)
                }
                Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 13.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Key(Mark.Reset, "Undo", background = Glass, size = 54.dp, enabled = answers.isNotEmpty() && !animating) { session.undo() }
                        Small(ui("Undo"))
                    }
                    listOf(Triple("Skip", Mark.Cross, Verdict.Skip), Triple("Like", Mark.Heart, Verdict.Like), Triple("Queue", Mark.Queue, Verdict.Queue)).forEach { (label, icon, v) ->
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Key(icon, label, if (v == Verdict.Like) Ink else Paper, if (v == Verdict.Like) a else Glass, 54.dp, 26.dp) { decide(v) }
                            Small(ui(label))
                        }
                    }
                }
            }
        }
    }
}
