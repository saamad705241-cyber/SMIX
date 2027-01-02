/* Copyright (C) 2026 Abdul Samad. SPDX-License-Identifier: GPL-3.0-only */

package com.abdulsamad.smix

import android.app.PendingIntent
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.SystemClock
import androidx.media3.common.*
import androidx.media3.datasource.DataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import androidx.media3.session.DefaultMediaNotificationProvider
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import okhttp3.OkHttpClient

@JvmOverloads
fun Track.media(auto: Boolean = false, bounded: Boolean = false, limitMs: Long = 0): MediaItem = MediaItem.Builder().apply {
    if (limitMs > 0) setClippingConfiguration(MediaItem.ClippingConfiguration.Builder().setEndPositionMs(limitMs).build())
}
    .setMediaId(id).setUri(Uri.Builder().scheme("smix").authority("listen").appendPath(id).build())
    .setMediaMetadata(
        MediaMetadata.Builder().setTitle(title).setArtist(artist)
            .setArtworkUri(image.takeIf { it.startsWith("https://") }?.let(Uri::parse))
            .setMediaType(MediaMetadata.MEDIA_TYPE_MUSIC)
            .setExtras(
                Bundle().apply {
                    putInt("seconds", seconds)
                    putString("tags", tags)
                    putBoolean("picked", auto)
                    putBoolean("bounded", bounded)
                }
            ).build()
    ).build()

fun MediaItem.track() = with(mediaMetadata) {
    Track(mediaId, title?.toString().orEmpty(), artist?.toString().orEmpty(), artworkUri?.toString().orEmpty(), extras?.getInt("seconds") ?: 0, extras?.getString("tags").orEmpty())
}
internal fun MediaItem.bounded() = mediaMetadata.extras?.getBoolean("bounded") == true
fun MediaItem.picked() = mediaMetadata.extras?.getBoolean("picked") == true
fun Player.items() = List(mediaItemCount) { getMediaItemAt(it) }

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
class SoundService :
    MediaSessionService(),
    Player.Listener {
    private val app get() = application as Smix
    private val jobs = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private lateinit var player: ExoPlayer
    private lateinit var session: MediaSession
    private var refill: Job? = null
    private var retried = false
    private var song: Track? = null
    private var startedAt: Long? = null
    private var accumulated = 0L
    private var counted = false
    private var warm: Job? = null
    private var retry: Job? = null

    private val mediaHttp by lazy { OkHttpClient.Builder().connectTimeout(10, TimeUnit.SECONDS).readTimeout(18, TimeUnit.SECONDS).build() }
    private var overlap: ExoPlayer? = null
    private var wakeJob: Job? = null
    private var fallback: android.media.Ringtone? = null
    private var wakeId: String? = null

    override fun onStartCommand(intent: android.content.Intent?, flags: Int, startId: Int): Int {
        if (intent?.action != packageName + ".ALARM") return super.onStartCommand(intent, flags, startId)
        val time = app.options.get("wakeAt").toLongOrNull() ?: 0L
        val alarm = runCatching { org.json.JSONArray(app.options.get("wakeSong")).track() }.getOrNull()
        if (alarm == null || time == 0L || kotlin.math.abs(System.currentTimeMillis() - time) > 900000L) {
            if (!player.playWhenReady) stopSelf(startId)
            return START_NOT_STICKY
        }
        app.options.set("wakeAt", 0)
        player.stop()
        player.repeatMode = Player.REPEAT_MODE_OFF
        player.setMediaItem(alarm.media(bounded = true))
        wakeId = alarm.id
        player.prepare()
        player.play()
        onUpdateNotification(session, true)
        wakeJob?.cancel()
        wakeJob = jobs.launch {
            delay(9500)
            if (wakeId == alarm.id && !player.isPlaying) {
                player.pause()
                fallback = runCatching { android.media.RingtoneManager.getRingtone(this@SoundService, android.provider.Settings.System.DEFAULT_ALARM_ALERT_URI)?.also { it.play() } }.getOrNull()
                delay(24000)
                fallback?.stop()
                fallback = null
            }
            wakeId = null
        }
        return START_NOT_STICKY
    }

    // Keep the session player as the only owner of audio focus. Discard stale
    // overlap on seek, pause, route loss or a replacement queue.
    private suspend fun mix() {
        while (currentCoroutineContext().isActive) {
            delay(350)
            if (!player.isPlaying || !app.options.on("blend") || app.following || player.repeatMode == Player.REPEAT_MODE_ONE || player.playbackParameters.speed != 1f) continue
            val out = player.currentMediaItem ?: continue
            val index = player.currentMediaItemIndex
            val next = player.nextMediaItemIndex
            if (out.bounded() || next < 0 || next == index || player.duration < 15000 || player.duration - player.currentPosition !in 3300L..7500L) continue
            val incoming = player.getMediaItemAt(next)
            if (incoming.bounded() || incoming.mediaId in app.options.hiddenIds() || (!app.net.status.value && !app.vault.has(incoming.mediaId))) continue
            val second = ExoPlayer.Builder(this).setMediaSourceFactory(ProgressiveMediaSource.Factory(DataSource.Factory { SongData(app, mediaHttp) })).build()
            overlap = second
            val volume = player.volume
            try {
                second.volume = 0f
                second.setMediaItem(incoming)
                second.prepare()
                fun valid() = player.isPlaying && player.currentMediaItemIndex == index && player.currentMediaItem == out && player.nextMediaItemIndex == next && player.getMediaItemAt(next) == incoming && second.playerError == null && app.options.on("blend") && !app.following && player.playbackParameters.speed == 1f
                while (valid() && player.duration - player.currentPosition in 3001L..7600L)delay(50)
                if (!valid() || second.playbackState != Player.STATE_READY || player.duration - player.currentPosition !in 2430L..3000L) continue
                second.play()
                withTimeoutOrNull(300) { while (valid() && !second.isPlaying)delay(12) }
                val window = player.duration - player.currentPosition
                if (window < 1900L || !second.isPlaying) continue
                var left = window
                while (valid() && second.isPlaying && left in 340L..window) {
                    val f = ((window - left).toFloat() / (window - 340)).coerceIn(0f, 1f)
                    player.volume = volume * (1f - f)
                    second.volume = volume * f
                    delay(26)
                    left = player.duration - player.currentPosition
                }
                if (valid() && second.isPlaying && left in 1..340L) {
                    player.volume = 0f
                    second.volume = volume
                    player.seekTo(next, second.currentPosition + 65)
                    withTimeoutOrNull(750) { while (!player.isPlaying && player.playWhenReady && player.currentMediaItem == incoming)delay(15) }
                    if (player.isPlaying && player.currentMediaItem == incoming) {
                        for (i in 1..6) {
                            if (!player.isPlaying || player.currentMediaItem != incoming) break
                            player.volume = volume * i / 6
                            second.volume = volume * (6 - i) / 6
                            delay(13)
                        }
                    }
                }
            } catch (e: Exception) {
                currentCoroutineContext().ensureActive()
            } finally {
                second.release()
                overlap = null
                player.volume = volume
            }
        }
    }
    override fun onCreate() {
        super.onCreate()
        val http = mediaHttp
        val factory = ProgressiveMediaSource.Factory(DataSource.Factory { SongData(app, http) })
        player = ExoPlayer.Builder(this).setMediaSourceFactory(factory)
            .setAudioAttributes(AudioAttributes.DEFAULT, true)
            .setHandleAudioBecomingNoisy(app.options.on("pause", true)).setWakeMode(C.WAKE_MODE_NETWORK).build()
        player.addListener(this)
        jobs.launch { mix() }
        app.options.prefs.registerOnSharedPreferenceChangeListener(prefsChanged)
        getSystemService(android.media.AudioManager::class.java).registerAudioDeviceCallback(outputs, android.os.Handler(mainLooper))
        jobs.launch {
            app.net.status.collect { online ->
                if (!online) {
                    if (player.playbackState != Player.STATE_IDLE && player.currentMediaItem?.mediaId?.let { app.vault.has(it) } == true) {
                        // Put complete files first, keeping the remaining entries available after reconnect.
                        var spot = player.currentMediaItemIndex + 1
                        for (i in spot until player.mediaItemCount) {
                            if (app.vault.has(player.getMediaItemAt(i).mediaId)) {
                                if (i != spot) player.moveMediaItem(i, spot)
                                spot++
                            }
                        }
                    }
                    warm?.cancel()
                    refill?.cancel()
                    if (player.currentMediaItem?.mediaId?.let { !app.vault.has(it) } == true) player.pause()
                } else if (player.currentMediaItem != null) {
                    replenish()
                }
            }
        }
        val intent = PendingIntent.getActivity(
            this,
            1,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        session = MediaSession.Builder(this, player).setSessionActivity(intent).build()
        setMediaNotificationProvider(DefaultMediaNotificationProvider.Builder(this).build().apply { setSmallIcon(R.drawable.signal) })
        jobs.launch {
            app.shelf.loaded.await()
            app.shelf.data.map { it.smart }.distinctUntilChanged().collect { smart ->
                if (!smart) {
                    refill?.cancel()
                    app.mixError.value = false
                    for (i in player.mediaItemCount - 1 downTo player.currentMediaItemIndex + 1) {
                        if (player.getMediaItemAt(i).picked()) player.removeMediaItem(i)
                    }
                } else {
                    replenish()
                }
            }
        }
        jobs.launch { app.signal.drop(1).collect { replenish() } }
        jobs.launch {
            app.sleepEnd.collectLatest { end ->
                if (end > 0) {
                    delay((end - SystemClock.elapsedRealtime()).coerceAtLeast(0L))
                    player.pause()
                    app.sleepEnd.value = 0
                }
            }
        }
        jobs.launch {
            while (isActive) {
                delay(4000)
                if (player.isPlaying) {
                    checkpoint(true)
                    if (accumulated >= 30000) save(false)
                }
            }
        }
    }
    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo) = session
    private fun checkpoint(playing: Boolean) {
        val now = SystemClock.elapsedRealtime()
        startedAt?.let { accumulated += (now - it).coerceAtLeast(0) }
        startedAt = now.takeIf { playing }
    }
    private fun save(manual: Boolean) {
        val previous = song ?: return
        val elapsed = accumulated
        if (!counted) {
            val now = System.currentTimeMillis()
            app.shelf.edit { it.heard(previous, elapsed, manual, now) }
            counted = true
        }
    }
    override fun onAudioSessionIdChanged(audioSessionId: Int) {
        (application as Smix).sessionId = audioSessionId
    }
    override fun onIsPlayingChanged(isPlaying: Boolean) {
        if (!isPlaying) overlap?.pause()
        if (isPlaying) {
            wakeId = null
            fallback?.stop()
            fallback = null
        }
        checkpoint(isPlaying)
    }
    override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
        if (wakeId != null && wakeId != mediaItem?.mediaId) {
            wakeId = null
            wakeJob?.cancel()
            fallback?.stop()
            fallback = null
        }
        checkpoint(player.isPlaying)
        save(reason == Player.MEDIA_ITEM_TRANSITION_REASON_SEEK || reason == Player.MEDIA_ITEM_TRANSITION_REASON_PLAYLIST_CHANGED)
        song = mediaItem?.track()
        accumulated = 0
        counted = false
        retried = false
        app.playbackError.value = null
        app.mixError.value = false
        retry?.cancel()
        refill?.cancel()
        warm?.cancel()
        replenish()
    }
    override fun onPlaybackStateChanged(state: Int) {
        if (state == Player.STATE_READY) {
            app.playbackError.value = null
            preload()
        }
        if (state == Player.STATE_ENDED) {
            checkpoint(false)
            save(false)
        }
    }
    private fun preload() {
        if (!app.net.status.value) return
        val next = player.nextMediaItemIndex
        if (next == C.INDEX_UNSET || app.shelf.data.value.economy || player.repeatMode == Player.REPEAT_MODE_ONE) return
        val id = player.getMediaItemAt(next).mediaId
        if (app.vault.has(id)) return
        warm?.cancel()
        warm = jobs.launch {
            delay(2200)
            if (player.playWhenReady && !app.shelf.data.value.economy) {
                try {
                    app.source.resolve(id, false)
                } catch (e: Exception) {
                    ensureActive()
                }
            }
        }
    }
    private fun replenish() {
        if (player.currentMediaItem?.bounded() == true) return
        if (app.following) return
        if (!app.net.status.value) return
        val seed = player.currentMediaItem?.track() ?: return
        if (!app.shelf.data.value.smart || player.mediaItemCount - player.currentMediaItemIndex > 2) return
        refill?.cancel()
        refill = jobs.launch {
            app.shelf.loaded.await()
            delay(290)
            val related = try {
                app.source.continueFrom(seed)
            } catch (e: Exception) {
                ensureActive()
                emptyList()
            }
            if (app.following || player.currentMediaItem?.bounded() == true) return@launch
            val profile = app.shelf.data.value
            val queue = player.items().map { it.track() }
            val hidden = app.options.hiddenIds()
            val used = if (app.options.on("avoid", true)) queue.map { it.key }.toSet() else emptySet()
            val candidates = contextualPool(seed, related + app.station.value).filterNot { it.key in used || it.id in hidden }
            val playerIndex = player.currentMediaItemIndex
            val next = withContext(Dispatchers.Default) {
                Taste.rank(candidates, profile, seed, (if (app.options.on("avoid", true)) queue else queue.drop(playerIndex)).map { it.id }.toSet(), .38f, 5, choices = app.options.choices(), continuation = true)
            }
            if (player.currentMediaItem?.bounded() == true || !app.shelf.data.value.smart || player.currentMediaItem?.mediaId != seed.id) return@launch
            val existing = player.items().drop(if (app.options.on("avoid", true)) 0 else player.currentMediaItemIndex).map { it.mediaId }.toSet()
            val add = next.filterNot { it.id in existing }
            app.mixError.value = add.isEmpty()
            if (add.isNotEmpty()) {
                val ended = player.playbackState == Player.STATE_ENDED && player.playWhenReady
                val index = player.mediaItemCount
                player.addMediaItems(add.map { it.media(true) })
                if (ended) {
                    player.seekToDefaultPosition(index)
                    player.prepare()
                    player.play()
                }
                if (player.currentMediaItemIndex > 60) player.removeMediaItems(0, player.currentMediaItemIndex - 30)
                preload()
            }
        }
    }
    override fun onPlayerError(error: PlaybackException) {
        val id = player.currentMediaItem?.mediaId ?: return
        if (!app.net.status.value && !app.vault.has(id)) {
            player.pause()
            app.playbackError.value = "Offline · Only downloads can play"
            return
        }
        app.source.invalidate(id)
        if (!retried && player.playWhenReady) {
            retried = true
            retry = jobs.launch {
                delay(550)
                if (player.currentMediaItem?.mediaId == id && player.playWhenReady && player.playerError != null) player.prepare()
            }
        } else {
            app.playbackError.value = when (error.errorCode) {
                PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED, PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT ->
                    "Connection interrupted. Check your network and retry."

                else -> "This stream couldn’t start. Retry or choose another song."
            }
        }
    }
    private val prefsChanged = android.content.SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        if (key == "pause") player.setHandleAudioBecomingNoisy(app.options.on("pause", true))
    }
    private var unplugged = false
    private val outputs = object : android.media.AudioDeviceCallback() {
        override fun onAudioDevicesRemoved(devices: Array<out android.media.AudioDeviceInfo>) {
            if (app.options.on("pause", true) && devices.any { it.isSink && it.type in setOf(3, 4, 8, 22, 26) }) unplugged = true
        }
        override fun onAudioDevicesAdded(devices: Array<out android.media.AudioDeviceInfo>) {
            if (unplugged && devices.any { it.isSink && it.type in setOf(3, 4, 8, 22, 26) }) {
                unplugged = false
                if (app.options.on("resume") && player.mediaItemCount > 0) player.play()
            }
        }
    }
    override fun onDestroy() {
        fallback?.stop()
        fallback = null
        jobs.cancel()
        getSystemService(android.media.AudioManager::class.java).unregisterAudioDeviceCallback(outputs)
        app.options.prefs.unregisterOnSharedPreferenceChangeListener(prefsChanged)
        jobs.cancel()
        checkpoint(false)
        save(false)
        player.removeListener(this)
        session.release()
        player.release()
        app.sleepEnd.value = 0
        super.onDestroy()
    }
}
