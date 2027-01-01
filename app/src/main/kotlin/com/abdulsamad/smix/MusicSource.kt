/* Copyright (C) 2026 Abdul Samad. SPDX-License-Identifier: GPL-3.0-only */
package com.abdulsamad.smix

import android.content.Context
import com.metrolist.innertubex.InnerTube
import com.metrolist.innertubex.extraction.*
import com.metrolist.innertubex.extraction.potoken.WebViewTokenProvider
import com.metrolist.innertubex.pages.*
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.statement.bodyAsText
import io.ktor.serialization.kotlinx.json.json
import java.io.IOException
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.Json

// Public music-source boundary. Nothing from the upstream UI, feature modules or queue enters SMIX.
class MusicSource(private val context: Context) {
    private val tube by lazy {
        InnerTube(
            HttpClient(OkHttp) {
                install(ContentNegotiation) {
                    json(
                        Json {
                            ignoreUnknownKeys = true
                            explicitNulls = false
                            isLenient = true
                        }
                    )
                }
                install(HttpTimeout) {
                    connectTimeoutMillis = 9000
                    requestTimeoutMillis = 18000
                    socketTimeoutMillis = 14000
                }
            }
        )
    }
    private val resolver by lazy { YouTubeStreams(tube, tokenProvider = WebViewTokenProvider(context)) }
    private fun List<YTItem>.tracks() = filterIsInstance<SongItem>().filter { it.id.isNotBlank() && it.title.isNotBlank() }
        .map {
            Track(
                it.id,
                it.title,
                it.artists.joinToString(", ") { ref -> ref.name },
                it.thumbnail.orEmpty().replace(Regex("=w[0-9]+-h[0-9]+"), "=w640-h640"),
                it.durationSeconds ?: 0
            )
        }.distinctBy { it.id }

    suspend fun front() = withContext(Dispatchers.IO) {
        configureLocale()
        val home = try {
            tube.home().sections.flatMap { it.items }.tracks()
        } catch (e: Exception) {
            ensureActive()
            emptyList()
        }
        if (home.size >= 12) {
            home
        } else {
            val chart = try {
                tube.charts().sections.flatMap { it.items }.tracks()
            } catch (e: Exception) {
                ensureActive()
                emptyList()
            }
            (home + chart).distinctBy { it.id }.ifEmpty {
                val local = java.util.Locale.getDefault()
                tube.searchPage(listOf(local.displayCountry, local.displayLanguage, "top songs").joinToString(" "), SearchFilter.SONGS).items.tracks()
            }
        }.also { if (it.isEmpty()) throw IOException("No songs available") }
    }

    suspend fun hints(query: String): List<String> = withContext(Dispatchers.IO) {
        try {
            withTimeoutOrNull(1800) {
                val response = tube.getSearchSuggestions(com.metrolist.innertubex.models.YouTubeClient.WEB_REMIX, query).bodyAsText()
                val result = linkedSetOf<String>()
                fun parse(node: Any?) {
                    when (node) {
                        is org.json.JSONObject -> {
                            node.optJSONObject("searchEndpoint")?.optString("query")?.let { result.add(it) }
                            node.keys().forEach { parse(node.opt(it)) }
                        }

                        is org.json.JSONArray -> for (i in 0 until node.length())parse(node.opt(i))
                    }
                }
                parse(org.json.JSONObject(response))
                result.toList()
            }.orEmpty().filter { it.isNotBlank() && !it.equals(query, true) }.distinct().take(5)
        } catch (e: Exception) {
            ensureActive()
            emptyList()
        }
    }
    private val artistLock = Mutex()
    private var stars = emptyList<ArtistItem>()
    private var updated = 0L
    suspend fun artists(query: String = ""): List<ArtistItem> = withContext(Dispatchers.IO) {
        fun clean(items: List<YTItem>) = items.filterIsInstance<ArtistItem>().filter {
            it.id.isNotBlank() && !it.thumbnail.isNullOrBlank() && it.title.isNotBlank() && !Regex("""(?i)\b(records|label|channel|entertainment|films|productions|vevo|topic|t-series|zee music|music company|tips music|sony music|saregama|soundtracks?)\b""").containsMatchIn(it.title + " " + it.subtitle.orEmpty())
        }.distinctBy { it.id }.distinctBy { it.title.lowercase().filter(Char::isLetterOrDigit) }
        suspend fun find(name: String) = try {
            clean(tube.searchPage(name, SearchFilter.ARTISTS).items)
        } catch (e: Exception) {
            ensureActive()
            emptyList()
        }
        if (query.isNotBlank()) return@withContext find(query)
        artistLock.withLock {
            if (stars.isNotEmpty() && android.os.SystemClock.elapsedRealtime() - updated < 1800000) return@withLock stars
            val chart = try {
                tube.charts().sections.flatMap { it.items }
            } catch (e: Exception) {
                ensureActive()
                emptyList()
            }
            val direct = clean(chart)
            val names = chart.filterIsInstance<SongItem>().flatMap { it.artists }.map { it.name }.distinct().filter { n -> direct.none { it.title.equals(n, true) } }.take((12 - direct.size).coerceAtLeast(0))
            val extra = names.chunked(4).flatMap { batch -> batch.map { name -> async { find(name).firstOrNull { it.title.equals(name, true) } } }.awaitAll().filterNotNull() }
            val result = clean(direct + extra).take(20)
            if (result.isNotEmpty()) {
                stars = result
                updated = android.os.SystemClock.elapsedRealtime()
            }
            stars
        }
    }
    data class Results(val tracks: List<Track>, val tail: PageContinuation?, val collections: List<YTItem> = emptyList())
    suspend fun search(q: String, tail: PageContinuation? = null, kind: String = "Songs"): Results = withContext(Dispatchers.IO) {
        configureLocale()
        val filter = when (kind) {
            "Albums" -> SearchFilter.ALBUMS
            "Artists" -> SearchFilter.ARTISTS
            "Playlists" -> SearchFilter.COMMUNITY_PLAYLISTS
            "Videos" -> SearchFilter.VIDEOS
            else -> SearchFilter.SONGS
        }
        val (items, next) = if (tail == null) tube.searchPage(q, filter).let { it.items to it.continuation } else tube.moreSearchResults(tail).let { it.items to it.continuation }
        val tags = traits(Track("", q, "", "")).joinToString(" ")
        val songs = items.tracks().map { it.copy(tags = tags) }
        Results(songs, next?.takeUnless { it == tail }, items.filter { it is ArtistItem || it is AlbumItem || it is PlaylistItem })
    }
    suspend fun openGroup(entry: YTItem): List<Track> = withContext(Dispatchers.IO) {
        when (entry) {
            is AlbumItem -> tube.albumPage(entry.id)?.songs.orEmpty().tracks()
            is ArtistItem -> tube.artistPage(entry.id)?.sections.orEmpty().flatMap { it.items }.tracks()
            is PlaylistItem -> tube.playlistPage(entry.playlistId)?.items?.items.orEmpty().tracks()
            else -> emptyList()
        }.ifEmpty { if (entry is ArtistItem) search(entry.title).tracks.filter { it.artist.contains(entry.title, true) } else emptyList() }
    }
    suspend fun continueFrom(seed: Track): List<Track> = supervisorScope {
        val tags = traits(seed).filter { it in languages || it in moods }
        val context = tags.joinToString(" ")
        val queries = if (tags.isEmpty()) emptyList() else listOf(seed.lead + " " + context + " songs", "top " + context + " songs")
        (queries + listOf("")).map { q ->
            async {
                try {
                    withTimeoutOrNull(8000) { if (q.isBlank()) neighbors(seed.id) else search(q).tracks }.orEmpty()
                } catch (e: Exception) {
                    ensureActive()
                    emptyList()
                }
            }
        }.awaitAll().flatten().distinctBy { it.id }
    }
    suspend fun trending(): List<Track> = withContext(Dispatchers.IO) {
        tube.charts().sections.flatMap { it.items }.tracks().ifEmpty { search("trending songs").tracks }
    }
    suspend fun neighbors(id: String) = withContext(Dispatchers.IO) {
        tube.watchQueue(videoId = id, playlistId = "RDAMVM" + id).items.items.tracks().filterNot { it.id == id }
    }

    private data class Grant(val playable: PlayableStream, val until: Long, val economy: Boolean)
    private val cache = android.util.LruCache<String, Grant>(6)
    private val bad = android.util.LruCache<String, String>(8)
    private val gates = List(11) { Mutex() }
    fun invalidate(id: String) {
        cache.remove(id)?.let { bad.put(id, it.playable.stream.profileId) }
    }
    suspend fun resolve(id: String, economy: Boolean): PlayableStream = withContext(Dispatchers.IO) {
        gates[(id.hashCode() and Int.MAX_VALUE) % gates.size].withLock {
            val now = System.currentTimeMillis()
            val cached = cache.get(id)
            if (cached != null && cached.economy == economy && cached.until > now) return@withLock cached.playable
            val excluded = setOfNotNull(bad.remove(id))
            val stream = withTimeout(30000) {
                resolver.resolve(
                    id,
                    ContentHints().withStreamCapabilities(allowHls = false),
                    if (economy) AudioQuality.LOW else AudioQuality.AUTO,
                    excluded
                )
            }
            val until = minOf(stream.stream.expiresAt?.toEpochMilliseconds()?.minus(60000L) ?: Long.MAX_VALUE, now + 900000)
            cache.put(id, Grant(stream, until, economy))
            stream
        }
    }
    private fun configureLocale() {
        val opts = (context as Smix).options
        tube.locale = com.metrolist.innertubex.models.YouTubeLocale(regions[opts.get("region", "India")] ?: "IN", if (opts.get("language") == "हिन्दी") "hi" else "en")
    }
    suspend fun words(id: String): List<LyricLine> = withContext(Dispatchers.IO) {
        val timed = try {
            tube.syncedLyricsForVideo(id)?.lines.orEmpty()
        } catch (e: Exception) {
            ensureActive()
            emptyList()
        }
        timed.ifEmpty { tube.lyricsForVideo(id)?.text.orEmpty().lines().filter { it.isNotBlank() }.map { LyricLine(it, -1, -1) } }
    }
    suspend fun alignment(m: Movie): Long? = coroutineScope {
        suspend fun times(id: String) = try {
            tube.syncedLyricsForVideo(id)?.lines.orEmpty()
        } catch (e: Exception) {
            currentCoroutineContext().ensureActive()
            emptyList()
        }
        val original = async { times(m.song) }
        val upload = async { times(m.id) }
        lyricOffset(original.await(), upload.await())
    }
    suspend fun movie(t: Track): Movie? = withContext(Dispatchers.IO) {
        val tried = mutableSetOf<String>()
        for (suffix in listOf("", " official music video")) {
            val hits = try {
                tube.searchPage(t.title + " " + t.artist + suffix, SearchFilter.VIDEOS).items.filterIsInstance<SongItem>()
            } catch (e: Exception) {
                ensureActive()
                continue
            }
            val matched = hits.filter { it.musicVideoType == "MUSIC_VIDEO_TYPE_OMV" && !Regex("""(?i)\b(lyric[s]?|lyrical|visualizer|audio only|official audio)\b""").containsMatchIn(it.title) && (it.id == t.id || sameRecording(t, it.title, it.artists.map { a -> a.name }, it.durationSeconds ?: 0)) }
                .sortedByDescending {
                    when {
                        it.id == t.id -> 4
                        it.musicVideoType == "MUSIC_VIDEO_TYPE_OMV" -> 3
                        it.title.contains("official", true) -> 2
                        else -> 1
                    }
                }
            for (candidate in matched) {
                if (!tried.add(candidate.id)) continue
                val grant = try {
                    withTimeoutOrNull(9500) { resolver.resolve(candidate.id, ContentHints(wantVideo = true, maxVideoHeight = 720).withStreamCapabilities(allowHls = false), AudioQuality.AUTO, emptySet()) }
                } catch (e: Exception) {
                    ensureActive()
                    null
                } ?: continue
                val ready = when (grant) {
                    is PlayableStream.Direct -> grant.videoUrl != null || grant.stream.mimeType?.startsWith("video/") == true
                    is PlayableStream.Sabr -> grant.videoVariants.isNotEmpty() || grant.stream.videoItag != null
                    else -> false
                }
                if (ready) return@withContext Movie(t.id, candidate.id, grant, (candidate.durationSeconds ?: t.seconds) - t.seconds)
            }
        }
        null
    }
}
internal fun sameRecording(t: Track, title: String, artists: List<String>, seconds: Int): Boolean {
    fun clean(s: String) = s.lowercase().replace(Regex("""\b(official|lyric[s]?|lyrical|music video|video|audio|hd|4k|full song|visualizer)\b"""), " ").replace(Regex("""[^\p{L}\p{M}\p{N}]+"""), " ").trim()
    val name = clean(t.title)
    val lead = clean(t.lead)
    val upload = clean(title)
    if (name.isBlank() || lead.isBlank() || t.seconds <= 0 || seconds <= 0 || kotlin.math.abs(seconds - t.seconds) > minOf(90, t.seconds / 2)) return false
    return artists.any { clean(it) == lead } && upload in setOf(name, "$name $lead", "$lead $name")
}
data class Movie(val song: String, val id: String, val grant: PlayableStream, val extra: Int)

// Ignore repeated chorus lines. Multiple independent timestamps must agree.
internal fun lyricOffset(audio: List<LyricLine>, film: List<LyricLine>): Long? {
    fun unique(lines: List<LyricLine>) = lines.filter { it.startMillis >= 0 }.groupBy { it.text.lowercase().filter(Char::isLetterOrDigit) }.filter { it.key.length >= 5 && it.value.size == 1 }.mapValues { it.value.single().startMillis }
    val video = unique(film)
    val differences = unique(audio).mapNotNull { (key, start) -> video[key]?.minus(start) }.sorted()
    if (differences.size < 3) return null
    val median = differences[differences.size / 2]
    return median.takeIf { kotlin.math.abs(it) < 95000 && differences.count { v -> kotlin.math.abs(v - median) < 1100 } * 3 >= differences.size * 2 }
}
