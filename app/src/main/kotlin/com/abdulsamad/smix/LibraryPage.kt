/* Copyright (C) 2026 Abdul Samad. SPDX-License-Identifier: GPL-3.0-only */
@file:OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)

package com.abdulsamad.smix

import android.content.Intent
import android.net.Uri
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

fun share(d: Desk, t: Track) {
    val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(
        Intent.EXTRA_TEXT,
        t.title + " · " + t.artist + "\nhttps://music.youtube.com/watch?v=" + Uri.encode(t.id)
    )
    runCatching { d.app.startActivity(Intent.createChooser(send, "Share song").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
        .onFailure { d.info = "No sharing app available" }
}
internal fun instagram(d: Desk) {
    val url = Uri.parse("https://www.instagram.com/_samad02/")
    fun open(pkg: String?) = runCatching {
        d.app.startActivity(Intent(Intent.ACTION_VIEW, url).setPackage(pkg).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }.isSuccess
    if (!open("com.instagram.android") && !open(null)) d.info = "No browser available"
}

@Composable fun Collection() {
    val d = LocalDesk.current
    val lib = LocalShelf.current
    val tab = d.libraryTab
    val downloads by d.app.vault.songs.collectAsStateWithLifecycle()
    var open by rememberSaveable { mutableStateOf<String?>(null) }
    val trail = lib.trails.find { it.name == open && tab == 1 }
    if (trail != null) {
        BackHandler(d.sheet == null) { open = null }
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = overlaySpace(d))) {
            item {
                Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Key(Mark.Back, "All saved sets") { open = null }
                    Title(trail.name, 24, Modifier.weight(1f))
                    Key(Mark.Cross, "Remove set") {
                        d.info = null
                        d.sheet = DialogType.RemoveTrail
                    }
                }
                Row(Modifier.padding(horizontal = 20.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Art(trail.songs.first(), Modifier.size(126.dp))
                    Spacer(Modifier.width(18.dp))
                    MixButton("Play set") { d.play(trail.songs.firstOrNull(d::ready) ?: trail.songs.first(), trail.songs) }
                }
            }
            items(trail.songs, key = { it.id }) { t ->
                SongRow(t, onClick = { d.play(t, trail.songs) }, actions = {
                    if (trail.songs.size > 1) {
                        Key(Mark.Cross, "Remove from set", Muted) {
                            d.shelf.edit { s ->
                                s.copy(
                                    trails = s.trails.map {
                                        if (it.name == trail.name) it.copy(songs = it.songs.filterNot { x -> x.id == t.id }) else it
                                    }
                                )
                            }
                            d.info = "Removed from " + trail.name
                        }
                    }
                    Key(Mark.More, "Options") { d.menu(t) }
                })
            }
        }
        if (d.sheet == DialogType.RemoveTrail) {
            Confirm("Remove this set?", "This only removes “" + trail.name + "” from your saved sets.") {
                d.shelf.edit { p -> p.copy(trails = p.trails.filterNot { it.name == trail.name }) }
                open = null
            }
        }
        return
    }
    val tracks = when (tab) {
        0 -> lib.hearts
        3 -> downloads
        else -> lib.recent
    }
    Column(Modifier.fillMaxSize()) {
        Top("Your library") {
            Key(Mark.Share, "Weekly share card") {
                val songs = weekRecap(lib, System.currentTimeMillis())
                if (songs.isEmpty()) d.info = "No history in the last seven days" else shareCard(d, "My week in music", songs.size.toString() + " different songs", songs.take(5).mapIndexed { i, t -> (i + 1).toString() + ". " + t.title.take(34) }.joinToString("\n"))
            }
            Key(Mark.Disc, "Music studio") {
                d.studio = ""
                d.go(Page.Studio)
            }
            Key(Mark.Plus, "Create playlist") {
                if (d.queue.isNotEmpty()) {
                    d.save(d.queue.map { it.track() })
                } else if (tracks.isNotEmpty()) {
                    d.save(tracks)
                } else {
                    d.go(Page.Search)
                }
            }
        }
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 9.dp)) {
            listOf("Liked", "Playlists", "History", "Downloads").forEachIndexed { i, label ->
                Column(Modifier.padding(horizontal = 3.dp).clip(CircleShape).background(if (tab == i) Accent.current else Night).clickable(role = Role.Tab) { d.libraryTab = i }.semantics { selected = tab == i }.height(48.dp).width(IntrinsicSize.Max), verticalArrangement = Arrangement.Center) {
                    Text(ui(label), Modifier.padding(horizontal = 14.dp, vertical = 10.dp), color = if (tab == i) Ink else Paper, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                }
            }
        }
        key(tab) {
            LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = overlaySpace(d))) {
                if (tab == 1) {
                    if (lib.trails.isEmpty()) {
                        item {
                            Blank(Mark.Save, "Your own listening sets", "Save a mix, your queue or songs from their menus.", "Explore mixes") { d.go(Page.Orbit) }
                        }
                    }
                    items(lib.trails, key = { it.name }) { set ->
                        Row(
                            Modifier.padding(horizontal = 16.dp, vertical = 6.dp).fillMaxWidth().clip(Cut).background(Night).rim(Cut)
                                .clickable { open = set.name }.padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Art(set.songs.first(), Modifier.size(78.dp))
                            Column(Modifier.weight(1f).padding(horizontal = 16.dp)) {
                                Title(set.name, 19)
                                Small(set.songs.size.toString() + " tracks")
                            }
                            Glyph(Mark.Forward, Muted)
                        }
                    }
                } else if (tab == 3 && tracks.isEmpty()) {
                    item { Blank(Mark.Download, "No downloads yet", "Use Download from any song menu.", "Find music") { d.go(Page.Search) } }
                } else if (tracks.isEmpty()) {
                    item {
                        Blank(
                            if (tab == 0) Mark.Heart else Mark.Clock,
                            if (tab == 0) "No likes yet" else "No listens yet",
                            if (tab == 0) {
                                "Touch the heart in the player to save a song."
                            } else if (lib.learn) {
                                "Your recent listens will appear here."
                            } else {
                                "Listening history is paused."
                            },
                            if (tab == 2 && !lib.learn) "Settings" else "Find music"
                        ) { d.go(if (tab == 2 && !lib.learn) Page.Settings else Page.Search) }
                    }
                } else {
                    item { Subhead(if (tab == 2) "Recently played" else "Recently added", "Play all") { d.play(tracks.firstOrNull(d::ready) ?: tracks.first(), tracks) } }
                    items(tracks, key = { it.id }) { SongRow(it, onClick = { d.play(it, tracks) }) }
                }
            }
        }
    }
}

@Composable fun Option(title: String, detail: String, icon: Mark, value: Boolean, change: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 15.dp, vertical = 3.dp).clip(RoundedCornerShape(21.dp)).background(Night)
            .clickable(role = Role.Switch) { change(!value) }.semantics { stateDescription = if (value) "On" else "Off" }
            .padding(horizontal = 13.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Glyph(icon, Accent.current)
        Column(Modifier.weight(1f).padding(horizontal = 13.dp)) {
            Text(ui(title), fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
            if (detail.isNotBlank()) Text(detail, color = Muted, fontSize = 13.sp, lineHeight = 18.sp)
        }
        val stretch by animateFloatAsState(if (value) 1f else .93f, if (Simple.current) snap() else spring(.57f, 600f), label = "toggle")
        Switch(checked = value, onCheckedChange = null, modifier = Modifier.scale(stretch))
    }
}

@Composable fun Line(title: String, mark: Mark, detail: String = "", active: Boolean = false, click: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 2.dp).clip(ShapeCard).clickable(onClick = click)
            .heightIn(min = 48.dp).padding(horizontal = 15.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Glyph(mark, if (active) Accent.current else Muted)
        Text(ui(title), Modifier.weight(1f).padding(horizontal = 14.dp), fontSize = 16.sp, color = if (active) Accent.current else Paper)
        if (detail.isNotEmpty()) Small(detail)
        Glyph(if (active) Mark.Check else Mark.Forward, Muted, 19.dp)
    }
}

@Composable fun Confirm(title: String, body: String, confirm: () -> Unit) {
    val d = LocalDesk.current
    ModalBottomSheet(onDismissRequest = { d.sheet = null }, containerColor = Night) {
        Subhead(title)
        Hint(body)
        Row(Modifier.fillMaxWidth().padding(16.dp), horizontalArrangement = Arrangement.End) {
            TextButton(onClick = { d.sheet = null }) { Text("Cancel") }
            Button(onClick = {
                confirm()
                d.sheet = null
            }) { Text("Confirm") }
        }
    }
}

@Composable fun Dialogs() {
    val d = LocalDesk.current
    val shelf = LocalShelf.current
    val sleep by d.app.sleepEnd.collectAsStateWithLifecycle()
    val sheet = d.sheet ?: return
    fun close() {
        d.sheet = null
    }
    when (sheet) {
        DialogType.RemoveTrail -> return

        DialogType.Clear -> Confirm("Clear history?", "This removes listens, skips and searches. Liked songs and saved sets stay.") {
            d.shelf.edit { it.copy(events = emptyList(), searches = emptyList(), stamps = emptyList()) }
            d.search("")
        }

        DialogType.ClearQueue -> Confirm("Clear upcoming songs?", "The current song will continue. Keep playing will turn off.") {
            d.shelf.edit { it.copy(smart = false) }
            d.player?.let { if (it.currentMediaItemIndex + 1 < it.mediaItemCount) it.removeMediaItems(it.currentMediaItemIndex + 1, it.mediaItemCount) }
        }

        DialogType.Licenses -> {
            val license by produceState("") { value = withContext(Dispatchers.IO) { listOf("Lucide-LICENSE.txt", "GPL-3.0.txt").joinToString("\n\n") { name -> d.app.assets.open(name).bufferedReader().use { it.readText() } } } }
            ModalBottomSheet(onDismissRequest = ::close, containerColor = Night) {
                Subhead("GNU GPL v3")
                Line("Export bundled source", Mark.Code, click = exporter(d, true))
                Text("Meld · Francesco Grazioso\nMetrolist · Mo Agamy & contributors\nInnerTubeX · MetrolistGroup and contributors\nGPL-3.0\n\nSMIX is a modified version of Meld.\nModified 1 January 2027\nCopyright (C) 2026 Abdul Samad" + "\n\n" + license, Modifier.padding(horizontal = 20.dp).weight(1f, false).verticalScroll(rememberScrollState()))
                TextButton(onClick = ::close) { Text("Close") }
            }
        }

        else -> ModalBottomSheet(onDismissRequest = ::close, containerColor = Night) {
            Column(Modifier.fillMaxWidth().heightIn(max = 570.dp).verticalScroll(rememberScrollState()).imePadding().padding(bottom = 22.dp)) {
                when (sheet) {
                    DialogType.Speed -> {
                        Subhead("Playback speed")
                        listOf(.75f, 1f, 1.15f, 1.25f, 1.5f, 1.75f, 2f).forEach { n ->
                            Line(n.toString() + "×", Mark.Wave, active = d.speed == n) {
                                d.player?.setPlaybackSpeed(n)
                                close()
                            }
                        }
                    }

                    DialogType.Timer -> {
                        Subhead("Sleep timer")
                        if (sleep > 0) {
                            Line("Stop timer", Mark.Cross, clock(sleep - SystemClock.elapsedRealtime())) {
                                d.app.sleepEnd.value = 0
                                close()
                            }
                        }
                        listOf(10, 20, 30, 45, 60, 90).forEach { n ->
                            Line("$n minutes", Mark.Moon) {
                                d.app.sleepEnd.value = SystemClock.elapsedRealtime() + 60000L * n
                                close()
                                d.info = "Timer set for $n minutes"
                            }
                        }
                    }

                    DialogType.TrackActions -> d.chosen?.let { t ->
                        val liked = shelf.hearts.any { it.id == t.id }
                        if (d.room.code.isNotEmpty()) {
                            Line("Add to shared queue", Mark.People) {
                                d.room.suggest(t)
                                close()
                            }
                        }
                        Subhead(t.title)
                        Line(if (liked) "Remove like" else "Like", Mark.Heart, active = liked) {
                            d.shelf.heart(t)
                            close()
                        }
                        if (d.now?.id != t.id) {
                            Line(if (d.now == null) "Play" else "Play next", Mark.After) {
                                d.add(t, true)
                                close()
                            }
                            if (d.now != null) {
                                Line("Add to queue", Mark.Queue) {
                                    d.add(t, false)
                                    close()
                                }
                            }
                        }
                        val busy by d.app.vault.busy.collectAsStateWithLifecycle()
                        val saved by d.app.vault.songs.collectAsStateWithLifecycle()
                        when {
                            saved.any { it.id == t.id } -> Line("Remove download", Mark.Trash) {
                                close()
                                d.choose("Remove offline copy?", listOf("Keep", "Remove"), "Keep") { if (it == "Remove") d.app.vault.remove(t) }
                            }

                            t.id in busy -> Line("Cancel download", Mark.Cross) {
                                d.app.vault.cancel(t.id)
                                close()
                            }

                            else -> Line("Download", Mark.Download) {
                                d.app.vault.download(t)
                                d.info = "Download requested"
                                close()
                            }
                        }
                        if (d.now?.id == t.id) {
                            Line("Device", Mark.Devices) {
                                close()
                                d.go(Page.Devices)
                            }
                            Line("Playback speed", Mark.Wave) { d.sheet = DialogType.Speed }
                            Line("Sleep timer", Mark.Moon) { d.sheet = DialogType.Timer }
                        }
                        Line("Start a mix", Mark.Orbit) {
                            close()
                            d.around(t)
                        }
                        Line("Save to playlist", Mark.Save) { d.save(listOf(t)) }
                        Line("Preview", Mark.Headset) {
                            close()
                            d.preview = t
                        }
                        Line("Song alarm", Mark.Bell) {
                            close()
                            d.alarm = t
                        }
                        if (d.now?.id == t.id) {
                            Line(routes[5], Mark.Wave) {
                                close()
                                d.excerpt = t
                            }
                        }
                        Line(routes[4], Mark.Share) {
                            close()
                            d.letter = t
                        }
                        Line("Never play this again", Mark.Cross) {
                            close()
                            d.choose("Hide this song?", listOf("Cancel", "Hide song"), "Cancel") { if (it == "Hide song") hideSong(d, t) }
                        }
                        Line("Share song", Mark.Share) {
                            share(d, t)
                            close()
                        }
                    }

                    DialogType.Save -> {
                        var name by rememberSaveable { mutableStateOf("") }
                        fun commit(label: String) {
                            val chosen = d.saveSongs
                            d.shelf.edit { lib ->
                                val old = lib.trails.firstOrNull { it.name.equals(label, true) }
                                val next = Trail(old?.name ?: label, (old?.songs.orEmpty() + chosen).distinctBy { it.id })
                                lib.copy(trails = listOf(next) + lib.trails.filterNot { it == old })
                            }
                            d.info = "Saved to " + label
                            close()
                        }
                        Subhead("Save to a set")
                        Row(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                            OutlinedTextField(
                                value = name,
                                onValueChange = { name = it.take(45) },
                                singleLine = true,
                                modifier = Modifier.weight(1f),
                                label = { Text("Set name") },
                                shape = RoundedCornerShape(18.dp)
                            )
                            Spacer(Modifier.width(10.dp))
                            Key(Mark.Check, "Save", Ink, Accent.current, enabled = name.isNotBlank()) { commit(name.trim()) }
                        }
                        shelf.trails.forEach { group -> Line(group.name, Mark.Stacks, group.songs.size.toString()) { commit(group.name) } }
                    }
                }
            }
        }
    }
}
