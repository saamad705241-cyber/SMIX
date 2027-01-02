/* Copyright (C) 2026 Abdul Samad. SPDX-License-Identifier: GPL-3.0-only */
@file:OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)

package com.abdulsamad.smix

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.*
import androidx.compose.ui.unit.*
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.Player
import java.util.Calendar
import kotlin.math.*
import kotlinx.coroutines.*
import org.json.JSONArray

internal fun Options.hiddenIds() = get("hidden").split('|').filter { it.isNotEmpty() }.toSet()
internal fun hideSong(d: Desk, t: Track) {
    d.opts.set("hidden", (d.opts.hiddenIds() + t.id).joinToString("|"))
    d.player?.let { p -> for (i in p.mediaItemCount - 1 downTo 0)if (p.getMediaItemAt(i).mediaId == t.id) p.removeMediaItem(i) }
    if (d.now == null && d.page == Page.Player) d.back()
    d.info = "Hidden · Restore in Playback settings"
}
internal fun indiaChart(title: String): Boolean {
    val words = title.lowercase().replace(Regex("[^a-z]+"), " ").trim()
    return words in setOf("weekly top songs india", "india weekly top songs", "weekly top songs in india", "youtube charts weekly top songs india", "weekly top songs chart india")
}

@Composable fun Charts(d: Desk) {
    val feed = remember(d.app) { TrendingFeed(d.app, d.app.source) }
    var snapshot by remember { mutableStateOf<ChartSnapshot?>(null) }
    var refresh by remember { mutableIntStateOf(0) }
    var loading by remember { mutableStateOf(true) }
    var problem by remember { mutableStateOf(false) }
    var selected by remember { mutableIntStateOf(0) }
    var limit by remember(selected) { mutableIntStateOf(12) }
    val resolved = remember { mutableStateMapOf<String, Track>() }
    var checked by remember { mutableIntStateOf(0) }
    LaunchedEffect(refresh) {
        loading = true
        if (snapshot == null) snapshot = feed.cached()
        problem = false
        try { if (!d.testing) snapshot = feed.refresh() } catch (e: Exception) { ensureActive(); problem = true }
        loading = false
    }
    val tab = snapshot?.tabs?.getOrNull(selected) ?: snapshot?.tabs?.firstOrNull()
    LaunchedEffect(tab, limit, refresh) {
        checked = 0
        if (!d.testing) tab?.entries?.take(limit)?.forEach { entry ->
            feed.saved(entry)?.let { resolved[entry.id] = it }
        }
        if (!d.testing) tab?.entries?.take(limit)?.chunked(3)?.forEach { batch ->
            coroutineScope {
                batch.map { entry -> async {
                    try { feed.match(entry)?.let { resolved[entry.id] = it } } catch (e: Exception) { ensureActive() }
                } }.awaitAll()
            }
            checked += batch.size
        }
    }
    Column(Modifier.fillMaxSize()) {
        Top("Trending", back = true)
        snapshot?.let { chart ->
            ScrollableTabRow(selectedTabIndex = selected.coerceAtMost(chart.tabs.lastIndex), edgePadding = 16.dp) {
                chart.tabs.forEachIndexed { index, item -> Tab(selected == index, onClick = { selected = index }, text = { Text(item.name) }) }
            }
            val date = java.text.DateFormat.getDateTimeInstance(java.text.DateFormat.SHORT, java.text.DateFormat.SHORT).format(java.util.Date.from(chart.updated))
            Text("Updated " + date + " · " + tab?.source.orEmpty(), Modifier.padding(horizontal = 16.dp, vertical = 8.dp), color = Muted, fontSize = 12.sp)
            if (problem || chart.updated.isBefore(java.time.Instant.now().minusSeconds(86400))) {
                Text("Showing the last saved chart. Pull to refresh.", Modifier.padding(horizontal = 16.dp), color = Muted)
            }
        }
        androidx.compose.material3.pulltorefresh.PullToRefreshBox(isRefreshing = loading, onRefresh = { refresh++ }, modifier = Modifier.weight(1f)) {
            val entries = tab?.entries.orEmpty().take(limit)
            LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 160.dp)) {
                if (snapshot == null) item {
                    if (loading) Skeleton() else { Hint("Couldn't update Trending. Check your connection."); MainButton("Retry") { refresh++ } }
                }
                if (tab != null && tab.entries.isEmpty()) item { Hint("No new releases in this chart yet.") }
                items(entries.filter { resolved.containsKey(it.id) }, key = { it.id }) { entry ->
                    val track = resolved.getValue(entry.id)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.width(52.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(entry.rank.toString(), color = Accent.current, fontWeight = FontWeight.Bold)
                            Text(when { entry.movement == null -> "NEW"; entry.movement > 0 -> "↑" + entry.movement; entry.movement < 0 -> "↓" + -entry.movement; else -> "—" }, fontSize = 10.sp, color = Muted)
                        }
                        Box(Modifier.weight(1f)) { SongRow(track, onClick = { d.play(track, tab!!.entries.mapNotNull { resolved[it.id] }, from = tab.name) }) }
                    }
                }
                if (checked < entries.size) item { LinearProgressIndicator(Modifier.fillMaxWidth().padding(24.dp)); Hint("Matching songs by title and artist…") }
                else if (entries.isNotEmpty() && entries.none { resolved.containsKey(it.id) }) item {
                    Hint("No confident matches available yet. Saved chart data is kept.")
                    MainButton("Retry matches") { refresh++ }
                }
                if (checked >= entries.size && entries.none { resolved.containsKey(it.id) } && (problem || !d.app.net.status.value)) {
                    items(entries) { entry ->
                        Column(Modifier.padding(horizontal=20.dp, vertical=8.dp)) {
                            Title(entry.rank.toString() + "  " + entry.title, 16)
                            Small(entry.artist + " · Connect to match")
                        }
                    }
                }
                if (tab != null && limit < tab.entries.size && checked >= entries.size) item {
                    LaunchedEffect(limit) { limit += 12 }
                    Spacer(Modifier.height(48.dp))
                }
            }
        }
    }
}
internal fun timeMix(g: String) = when (g) {
    "First light" -> "Before sunrise" to "Focus"
    "Good morning" -> "Morning bloom" to "Happy"
    "Good afternoon" -> "Afternoon drift" to "Chill"
    "Good evening" -> "City lights" to "Travel"
    else -> "Moonlit radio" to "Sleep"
}
val routes = listOf("Mystery Doors", "Today's Pick", "Blind Listen", "Music Passport", "Song Note", "My Moments", "Mood Journey", "Flashbacks")
private val symbols = listOf(Mark.Stacks, Mark.Note, Mark.Headset, Mark.Globe, Mark.Share, Mark.Wave, Mark.Orbit, Mark.Clock)
private val purpose = listOf("Three mystery doors", "Today’s pick", "Listen without a title", "Your listening stamps", "Send a song & a note", "Save a favourite moment", "One mood to another", "From weeks gone by")

@Composable fun Sunrise(d: Desk, greeting: String, recent: List<Track>) {
    val hue = Accent.current
    Column(Modifier.padding(horizontal = 16.dp, vertical = 10.dp)) {
        Text(greeting, Modifier.fillMaxWidth(), fontSize = 30.sp, fontWeight = FontWeight.Black, letterSpacing = (-.8).sp, color = hue)
        Spacer(Modifier.height(12.dp))
        val resume = d.now ?: recent.firstOrNull()
        if (!d.running && resume != null) {
            Row(
                Modifier.fillMaxWidth().background(Brush.linearGradient(listOf(lerp(Ink, hue, .24f), Night)), Cut).rim(Cut).clip(Cut).clickable {
                    if (d.now != null) {
                        d.toggle()
                        d.go(Page.Player)
                    } else {
                        d.play(resume, recent, from = "History")
                    }
                }.padding(14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Art(resume, Modifier.size(80.dp))
                Column(Modifier.padding(horizontal = 12.dp).weight(1f)) {
                    Small("Continue listening", hue)
                    Title(resume.title, 19)
                    Small(resume.artist)
                }
                Glyph(Mark.Play, hue, 28.dp)
            }
        } else if (resume == null) {
            Kicker("Tune your first mix")
            val selected = d.opts.choices()
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(languages.take(6) + singers.take(6)) { s ->
                    FilterChip(selected = s in selected, onClick = {
                        d.opts.set("taste", (if (s in selected) selected - s else selected + s).joinToString("|"))
                        d.refresh()
                    }, label = { Text(s) })
                }
            }
        }
    }
}

@Composable fun StudioEntry(d: Desk) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf("Music studio" to Mark.Disc, "Trending" to Mark.Trending).forEachIndexed { i, (name, m) ->
            Row(
                Modifier.weight(1f).heightIn(min = 59.dp).background(if (i == 0) Accent.current.copy(.15f) else Glass, Cut).rim(Cut).clip(Cut).clickable {
                    if (i == 0) {
                        d.studio = ""
                        d.go(Page.Studio)
                    } else {
                        d.go(Page.Charts)
                    }
                }.padding(12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(9.dp)
            ) {
                Glyph(m, Accent.current, 22.dp)
                Text(name, fontWeight = FontWeight.Bold, fontSize = 15.sp)
            }
        }
    }
}

// Select a monotone path through successive mood bins. Backtracking avoids
// repeating tracks. Only the final song may be shortened, by at most half.
internal fun journeyTracks(bands: List<List<Track>>, minutes: Int): List<Track> {
    if (minutes !in 1..120 || bands.size !in 3..7) return emptyList()
    val target = minutes * 60
    val ids = hashSetOf<String>()
    val keys = hashSetOf<String>()
    val bins = bands.map { mutableListOf<Track>() }
    for (rank in 0 until minOf(60, bands.maxOf { it.size })) {
        for (i in bands.indices) {
            val song = bands[i].getOrNull(rank) ?: continue
            if (song.seconds !in 45..minOf(600, target / 2) || song.id.isBlank() || song.id in ids || song.key in keys) continue
            bins[i] += song
            ids += song.id
            keys += song.key
        }
    }
    if (bins.first().isEmpty() || bins.last().isEmpty() || bins.drop(1).dropLast(1).all { it.isEmpty() }) return emptyList()
    class Step(val t: Track, val before: Step?, val score: Float)
    val best = arrayOfNulls<Step>(target + 1)
    var winner: Step? = null
    val span = target.toFloat() / bins.size
    for ((band, group)in bins.withIndex()) {
        val low = if (band == 0) 0 else maxOf(1, ((band - .85f) * span).toInt())
        val high = if (band == bins.lastIndex) target else minOf(target - 1, ((band + 1.8f) * span).toInt())
        for ((rank, song)in group.withIndex()) {
            for (at in minOf(high, target - 1) downTo low) {
                val prior = best[at]
                if (prior == null && (at != 0 || band != 0)) continue
                val finish = at + song.seconds
                val centre = (at + minOf(target, finish)) * .5f / span
                val deviation = abs(centre - band - .5f)
                if (deviation > 1.12f) continue
                val cost = (prior?.score ?: 0f) + deviation * deviation * song.seconds + rank * .13f
                if (finish >= target) {
                    if (band != bins.lastIndex || target - at < maxOf(35, song.seconds / 2) || prior?.before == null) continue
                    val score = cost + (finish - target) * 1.75f
                    if (score < (winner?.score ?: Float.MAX_VALUE)) winner = Step(song, prior, score)
                } else if (finish <= high && cost < (best[finish]?.score ?: Float.MAX_VALUE)) {
                    best[finish] = Step(song, prior, cost)
                }
            }
        }
    }
    return generateSequence(winner) { it.before }.map { it.t }.toList().asReversed()
}
internal fun journeyPlan(start: String, end: String): List<String> {
    val calm = listOf("Sleep", "Focus", "Chill", "Sad", "Romance", "Travel", "Happy", "Party", "Workout")
    val a = calm.indexOf(start).coerceAtLeast(0)
    val b = calm.indexOf(end).coerceAtLeast(0)
    return List(5) { i ->
        when (i) {
            0 -> start
            4 -> end
            else -> calm[(a + (b - a) * i / 4f).roundToInt()]
        }
    }
}
internal fun journeyLengths(songs: List<Track>, minutes: Int): List<Int> {
    var remaining = minutes * 60
    if (minutes !in 1..120 || songs.any { it.seconds <= 0 }) return emptyList()
    val lengths = songs.map {
        val n = minOf(it.seconds, remaining)
        remaining -= n
        n
    }
    return lengths.takeIf { remaining == 0 && it.all { n -> n > 0 } }.orEmpty()
}
internal fun Desk.playJourney(songs: List<Track>, minutes: Int, at: Int = 0) {
    val lengths = journeyLengths(songs, minutes)
    if (lengths.isEmpty() || songs.any { !ready(it) }) {
        info = "Rebuild with available songs"
        return
    }
    use { p ->
        origin = routes[6]
        p.repeatMode = Player.REPEAT_MODE_OFF
        p.shuffleModeEnabled = false
        p.setPlaybackSpeed(1f)
        p.setMediaItems(songs.mapIndexed { i, song -> song.media(bounded = true, limitMs = lengths[i] * 1000L) }, at, 0L)
        app.playbackError.value = null
        p.prepare()
        p.play()
        sync(p)
        go(Page.Player)
    }
}
internal fun memories(lib: Library, now: Long): List<Track> {
    val older = lib.events.filter { !it.skipped && it.at <= now - 604800000L }
    val favorites = lib.hearts.map { it.key }.toSet()
    val count = older.groupingBy { it.song.key }.eachCount()
    return older.map { it.song }.filter { it.key in favorites || (count[it.key] ?: 0) > 1 }.distinctBy { it.key }
}
internal fun today(c: Calendar) = c[1] * 1000 + c[6]
internal fun weekRecap(lib: Library, now: Long) = lib.events.filter { !it.skipped && it.at in (now - 604800000L)..now }.groupBy { it.song.key }.values.sortedByDescending { it.size }.map { it.first().song }

@Composable fun MusicStudio(d: Desk) {
    val tab = d.studio
    val idx = routes.indexOf(tab)
    val lib = LocalShelf.current
    val feed by d.app.station.collectAsStateWithLifecycle()
    val saved by d.app.vault.songs.collectAsStateWithLifecycle()
    val cache = d.opts
    val network by d.app.net.status.collectAsStateWithLifecycle()
    val hidden = cache.hiddenIds()
    fun playable(t: Track) = t.id !in hidden && (network || d.app.vault.has(t.id))
    val songs = remember(feed, lib, saved, hidden, network) { (feed + lib.recent + lib.hearts + saved).distinctBy { it.key }.filter(::playable) }
    val parent = rememberCoroutineScope()
    val scope = remember(tab) { CoroutineScope(parent.coroutineContext + SupervisorJob(parent.coroutineContext[Job])) }
    DisposableEffect(scope) { onDispose { scope.cancel() } }
    var found by remember(tab) { mutableStateOf(emptyList<Track>()) }
    var result by remember(tab) { mutableStateOf("") }
    var loading by remember(tab) { mutableStateOf(false) }
    var start by remember { mutableStateOf("Focus") }
    var end by remember { mutableStateOf("Party") }
    var time by remember { mutableStateOf("30 min") }
    var secret by remember(tab) { mutableStateOf<Track?>(null) }
    var show by remember(tab) { mutableStateOf(false) }
    val blind = remember(tab) { mutableStateListOf<String>() }
    fun exit() {
        if (idx >= 0) d.studio = "" else d.back()
    }
    BackHandler(idx >= 0) { exit() }
    fun load(block: suspend () -> List<Track>) {
        if (loading) return
        loading = true
        result = ""
        found = emptyList()
        scope.launch {
            try {
                val hits = withTimeoutOrNull(32000) { block() }.orEmpty().let { list -> if (idx == 6 && list.any { !playable(it) }) emptyList() else list.filter(::playable) }
                found = hits
                if (hits.isEmpty()) result = if (idx == 6) "Not enough unique timed songs. Choose a shorter journey or different moods." else "No fresh matches. Try a different door or reconnect."
            } catch (e: Exception) {
                ensureActive()
                result = "Couldn’t load songs. Check your connection and retry."
            } finally {
                loading = false
            }
        }
    }
    suspend fun pool(q: String): List<Track> {
        val fresh = if (!d.testing && d.connected()) {
            try {
                withTimeoutOrNull(11000) { d.app.source.search(q + " songs").tracks }.orEmpty()
            } catch (e: Exception) {
                currentCoroutineContext().ensureActive()
                emptyList()
            }
        } else {
            emptyList()
        }
        return (fresh.map { it.copy(tags = it.tags + " " + q) } + songs.filter { q in traits(it) }).distinctBy { it.key }.filter(::playable)
    }
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.padding(horizontal = 8.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Key(Mark.Back, "Back") { exit() }
            Title(tab.ifBlank { "Music studio" }, 23, Modifier.weight(1f))
            Key(Mark.Headset, "Drive Mode") { d.go(Page.Drive) }
        }
        key(tab) {
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(bottom = 42.dp)) {
                when (idx) {
                    -1 -> {
                        routes.forEachIndexed { i, r ->
                            if (i == 0) Group("Explore")
                            if (i == 3) Group("Your collection")
                            if (i == 6) Group("Journeys")
                            Row(Modifier.padding(horizontal = 14.dp, vertical = 4.dp).fillMaxWidth().background(Brush.linearGradient(listOf(lerp(Night, Accent.current, if (i % 3 == 0) .09f else .02f), Night)), Cut).rim(Cut).clip(Cut).clickable { d.studio = r }.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                                Box(Modifier.size(48.dp).background(Accent.current.copy(.11f), CircleShape), contentAlignment = Alignment.Center) { Glyph(symbols[i], Accent.current) }
                                Column(Modifier.padding(horizontal = 14.dp).weight(1f)) {
                                    Title(r, 18)
                                    Small(purpose[i])
                                }
                                Glyph(Mark.Arrow, Muted, 18.dp)
                            }
                        }
                    }

                    0 -> {
                        Hint("Pick one door. Each leads to a different sound you haven’t heard.")
                        val options = remember { moods.shuffled().take(3) }
                        var pick by remember { mutableIntStateOf(-1) }
                        Row(Modifier.fillMaxWidth().padding(14.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            options.forEachIndexed { i, mood ->
                                val shade = lerp(Accent.current, Paper, i * .16f)
                                val door = RoundedCornerShape(80.dp, 80.dp, 8.dp, 8.dp)
                                Box(
                                    Modifier.weight(1f).aspectRatio(.54f).background(Brush.verticalGradient(listOf(shade.copy(.38f), Night)), door).rim(door).clip(door).clickable(enabled = !loading) {
                                        pick = i
                                        load { pool(mood).filterNot { lib.knows(it) }.shuffled().take(8) }
                                    },
                                    contentAlignment = Alignment.Center
                                ) {
                                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                        Glyph(if (pick == i) Mark.Note else Mark.Roop, shade, 36.dp)
                                        Text(listOf("I", "II", "III")[i], color = shade, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                                    }
                                    Box(Modifier.align(Alignment.CenterEnd).padding(9.dp).size(7.dp).background(shade, CircleShape))
                                }
                            }
                        }
                        if (pick >= 0) Group(options[pick] + " · behind door " + (pick + 1))
                    }

                    1 -> {
                        var day by remember { mutableIntStateOf(today(Calendar.getInstance())) }
                        LaunchedEffect(Unit) {
                            while (isActive) {
                                day = today(Calendar.getInstance())
                                delay(30000)
                            }
                        }
                        Hint("Your personal song for today. The next one unlocks at midnight.")
                        val stored = cache.get("dhun")
                        val last = remember(stored) { runCatching { JSONArray(stored).track() }.getOrNull() }
                        if (cache.get("dhunDay") == day.toString() && last != null && last.id !in hidden) {
                            Art(last, Modifier.padding(24.dp).fillMaxWidth().aspectRatio(1f), Cut, 600)
                            SongRow(last)
                            MainButton("Play today’s pick", playable(last)) { d.play(last, from = tab) }
                        } else {
                            var refresh by remember { mutableIntStateOf(0) }
                            LaunchedEffect(day, songs, network, refresh) {
                                result = ""
                                d.shelf.loaded.await()
                                val available = songs.filterNot { lib.knows(it) || it.id == last?.id }
                                val candidates = if (available.isEmpty() && !d.testing) pool(moods[day % moods.size]) else available
                                val pick = Taste.rank(candidates.filterNot { lib.knows(it) || it.id == last?.id }, lib, limit = 6, choices = cache.choices()).firstOrNull()
                                if (pick != null) {
                                    cache.set("dhun", pick.toRecord())
                                    cache.set("dhunDay", day)
                                } else {
                                    result = "No new track yet. Explore music to refresh your picks."
                                }
                            }
                            if (result.isNotEmpty()) {
                                MainButton("Try again") { refresh++ }
                                MainButton("Find music", secondary = true) { d.go(Page.Search) }
                            } else {
                                Skeleton()
                            }
                        }
                    }

                    2 -> {
                        Hint("Listen without a cover or title, then reveal the song.")
                        if (!show) {
                            Box(Modifier.padding(22.dp).fillMaxWidth().aspectRatio(1f).background(Brush.radialGradient(listOf(Accent.current.copy(.34f), Night)), ShapeCard), contentAlignment = Alignment.Center) { Title("?", 88) }
                            secret?.let { Preview(d, it) }
                            if (secret != null) MainButton("Reveal") { show = true }
                        } else {
                            secret?.let { SongRow(it) }
                        }
                        MainButton(if (secret == null) "Listen blind" else "Another song", songs.any { it != secret }, secondary = secret != null) {
                            val candidates = songs.filterNot { it.key in blind }.ifEmpty {
                                blind.clear()
                                songs.filterNot { it == secret }
                            }
                            candidates.randomOrNull()?.let {
                                secret = it
                                show = false
                                blind += it.key
                            }
                        }
                        if (songs.isEmpty()) MainButton("Find music") { d.go(Page.Search) }
                    }

                    3 -> {
                        val seen = remember(lib) { (lib.stamps + lib.recent + lib.hearts).distinctBy { it.key } }
                        val tags = remember(seen) { seen.flatMap(::traits).toSet() }
                        var open by remember { mutableIntStateOf(18) }
                        listOf("Languages" to languages.filter { it in tags }, "Genres" to genres.filter { it in tags }, "Artists" to seen.map { it.artist.substringBefore(",").trim() }.filter { it.isNotBlank() }.distinctBy { it.lowercase() }).forEach { (label, stamps) ->
                            Group(label + " · " + stamps.size)
                            if (stamps.isEmpty()) Hint("Play or like music to earn your first stamp.")
                            FlowRow(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(9.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                stamps.take(open).forEach { stamp ->
                                    OutlinedButton(onClick = { d.browse(stamp, seen.filter { stamp in traits(it) || it.artist.substringBefore(",").trim() == stamp }) }) {
                                        Glyph(Mark.Check, Accent.current, 18.dp)
                                        Text("  " + stamp)
                                    }
                                }
                            }
                            if (stamps.size > open) TextButton(onClick = { open += 24 }) { Text("More stamps") }
                        }
                    }

                    4 -> {
                        Hint("Choose a song to send with your personal note.")
                        val list = (listOfNotNull(d.now) + songs).distinctBy { it.id }
                        MainButton("Find a different song") { d.go(Page.Search) }
                        list.take(24).forEach { t -> SongRow(t, onClick = { d.letter = t }) }
                    }

                    5 -> {
                        d.now?.let { t -> MainButton("Save part of " + t.title) { d.excerpt = t } } ?: MainButton("Choose a song") { d.go(Page.Library) }
                        val clips = cache.get("parts", "[]")
                        val array = remember(clips) { runCatching { JSONArray(clips) }.getOrDefault(JSONArray()) }
                        var displayed by remember { mutableIntStateOf(24) }
                        repeat(min(displayed, array.length())) { i ->
                            val a = array.getJSONArray(i)
                            val t = a.getJSONArray(0).track()
                            val first = a.getLong(1)
                            val last = a.getLong(2)
                            SongRow(t, clock(first) + " – " + clock(last), onClick = { playPart(d, t, first, last) }, actions = {
                                Key(Mark.Trash, "Remove selection") {
                                    array.remove(i)
                                    cache.set("parts", array)
                                }
                            })
                        }
                        if (displayed < array.length()) MainButton("Show more", secondary = true) { displayed += 24 }
                    }

                    6 -> {
                        Hint("Move gradually between moods. Playback ends at the requested length at 1× without skips.")
                        listOf("Start mood" to start, "End mood" to end, "Duration" to time).forEachIndexed { i, (label, value) ->
                            Line(label, if (i == 2) Mark.Clock else Mark.Orbit, value) {
                                if (!loading) {
                                    d.choose(label, if (i == 2) listOf("15 min", "30 min", "45 min", "60 min") else moods, value) {
                                        when (i) {
                                            0 -> start = it
                                            1 -> end = it
                                            else -> time = it
                                        }
                                        found = emptyList()
                                        result = ""
                                    }
                                }
                            }
                        }
                        val path = journeyPlan(start, end)
                        Hint(path.distinct().joinToString("  →  "))
                        MainButton("Build journey", !loading) {
                            load {
                                val minutes = time.substringBefore(" ").toInt()
                                val choices = cache.choices()
                                val region = choices.firstOrNull { it in languages }.orEmpty()
                                val requests = path.mapIndexed { i, mood ->
                                    val query = when (i) {
                                        0, 4 -> mood
                                        1 -> "$start $mood"
                                        2 -> "$mood mix"
                                        else -> "$mood $end"
                                    }
                                    (region + " " + query).trim()
                                }
                                val bins = coroutineScope {
                                    requests.mapIndexed { i, query ->
                                        async {
                                            val web = if (!d.testing && d.connected()) {
                                                try {
                                                    withTimeoutOrNull(12500) { d.app.source.search("$query songs").tracks }.orEmpty()
                                                } catch (e: Exception) {
                                                    ensureActive()
                                                    emptyList()
                                                }
                                            } else {
                                                emptyList()
                                            }
                                            val local = songs.filter { path[i] in traits(it) }
                                            val candidates = (web + local).filter(::playable).filter { it.seconds > 0 }.map { it.copy(tags = it.tags + " " + path[i]) }
                                            Taste.rank(candidates, lib, limit = 42, choices = choices)
                                        }
                                    }.awaitAll()
                                }
                                withContext(Dispatchers.Default) { journeyTracks(bins, minutes) }
                            }
                        }
                    }

                    7 -> {
                        val old = remember(lib, hidden, network) { memories(lib, System.currentTimeMillis()).filter(::playable) }
                        if (old.isEmpty()) {
                            Hint("Come back after a week of listening. Your old likes and repeat plays will appear here.")
                        } else {
                            MainButton("Revisit favourites") { d.play(old.first(), old, from = tab) }
                            var shown by remember { mutableIntStateOf(22) }
                            old.take(shown).forEach { t -> SongRow(t, onClick = { d.play(t, old, from = tab) }) }
                            if (shown < old.size) MainButton("Show more", secondary = true) { shown += 22 }
                        }
                    }
                }
                if (loading) Skeleton()
                if (result.isNotBlank()) Hint(result)
                if (found.isNotEmpty()) {
                    if (idx == 6) {
                        val minutes = time.substringBefore(" ").toInt()
                        val lengths = journeyLengths(found, minutes)
                        MainButton("Play · " + time, lengths.isNotEmpty()) { d.playJourney(found, minutes) }
                        found.forEachIndexed { i, t -> SongRow(t, clock((lengths.getOrNull(i) ?: t.seconds) * 1000L) + " · " + t.artist, onClick = { d.playJourney(found, minutes, i) }) }
                    } else {
                        MainButton("Play mix") { d.play(found.first(), found, from = tab) }
                        found.forEach { t -> SongRow(t, onClick = { d.play(t, found, from = tab) }) }
                    }
                }
            }
        }
    }
}
