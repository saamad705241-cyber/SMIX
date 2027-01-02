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
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.Player
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.allowHardware
import coil3.toBitmap
import kotlin.math.*
import kotlinx.coroutines.*

@Composable fun SongRow(
    t: Track,
    secondary: String = t.artist,
    active: Boolean = LocalDesk.current.now?.id == t.id,
    onClick: (() -> Unit)? = null,
    actions: (@Composable RowScope.() -> Unit)? = null
) {
    val d = LocalDesk.current
    val a = Accent.current
    Row(
        Modifier.padding(horizontal = 10.dp, vertical = 2.dp).clip(Cut)
            .background(if (active) a.copy(.14f) else Night.copy(.63f))
            .combinedClickable(onClick = onClick ?: { d.play(t) }, onLongClick = { d.preview = t })
            .padding(start = 9.dp, end = 3.dp, top = 7.dp, bottom = 7.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Art(t, Modifier.size(52.dp))
        Column(Modifier.weight(1f).padding(horizontal = 12.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(t.title, modifier = if (Simple.current) Modifier else Modifier.fadedMarquee(), color = if (active) a else Paper, maxLines = 1, overflow = TextOverflow.Ellipsis, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
            Small(secondary)
        }
        if (active) Bars()
        if (actions != null) {
            actions()
        } else {
            if (d.app.vault.has(t.id)) Glyph(Mark.Download, Accent.current, 16.dp)
            Key(Mark.More, "Options for " + t.title, Muted) { d.menu(t) }
        }
    }
}

@Composable fun Blank(mark: Mark, heading: String, body: String, button: String? = null, action: (() -> Unit)? = null) {
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 22.dp, vertical = 45.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        StateIllustration(mark)
        Title(heading, 26, lines = 3)
        Text(body, textAlign = TextAlign.Center, color = Muted, fontSize = 15.sp, lineHeight = 21.sp)
        if (action != null && button != null) MainButton(button, click = action)
    }
}

@Composable fun MixButton(title: String, mark: Mark = Mark.Play, enabled: Boolean = true, action: () -> Unit) {
    Button(
        onClick = action,
        shape = RoundedCornerShape(18.dp, 30.dp, 30.dp, 18.dp),
        modifier = Modifier.heightIn(min = 50.dp),
        contentPadding = PaddingValues(horizontal = 17.dp),
        enabled = enabled
    ) {
        Glyph(mark, size = 19.dp)
        Spacer(Modifier.width(8.dp))
        Text(title, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable fun Rail(tracks: List<Track>, select: (Track) -> Unit) {
    val d = LocalDesk.current
    LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        items(tracks, key = { it.id }) { song ->
            Column(Modifier.width(130.dp).clip(Album).combinedClickable(onClick = { select(song) }, onLongClick = { d.preview = song })) {
                Art(song, Modifier.size(130.dp).rim(Album), Album, 320)
                Spacer(Modifier.height(9.dp))
                Title(song.title, 15)
                Small(song.artist)
            }
        }
    }
}

@Composable fun Search() {
    val d = LocalDesk.current
    val profile = LocalShelf.current
    val online by d.app.net.status.collectAsStateWithLifecycle()
    val keyboard = LocalSoftwareKeyboardController.current
    val list = rememberLazyListState()
    val q = d.query
    val recent = profile.searches.filter { profile.learn && it.contains(q, ignoreCase = true) && !it.equals(q, true) }.take(if (q.isBlank()) 6 else 2)
    fun send(term: String) {
        keyboard?.hide()
        d.search(term, true)
    }
    LaunchedEffect(q, d.committed) { list.scrollToItem(0) }
    Column(Modifier.fillMaxSize()) {
        Top("Search", "Explore") { Key(Mark.Clock, "Recent plays") { d.collection(2) } }
        if (!online) {
            Offline(d)
            return
        }
        TextField(
            value = q, onValueChange = { d.search(it) }, singleLine = true, shape = Album,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 8.dp),
            placeholder = { Text(ui("Songs or artists"), color = Muted) }, leadingIcon = { Glyph(Mark.Find, Accent.current) },
            trailingIcon = { if (q.isNotEmpty()) Key(Mark.Cross, "Clear search") { d.search("") } },
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search), keyboardActions = KeyboardActions(onSearch = { send(q) }),
            colors = TextFieldDefaults.colors(
                focusedContainerColor = Glass,
                unfocusedContainerColor = Night,
                focusedIndicatorColor = Color.Transparent,
                unfocusedIndicatorColor = Color.Transparent
            )
        )
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 14.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("Songs", "Artists", "Albums", "Playlists").forEach { category ->
                FilterChip(selected = category == d.filter, onClick = {
                    if (category != d.filter) {
                        d.filter = category
                        d.results = MusicSource.Results(emptyList(), null)
                        d.search(q, q.isNotBlank())
                    }
                }, label = { Text(category) })
            }
        }
        if (d.finding) {
            Skeleton()
            return
        }
        LazyColumn(Modifier.fillMaxSize(), state = list, contentPadding = PaddingValues(bottom = overlaySpace(d))) {
            if (!d.committed && recent.isNotEmpty()) {
                item { Subhead("Recent searches") }
                items(recent) { term ->
                    Row(Modifier.fillMaxWidth().clickable { send(term) }.padding(start = 22.dp, end = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Glyph(Mark.Clock, Muted, 20.dp)
                        Text(term, Modifier.weight(1f).padding(horizontal = 16.dp), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Key(Mark.Cross, "Forget " + term, Muted, icon = 18.dp) { d.shelf.edit { it.copy(searches = it.searches - term) } }
                    }
                }
            }
            if (q.isBlank()) {
                item { Subhead("Genres") }
                item {
                    LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        itemsIndexed(genres) { i, genre ->
                            Box(
                                Modifier.size(142.dp, 86.dp).clip(Cut).background(Brush.linearGradient(listOf(lerp(Night, Accent.current, .38f), Night))).rim(Cut).clickable {
                                    d.filter = "Songs"
                                    send(genre + " songs")
                                },
                                contentAlignment = Alignment.Center
                            ) {
                                Box(Modifier.align(Alignment.TopEnd).padding(10.dp)) { Glyph(listOf(Mark.Note, Mark.Wave, Mark.Disc, Mark.Orbit)[i % 4], Accent.current.copy(.75f), 25.dp) }
                                Title(genre, 16, Modifier.align(Alignment.BottomStart).padding(12.dp))
                            }
                        }
                    }
                }
                item { Subhead("Browse by mood") }
                items(2) { row ->
                    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 5.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        repeat(2) { col ->
                            val i = row * 2 + col
                            val mood = listOf("Chill", "Focus", "Energy", "Romance")[i]
                            Box(
                                Modifier.weight(1f).aspectRatio(1.68f).clip(Album).clickable {
                                    d.filter = "Songs"
                                    send("$mood music")
                                }
                            ) {
                                Scene(i + 1, Modifier.matchParentSize())
                                Box(Modifier.matchParentSize().background(Brush.horizontalGradient(listOf(Ink.copy(.52f), Color.Transparent))))
                                Title(mood, 20, Modifier.padding(13.dp))
                            }
                        }
                    }
                }
                val fromLibrary = (profile.hearts + profile.recent).distinctBy { it.id }.take(7)
                if (fromLibrary.isNotEmpty()) {
                    item { Subhead("From your library") }
                    items(fromLibrary) { SongRow(it) }
                }
            } else {
                if (!d.committed) items(d.hints) { word -> Line(word, Mark.Find) { send(word) } }
                val found = d.results.tracks
                if (!d.finding && !d.committed) {
                    item {
                        Row(Modifier.fillMaxWidth().clickable { send(q) }.padding(horizontal = 21.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                            Glyph(Mark.Arrow, Accent.current)
                            Text("Search for “" + q.trim() + "”", Modifier.padding(start = 12.dp), color = Accent.current, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
                val groups = d.results.collections
                if (d.corrected.isNotEmpty()) item { TextButton(onClick = { send(d.corrected) }) { Text("Did you mean " + d.corrected + "?") } }
                if (groups.isNotEmpty() || found.isNotEmpty()) item { Subhead("Top result") }
                itemsIndexed(groups, key = { _, g -> "group" + g.id }) { index, g ->
                    if (index == 1) Subhead(d.filter)
                    Row(Modifier.fillMaxWidth().clickable { d.openGroup(g) }.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                        Art(Track(g.id, g.title, "", g.thumbnail.orEmpty()), Modifier.size(56.dp), if (d.filter == "Artists") CircleShape else Album)
                        Title(g.title, 17, Modifier.weight(1f).padding(horizontal = 12.dp))
                        Glyph(Mark.Forward)
                    }
                }
                itemsIndexed(if (d.committed) found else found.take(8), key = { _, t -> t.id }) { index, song ->
                    if (index == 1) Subhead(if (d.committed) d.filter else "Suggestions")
                    SongRow(song, actions = {
                        Key(Mark.After, "Queue " + song.title, Accent.current) { d.add(song, true) }
                        Key(Mark.More, "Options for " + song.title) { d.menu(song) }
                    })
                }
                if (d.committed && d.results.tail != null && !d.searchError) {
                    item {
                        LaunchedEffect(d.results.tail) { if (!d.testing && !d.moreBusy) d.search(q, true, true) }
                        LinearProgressIndicator(Modifier.fillMaxWidth())
                    }
                }
                if (d.searchError) {
                    item { Blank(Mark.Wave, "Search couldn’t load", "Please try again in a moment.", "Retry") { d.search(q, true, found.isNotEmpty()) } }
                } else if (!d.finding && found.isEmpty() && groups.isEmpty()) {
                    item { Blank(Mark.Find, "Nothing found", "Try a shorter title or another spelling.") }
                }
            }
        }
    }
}

@Composable fun StateIllustration(mark: Mark) {
    val ink=Ink
    val a = Accent.current
    Box(Modifier.fillMaxWidth().height(if (mark == Mark.Heart) 180.dp else 122.dp), contentAlignment = Alignment.Center) {
        when (mark) {
            Mark.Heart -> {
                listOf(-10f, -4f, 7f).forEachIndexed { i, angle ->
                    Box(Modifier.offset(x = (i * 7 - 7).dp, y = (i * 6 - 6).dp).size(144.dp).rotate(angle).background(Ink, Album).border(2.dp, a, Album), contentAlignment = Alignment.Center) {
                        if (i == 2) {
                            Box(Modifier.size(104.dp).border(1.5.dp, a.copy(.5f), CircleShape))
                            Box(Modifier.size(80.dp).border(1.dp, a.copy(.28f), CircleShape))
                            Glyph(mark, a, 46.dp)
                        }
                    }
                }
            }

            Mark.Wave -> {
                Canvas(Modifier.fillMaxSize()) {
                    val mid = size.height / 2
                    val w = size.width
                    val line = Path()
                    for (n in 0..200) {
                        val x = w * n / 200f
                        val y = mid + sin(n * .19f) * mid * .5f * sin(PI * n / 200).toFloat()
                        if (n == 0) line.moveTo(x, y) else line.lineTo(x, y)
                    }
                    drawPath(line, a, style = Stroke(3.dp.toPx(), cap = StrokeCap.Round))
                    drawCircle(ink, mid * .62f)
                    drawCircle(a, mid * .62f, style = Stroke(3.dp.toPx()))
                }
                Text("!", color = a, fontWeight = FontWeight.Bold, fontSize = 34.sp)
            }

            Mark.Cloud -> {
                Canvas(Modifier.fillMaxSize()) {
                    val h = size.height
                    val w = size.width
                    for (n in 0..2) {
                        val path = Path()
                        for (i in 0..200) {
                            val x = w * i / 200
                            val y = h * (.72f + n * .09f + .13f * cos(i * .051f + n))
                            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
                        }
                        drawPath(path, a.copy(.6f), style = Stroke(1.5.dp.toPx()))
                        path.lineTo(w, h)
                        path.lineTo(0f, h)
                        path.close()
                        drawPath(path, Brush.verticalGradient(listOf(a.copy(.43f), ink), startY = h * .5f, endY = h))
                    }
                }
                Glyph(Mark.Cloud, a, 66.dp)
                Box(Modifier.align(Alignment.TopEnd).padding(end = 55.dp)) { Glyph(Mark.Moon, a, 33.dp, true) }
            }

            else -> Glyph(mark, a, 76.dp)
        }
    }
}
