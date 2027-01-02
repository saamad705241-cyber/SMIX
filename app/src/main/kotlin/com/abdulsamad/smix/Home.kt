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
import androidx.media3.common.Player
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.allowHardware
import coil3.toBitmap
import kotlin.math.*
import kotlinx.coroutines.*
@Composable fun Bars() {
    val a = Accent.current
    val motion = !Simple.current && LocalDesk.current.running
    val phase = if (motion) rememberInfiniteTransition(label = "eq").animateFloat(0f, 6.283f, infiniteRepeatable(tween(660, easing = LinearEasing)), label = "beat") else null
    Canvas(Modifier.size(22.dp)) {
        repeat(4) { i ->
            val h = size.height * (.22f + .62f * abs(sin((phase?.value ?: .42f) + i * 1.1f)))
            val x = size.width * (i + .5f) / 4
            drawLine(a, Offset(x, size.height * .92f), Offset(x, size.height * .92f - h), 3.dp.toPx(), StrokeCap.Round)
        }
    }
}

@Composable fun Skeleton() {
    val phase = if (Simple.current) null else rememberInfiniteTransition(label = "loading").animateFloat(-1f, 2f, infiniteRepeatable(tween(1150, easing = LinearEasing)), label = "shimmer")
    val sheenColors=listOf(Night,LocalPalette.current.shimmer,Night)
    fun Modifier.sheen() = clip(Album).drawBehind {
        val x = (phase?.value ?: 0f) * size.width
        drawRect(Brush.linearGradient(sheenColors, Offset(x - 400, 0f), Offset(x + 220, 330f)))
    }
    Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(13.dp)) {
        Spacer(Modifier.fillMaxWidth().height(158.dp).sheen())
        Spacer(Modifier.fillMaxWidth(.52f).height(16.dp).sheen())
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) { repeat(3) { Spacer(Modifier.weight(1f).aspectRatio(1f).sheen()) } }
        repeat(3) { Spacer(Modifier.fillMaxWidth().height(52.dp).sheen()) }
    }
}

@Composable fun Offline(d: Desk) {
    val local by d.app.vault.songs.collectAsStateWithLifecycle()
    Column(Modifier.fillMaxWidth().padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        StateIllustration(Mark.Cloud)
        Title(ui("You’re offline"))
        Text(if (local.isEmpty()) "No songs saved on this device." else "Downloads are still available.", color = Muted)
        MainButton("View downloads", click = d::downloadPage)
        OutlinedButton(onClick = d::refresh, modifier = Modifier.fillMaxWidth().height(48.dp)) { Text("Try again") }
    }
}

@Composable fun Appear(index: Int, content: @Composable () -> Unit) {
    val alpha = remember { Animatable(0f) }
    val simple = Simple.current
    LaunchedEffect(simple) {
        if (simple) {
            alpha.snapTo(1f)
        } else {
            delay(index.coerceAtMost(6) * 38L)
            alpha.animateTo(1f, tween(165))
        }
    }
    Box(
        Modifier.graphicsLayer {
            this.alpha = alpha.value
            translationY = (1 - alpha.value) * 12
        }
    ) { content() }
}

@Composable fun Home() {
    val d = LocalDesk.current
    val lib = LocalShelf.current
    val feed by d.app.station.collectAsStateWithLifecycle()
    val online by d.app.net.status.collectAsStateWithLifecycle()
    val files by d.app.vault.songs.collectAsStateWithLifecycle()
    val picks = d.opts.choices()
    val top by produceState(emptyList<com.metrolist.innertubex.pages.ArtistItem>(), online, d.opts.get("region", "India")) {
        if (online && !d.testing) value = d.app.source.artists()
    }
    val scroll = rememberLazyListState()
    val simple = Simple.current
    val greeting by produceState("") {
        while (isActive) {
            value = when (java.util.Calendar.getInstance().get(11)) {
                in 4..6 -> "First light"
                in 7..11 -> "Good morning"
                in 12..17 -> "Good afternoon"
                in 18..21 -> "Good evening"
                else -> "Late night"
            }
            delay(30000)
        }
    }
    val hidden = d.opts.hiddenIds()
    val recent = remember(lib, hidden) { if (lib.learn) lib.recent.filterNot { it.id in hidden }.take(8) else emptyList() }
    val source = recent.firstOrNull()
    val plan = remember(picks, source, lib.searches, lib.learn, greeting, lib.events.take(5)) {
        buildList {
            picks.filter { it in languages + genres }.forEach { add(it to "$it songs") }
            val fav = picks.filter { it !in languages + genres + moods }
            fav.forEach { add(it to "$it top songs") }
            val selected = picks.filter { it in moods }.ifEmpty { listOf("Chill", "Party") }
            selected.forEach { add("$it mix" to "$it songs") }
            if (source != null) add("Because you played " + source.title to "@" + source.id)
            add("New releases" to "new songs this week")
            val period = timeMix(greeting)
            add(period.first to (picks.firstOrNull { it in languages }.orEmpty() + " " + period.second + " songs"))
            if (lib.learn) lib.searches.take(3).forEach { add("More like " + it to it) }
            val topics = (picks.filter { it in languages }.ifEmpty { listOf("Hindi", "English") } + languages).distinct()
            for (m in moods)for (l in topics)add("$l · $m" to "$l $m songs")
            for (g in genres)for (l in topics)add("$l · $g" to "$l $g music")
        }.distinctBy { it.first }
    }
    val rows = remember(plan) { mutableStateMapOf<String, List<Track>>() }
    var limit by remember(plan) { mutableIntStateOf(3) }
    var retry by remember { mutableIntStateOf(0) }
    var loaded by remember(plan) { mutableIntStateOf(0) }
    val region = d.opts.get("region", "India")
    LaunchedEffect(plan, region, limit, retry, online) {
        if (!online || d.testing) return@LaunchedEffect
        val cache = d.app.getSharedPreferences("home_22", 0)
        val todo = plan.take(limit).filterNot { rows.containsKey(it.first) }
        for ((label, q) in todo) {
            val key = region + "|" + q
            val old = withContext(Dispatchers.IO) { runCatching { org.json.JSONArray(cache.getString(key, "[]")).songs() }.getOrDefault(emptyList()) }
            if (old.isNotEmpty()) rows[label] = old
        }
        for (chunk in todo.chunked(2)) {
            coroutineScope {
                chunk.map { (label, q) ->
                    launch {
                        val key = region + "|" + q
                        if (!rows[label].isNullOrEmpty() && System.currentTimeMillis() - cache.getLong("time" + key, 0) < 3600000) return@launch
                        val found = try {
                            withTimeoutOrNull(11000) {
                                when {
                                    q.startsWith("@") -> d.app.source.neighbors(q.drop(1))
                                    q == "#charts" -> d.app.source.indiaWeekly()
                                    else -> d.app.source.search(q).tracks
                                }
                            }.orEmpty()
                        } catch (e: Exception) {
                            ensureActive()
                            emptyList()
                        }
                        if (found.isNotEmpty()) {
                            rows[label] = found.take(18)
                            withContext(Dispatchers.IO) { cache.edit().putString(key, found.take(18).records().toString()).putLong("time" + key, System.currentTimeMillis()).apply() }
                        }
                    }
                }.joinAll()
            }
        }
        loaded = limit
    }
    val pool = plan.take(limit).flatMap { rows[it.first].orEmpty() }
    val data by produceState(emptyList<Track>(), feed, lib, picks, pool, hidden) {
        value = withContext(Dispatchers.Default) { Taste.rank((feed + pool + if (lib.learn) lib.hearts.take(45) else emptyList()).filterNot { it.id in hidden }, lib, excluded = recent.map { it.id }.toSet(), limit = 12, choices = picks) }
    }
    val sections = remember(data, plan, pool, recent, limit, hidden) {
        val ids = (recent + data).map { it.id }.toMutableSet()
        val keys = (recent + data).map { it.key }.toMutableSet()
        plan.take(limit).mapNotNull { (label, _) ->
            val songs = rows[label].orEmpty().filterNot { it.id in hidden }.filter { it.id !in ids && it.key !in keys }.distinctBy { it.key }.take(8)
            ids += songs.map { it.id }
            keys += songs.map { it.key }
            if (songs.isEmpty()) null else label to songs
        }
    }
    val header by animateFloatAsState(if (scroll.canScrollBackward) .98f else .12f, if (simple) snap() else tween(200))
    Column(Modifier.fillMaxSize()) {
        Box(Modifier.background(lerp(Ink, Accent.current, .065f).copy(header))) {
            Row(Modifier.fillMaxWidth().padding(start = 12.dp, end = 5.dp, top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Image(painterResource(R.drawable.brand), null, Modifier.size(40.dp))
                Text("SMIX", Modifier.weight(1f).padding(start = 6.dp), fontSize = 26.sp, fontWeight = FontWeight.Black)
                Key(Mark.Clock, "History") { d.collection(2) }
                Key(Mark.Gear, "Settings") { d.go(Page.Settings) }
            }
        }
        LazyColumn(Modifier.weight(1f), state = scroll, contentPadding = PaddingValues(bottom = overlaySpace(d))) {
            if (!online) {
                item { Offline(d) }
                item { StudioEntry(d) }
                if (files.isNotEmpty()) {
                    item { Subhead("On this device", "See all", d::downloadPage) }
                    items(files) { SongRow(it, onClick = { d.play(it, files) }) }
                }
            } else {
                item { Sunrise(d, greeting, recent) }
                item { StudioEntry(d) }
                if (d.frontError) {
                    item { AlertLine("Couldn’t refresh music", "Retry", d::refresh) }
                }
                if (data.isEmpty() && d.loading) {
                    item { Skeleton() }
                } else {
                    if (data.isNotEmpty()) {
                        item {
                            Appear(0) {
                                val batch = remember(greeting, data) { data.sortedByDescending { timeMix(greeting).second in traits(it) }.take(12) }
                                Box(Modifier.fillMaxWidth().padding(horizontal = 14.dp).height(166.dp).clip(Album).clickable { d.play(batch.first(), batch, from = timeMix(greeting).first) }) {
                                    DailySleeves(batch)
                                    Column(Modifier.padding(17.dp).align(Alignment.CenterStart)) {
                                        Text(ui("Made for you"), fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                                        Title(timeMix(greeting).first, 28)
                                        Spacer(Modifier.height(12.dp))
                                        Key(Mark.Play, "Play mix", Ink, Accent.current) { d.play(batch.first(), batch, from = timeMix(greeting).first) }
                                    }
                                }
                            }
                        }
                    }
                    item {
                        Row(Modifier.padding(horizontal = 14.dp, vertical = 10.dp).fillMaxWidth().flight("discover").background(Glass, Album).clip(Album).clickable { d.go(Page.Discover) }.padding(13.dp), verticalAlignment = Alignment.CenterVertically) {
                            Fan(data.ifEmpty { feed })
                            Column(Modifier.weight(1f).padding(horizontal = 13.dp)) {
                                Title(ui("Discover"), 19)
                                Small("Swipe to find your sound")
                            }
                            Glyph(Mark.Forward, Accent.current)
                        }
                    }
                    if (data.isEmpty()) item { Blank(Mark.Find, "Find your first song", "Search by title or artist.", "Search") { d.go(Page.Search) } }
                    fun LazyListScope.section(label: String, songs: List<Track>) {
                        if (songs.isEmpty()) return
                        item { Subhead(label, "See all") { d.browse(label, songs) } }
                        item { Rail(songs) { d.play(it, songs, from = label) } }
                    }
                    section("Continue listening", recent.filterNot { it.id == (d.now ?: recent.firstOrNull())?.id && !d.running })
                    section("Made for you", data)
                    if (top.isNotEmpty()) {
                        item { Subhead("Top artists") }
                        item {
                            LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                items(top) { t ->
                                    Column(
                                        Modifier.width(112.dp).clip(Album).clickable {
                                            d.openGroup(t)
                                        },
                                        horizontalAlignment = Alignment.CenterHorizontally
                                    ) {
                                        ArtistPhoto(t, 78)
                                        Title(t.title, 15)
                                    }
                                }
                            }
                        }
                    }
                    sections.forEach { (label, songs) -> section(label, songs) }
                    if (!d.testing && limit < plan.size) {
                        item {
                            if (loaded < limit) {
                                LinearProgressIndicator(Modifier.fillMaxWidth())
                            } else if (sections.isEmpty()) {
                                TextButton(onClick = {
                                    retry++
                                    loaded = 0
                                }) { Text("Retry mixes") }
                            } else {
                                LaunchedEffect(limit) { limit = (limit + 3).coerceAtMost(plan.size) }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable private fun DailySleeves(batch: List<Track>) {
    fun date(): Int = java.util.Calendar.getInstance().run { get(java.util.Calendar.YEAR) * 366 + get(java.util.Calendar.DAY_OF_YEAR) }
    val day by produceState(date()) {
        while (true) {
            delay(30000)
            value = date()
        }
    }
    val order = remember(day, batch) { List(minOf(3, batch.size)) { batch[(day + it) % batch.size] } }
    val mood = remember(batch) { batch.flatMap { traits(it) }.filter { it in moods }.groupingBy { it }.eachCount().maxByOrNull { it.value }?.key }
    val tone = when (mood) {
        "Romance" -> ToneRomance
        "Party", "Workout" -> ToneParty
        "Chill", "Focus" -> ToneChill
        else -> Color.hsv(((day * 37 + batch.first().key.hashCode()) and 0xffff) % 360f, .56f, .56f)
    }
    Box(Modifier.fillMaxSize().background(Brush.linearGradient(listOf(Ink, tone))), contentAlignment = Alignment.CenterEnd) {
        order.asReversed().forEachIndexed { i, t ->
            Art(t, Modifier.offset(x = ((-74 + 41 * i).dp), y = ((-5 + 9 * i).dp)).size(132.dp).rotate(-18f + i * 16f).shadow(8.dp, Album), Album, 348)
        }
        Box(Modifier.fillMaxSize().background(Brush.horizontalGradient(listOf(Ink.copy(.86f), Ink.copy(.58f), Color.Transparent))))
    }
}

@Composable private fun Fan(songs: List<Track>) {
    val simple = Simple.current
    val sway = if (simple) remember { mutableFloatStateOf(0f) } else rememberInfiniteTransition(label = "fan").animateFloat(-1f, 1f, infiniteRepeatable(tween(2800), RepeatMode.Reverse), label = "sway")
    Box(Modifier.size(76.dp, 56.dp), contentAlignment = Alignment.Center) {
        if (songs.isEmpty()) Glyph(Mark.Wave, Accent.current, 30.dp)
        listOf(-1, 1, 0).forEachIndexed { i, side ->
            songs.getOrNull(i)?.let { t ->
                Art(
                    t,
                    Modifier.size(41.dp).graphicsLayer {
                        rotationZ = side * 19f + sway.value * 4
                        translationX = (side * 15).dp.toPx()
                        translationY = (kotlin.math.abs(side) * 4 + sway.value * side * 2).dp.toPx()
                    }.shadow(3.dp, RoundedCornerShape(8.dp)),
                    RoundedCornerShape(8.dp)
                )
            }
        }
    }
}
