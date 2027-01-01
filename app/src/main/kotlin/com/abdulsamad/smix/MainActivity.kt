/* Copyright (C) 2026 Abdul Samad. SPDX-License-Identifier: GPL-3.0-only */
package com.abdulsamad.smix

import android.app.Application
import android.content.ComponentName
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.*
import androidx.core.content.ContextCompat
import androidx.lifecycle.*
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.media3.common.*
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import kotlinx.coroutines.*

class MainActivity : ComponentActivity() {
    private val desk by viewModels<Desk>()
    var pip by mutableStateOf(false)
    override fun onPictureInPictureModeChanged(active: Boolean, config: android.content.res.Configuration) {
        super.onPictureInPictureModeChanged(active, config)
        pip = active
    }
    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        if (desk.running && desk.page == Page.Player && desk.video && desk.app.options.on("pip", true)) enterVideoPip()
    }
    fun enterVideoPip() {
        if (android.os.Build.VERSION.SDK_INT >= 26 && packageManager.hasSystemFeature(android.content.pm.PackageManager.FEATURE_PICTURE_IN_PICTURE)) {
            runCatching { enterPictureInPictureMode(android.app.PictureInPictureParams.Builder().setAspectRatio(android.util.Rational(16, 9)).build()) }.onFailure { desk.info = "Picture-in-picture is disabled" }
        } else {
            desk.info = "Picture-in-picture isn’t available"
        }
    }
    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        intent.data?.let { desk.links.receive(it) }
    }
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setTheme(R.style.Base)
        enableEdgeToEdge()
        intent.data?.let { desk.links.receive(it) }
        setContent {
            val desk = viewModel<Desk>()
            LaunchedEffect(desk, desk.welcome) { if (!desk.welcome) desk.open() }
            Studio(desk)
        }
    }
}

enum class Page { PreferencesMusic, Equalizer, LyricsOptions, Home, Search, Orbit, Library, Player, Queue, Settings, About, Room, Lyrics, Discover, Appearance, Playback, Accounts, Privacy, Storage, Content, Devices, Text, Legal, Picks, Release, Display, Access, Advanced }
enum class DialogType { Timer, Speed, Save, Clear, Licenses, TrackActions, ClearQueue, RemoveTrail }

class Desk(application: Application) :
    AndroidViewModel(application),
    Player.Listener {
    val app = application as Smix
    val updater = AppUpdater(application)
    val shelf = app.shelf
    val opts = app.options
    val upgrade = opts.on("ready") && !opts.on("tasteSteps23")
    var welcome by mutableStateOf(!opts.on("ready") || upgrade)
    var setup by mutableIntStateOf(if (upgrade) 6 else 0)
    var accepted by mutableStateOf(false)
    var libraryTab by mutableIntStateOf(0)
    var navPulse by mutableIntStateOf(0)
    var seenPulse = 0
    var video by mutableStateOf(false)
    var full by mutableStateOf(false)
    var moviePlayer by mutableStateOf<androidx.media3.exoplayer.ExoPlayer?>(null)
    var videoSource by mutableStateOf<Movie?>(null)
    var shuffled by mutableStateOf(false)
    var slate by mutableStateOf(emptyList<Track>())
    var caption by mutableStateOf("")
    var pick by mutableStateOf<Choice?>(null)
    val room by lazy { RoomLink(this, viewModelScope) }
    val links by lazy { Connections(this, viewModelScope) }
    var reverse by mutableStateOf(false)
    var testing = false
    internal var discovery: Round? = null
    fun collection(tab: Int) {
        libraryTab = tab
        go(Page.Library)
    }
    fun browse(name: String, list: List<Track>) {
        caption = name
        slate = list
        go(Page.Picks)
    }
    fun downloadPage() = collection(3)
    fun ready(t: Track) = app.net.status.value || app.vault.has(t.id)
    fun connected() = app.net.status.value
    fun setupDone() {
        opts.set("ready", true)
        opts.set("tasteSteps23", true)
        welcome = false
    }
    fun choose(label: String, items: List<String>, value: String, change: (String) -> Unit) {
        pick = Choice(label, items, value, change)
    }
    fun shuffle() {
        player?.let {
            it.shuffleModeEnabled = !it.shuffleModeEnabled
            shuffled = it.shuffleModeEnabled
        }
    }
    fun safeNext(p: Player): Int {
        if (connected()) return p.nextMediaItemIndex
        return (p.currentMediaItemIndex + 1 until p.mediaItemCount).firstOrNull { app.vault.has(p.getMediaItemAt(it).mediaId) } ?: -1
    }
    fun safeNext(): Boolean = player?.let { safeNext(it) >= 0 } ?: false
    private val route = mutableStateListOf(Page.Home)
    val page get() = route.last()
    var sheet by mutableStateOf<DialogType?>(null)
    var chosen by mutableStateOf<Track?>(null)
    var saveSongs by mutableStateOf(emptyList<Track>())
    var info by mutableStateOf<String?>(null)
    var player by mutableStateOf<MediaController?>(null)
    private var future: com.google.common.util.concurrent.ListenableFuture<MediaController>? = null
    var linkFailed by mutableStateOf(false)
    var now by mutableStateOf<Track?>(null)
    var running by mutableStateOf(false)
    var stalled by mutableStateOf(false)
    var index by mutableIntStateOf(0)
    var queue by mutableStateOf(emptyList<MediaItem>())
    var looping by mutableIntStateOf(Player.REPEAT_MODE_OFF)
    var speed by mutableFloatStateOf(1f)
    var loading by mutableStateOf(false)
    var frontError by mutableStateOf(false)
    var results by mutableStateOf(MusicSource.Results(emptyList(), null))
    var query by mutableStateOf("")
    var finding by mutableStateOf(false)
    var committed by mutableStateOf(false)
    var searchError by mutableStateOf(false)
    var moreBusy by mutableStateOf(false)
    var focus by mutableStateOf<Track?>(null)
    var radius by mutableFloatStateOf(.58f)
    var orbitPool by mutableStateOf(emptyList<Track>())
    var orbitLoading by mutableStateOf(false)
    var orbitError by mutableStateOf(false)
    private var lookup: Job? = null
    private var orbitJob: Job? = null
    private var pending: ((MediaController) -> Unit)? = null
    fun open() {
        if (future != null) return
        connect()
        updater.check(viewModelScope, autoDownload = true)
        viewModelScope.launch {
            app.station.value = shelf.cached()
            if (connected()) refresh()
        }
    }
    fun connect() {
        linkFailed = false
        future?.let { MediaController.releaseFuture(it) }
        val f = MediaController.Builder(app, SessionToken(app, ComponentName(app, SoundService::class.java)))
            .setListener(object : MediaController.Listener {
                override fun onDisconnected(controller: MediaController) {
                    if (player === controller) {
                        player = null
                        linkFailed = true
                        running = false
                        stalled = false
                    }
                }
            }).buildAsync()
        future = f
        f.addListener({
            if (future === f) {
                val p = runCatching { f.get() }.getOrNull()
                if (p == null) {
                    linkFailed = true
                } else {
                    player = p
                    p.addListener(this)
                    sync(p)
                    pending?.invoke(p)
                    pending = null
                }
            }
        }, ContextCompat.getMainExecutor(app))
    }
    override fun onCleared() {
        room.leave()
        player?.removeListener(this)
        val f = future
        future = null
        f?.let { MediaController.releaseFuture(it) }
    }
    private fun sync(p: Player) {
        now = p.currentMediaItem?.track()
        running = p.playWhenReady && p.playbackState != Player.STATE_ENDED && p.playerError == null
        stalled = p.playbackState == Player.STATE_BUFFERING
        index = p.currentMediaItemIndex.coerceAtLeast(0)
        queue = p.items()
        looping = p.repeatMode
        shuffled = p.shuffleModeEnabled
        speed = p.playbackParameters.speed
    }
    override fun onEvents(player: Player, events: Player.Events) = sync(player)
    fun go(where: Page) {
        if (where in rootPages) navPulse++
        if (page == where) return
        if (page == Page.Discover) {
            discovery?.finish()
        }
        reverse = where in route
        if (page == Page.Player) {
            full = false
            video = false
        }
        if (where == Page.Orbit && focus == null) setSeed(now ?: app.station.value.firstOrNull())
        if (where == Page.Home || where == Page.Library || where == Page.Search || where == Page.Room) {
            route.clear()
            route.add(Page.Home)
            if (where != Page.Home) route.add(where)
        } else {
            if (where in route) {
                while (page != where) route.removeAt(route.lastIndex)
            } else {
                route.add(where)
            }
        }
    }
    fun back() {
        reverse = true
        if (full) {
            full = false
            return
        }
        if (page == Page.Discover && sheet == null) discovery?.finish()
        if (page == Page.Player) video = false
        if (sheet != null) {
            sheet = null
        } else if (route.size > 1) {
            route.removeAt(route.lastIndex)
        }
    }
    fun refresh() {
        if (!connected()) {
            info = "Offline · Only downloads can play"
            return
        }
        if (loading) return
        viewModelScope.launch {
            loading = true
            frontError = false
            try {
                val live = app.source.front()
                app.station.value = live
                shelf.cache(live)
            } catch (e: Exception) {
                ensureActive()
                frontError = true
            } finally {
                loading = false
            }
        }
    }
    var filter by mutableStateOf("Songs")
    var hints by mutableStateOf(emptyList<String>())
    var corrected by mutableStateOf("")
    fun openGroup(entry: com.metrolist.innertubex.pages.YTItem) {
        lookup?.cancel()
        lookup = viewModelScope.launch {
            finding = true
            try {
                val songs = app.source.openGroup(entry)
                ensureActive()
                if (songs.isEmpty()) info = "No available songs" else browse(entry.title, songs)
            } catch (e: Exception) {
                ensureActive()
                info = "Couldn’t load this collection. Try again."
            } finally {
                if (isActive) finding = false
            }
        }
    }
    fun search(input: String, confirm: Boolean = false, more: Boolean = false) {
        val q = input.trim().take(128)
        query = input.take(128)
        lookup?.cancel()
        val tail = if (more) results.tail else null
        val category = filter
        val continueCurrent = q.isNotEmpty() && confirm && !more && !searchError && !finding && results.tracks.isNotEmpty() && q == lastResult
        committed = confirm
        if (confirm && !more && q.isNotEmpty()) shelf.edit { it.rememberSearch(q) }
        moreBusy = false
        searchError = false
        finding = false
        if (continueCurrent) return
        if (!more) {
            corrected = ""
            hints = emptyList()
        }
        if (!more) results = MusicSource.Results(emptyList(), null)
        if (q.isEmpty()) return
        lookup = viewModelScope.launch {
            if (more) moreBusy = true else finding = true
            try {
                if (!confirm) delay(180)
                val live = if (!more && !testing) {
                    async {
                        app.source.hints(q).also {
                            ensureActive()
                            hints = it
                        }
                    }
                } else {
                    null
                }
                var found = app.source.search(q, tail, category)
                if (!more) {
                    val lib = shelf.data.value
                    val suggestions = live?.await().orEmpty() + (if (lib.learn) lib.searches else emptyList()) + singers + genres + moods + languages + (app.station.value + lib.hearts).flatMap { listOf(it.title, it.artist) }
                    val suggestion = withContext(Dispatchers.Default) { correction(q, suggestions) }
                    if (suggestion != null) {
                        corrected = suggestion
                        if (found.tracks.isEmpty() && found.collections.isEmpty()) found = app.source.search(suggestion, null, category)
                    }
                }
                ensureActive()
                lastResult = q
                results = if (!more) found else MusicSource.Results((results.tracks + found.tracks).distinctBy { it.id }, found.tail, (results.collections + found.collections).distinctBy { it.id })
            } catch (e: Exception) {
                ensureActive()
                searchError = true
            } finally {
                if (isActive) {
                    finding = false
                    moreBusy = false
                }
            }
        }
    }
    private var lastResult = ""
    fun setSeed(t: Track?) {
        orbitJob?.cancel()
        focus = t
        orbitPool = emptyList()
        orbitError = false
        orbitLoading = false
        if (t == null) return
        orbitJob = viewModelScope.launch {
            orbitLoading = true
            try {
                val next = app.source.neighbors(t.id)
                ensureActive()
                orbitPool = next
            } catch (e: Exception) {
                ensureActive()
                orbitError = true
            } finally {
                if (isActive) orbitLoading = false
            }
        }
    }
    fun around(t: Track) {
        setSeed(t)
        go(Page.Orbit)
    }
    fun menu(t: Track) {
        chosen = t
        sheet = DialogType.TrackActions
    }
    fun save(list: List<Track>) {
        if (list.isEmpty()) return
        saveSongs = list.distinctBy { it.id }
        sheet = DialogType.Save
    }
    private fun use(block: (MediaController) -> Unit) {
        val p = player
        if (p == null) {
            pending = block
            if (linkFailed) connect()
        } else {
            block(p)
        }
    }
    fun play(t: Track, selection: List<Track> = listOf(t), expand: Boolean = true) {
        if (!ready(t)) {
            info = "Offline · Only downloads can play"
            return
        }
        if (page == Page.Search && query.isNotBlank()) {
            val q = query
            shelf.edit { it.rememberSearch(q) }
        }
        use { p ->
            val songs = selection.filter { ready(it) }.distinctBy { it.id }.ifEmpty { listOf(t) }
            val at = songs.indexOfFirst { it.id == t.id }.coerceAtLeast(0)
            app.playbackError.value = null
            p.setMediaItems(songs.map { it.media() }, at, 0L)
            p.prepare()
            p.play()
            sync(p)
            if (expand) go(Page.Player)
        }
    }
    fun appendDiscover(songs: List<Track>, resume: Boolean, original: String?) {
        if (songs.isEmpty() && !resume) return
        use { p ->
            val start = p.currentMediaItemIndex + 1
            val insert = (start until p.mediaItemCount).firstOrNull { p.getMediaItemAt(it).picked() } ?: p.mediaItemCount
            val seen = p.items().map { it.mediaId }.toSet()
            val extra = songs.filter { it.id !in seen }.distinctBy { it.id }.map { it.media() }
            if (extra.isNotEmpty()) p.addMediaItems(insert, extra)
            if (resume && p.currentMediaItem?.mediaId == original && (connected() || app.vault.has(original.orEmpty()))) p.play()
        }
    }
    fun add(t: Track, next: Boolean) {
        if (!ready(t)) {
            info = "Offline · Only downloads can play"
            return
        }
        if (queue.isEmpty()) {
            play(t)
            return
        }
        use { p ->
            val at = p.currentMediaItemIndex
            if (p.currentMediaItem?.mediaId == t.id) {
                info = "Already playing"
                return@use
            }
            val existing = (at + 1 until p.mediaItemCount).firstOrNull { p.getMediaItemAt(it).mediaId == t.id }
            if (existing != null) p.removeMediaItem(existing)
            val dest = if (next) at + 1 else (at + 1 until p.mediaItemCount).firstOrNull { p.getMediaItemAt(it).picked() } ?: p.mediaItemCount
            p.addMediaItem(dest, t.media())
            info = if (next) "Playing next" else "Added to queue"
        }
    }
    fun toggle() = use { p ->
        if (running) {
            p.pause()
        } else {
            app.playbackError.value = null
            if (!connected() && !app.vault.has(p.currentMediaItem?.mediaId.orEmpty())) {
                info = "Offline · Only downloads can play"
                return@use
            }
            if (p.playbackState == Player.STATE_ENDED) p.seekTo(0)
            if (p.playbackState == Player.STATE_IDLE) p.prepare()
            p.play()
        }
    }
    fun step(forward: Boolean) = use { p ->
        if (forward) {
            val next = safeNext(p)
            if (next < 0) return@use
            p.seekToDefaultPosition(next)
        } else if (p.currentPosition > 4000 || !p.hasPreviousMediaItem()) {
            p.seekTo(0)
        } else {
            if (connected()) p.seekToPreviousMediaItem() else (p.currentMediaItemIndex - 1 downTo 0).firstOrNull { app.vault.has(p.getMediaItemAt(it).mediaId) }?.let { p.seekToDefaultPosition(it) } ?: p.seekTo(0)
        }
        if (p.playbackState == Player.STATE_IDLE) p.prepare()
        p.play()
    }
    fun jump(i: Int) = use { p ->
        if (i in 0 until p.mediaItemCount && ready(p.getMediaItemAt(i).track())) {
            p.seekToDefaultPosition(i)
            if (p.playbackState == Player.STATE_IDLE) p.prepare()
            p.play()
        }
    }
    fun repeat() = use { p ->
        p.repeatMode = when (p.repeatMode) {
            Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ONE
            Player.REPEAT_MODE_ONE -> Player.REPEAT_MODE_ALL
            else -> Player.REPEAT_MODE_OFF
        }
        info = when (p.repeatMode) {
            1 -> "Repeating one"
            2 -> "Repeating queue"
            else -> "Repeat off"
        }
    }
}
