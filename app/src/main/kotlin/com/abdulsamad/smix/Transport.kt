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
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.*
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.*
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.*
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.*
import androidx.compose.ui.unit.*
import androidx.compose.ui.zIndex
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.media3.common.Player
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.allowHardware
import coil3.toBitmap
import kotlin.math.*
import kotlinx.coroutines.*

@Composable fun Wave(t: Track) {
    val d = LocalDesk.current
    val p = d.player
    val a = Accent.current
    val simple = Simple.current
    var position by remember(t.id) { mutableLongStateOf(0L) }
    var duration by remember(t.id) { mutableLongStateOf(t.seconds * 1000L) }
    var drag by remember(t.id) { mutableStateOf<Float?>(null) }
    val owner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    LaunchedEffect(p, t.id, owner) {
        owner.lifecycle.repeatOnLifecycle(androidx.lifecycle.Lifecycle.State.STARTED) {
            while (isActive && p != null) {
                if (p.currentMediaItem?.mediaId == t.id) {
                    position = p.currentPosition
                    if (p.duration > 0) duration = p.duration
                }
                delay(if (simple || !d.running) 540 else 220)
            }
        }
    }
    val f = drag ?: (position / duration.coerceAtLeast(1).toFloat()).coerceIn(0f, 1f)
    val scale = LocalDensity.current
    val width = with(scale) { 4.dp.toPx() }
    val slider = remember(t.id) { SliderState(f) }
    slider.value = f
    Slider(
        state = slider,
        onValueChange = { drag = it },
        enabled = duration > 0 && p?.isCurrentMediaItemSeekable == true,
        onValueChangeFinished = {
            drag?.let {
                position = (duration * it).toLong()
                p?.seekTo(position)
            }
            drag = null
        },
        modifier = Modifier.fillMaxWidth().height(48.dp).semantics {
            contentDescription = "Seek"
            stateDescription = clock((duration * f).toLong())
        },
        thumb = { Box(Modifier.size(if (drag != null) 18.dp else 14.dp).background(Paper, CircleShape)) },
        track = {
            LinearWavyProgressIndicator(
                progress = { f }, modifier = Modifier.fillMaxWidth().height(15.dp),
                color = a, trackColor = Paper.copy(.22f), stopSize = 0.dp,
                stroke = Stroke(width, cap = StrokeCap.Round), trackStroke = Stroke(width, cap = StrokeCap.Round),
                gapSize = 5.dp, wavelength = 21.dp, waveSpeed = if (d.running && !simple) 17.dp else 0.dp,
                amplitude = { if (simple || !d.running || drag != null) 0f else 1f }
            )
        }
    )
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Small(clock((duration * f).toLong()), a)
        Small(if (duration > 0) clock(duration) else "–:––")
    }
}

@Composable fun TransportButtons(d: Desk, extras: Boolean = true) {
    val a = Accent.current
    Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceEvenly) {
        if (extras) Key(Mark.Shuffle, "Shuffle", if (d.shuffled) a else Paper, action = d::shuffle)
        Key(Mark.Prev, "Previous", icon = 26.dp) { d.step(false) }
        Box(Modifier.size(66.dp).background(a, CircleShape).clickable(role = Role.Button, onClick = d::toggle).semantics { contentDescription = if (d.running) "Pause" else "Play" }, contentAlignment = Alignment.Center) {
            if (d.stalled) CircularProgressIndicator(Modifier.size(57.dp), color = Ink, strokeWidth = 2.dp)
            PlayShape(d.running, Ink, 30.dp)
        }
        Key(Mark.Next, "Next", icon = 26.dp, enabled = d.safeNext()) { d.step(true) }
        if (extras) {
            Box {
                Key(Mark.Repeat, "Repeat", if (d.looping > 0) a else Paper, action = d::repeat)
                if (d.looping == Player.REPEAT_MODE_ONE) Text("1", Modifier.align(Alignment.TopEnd), color = a, fontSize = 12.sp)
            }
        }
    }
}

@Composable private fun PlayerActions(d: Desk, t: Track) {
    val liked = LocalShelf.current.hearts.any { it.id == t.id }
    val heart = remember { Animatable(1f) }
    val scope = rememberCoroutineScope()
    val simple = Simple.current
    val error by d.app.playbackError.collectAsStateWithLifecycle()
    Column(Modifier.fillMaxWidth().padding(horizontal = 21.dp, vertical = 6.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f).padding(end = 9.dp)) {
                Title(t.title, 30, if (simple) Modifier else Modifier.basicMarquee(), 1)
                Small(t.artist)
            }
            Box(
                Modifier.graphicsLayer {
                    scaleX = heart.value
                    scaleY = heart.value
                }
            ) {
                Key(Mark.Heart, if (liked) "Unlike" else "Like", if (liked) Accent.current else Paper, icon = 30.dp, filled = liked) {
                    d.shelf.heart(t)
                    if (!simple) {
                        scope.launch {
                            heart.animateTo(1.28f, tween(90))
                            heart.animateTo(1f, spring(.58f, 600f))
                        }
                    }
                }
            }
        }
        if (error != null) AlertLine(error!!, "Retry", d::toggle)
        Wave(t)
        TransportButtons(d)
    }
}

@Composable private fun BottomTray(d: Desk) {
    val simple = Simple.current
    val end by d.app.sleepEnd.collectAsStateWithLifecycle()
    val timer by produceState("", end) {
        value = ""
        while (end > android.os.SystemClock.elapsedRealtime()) {
            val left = (end - android.os.SystemClock.elapsedRealtime() + 999) / 1000
            value = "%d:%02d".format(left / 60, left % 60)
            delay(1000)
        }
        value = ""
    }
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 7.dp)
            .background(androidx.compose.ui.graphics.lerp(Night, Accent.current, .10f), CircleShape)
            .rim(CircleShape).padding(horizontal = 8.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceEvenly
    ) {
        @Composable fun action(label: String, mark: Mark, onClick: () -> Unit) {
            val press = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
            val down by press.collectIsPressedAsState()
            val scale by animateFloatAsState(if (down) .94f else 1f, if (simple) snap() else spring(.72f, 720f), label = "tray press")
            Row(
                Modifier.scale(scale).clip(CircleShape).clickable(press, null, onClick = onClick)
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center
            ) {
                Glyph(mark, Paper, 20.dp)
                Spacer(Modifier.width(6.dp))
                Text(ui(label), fontSize = 12.sp, maxLines = 1)
            }
        }
        action("Lyrics", Mark.Lyrics) { d.go(Page.Lyrics) }
        Row(
            Modifier.weight(1f).padding(horizontal = 4.dp).clip(Album)
                .background(Glass).clickable { d.go(Page.Queue) }
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Glyph(Mark.Queue, Accent.current, 19.dp)
            Spacer(Modifier.width(7.dp))
            Column(Modifier.weight(1f)) {
                Text("Up next", fontWeight = FontWeight.Bold, fontSize = 12.sp, maxLines = 1)
                Text(d.queue.getOrNull(d.index + 1)?.mediaMetadata?.title?.toString() ?: "Open queue", color = Muted, fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Glyph(Mark.Forward, Paper, 16.dp)
        }
        action(timer.ifEmpty { "Sleep" }, Mark.Moon) { d.sheet = DialogType.Timer }
    }
}

@Composable private fun VinylDisk(modifier: Modifier, spinning: Boolean) {
    val spin = rememberInfiniteTransition(label = "vinyl spin")
    val angle by spin.animateFloat(
        0f, 360f,
        animationSpec = infiniteRepeatable(tween(4200, easing = LinearEasing)),
        label = "vinyl rotation"
    )
    val accent = Accent.current
    Box(modifier.graphicsLayer { rotationZ = if (spinning) angle else 0f }, contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val radius = size.minDimension * .49f
            drawCircle(Color(0xff17131d), radius)
            for (n in 1..8) drawCircle(Color.White.copy(alpha = .055f), radius * (n / 9f), style = Stroke(width = 1.dp.toPx()))
            drawCircle(Color(0xff292034), radius * .28f)
            drawCircle(accent, radius * .20f)
            drawCircle(Ink, radius * .045f)
        }
    }
}

@Composable fun PlayerPage() {
    val d = LocalDesk.current
    val t = d.now ?: return
    val act = LocalContext.current as? MainActivity
    val movie = d.videoSource?.takeIf { it.song == t.id }
    val video = d.video && movie != null
    val simple = Simple.current
    val landscape = LocalConfiguration.current.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE
    LaunchedEffect(landscape, video) { if (video) d.full = landscape }
    val full = video && (d.full || act?.pip == true)
    DisposableEffect(full, act) {
        val controller = act?.let { androidx.core.view.WindowCompat.getInsetsController(it.window, it.window.decorView) }
        val bars = androidx.core.view.WindowInsetsCompat.Type.systemBars()
        if (full) {
            controller?.systemBarsBehavior = androidx.core.view.WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            controller?.hide(bars)
        }
        onDispose { if (full) controller?.show(bars) }
    }
    var y by remember { mutableFloatStateOf(0f) }
    val offset by animateFloatAsState(y, if (simple) snap() else spring(.89f, 680f), label = "pull")
    val gesture = Modifier.pointerInput(t.id, full) {
        var travel = Offset.Zero
        detectDragGestures(onDragStart = { travel = Offset.Zero }, onDragEnd = {
            if (travel.y > 70.dp.toPx() && travel.y > abs(travel.x)) {
                d.back()
            } else if (abs(travel.x) > 70.dp.toPx() && abs(travel.x) > abs(travel.y) && d.opts.on("swipe", true)) {
                d.step(travel.x < 0)
            }
            y = 0f
        }, onDragCancel = { y = 0f }) { c, by ->
            travel += by
            y = travel.y.coerceAtLeast(0f)
            c.consume()
        }
    }

    @Composable fun cover(mod: Modifier) {
        val aspect by animateFloatAsState(if (video) 16 / 9f else 1f, if (simple) snap() else tween(290), label = "format")
        Box(mod.then(gesture).then(if (full) Modifier else Modifier.aspectRatio(aspect).flight("current").clip(ShapeCard)), contentAlignment = Alignment.Center) {
            Crossfade(if (video) movie else null, animationSpec = if (simple) snap() else tween(240), label = "video") { stream ->
                if (stream == null) {
                    Box(Modifier.fillMaxSize()) {
                        VinylDisk(
                            Modifier.align(Alignment.CenterEnd).fillMaxHeight().aspectRatio(1f)
                                .offset(x = 24.dp).padding(2.dp),
                            spinning = d.running && !simple
                        )
                        Art(t, Modifier.fillMaxSize().padding(end = 30.dp), ShapeCard, 800)
                    }
                } else Film(d, stream)
            }
            if (video && act?.pip != true) {
                var visible by remember(full) { mutableStateOf(true) }
                LaunchedEffect(visible, full) {
                    if (visible && full) {
                        delay(3400)
                        visible = false
                    }
                }
                Box(Modifier.fillMaxSize().clickable { visible = !visible }) {
                    if (visible) {
                        Row(Modifier.align(Alignment.BottomEnd)) {
                            if (Build.VERSION.SDK_INT >= 26) Key(Mark.Picture, "Picture in picture", background = Ink.copy(.7f)) { act?.enterVideoPip() }
                            Key(Mark.Expand, "Toggle fullscreen", background = Ink.copy(.7f)) { d.full = !d.full }
                        }
                        if (full) {
                            Box(Modifier.align(Alignment.Center).background(Ink.copy(.4f), Album)) { TransportButtons(d, false) }
                            Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(horizontal = 10.dp).padding(bottom = 50.dp).background(Ink.copy(.6f), Album)) { Wave(t) }
                            Box(Modifier.align(Alignment.TopStart)) { Key(Mark.Down, "Close fullscreen", background = Ink.copy(.7f)) { d.full = false } }
                        }
                    }
                }
            }
        }
    }
    Column(Modifier.fillMaxSize().graphicsLayer { translationY = offset }.background(if (full) Color.Black else Color.Transparent), horizontalAlignment = Alignment.CenterHorizontally) {
        if (!full) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 6.dp).height(62.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                Key(Mark.Down, "Close player") { d.back() }
                if (movie != null) VideoCapsule(d, video) else Title("Now playing", 18)
                Key(Mark.More, "More") { d.menu(t) }
            }
        }
        BoxWithConstraints(Modifier.fillMaxWidth().weight(1f)) {
            val h = maxHeight
            val w = maxWidth
            when {
                full -> cover(Modifier.fillMaxSize())

                maxWidth > 570.dp && maxWidth > maxHeight -> Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.weight(1f), contentAlignment = Alignment.Center) { cover(Modifier.padding(12.dp).widthIn(max = h).fillMaxWidth()) }
                    Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) { PlayerActions(d, t) }
                }

                else -> {
                    val size = minOf(maxWidth - 42.dp, (maxHeight - 305.dp).coerceIn(162.dp, 480.dp))
                    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.SpaceEvenly) {
                        cover(
                            Modifier.width(
                                if (video) {
                                    w - 22.dp
                                } else if (d.opts.get("style") == "Minimal") {
                                    size * .74f
                                } else {
                                    size
                                }
                            )
                        )
                        PlayerActions(d, t)
                    }
                }
            }
        }
        if (!full) BottomTray(d)
    }
}

@Composable fun UpNext() {
    val d = LocalDesk.current
    val p = d.player
    val pending = d.queue.drop(d.index + 1)
    val error by d.app.mixError.collectAsStateWithLifecycle()
    Column(Modifier.fillMaxSize()) {
        Top("Queue", back = true) {
            Key(Mark.More, "Queue options") {
                d.choose("Queue", listOf("Save queue", "Clear upcoming", "Player & queue"), "") {
                    when (it) {
                        "Save queue" -> d.save(d.queue.map { song -> song.track() })
                        "Clear upcoming" -> d.sheet = DialogType.ClearQueue
                        else -> d.go(Page.Playback)
                    }
                }
            }
        }
        d.now?.let { SongRow(it, onClick = { d.back() }, actions = {}) }
        Subhead("Up next", "Save") { d.save(pending.map { it.track() }) }
        LazyColumn(contentPadding = PaddingValues(bottom = 22.dp)) {
            itemsIndexed(pending) { i, media ->
                key(media.mediaId) {
                    val t = media.track()
                    val at = d.index + 1 + i
                    var x by remember { mutableFloatStateOf(0f) }
                    var y by remember { mutableFloatStateOf(0f) }
                    val delta = with(LocalDensity.current) { (y / 70.dp.toPx()).roundToInt() }
                    val target = (i + delta).coerceIn(0, pending.lastIndex)
                    fun move(to: Int) {
                        if (p != null && to + d.index + 1 < p.mediaItemCount && at < p.mediaItemCount && p.getMediaItemAt(at).mediaId == t.id) p.moveMediaItem(at, to + d.index + 1)
                    }
                    fun remove() {
                        if (p != null && at < p.mediaItemCount && p.getMediaItemAt(at).mediaId == t.id) p.removeMediaItem(at)
                    }
                    Box(Modifier.fillMaxWidth().zIndex(if (y != 0f) 1f else 0f).then(if (y != 0f) Modifier.background(Glass) else Modifier)) {
                        if (x < 0) Box(Modifier.align(Alignment.CenterEnd).padding(end = 13.dp).background(Color(0xff9b343e), Album).size(68.dp), contentAlignment = Alignment.Center) { Key(Mark.Trash, "Delete", action = ::remove) }
                        Box(
                            Modifier.graphicsLayer {
                                translationX = x
                                translationY = y
                            }.background(Ink).pointerInput(at, t.id) {
                                detectHorizontalDragGestures(onDragEnd = {
                                    if (x < -85.dp.toPx()) remove()
                                    x = 0f
                                }, onDragCancel = { x = 0f }) { c, dx ->
                                    c.consume()
                                    x = (x + dx).coerceAtMost(0f)
                                }
                            }.semantics {
                                customActions = listOf(
                                    CustomAccessibilityAction("Move up") {
                                        move((i - 1).coerceAtLeast(0))
                                        true
                                    },
                                    CustomAccessibilityAction("Move down") {
                                        move((i + 1).coerceAtMost(pending.lastIndex))
                                        true
                                    },
                                    CustomAccessibilityAction("Delete") {
                                        remove()
                                        true
                                    }
                                )
                            }
                        ) {
                            SongRow(t, active = false, onClick = { d.jump(at) }, actions = {
                                val finish by rememberUpdatedState({
                                    move(target)
                                    y = 0f
                                })
                                Box(
                                    Modifier.size(48.dp).pointerInput(at, pending.size) {
                                        detectDragGestures(onDragEnd = { finish() }, onDragCancel = { y = 0f }) { c, by ->
                                            c.consume()
                                            y = (y + by.y).coerceIn(-i * 70.dp.toPx(), (pending.lastIndex - i) * 70.dp.toPx())
                                        }
                                    }.semantics { contentDescription = "Reorder" },
                                    contentAlignment = Alignment.Center
                                ) { if (y == 0f) Glyph(Mark.List, Paper) else Text((target + 1).toString()) }
                            })
                        }
                    }
                }
            }
            if (pending.isEmpty()) item { Hint("Your queue is empty. Add a song from Search.") }
            item { Autoplay(d) }
            if (error) item { AlertLine("No fresh picks available", "Retry") { d.app.signal.value++ } }
            if (d.index > 0) {
                item { Subhead("Played earlier") }
                items(d.index) { n ->
                    val i = d.index - 1 - n
                    d.queue.getOrNull(i)?.let { SongRow(it.track(), active = false, onClick = { d.jump(i) }) }
                }
            }
        }
    }
}

@Composable private fun VideoCapsule(d: Desk, video: Boolean) {
    val active = Accent.current
    val x by animateDpAsState(if (video) 88.dp else 0.dp, if (Simple.current) snap() else tween(210), label = "video mode")
    Box(Modifier.width(176.dp).height(48.dp).background(Night, CircleShape)) {
        Box(Modifier.offset(x = x).size(88.dp, 48.dp).background(active, CircleShape))
        Row {
            listOf("Song", "Video").forEachIndexed { i, name ->
                val on = video == (i == 1)
                val tint = if (on) Ink else Paper
                Row(
                    Modifier.size(88.dp, 48.dp).clip(CircleShape).clickable {
                        d.video = i == 1
                    }.semantics { selected = on },
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center
                ) {
                    Glyph(if (i == 0) Mark.Note else Mark.Picture, tint, 17.dp)
                    Spacer(Modifier.width(4.dp))
                    Text(name, fontSize = 12.sp, color = tint, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}
