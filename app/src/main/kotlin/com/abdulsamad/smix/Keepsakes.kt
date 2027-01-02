/* Copyright (C) 2026 Abdul Samad. SPDX-License-Identifier: GPL-3.0-only */
@file:OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)

package com.abdulsamad.smix
import androidx.compose.ui.graphics.toArgb

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.*
import androidx.compose.ui.unit.*
import androidx.compose.ui.window.Dialog
import androidx.lifecycle.*
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.datasource.DataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import java.io.File
import java.util.Calendar
import kotlinx.coroutines.*
import org.json.JSONArray

@Composable fun Drive(d: Desk) {
    val t = d.now
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        Top("Drive Mode", "Set up while parked", true)
        if (t == null) {
            Blank(Mark.Headset, "Choose music", "Start a playlist while parked.", "Library") { d.go(Page.Library) }
        } else {
            Row(Modifier.padding(20.dp), verticalAlignment = Alignment.CenterVertically) {
                Art(t, Modifier.size(88.dp))
                Column(Modifier.weight(1f).padding(start = 16.dp)) {
                    Title(t.title, 26, lines = 2)
                    Small(t.artist)
                }
            }
            Row(Modifier.padding(10.dp).fillMaxWidth().heightIn(min = 142.dp).background(Night, ShapeCard), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
                Key(Mark.Prev, "Previous", size = 74.dp, icon = 38.dp) { d.step(false) }
                Key(if (d.running) Mark.Pause else Mark.Play, "Play or pause", Ink, Accent.current, 90.dp, 45.dp) { d.toggle() }
                Key(Mark.Next, "Next", size = 74.dp, icon = 38.dp, enabled = d.safeNext()) { d.step(true) }
            }
            MainButton(if (LocalShelf.current.hearts.any { it.id == t.id }) "Remove like" else "Like song", secondary = true) { d.shelf.heart(t) }
            d.queue.getOrNull(d.index + 1)?.track()?.let {
                Group("Next")
                SongRow(it, onClick = { d.step(true) })
            }
        }
    }
}

@Composable fun Preview(d: Desk, t: Track) {
    val owner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    var state by remember(t) { mutableStateOf("Preparing…") }
    var retry by remember(t) { mutableIntStateOf(0) }
    var paused by remember(t) { mutableStateOf(false) }
    val old = remember { d.now?.id }
    val resume = remember { d.running }
    DisposableEffect(Unit) { onDispose { if (resume && d.now?.id == old) d.player?.play() } }
    LaunchedEffect(t, retry, paused) {
        if (paused || d.testing) return@LaunchedEffect
        if (!d.ready(t)) {
            state = "Preview unavailable"
            return@LaunchedEffect
        }
        owner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            val p = ExoPlayer.Builder(d.app).build()
            try {
                d.player?.pause()
                state = "Preparing…"
                p.setAudioAttributes(androidx.media3.common.AudioAttributes.DEFAULT, true)
                p.setHandleAudioBecomingNoisy(true)
                val factory = ProgressiveMediaSource.Factory(DataSource.Factory { SongData(d.app, mediaHttp) })
                val duration = t.seconds * 1000L
                val start = if (duration > 46000L) duration / 3 else 0
                val clip = MediaItem.ClippingConfiguration.Builder().setStartPositionMs(start).setEndPositionMs(start + 15000L).build()
                p.setMediaSource(factory.createMediaSource(t.media().buildUpon().setClippingConfiguration(clip).build()))
                p.prepare()
                p.play()
                val limit = android.os.SystemClock.elapsedRealtime() + 20000
                while (isActive) {
                    if (p.playerError != null || (!p.isPlaying && p.currentPosition == 0L && android.os.SystemClock.elapsedRealtime() > limit)) {
                        state = "Preview unavailable"
                        break
                    }
                    if (p.playbackState == Player.STATE_ENDED) {
                        state = "Replay"
                        break
                    }
                    if (p.isPlaying) state = clock(p.currentPosition) + " / 0:15"
                    if (!p.playWhenReady || (d.player?.playWhenReady == true && d.running)) {
                        state = "Preview paused"
                        break
                    }
                    delay(140)
                }
            } catch (e: Exception) {
                ensureActive()
                state = "Preview unavailable"
            } finally {
                p.release()
            }
        }
    }
    Row(Modifier.padding(horizontal = 20.dp), verticalAlignment = Alignment.CenterVertically) {
        Small(if (paused) "Preview paused" else state, Accent.current, Modifier.weight(1f))
        val active = !paused && state !in setOf("Replay", "Preview unavailable", "Preview paused")
        Key(if (active) Mark.Pause else Mark.Play, "Preview") {
            if (active) {
                paused = true
            } else {
                paused = false
                retry++
            }
        }
    }
}

@Composable fun PreviewDialog(d: Desk, t: Track) {
    ModalBottomSheet(onDismissRequest = { d.preview = null }, containerColor = Night) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Art(t, Modifier.size(84.dp))
            Column(Modifier.weight(1f).padding(start = 16.dp)) {
                Title(t.title, 20)
                Small(t.artist)
            }
            Key(Mark.More, "Options") {
                d.preview = null
                d.menu(t)
            }
        }
        Preview(d, t)
        MainButton("Play full song") {
            d.preview = null
            d.play(t)
        }
        Spacer(Modifier.height(20.dp))
    }
}

@Composable fun Letter(d: Desk, t: Track) {
    var note by rememberSaveable(t.id) { mutableStateOf("") }
    ModalBottomSheet(onDismissRequest = { d.letter = null }, containerColor = Night) {
        Column(Modifier.imePadding().verticalScroll(rememberScrollState()).padding(18.dp)) {
            Title(routes[4], 23)
            Column(Modifier.fillMaxWidth().padding(vertical = 18.dp).background(Brush.linearGradient(listOf(Accent.current.copy(.3f), Ink)), ShapeCard).rim().padding(22.dp)) {
                Kicker("SMIX   /   A song for you")
                Spacer(Modifier.height(24.dp))
                Title(t.title, 26, lines = 3)
                Small(t.artist)
                Spacer(Modifier.height(14.dp))
                OutlinedTextField(note, { note = it.take(140) }, placeholder = { Text("Your note") }, modifier = Modifier.fillMaxWidth(), minLines = 2, maxLines = 4)
            }
            MainButton("Share card") {
                shareCard(d, t.title, t.artist, note, "https://music.youtube.com/watch?v=" + Uri.encode(t.id))
                d.letter = null
            }
        }
    }
}
internal fun shareCard(d: Desk, heading: String, sub: String, note: String, url: String = "") {
    val accent = d.app.tint.value
    val payload = listOf(heading, sub, note, url).filter { it.isNotEmpty() }.joinToString("\n")
    val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, payload)
    d.sendCard(send, heading, sub, note, accent)
}
private fun Desk.sendCard(send: Intent, title: String, artist: String, note: String, accent: Int) {
    viewModelScope.launch {
        val card = try {
            withContext(Dispatchers.IO) { renderCard(app, title, artist, note, accent) }
        } catch (e: Exception) {
            ensureActive()
            null
        }
        if (card != null) {
            send.type = "image/png"
            send.putExtra(Intent.EXTRA_STREAM, card)
            send.clipData = android.content.ClipData.newUri(app.contentResolver, "SMIX", card)
            send.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        } else {
            info = "Card unavailable · sharing text only"
        }
        external(Intent.createChooser(send, "Share with"))
    }
}
internal fun renderCard(app: Smix, title: String, artist: String, note: String, accent: Int): Uri {
    val paper = android.graphics.Bitmap.createBitmap(1080, 1350, android.graphics.Bitmap.Config.ARGB_8888)
    try {
        val canvas = android.graphics.Canvas(paper)
        val brush = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
        val shade = androidx.core.graphics.ColorUtils.blendARGB(BaseInk.toArgb(), accent, .36f)
        brush.shader = android.graphics.LinearGradient(0f, 0f, 850f, 1350f, shade, BaseInk.toArgb(), android.graphics.Shader.TileMode.CLAMP)
        canvas.drawPaint(brush)
        brush.shader = null
        brush.color = accent
        brush.textSize = 44f
        brush.isFakeBoldText = true
        canvas.drawText("SMIX   /   " + if (note.isBlank()) "MUSIC" else "POSTCARD", 74f, 119f, brush)
        brush.style = android.graphics.Paint.Style.STROKE
        for (i in 0..9) {
            brush.strokeWidth = if (i == 4) 15f else 3f
            brush.color = androidx.core.graphics.ColorUtils.setAlphaComponent(accent, 195 - i * 12)
            canvas.drawCircle(550f, 410f, 60f + 23 * i, brush)
        }
        fun block(text: String, y: Float, size: Float, bold: Boolean, lines: Int): Float {
            val paint = android.text.TextPaint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                color = android.graphics.Color.WHITE
                textSize = size
                isFakeBoldText = bold
            }
            val body = android.text.StaticLayout.Builder.obtain(text, 0, text.length, paint, 940).setEllipsize(android.text.TextUtils.TruncateAt.END).setMaxLines(lines).build()
            canvas.save()
            canvas.translate(70f, y)
            body.draw(canvas)
            canvas.restore()
            return y + body.height + 18
        }
        val y = block(title, 690f, 67f, true, 2)
        val next = block(artist, y, 39f, false, 1)
        block(note, next + 12, 39f, false, 6)
        val dir = File(app.cacheDir, "cards").apply { mkdirs() }
        dir.listFiles()?.filter { it.lastModified() < System.currentTimeMillis() - 86400000L }?.forEach { it.delete() }
        val file = File.createTempFile("mix-", ".png", dir)
        file.outputStream().use { check(paper.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it)) }
        return androidx.core.content.FileProvider.getUriForFile(app, app.packageName + ".cards", file)
    } finally {
        paper.recycle()
    }
}

@Composable fun Excerpt(d: Desk, t: Track) {
    val elapsed = position(d, 200).coerceAtLeast(0L)
    val length = d.player?.duration?.takeIf { it > 0 } ?: t.seconds * 1000L
    var left by remember { mutableFloatStateOf(elapsed.toFloat().coerceAtMost((length - 1500).coerceAtLeast(0).toFloat())) }
    var right by remember { mutableFloatStateOf(minOf(left + 18000, length.toFloat())) }
    val ok = right - left >= 1000 && d.now?.id == t.id && length > 0
    ModalBottomSheet(onDismissRequest = { d.excerpt = null }, containerColor = Night) {
        Title(routes[5], 25, Modifier.padding(horizontal = 20.dp))
        Hint(t.title + " · " + clock(left.toLong()) + " – " + clock(right.toLong()))
        if (length > 0) {
            RangeSlider(value = left.coerceIn(0f, length.toFloat())..right.coerceIn(0f, length.toFloat()), onValueChange = {
                left = it.start
                right = it.endInclusive
            }, valueRange = 0f..length.toFloat(), modifier = Modifier.padding(22.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                TextButton(onClick = { left = elapsed.toFloat().coerceAtMost(right) }) { Text("Start here") }
                TextButton(onClick = { right = elapsed.toFloat().coerceIn(left, length.toFloat()) }) { Text("End here") }
            }
        }
        MainButton("Replay selection", ok, true) {
            playPart(d, t, left.toLong(), right.toLong())
            d.excerpt = null
        }
        MainButton("Save to " + routes[5], ok) {
            val saved = JSONArray(d.opts.get("parts", "[]"))
            saved.put(JSONArray().put(t.toRecord()).put(left.toLong()).put(right.toLong()))
            d.opts.set("parts", saved)
            d.info = "Saved in Music studio"
            d.excerpt = null
        }
        Spacer(Modifier.height(18.dp))
    }
}
internal fun playPart(d: Desk, t: Track, start: Long, end: Long) {
    if (!d.ready(t) || end - start < 1000L || start < 0) {
        d.info = "Selection not available"
        return
    }
    d.use { p ->
        val clip = MediaItem.ClippingConfiguration.Builder().setStartPositionMs(start).setEndPositionMs(end).build()
        d.origin = routes[5]
        p.repeatMode = Player.REPEAT_MODE_OFF
        p.setMediaItem(t.media(bounded = true).buildUpon().setClippingConfiguration(clip).build())
        p.prepare()
        p.play()
        d.sync(p)
        d.go(Page.Player)
    }
}
internal fun alarmTime(hour: Int, minute: Int, now: Calendar): Long {
    val target = (now.clone() as Calendar).apply {
        set(11, hour)
        set(12, minute)
        set(13, 0)
        set(14, 0)
    }
    if (target.timeInMillis <= now.timeInMillis) target.add(5, 1)
    return target.timeInMillis
}
private fun wakeIntent(app: Smix): PendingIntent {
    val call = Intent(app, SoundService::class.java).setAction(app.packageName + ".ALARM")
    val flags = PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
    return if (Build.VERSION.SDK_INT >= 26) PendingIntent.getForegroundService(app, 31, call, flags) else PendingIntent.getService(app, 31, call, flags)
}
internal fun setSongAlarm(app: Smix, trigger: Long) {
    val manager = app.getSystemService(AlarmManager::class.java)
    if (trigger == 0L) {
        manager.cancel(wakeIntent(app))
        return
    }
    val show = PendingIntent.getActivity(app, 31, Intent(app, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
    manager.setAlarmClock(AlarmManager.AlarmClockInfo(trigger, show), wakeIntent(app))
}
class RestoreAlarm : android.content.BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action !in setOf(Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_MY_PACKAGE_REPLACED, AlarmManager.ACTION_SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED)) return
        val app = context.applicationContext as Smix
        val at = app.options.get("wakeAt").toLongOrNull() ?: return
        if (at > System.currentTimeMillis()) runCatching { setSongAlarm(app, at) }
    }
}

@Composable fun Wake(d: Desk, t: Track) {
    val ctx = LocalContext.current
    val clock = d.app.getSystemService(AlarmManager::class.java)
    val at = d.opts.get("wakeAt").toLongOrNull() ?: 0L
    val active = at > System.currentTimeMillis()
    val exact = Build.VERSION.SDK_INT < 31 || clock.canScheduleExactAlarms()
    val notify = androidx.core.app.NotificationManagerCompat.from(ctx).areNotificationsEnabled()
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        d.alarm = null
        if (it) d.alarm = t else d.info = "Notifications needed for alarms"
    }
    ModalBottomSheet(onDismissRequest = { d.alarm = null }, containerColor = Night) {
        Title("Song alarm", 25, Modifier.padding(horizontal = 20.dp))
        Hint(t.title + " · One time, using media volume. Download for offline use. A fallback tone plays if the song fails.")
        if (active) {
            val pick = runCatching { JSONArray(d.opts.get("wakeSong")).track().title }.getOrDefault("")
            Line("Cancel alarm", Mark.Bell, pick + " · " + java.text.DateFormat.getDateTimeInstance(3, 3).format(java.util.Date(at))) {
                setSongAlarm(d.app, 0)
                d.opts.set("wakeAt", 0)
                d.info = "Alarm cancelled"
                d.alarm = null
            }
        }
        MainButton(
            when {
                !notify -> "Allow notifications"
                !exact -> "Allow alarms"
                active -> "Replace alarm"
                else -> "Choose time"
            }
        ) {
            when {
                !notify && Build.VERSION.SDK_INT >= 33 && androidx.core.content.ContextCompat.checkSelfPermission(ctx, android.Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED -> launcher.launch(android.Manifest.permission.POST_NOTIFICATIONS)

                !notify -> {
                    d.alarm = null
                    d.external(Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + ctx.packageName)))
                }

                !exact -> {
                    d.alarm = null
                    d.external(Intent("android.settings.REQUEST_SCHEDULE_EXACT_ALARM", Uri.parse("package:" + ctx.packageName)))
                }

                else -> {
                    val now = Calendar.getInstance()
                    android.app.TimePickerDialog(ctx, { _, hh, mm ->
                        val trigger = alarmTime(hh, mm, Calendar.getInstance())
                        runCatching {
                            setSongAlarm(d.app, trigger)
                            d.opts.set("wakeSong", t.toRecord())
                            d.opts.set("wakeAt", trigger)
                            d.info = "Alarm set · " + java.text.DateFormat.getDateTimeInstance(3, 3).format(java.util.Date(trigger))
                            d.alarm = null
                        }.onFailure { d.info = "Alarm not set · Check Android alarm access" }
                    }, now[11], now[12], android.text.format.DateFormat.is24HourFormat(ctx)).show()
                }
            }
        }
        Spacer(Modifier.height(18.dp))
    }
}
