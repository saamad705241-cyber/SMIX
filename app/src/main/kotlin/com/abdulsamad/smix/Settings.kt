/* Copyright (C) 2026 Abdul Samad. SPDX-License-Identifier: GPL-3.0-only */
@file:OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)

package com.abdulsamad.smix

import android.content.Intent
import android.media.audiofx.AudioEffect
import android.os.Build
import android.os.SystemClock
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.lifecycle.viewModelScope
import androidx.media3.common.Player
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.allowHardware
import coil3.toBitmap
import kotlin.math.*
import kotlinx.coroutines.*

fun Track.trusted(): Boolean {
    if (!id.matches(Regex("[A-Za-z0-9_-]{11}")) || title.isBlank() || title.length > 512 || artist.length > 512 || image.length > 2048 || seconds < 0) return false
    if (image.isEmpty()) return true
    val uri = runCatching { java.net.URI(image) }.getOrNull() ?: return false
    return uri.scheme == "https" && listOf("ytimg.com", "googleusercontent.com", "ggpht.com", "youtube.com").any { uri.host?.endsWith("." + it) == true }
}

@Composable fun backupPicker(d: Desk): () -> Unit {
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            d.viewModelScope.launch {
                try {
                    val other = withContext(Dispatchers.IO) {
                        val data = requireNotNull(d.app.contentResolver.openInputStream(uri)).bufferedReader().use { reader ->
                            val s = StringBuilder()
                            val buf = CharArray(8192)
                            while (true) {
                                val n = reader.read(buf)
                                if (n < 0) break
                                require(s.length + n <= 12_000_000)
                                s.append(buf, 0, n)
                            }
                            decode(s.toString())
                        }
                        require(data.hearts.all { it.trusted() } && data.events.all { it.song.trusted() } && data.trails.all { it.name.isNotBlank() && it.songs.isNotEmpty() && it.songs.all { t -> t.trusted() } })
                        data
                    }
                    d.shelf.edit { current ->
                        val merged = (current.trails + other.trails).groupBy { it.name }.map { (name, sets) -> Trail(name, sets.flatMap { it.songs }.distinctBy { it.id }) }
                        current.copy(
                            hearts = (current.hearts + other.hearts).distinctBy { it.id },
                            trails = merged,
                            events = (current.events + other.events).distinct().sortedByDescending { it.at }.take(350),
                            searches = (current.searches + other.searches).distinct().take(24)
                        )
                    }
                    d.info = "Library restored"
                    if (d.welcome) d.setup = 1
                } catch (e: Exception) {
                    ensureActive()
                    d.info = "Choose a valid SMIX library backup"
                }
            }
        }
    }
    return { picker.launch(arrayOf("application/json", "text/plain", "application/octet-stream")) }
}

@Composable fun exporter(d: Desk, source: Boolean): () -> Unit {
    val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(if (source) "application/zip" else "application/json")) { uri ->
        if (uri != null) {
            d.viewModelScope.launch {
                try {
                    withContext(Dispatchers.IO) {
                        requireNotNull(d.app.contentResolver.openOutputStream(uri, "wt")).use { out ->
                            if (source) d.app.assets.open("SMIX-Source.zip").use { it.copyTo(out) } else out.write(d.shelf.data.value.encode().toByteArray())
                        }
                    }
                    d.info = if (source) "Source code saved" else "Library backup saved"
                } catch (e: Exception) {
                    ensureActive()
                    d.info = "Couldn’t save the file"
                }
            }
        }
    }
    return { save.launch(if (source) "SMIX-2.3-Source.zip" else "SMIX-library.json") }
}

@Composable private fun Directory(d: Desk) {
    var q by rememberSaveable { mutableStateOf("") }
    OutlinedTextField(q, { q = it }, Modifier.fillMaxWidth().padding(horizontal = 18.dp).background(Night, Album), singleLine = true, shape = Album, placeholder = { Text(ui("Search settings")) }, leadingIcon = { Glyph(Mark.Find) })
    var count = 0

    @Composable fun block(name: String, vararg entries: Triple<String, Mark, Page>) {
        val found = entries.filter { ui(it.first).contains(q.trim(), true) || ui(name).contains(q.trim(), true) || it.first.contains(q.trim(), true) }
        count += found.size
        if (found.isNotEmpty()) Group(name)
        if (found.isNotEmpty()) {
            SectionCard {
                found.forEachIndexed { i, (title, m, page) ->
                    Appear(i) { Line(title, m) { d.go(page) } }
                    if (i < found.lastIndex) HorizontalDivider(Modifier.padding(start = 68.dp, end = 18.dp), color = Hair)
                }
            }
        }
    }
    block("Your music", Triple("Appearance", Mark.Disc, Page.Appearance), Triple("Player & queue", Mark.Queue, Page.Playback), Triple("Equalizer", Mark.Wave, Page.Equalizer), Triple("Lyrics", Mark.Note, Page.LyricsOptions), Triple("Music taste", Mark.Heart, Page.PreferencesMusic), Triple("Content & language", Mark.Globe, Page.Content))
    block("Connections", Triple("Accounts & integrations", Mark.People, Page.Accounts), Triple("Devices & Android Auto", Mark.Devices, Page.Devices))
    block("Manage", Triple("Storage & downloads", Mark.Download, Page.Storage), Triple("Backup & restore", Mark.Reset, Page.Access), Triple("Privacy", Mark.Shield, Page.Privacy), Triple("Advanced", Mark.Wave, Page.Advanced), Triple("About SMIX", Mark.Info, Page.About))
    if (count == 0) Hint("No matching settings")
}

@Composable fun SettingsPage(page: Page) {
    val d = LocalDesk.current
    val lib = LocalShelf.current
    val p = d.opts
    val title = when (page) {
        Page.About -> "About SMIX"
        Page.Playback -> "Player & queue"
        Page.Access -> "Backup & restore"
        Page.Accounts -> "Accounts & integrations"
        Page.Devices -> "Devices & Android Auto"
        Page.Content -> "Content & language"
        Page.LyricsOptions -> "Lyrics"
        Page.PreferencesMusic -> "Music taste"
        Page.Release -> "Release notes"
        Page.Storage -> "Storage & downloads"
        Page.Text -> "Font & text size"
        else -> page.name
    }
    var policy by remember { mutableStateOf("") }
    if (policy.isNotEmpty()) Policy(policy) { policy = "" }
    Column(Modifier.fillMaxSize()) {
        Top(title, back = true)
        Column(Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState()).padding(bottom = 34.dp)) {
            when (page) {
                Page.Settings -> Directory(d)

                Page.Appearance -> {
                    d.now?.let { Mini(it, true) }
                    val match = p.on("match", true)
                    Pref("Match album colors", Mark.Disc, "match", true, if (match) "Album art sets the colors. Turn this off to choose a theme." else "Choose a theme below.")
                    Row(Modifier.fillMaxWidth().padding(16.dp).alpha(if (match) .47f else 1f), horizontalArrangement = Arrangement.SpaceEvenly) {
                        tints.forEachIndexed { i, c ->
                            val current = p.get("tint", "0") == i.toString()
                            Box(
                                Modifier.size(52.dp).clip(CircleShape).background(c).clickable(enabled = !match, role = Role.RadioButton) { p.set("tint", i) }.semantics {
                                    selected = current && !match
                                    contentDescription = listOf("Lilac", "Rose", "Sage", "Sky")[i]
                                },
                                contentAlignment = Alignment.Center
                            ) { if (current && !match) Glyph(Mark.Check, Ink) }
                        }
                    }
                    SectionCard {
                        Line("Player style", Mark.Picture, p.get("style", "Album")) { d.choose("Player style", listOf("Album", "Minimal"), p.get("style", "Album")) { p.set("style", it) } }
                        Line("Mini player", Mark.Devices, p.get("mini", "Standard")) { d.choose("Mini player", listOf("Standard", "Compact"), p.get("mini", "Standard")) { p.set("mini", it) } }
                        Line("Font & text size", Mark.Lyrics) { d.external(Intent(android.provider.Settings.ACTION_DISPLAY_SETTINGS)) }
                        Option("Reduce motion", "", Mark.Wave, lib.calm) { on -> d.shelf.edit { it.copy(calm = on) } }
                    }
                }

                Page.Playback -> {
                    d.now?.let { Mini(it, true) }
                    Group("Playback")
                    SectionCard {
                        AudioQuality(d)
                        if (Build.VERSION.SDK_INT >= 26) Pref("Picture-in-picture", Mark.Expand, "pip", true)
                        Line("Sleep timer", Mark.Moon) { d.sheet = DialogType.Timer }
                        Line("Playback speed", Mark.Clock, d.speed.toString() + "×") { d.sheet = DialogType.Speed }
                    }
                    Group("Headphone controls")
                    SectionCard {
                        Headphones()
                    }
                    Group("Queue")
                    SectionCard {
                        Autoplay(d)
                        val reduced = Simple.current
                        androidx.compose.animation.AnimatedVisibility(visible = lib.smart, enter = if (reduced) EnterTransition.None else expandVertically(tween(200)) + fadeIn(tween(170)), exit = if (reduced) ExitTransition.None else shrinkVertically(tween(180)) + fadeOut(tween(150))) { Pref("Avoid repeats", Mark.Repeat, "avoid", true) }
                    }
                    Group("Controls")
                    SectionCard {
                        Pref("Swipe to change track", Mark.After, "swipe", true)
                        Pref("Light haptics", Mark.Wave, "haptic", true)
                    }
                }

                Page.Accounts -> {
                    LinkRows(d)
                    Hint("Imports are saved as playlists. Authorization lasts for this session.")
                }

                Page.Devices -> SectionCard {
                    Line("Cast to speakers", Mark.Devices) { devices(d) }
                    Line("Bluetooth audio", Mark.Headset) { d.external(Intent(android.provider.Settings.ACTION_BLUETOOTH_SETTINGS)) }
                    Line("Android Auto settings", Mark.Devices) { d.external(Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, android.net.Uri.parse("package:com.google.android.projection.gearhead"))) }
                }

                Page.Content -> SectionCard { Languages(d, lyrics = false) }

                Page.LyricsOptions -> SectionCard { Languages(d, content = false) }

                Page.PreferencesMusic -> TasteEditor(d)

                Page.Equalizer -> SectionCard {
                    Hint("Use your device’s equalizer for this audio session.")
                    Line("Open audio effects", Mark.Wave) {
                        d.external(Intent(AudioEffect.ACTION_DISPLAY_AUDIO_EFFECT_CONTROL_PANEL).putExtra(AudioEffect.EXTRA_PACKAGE_NAME, d.app.packageName).putExtra(AudioEffect.EXTRA_AUDIO_SESSION, d.app.sessionId).putExtra(AudioEffect.EXTRA_CONTENT_TYPE, AudioEffect.CONTENT_TYPE_MUSIC))
                    }
                }

                Page.Privacy -> SectionCard {
                    Option("Personalized suggestions", "Use listening history, likes, skips and searches on this device.", Mark.Heart, lib.learn) { v -> d.shelf.edit { it.copy(learn = v) } }
                    Line("Clear history", Mark.Trash) { d.sheet = DialogType.Clear }
                    Line("Privacy Policy", Mark.Shield) { policy = "Privacy Policy" }
                    Line("Terms of use", Mark.Info) { policy = "Terms of use" }
                }

                Page.Storage -> SectionCard {
                    val files by d.app.vault.songs.collectAsStateWithLifecycle()
                    Hint(files.size.toString() + " downloaded songs · " + (files.sumOf { d.app.vault.file(it.id).length() } / 1048576) + " MB")
                    Line("View downloads", Mark.Download) { d.downloadPage() }
                    Pref("Download notifications", Mark.Bell, "downloadNotice", true)
                    Line("App storage", Mark.Stacks) { d.external(Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, android.net.Uri.parse("package:" + d.app.packageName))) }
                }

                Page.Access -> SectionCard {
                    Hint("Back up likes, playlists, listening history and searches. Restoring merges them with your library. Account tokens and audio files are excluded.")
                    Line("Export library", Mark.Save, click = exporter(d, false))
                    Line("Restore backup", Mark.Reset, click = backupPicker(d))
                }

                Page.Advanced -> SectionCard {
                    Line("Orbit", Mark.Orbit) { d.go(Page.Orbit) }
                    Line("Supported links", Mark.Arrow) { supported(d) }
                    Pref("Room invites", Mark.People, "inviteNotice")
                    Line("Android notifications", Mark.Bell) { d.external(Intent("android.settings.APP_NOTIFICATION_SETTINGS").putExtra("android.provider.extra.APP_PACKAGE", d.app.packageName)) }
                }

                Page.About -> {
                    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                        Logo(100.dp)
                        Title("SMIX", 42)
                        Small("Version 2.3")
                    }
                    Row(Modifier.fillMaxWidth().padding(22.dp, 16.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Small("Developer", Accent.current)
                            Title("Abdul Samad", 21)
                        }
                        Key(Mark.Instagram, "Instagram", Accent.current) { instagram(d) }
                    }
                    HorizontalDivider(color = Hair)
                    UpdatePanel(d)
                    HorizontalDivider(color = Hair)
                    Line("Privacy Policy", Mark.Shield) { policy = "Privacy Policy" }
                    Line("Open source licenses", Mark.Stacks) { d.sheet = DialogType.Licenses }
                    Line("Release notes", Mark.Lyrics) { d.go(Page.Release) }
                }

                Page.Release -> {
                    Group("SMIX 2.3")
                    Hint("Verified video previews, a new player tray, guided music taste, artist photos and live suggestions.")
                }

                else -> Unit
            }
        }
    }
}

@Composable fun Autoplay(d: Desk) {
    val lib = LocalShelf.current
    Option("Autoplay", "", Mark.Play, lib.smart) { v -> d.shelf.edit { it.copy(smart = v) } }
}

@Composable fun SectionCard(content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp).clip(Cut).background(Night.copy(.83f)).padding(vertical = 6.dp), content = content)
}


@Composable private fun UpdatePanel(d: Desk) {
    val updater = d.updater
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp)) {
        Title("App updates", 20)
        Spacer(Modifier.height(6.dp))
        Text(updater.status, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
        if (updater.latestVersion != null) {
            Spacer(Modifier.height(6.dp))
            Text("Latest version: ${updater.latestVersion}", color = MaterialTheme.colorScheme.onSurface, style = MaterialTheme.typography.labelLarge)
        }
        if (updater.downloading) {
            Spacer(Modifier.height(10.dp))
            LinearProgressIndicator(progress = { updater.progress / 100f }, modifier = Modifier.fillMaxWidth())
            Text("${updater.progress}% downloaded", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelSmall)
        }
        if (updater.downloaded) {
            Spacer(Modifier.height(8.dp))
            Button(onClick = { updater.install() }, modifier = Modifier.fillMaxWidth()) {
                Text("Install update")
            }
        }
        Spacer(Modifier.height(6.dp))
        OutlinedButton(
            onClick = { updater.check(d.viewModelScope, force = true, autoDownload = true) },
            enabled = !updater.checking && !updater.downloading,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(if (updater.checking) "Checking…" else "Check for updates")
        }
        if (updater.changelog.isNotBlank()) {
            Spacer(Modifier.height(8.dp))
            Text("What's new", color = MaterialTheme.colorScheme.onSurface, style = MaterialTheme.typography.titleSmall)
            Text(updater.changelog, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
        }
    }
}
