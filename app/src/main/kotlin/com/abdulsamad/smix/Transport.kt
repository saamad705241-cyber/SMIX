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
            Rhythm(d, f, a, simple)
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
        val press = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
        val down by press.collectIsPressedAsState()
        val zoom by animateFloatAsState(if (down) .9f else 1f, if (Simple.current) snap() else tween(150))
        Box(Modifier.size(66.dp).scale(zoom).background(a, CircleShape).clickable(press, null, role = Role.Button, onClick = d::toggle).semantics { contentDescription = if (d.running) "Pause" else "Play" }, contentAlignment = Alignment.Center) {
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
    val deadline by d.app.sleepEnd.collectAsStateWithLifecycle()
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
            Key(Mark.Moon, "Sleep timer", if (deadline > 0) Accent.current else Paper) { d.sheet = DialogType.Timer }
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

@Composable internal fun Sleeve(t: Track, d: Desk) {
    val simple = Simple.current
    val entering = LocalStage.current?.isTransitionActive == true
    val reveal by animateFloatAsState(
        if (entering && !simple) 0f else 1f,
        if (simple) snap() else tween(300),
        label = "disc reveal"
    )
    val angle = remember(t.id) { Animatable(0f) }
    LaunchedEffect(d.running, simple, t.id) {
        if (d.running && !simple) {
            while (isActive) {
                angle.animateTo(angle.value + 360f, tween(5500, easing = LinearEasing))
                angle.snapTo(angle.value % 360f)
                delay(16)
            }
        }
    }
    BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.CenterStart) {
        val side = minOf(maxWidth, maxHeight)
        val a = Accent.current
        Canvas(Modifier.fillMaxSize()) {
            val r = size.minDimension * .48f
            val hub = Offset(r + (size.width - 2 * r) * reveal, size.height / 2)
            rotate(angle.value, hub) {
                val shine = Brush.sweepGradient(
                    listOf(Color(0xff08080b), Color(0xff56555f), Color.Black, Color(0xff18171b), Color.Black, Color(0xff42414b), Color(0xff08080b)),
                    center = hub
                )
                drawCircle(shine, r, hub)
                repeat(48) { index ->
                    drawCircle(Color.White.copy(if (index % 6 == 0) .19f else .085f), r * (.35f + index * .0135f), hub, style = Stroke(.55.dp.toPx()))
                }
                drawCircle(a, r * .34f, hub)
                drawCircle(Ink, r * .055f, hub)
                drawCircle(Color.White.copy(.28f), r, hub, style = Stroke(.8.dp.toPx()))
            }
        }
        Crossfade(t, animationSpec = if (simple) snap() else tween(260), label = "sleeve") { art -> Art(art, Modifier.size(side).shadow(8.dp, ShapeCard), ShapeCard, 800) }
    }
}

@Composable fun PlayerPage() {
    val d = LocalDesk.current
    val t = d.now ?: return
    val simple = Simple.current
    var sheet by remember { mutableIntStateOf(-1) }
    var stylePanel by remember { mutableStateOf(false) }
    var drag by remember { mutableFloatStateOf(0f) }
    val queue = d.queue
    val color = Accent.current
    val style = d.opts.get("roop", sleeves.first())
    LaunchedEffect(d.page) { if (d.page != Page.Player) sheet = -1 }
    Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(color.copy(.33f), Ink)))) {
        if (style == sleeves[3]) {
            Art(t, Modifier.fillMaxSize(), RectangleShape, 940)
            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Ink.copy(.44f), Ink.copy(.17f), Ink.copy(.95f), Ink))))
        }
        Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Key(Mark.Down, "Close player") { d.back() }
                Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                    Row(Modifier.clip(CircleShape).background(Paper.copy(.1f)).clickable { sheet = 2 }.heightIn(min = 48.dp).padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text((if (d.origin == "Now playing") "Queue" else "Playing from " + d.origin) + ", " + (d.index + 1) + " of " + maxOf(1, queue.size), fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                Key(Mark.More, "More") { d.menu(t) }
            }
            BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
                val gesture = Modifier.pointerInput(t.id) {
                    var total = Offset.Zero
                    detectDragGestures(onDragStart = { total = Offset.Zero }, onDragEnd = {
                        when {
                            total.y < -52.dp.toPx() && abs(total.y) > abs(total.x) -> sheet = 0
                            total.y > 66.dp.toPx() && total.y > abs(total.x) -> d.back()
                            abs(total.x) > 62.dp.toPx() && d.opts.on("swipe", true) -> d.step(total.x < 0)
                        }
                    }) { c, v ->
                        total += v
                        c.consume()
                    }
                }
                if (maxWidth > maxHeight && maxWidth > 490.dp) {
                    Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.weight(1f).then(gesture).padding(16.dp)) { if (style != sleeves[3]) Cover(d, t, style) }
                        Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) { PlayerActions(d, t) }
                    }
                } else {
                    val area = (maxHeight - 265.dp).coerceIn(130.dp, 550.dp)
                    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.SpaceEvenly) {
                        Box(Modifier.fillMaxWidth().height(area).then(gesture).padding(horizontal = 18.dp), contentAlignment = Alignment.Center) { if (style != sleeves[3]) Cover(d, t, style) }
                        PlayerActions(d, t)
                    }
                }
            }
            Row(Modifier.fillMaxWidth().padding(horizontal = 13.dp, vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
                Key(Mark.Roop, "Roop", Accent.current) { stylePanel = true }
                Row(
                    Modifier.weight(1f).height(52.dp).clip(CircleShape).background(Paper.copy(.09f)).pointerInput(Unit) {
                        detectVerticalDragGestures(onDragStart = { drag = 0f }, onDragEnd = { if (drag < -26.dp.toPx()) sheet = 0 }) { c, dy ->
                            drag += dy
                            c.consume()
                        }
                    }.clickable { sheet = 0 },
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center
                ) {
                    Glyph(Mark.Up, Accent.current)
                    Text("  Queue  ·  Lyrics", fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                }
                Key(Mark.Share, "Gaane Ki Chitthi") { d.letter = t }
            }
        }
    }
    if (stylePanel || sheet >= 0) {
        ModalBottomSheet(onDismissRequest = {
            stylePanel = false
            sheet = -1
        }, containerColor = Night, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
            if (stylePanel) {
                Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(bottom = 26.dp)) {
                    Row(Modifier.padding(horizontal = 18.dp), verticalAlignment = Alignment.CenterVertically) {
                        Glyph(Mark.Roop, Accent.current)
                        Title("Roop", 25, Modifier.weight(1f).padding(start = 10.dp))
                        TextButton(onClick = { stylePanel = false }) { Text("Done") }
                    }
                    Roop(d)
                }
            } else {
                Column(Modifier.fillMaxWidth().fillMaxHeight(.91f)) {
                    Row(Modifier.fillMaxWidth().padding(horizontal = 18.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        listOf("Queue", "Lyrics").forEachIndexed { n, name -> FilterChip(selected = n == (if (sheet == 2) 0 else sheet), onClick = { sheet = n }, label = { Text(ui(name)) }) }
                    }
                    Box(Modifier.weight(1f)) { if (sheet == 1) Words(d) { sheet = -1 } else UpNext(showPast = sheet == 2) { sheet = -1 } }
                }
            }
        }
    }
}

@Composable fun UpNext(showPast: Boolean = false, close: (() -> Unit)? = null) {
    val d = LocalDesk.current
    val p = d.player
    val pending = d.queue.drop(d.index + 1)
    val error by d.app.mixError.collectAsStateWithLifecycle()
    Column(Modifier.fillMaxSize()) {
        Top(if (close == null) "Queue" else d.origin, back = close == null) {
            Key(Mark.More, "Queue options") {
                close?.invoke()
                d.choose("Queue", listOf("Save queue", "Clear upcoming", "Player & queue"), "") {
                    when (it) {
                        "Save queue" -> d.save(d.queue.map { song -> song.track() })
                        "Clear upcoming" -> d.sheet = DialogType.ClearQueue
                        else -> d.go(Page.Playback)
                    }
                }
            }
        }
        d.now?.let { SongRow(it, onClick = { if (close != null) close() else d.back() }, actions = {}) }
        if (!showPast && pending.isNotEmpty()) {
            Subhead("Up next", "Save") {
                close?.invoke()
                d.save(pending.map { it.track() })
            }
        }
        LazyColumn(contentPadding = PaddingValues(bottom = 22.dp)) {
            if (showPast && d.index > 0) {
                item { Group("Played earlier") }
                itemsIndexed(d.queue.take(d.index)) { i, item ->
                    SongRow(item.track(), onClick = {
                        d.jump(i)
                        close?.invoke()
                    }, actions = {})
                }
                if (pending.isNotEmpty()) item { Group("Up next") }
            }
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
                            SongRow(t, active = false, onClick = {
                                d.jump(at)
                                close?.invoke()
                            }, actions = {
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
                    d.queue.getOrNull(i)?.let {
                        SongRow(it.track(), active = false, onClick = {
                            d.jump(i)
                            close?.invoke()
                        })
                    }
                }
            }
        }
    }
}
