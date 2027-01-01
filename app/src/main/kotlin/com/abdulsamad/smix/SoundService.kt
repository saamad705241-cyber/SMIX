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

fun Track.media(auto: Boolean = false): MediaItem = MediaItem.Builder()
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
                }
            ).build()
    ).build()

fun MediaItem.track() = with(mediaMetadata) {
    Track(mediaId, title?.toString().orEmpty(), artist?.toString().orEmpty(), artworkUri?.toString().orEmpty(), extras?.getInt("seconds") ?: 0, extras?.getString("tags").orEmpty())
}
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

    override fun onCreate() {
        super.onCreate()
        val http = OkHttpClient.Builder().connectTimeout(10, TimeUnit.SECONDS).readTimeout(18, TimeUnit.SECONDS).build()
        val factory = ProgressiveMediaSource.Factory(DataSource.Factory { SongData(app, http) })
        player = ExoPlayer.Builder(this).setMediaSourceFactory(factory)
            .setAudioAttributes(AudioAttributes.DEFAULT, true)
            .setHandleAudioBecomingNoisy(app.options.on("pause", true)).setWakeMode(C.WAKE_MODE_NETWORK).build()
        player.addListener(this)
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
    override fun onIsPlayingChanged(isPlaying: Boolean) = checkpoint(isPlaying)
    override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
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
            if (app.following) return@launch
            val profile = app.shelf.data.value
            val queue = player.items().map { it.track() }
            val used = if (app.options.on("avoid", true)) queue.map { it.key }.toSet() else emptySet()
            val candidates = contextualPool(seed, related + app.station.value).filterNot { it.key in used }
            val playerIndex = player.currentMediaItemIndex
            val next = withContext(Dispatchers.Default) {
                Taste.rank(candidates, profile, seed, (if (app.options.on("avoid", true)) queue else queue.drop(playerIndex)).map { it.id }.toSet(), .38f, 5, choices = app.options.choices(), continuation = true)
            }
            if (!app.shelf.data.value.smart || player.currentMediaItem?.mediaId != seed.id) return@launch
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
