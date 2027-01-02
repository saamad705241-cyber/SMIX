/* Copyright (C) 2026 Abdul Samad. SPDX-License-Identifier: GPL-3.0-only */
@file:OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)

package com.abdulsamad.smix

import android.content.Intent
import android.net.Uri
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
import androidx.compose.foundation.interaction.collectIsPressedAsState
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

@Composable fun Logo(size: Dp = 54.dp) {
    Image(painterResource(R.drawable.brand), "SMIX", Modifier.size(size))
}

@Composable fun MainButton(label: String, enabled: Boolean = true, secondary: Boolean = false, click: () -> Unit) {
    val a = Accent.current
    Button(onClick = click, enabled = enabled, shape = RoundedCornerShape(17.dp), modifier = Modifier.fillMaxWidth().height(57.dp), border = if (secondary) BorderStroke(1.dp, a) else null, colors = ButtonDefaults.buttonColors(containerColor = if (secondary) Color.Transparent else a, contentColor = if (secondary) Paper else Ink, disabledContainerColor = LocalPalette.current.disabled, disabledContentColor = Paper)) {
        Text(ui(label), fontSize = 18.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable fun Setup(d: Desk) {
    val p = d.opts
    val step = d.setup
    val simple = Simple.current
    val notifications = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        if (!ok) {
            p.set("downloadNotice", false)
            p.set("inviteNotice", false)
        }
        d.setup = 3
    }
    val restore = backupPicker(d)
    val names = listOf("Welcome to SMIX", "Your privacy", "Notifications", "Language & lyrics", "Playback", "Link your music", "Languages", "Genres", "Artists", "You’re all set")
    val icons = listOf(Mark.Note, Mark.Shield, Mark.Bell, Mark.Globe, Mark.Headset, Mark.Note, Mark.Globe, Mark.Note, Mark.Heart, Mark.Check)
    var policy by remember { mutableStateOf("") }
    BackHandler(step > 0) { if (d.upgrade && step == 6) d.setupDone() else d.setup-- }
    if (policy.isNotBlank()) Policy(policy) { policy = "" }
    BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        val compact = maxHeight < 690.dp
        val head = (maxHeight * .285f).coerceIn(if (compact) 76.dp else 153.dp, 222.dp)
        val width = if (maxWidth > 600.dp) 540.dp else maxWidth
        AnimatedContent(step, transitionSpec = {
            val side = if (targetState > initialState) 1 else -1
            if (simple) {
                fadeIn(snap()) togetherWith fadeOut(snap())
            } else {
                (slideInHorizontally(tween(310)) { side * it / 4 } + fadeIn(tween(230, 65))) togetherWith (slideOutHorizontally(tween(260)) { -side * it / 5 } + fadeOut(tween(160)))
            }
        }, label = "setup") { i ->
            if (i == 0) {
                Column(Modifier.width(width).fillMaxHeight()) {
                    Box(Modifier.fillMaxWidth().weight(1f)) {
                        Image(painterResource(R.drawable.headline), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                        Box(Modifier.matchParentSize().background(Brush.verticalGradient(listOf(Color.Transparent, Color.Transparent, Ink))))
                        Row(Modifier.align(Alignment.BottomStart).padding(start = 14.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                            Logo(70.dp)
                            Text("SMIX", fontSize = 42.sp, fontWeight = FontWeight.Black, letterSpacing = 1.sp)
                        }
                    }
                    Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Title("Welcome to SMIX", if (width < 370.dp) 32 else 36)
                        Text("Your music, in your own rhythm.", color = Muted, fontSize = 16.sp, modifier = Modifier.padding(top = 6.dp, bottom = if (compact) 16.dp else 44.dp))
                        MainButton("Get started") { d.setup = 1 }
                        TextButton(onClick = { restore() }) { Text("Restore backup", color = Paper) }
                    }
                }
            } else {
                Column(Modifier.width(width).fillMaxHeight()) {
                    Column(Modifier.height(head)) {
                        Row(Modifier.fillMaxWidth().padding(end = 36.dp), verticalAlignment = Alignment.CenterVertically) {
                            Key(Mark.Back, "Back") { if (d.upgrade && step == 6) d.setupDone() else d.setup = (i - 1).coerceAtLeast(0) }
                            repeat(9) { n ->
                                val progress = remember { Animatable(if (n < i - 1) 1f else 0f) }
                                LaunchedEffect(i) { progress.animateTo(if (n < i) 1f else 0f, if (simple) snap() else tween(260)) }
                                Box(Modifier.weight(1f).padding(horizontal = 3.dp).height(6.dp).background(Glass, CircleShape)) {
                                    Box(Modifier.fillMaxWidth(progress.value).fillMaxHeight().background(Accent.current, CircleShape))
                                }
                            }
                        }
                        Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                            val a = Accent.current
                            val reveal = remember { Animatable(0f) }
                            LaunchedEffect(i) { reveal.animateTo(1f, if (simple) snap() else tween(340)) }
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                if (i != 9) Glyph(Mark.Wave, a, 42.dp)
                                Canvas(Modifier.padding(horizontal = 10.dp).size(if (compact) 58.dp else 98.dp)) {
                                    val u = size.minDimension / 24f
                                    scale(u, u, Offset.Zero) {
                                        val f = reveal.value
                                        val part = Path()
                                        val m = PathMeasure().apply { setPath(icons[i].shape, false) }
                                        m.getSegment(0f, m.length * f, part, true)
                                        drawPath(if (f >= .999f) icons[i].shape else part, a, style = Stroke(1.22f, cap = StrokeCap.Round, join = StrokeJoin.Round))
                                        if (i == 9) {
                                            drawCircle(a, 11f, Offset(12f, 12f), style = Stroke(1f))
                                            drawCircle(a, .6f * f, Offset(25f, 2f))
                                            drawCircle(a, .7f * f, Offset(0f, 21f))
                                        }
                                    }
                                }
                                if (i != 9) Glyph(Mark.Wave, a, 42.dp)
                            }
                        }
                    }
                    Title(
                        ui(names[i]),
                        if (width < 350.dp) {
                            26
                        } else if (i == 3 || i == 5) {
                            30
                        } else {
                            34
                        },
                        Modifier.padding(horizontal = 20.dp, vertical = 9.dp)
                    )
                    Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(vertical = 6.dp)) {
                        when (i) {
                            1 -> {
                                Text("Likes and listening history stay on this device.", Modifier.padding(horizontal = 20.dp, vertical = 10.dp), color = Muted, fontSize = 17.sp)
                                listOf("Privacy Policy", "Terms of use").forEach { label ->
                                    Row(Modifier.fillMaxWidth().clickable { policy = label }.heightIn(min = 53.dp).padding(horizontal = 20.dp), verticalAlignment = Alignment.CenterVertically) {
                                        Text(ui(label), Modifier.weight(1f), fontWeight = FontWeight.SemiBold)
                                        Glyph(Mark.Arrow)
                                    }
                                }
                                Row(Modifier.padding(16.dp).fillMaxWidth().clip(Album).background(Night).clickable(role = Role.Checkbox) { d.accepted = !d.accepted }.semantics { stateDescription = if (d.accepted) "Checked" else "Unchecked" }.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Checkbox(d.accepted, null)
                                    Text("I agree to the Privacy Policy and Terms of use.", Modifier.padding(start = 14.dp), fontSize = 15.sp)
                                }
                            }

                            2 -> {
                                Pref("Download notifications", Mark.Download, "downloadNotice", true)
                                Pref("Room invites", Mark.People, "inviteNotice")
                                Hint("Android will ask for permission if needed.")
                            }

                            3 -> Languages(d)

                            4 -> {
                                AudioQuality(d)
                                Line("Cast to speakers", Mark.Devices) { devices(d) }
                                Group("Headphones")
                                Headphones()
                                Line("Supported links", Mark.Arrow) { supported(d) }
                            }

                            5 -> {
                                Hint("Bring your library into SMIX.")
                                LinkRows(d)
                                Hint("Sign in directly with your provider.")
                            }

                            6, 7, 8 -> TasteEditor(d, i - 6)

                            9 -> {
                                val linked = d.links.names()
                                listOf(Triple(Mark.Globe, "App language", p.get("language", "English")), Triple(Mark.Globe, "Music region", p.get("region", "India")), Triple(Mark.Wave, "Audio quality", if (LocalShelf.current.economy) "Low" else "Auto"), Triple(Mark.People, "Linked accounts", linked.ifBlank { "Guest" })).forEach { (icon, label, value) ->
                                    Row(Modifier.padding(horizontal = 16.dp, vertical = 3.dp).fillMaxWidth().background(Night, Album).heightIn(min = 56.dp).padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                                        Glyph(icon)
                                        Text(ui(label), Modifier.weight(1f).padding(start = 10.dp))
                                        Text(value, Modifier.widthIn(max = 132.dp), color = Muted, fontSize = 14.sp)
                                    }
                                }
                            }
                        }
                    }
                    Column(Modifier.padding(horizontal = 18.dp).fillMaxWidth().height(108.dp)) {
                        val guest = i == 5 && d.links.names().isEmpty()
                        MainButton(
                            when {
                                guest -> "Continue as guest"
                                i == 1 -> "Agree & continue"
                                i == 9 || (d.upgrade && i == 8) -> "Open SMIX"
                                else -> "Continue"
                            },
                            i != 1 || d.accepted,
                            guest
                        ) {
                            if (i == 2 && Build.VERSION.SDK_INT >= 33 && (p.on("downloadNotice", true) || p.on("inviteNotice"))) {
                                notifications.launch(android.Manifest.permission.POST_NOTIFICATIONS)
                            } else if (i == 9 || (d.upgrade && i == 8)) {
                                d.setupDone()
                            } else {
                                d.setup = i + 1
                            }
                        }
                        if (i in 6..8) TextButton(onClick = { if (d.upgrade && i == 8) d.setupDone() else d.setup = i + 1 }, modifier = Modifier.align(Alignment.CenterHorizontally)) { Text("Skip", color = Paper) }
                        if (i == 2) {
                            TextButton(onClick = {
                                p.set("downloadNotice", false)
                                p.set("inviteNotice", false)
                                d.setup = 3
                            }, modifier = Modifier.align(Alignment.CenterHorizontally)) { Text("Not now", color = Paper) }
                        }
                    }
                }
            }
        }
    }
}

@Composable fun Group(name: String) = Text(ui(name), Modifier.padding(start = 20.dp, top = 16.dp, bottom = 6.dp), fontWeight = FontWeight.Bold, fontSize = 17.sp, color = Accent.current)

@Composable fun Hint(value: String) = Text(ui(value), Modifier.padding(horizontal = 20.dp, vertical = 10.dp), color = Muted, fontSize = 15.sp, lineHeight = 21.sp)

@Composable fun Pref(label: String, mark: Mark, key: String, initial: Boolean = false, detail: String = "") {
    val p = LocalDesk.current.opts
    Option(label, detail, mark, p.on(key, initial)) { p.set(key, it) }
}

@Composable fun Headphones() {
    Pref("Pause on disconnect", Mark.Headset, "pause", true)
    Pref("Resume on connect", Mark.Play, "resume")
}

@Composable fun AudioQuality(d: Desk) {
    val lib = LocalShelf.current
    val quality = if (lib.economy) "Low" else "Auto"
    Line("Audio quality", Mark.Wave, quality) { d.choose("Audio quality", listOf("Auto", "Low"), quality) { v -> d.shelf.edit { it.copy(economy = v == "Low") } } }
}

@Composable fun Languages(d: Desk, content: Boolean = true, lyrics: Boolean = true) {
    val p = d.opts
    fun select(key: String, name: String, opts: List<String>) {
        d.choose(name, opts, p.get(key, opts.first())) {
            p.set(key, it)
            if (!d.welcome) d.refresh()
        }
    }
    if (content) {
        Line("App language", Mark.Globe, p.get("language", "English")) { select("language", "App language", listOf("English", "हिन्दी")) }
        Line("Music region", Mark.Globe, p.get("region", "India")) { select("region", "Music region", regions.keys.toList()) }
    }
    if (!lyrics) return
    Line("Lyrics language", Mark.Note, p.get("lyrics", "Original")) { select("lyrics", "Lyrics language", listOf("Original", "English", "हिन्दी")) }
    Spacer(Modifier.height(10.dp))
    Pref("Show translation", Mark.Lyrics, "translate", false, if (p.on("translate")) "Translate a line with an installed text app." else "")
    Spacer(Modifier.height(6.dp))
    if (Build.VERSION.SDK_INT >= 29) Pref("Romanized lyrics", Mark.Note, "roman") else Hint("Romanized lyrics require Android 10 or newer.")
}
val regions = mapOf("India" to "IN", "United States" to "US", "United Kingdom" to "GB", "Pakistan" to "PK", "Bangladesh" to "BD", "Indonesia" to "ID", "Japan" to "JP", "Brazil" to "BR", "Germany" to "DE")
fun Desk.external(intent: Intent) {
    try {
        app.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    } catch (_: Exception) {
        info = "No compatible app was found"
    }
}
fun supported(d: Desk) = d.external(Intent(if (Build.VERSION.SDK_INT >= 31) "android.settings.APP_OPEN_BY_DEFAULT_SETTINGS" else android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + d.app.packageName)))
fun devices(d: Desk) = d.external(Intent(android.provider.Settings.ACTION_CAST_SETTINGS))

@Composable fun Policy(name: String, dismiss: () -> Unit) {
    ModalBottomSheet(onDismissRequest = dismiss, containerColor = Night) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(bottom = 28.dp)) {
            Subhead(name)
            if (name.startsWith("Privacy")) {
                Hint("Your likes, playlists, downloads, recent searches and listening decisions stay in private app storage. You can pause learning or clear your history in Settings.")
                Hint("Search, covers and streaming contact the music provider. Account linking lets the selected provider share your requested library items. SMIX does not collect passwords or send crash reports.")
                Hint("SMIX contacts GitHub for public release information at most once a day on startup, or when you check manually. APK downloads start only if you tap Update.")
                Hint("Listening rooms share track metadata, playback state and your room alias with participants on the local network. Only share a room code with people you trust.")
            } else {
                Hint("Use music and offline copies only when you have permission. Your music provider’s terms apply. SMIX is independent, supplied without warranty and licensed under GPL-3.0. See About SMIX for the license and source.")
            }
            TextButton(onClick = dismiss, modifier = Modifier.padding(horizontal = 12.dp)) { Text("Close") }
        }
    }
}

fun Options.choices() = get("taste").split("|").filter { it.isNotBlank() }.toSet()

@Composable fun ArtistPhoto(a: com.metrolist.innertubex.pages.ArtistItem, size: Int) {
    Art(Track(a.id, a.title, "", a.thumbnail.orEmpty()), Modifier.size(size.dp), CircleShape, 240)
}

@Composable fun TasteEditor(d: Desk, fixed: Int? = null) {
    var current by rememberSaveable { mutableIntStateOf(0) }
    val stage = fixed ?: current
    if (fixed == null) {
        Row(Modifier.fillMaxWidth().padding(10.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
            listOf("Languages", "Genres", "Artists").forEachIndexed { n, label ->
                TextButton(onClick = { current = n }) { Text(label, color = if (n == stage) Accent.current else Muted) }
            }
        }
    }

    val selected = d.opts.choices()
    val simple = Simple.current
    var artist by rememberSaveable { mutableStateOf("") }
    fun update(s: String) {
        d.opts.set("taste", (if (s in selected) selected - s else selected + s).joinToString("|"))
    }
    val entries = if (stage == 0) languages else genres
    val fav = selected.filter { it !in languages + genres + moods }
    val count = if (stage == 2) fav.size else entries.count { it in selected }
    Group("$count selected")
    if (stage != 2) {
        FlowRow(Modifier.fillMaxWidth().padding(horizontal = 15.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            entries.forEach { entry ->
                val checked = entry in selected
                val press = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
                val down by press.collectIsPressedAsState()
                val scale by animateFloatAsState(if (down) .92f else 1f, if (simple) snap() else spring(.76f, 620f))
                val fill by animateColorAsState(if (checked) Accent.current else Glass, if (simple) snap() else tween(170))
                Row(Modifier.heightIn(min = 48.dp).scale(scale).padding(vertical = 3.dp).clip(CircleShape).background(fill).clickable(press, null) { update(entry) }.semantics { this.selected = checked }.padding(horizontal = 13.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    androidx.compose.animation.AnimatedVisibility(checked, enter = if (simple) EnterTransition.None else expandHorizontally(tween(180)) + scaleIn(tween(180)), exit = if (simple) ExitTransition.None else shrinkHorizontally(tween(160))) { Glyph(Mark.Check, Ink, 17.dp) }
                    Text(entry, color = if (checked) Ink else Paper, fontSize = 14.sp)
                }
            }
        }
    } else {
        OutlinedTextField(artist, { artist = it.take(64) }, Modifier.padding(horizontal = 16.dp, vertical = 8.dp).fillMaxWidth(), singleLine = true, label = { Text("Search artists") }, leadingIcon = { Glyph(Mark.Find) })
        val online by d.app.net.status.collectAsStateWithLifecycle()
        var retry by remember { mutableIntStateOf(0) }
        var loading by remember { mutableStateOf(false) }
        val photos by produceState(emptyList<com.metrolist.innertubex.pages.ArtistItem>(), artist, online, retry) {
            value = emptyList()
            loading = false
            if (!online || d.testing) return@produceState
            loading = true
            if (artist.isNotBlank()) delay(220)
            value = d.app.source.artists(artist.trim())
            loading = false
        }
        if (artist.isBlank() && fav.isNotEmpty()) {
            FlowRow(Modifier.padding(horizontal = 16.dp)) { fav.forEach { name -> TextButton(onClick = { update(name) }) { Text("$name ×") } } }
        }
        if (loading) {
            LinearProgressIndicator(Modifier.fillMaxWidth().padding(16.dp))
        } else if (photos.isEmpty()) {
            if (artist.isBlank()) {
                FlowRow(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    singers.forEach { singer ->
                        FilterChip(selected=singer in selected, onClick={ update(singer) }, label={ Text(singer) })
                    }
                }
            }
            Hint(if (!online) "Connect to see artist photos" else "No artist photos found. Try another search.")
            TextButton(onClick = { retry++ }) { Text("Retry") }
        }
        photos.chunked(3).forEach { row ->
            Row(Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 6.dp)) {
                row.forEach { person ->
                    val checked = person.title in selected
                    Column(Modifier.weight(1f).clip(Album).clickable { update(person.title) }.semantics { this.selected = checked }.padding(4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Box(Modifier.border(2.dp, if (checked) Accent.current else Color.Transparent, CircleShape).padding(4.dp)) {
                            ArtistPhoto(person, 78)
                            if (checked) Box(Modifier.align(Alignment.BottomEnd).background(Accent.current, CircleShape).padding(4.dp)) { Glyph(Mark.Check, Ink, 16.dp) }
                        }
                        Text(person.title, color = if (checked) Accent.current else Paper, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}
