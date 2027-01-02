/* Copyright (C) 2026 Abdul Samad. SPDX-License-Identifier: GPL-3.0-only */
package com.abdulsamad.smix

import java.util.Locale
import kotlin.math.*

data class Track @JvmOverloads constructor(val id: String, val title: String, val artist: String, val image: String, val seconds: Int = 0, val tags: String = "") {
    val key get() = (title.trim() + "|" + artist.substringBefore(",")).lowercase(Locale.ROOT)
    val lead get() = artist.substringBefore(",").trim().lowercase(Locale.ROOT)
}
data class Listen(val song: Track, val at: Long, val skipped: Boolean)
data class Trail(val name: String, val songs: List<Track>)
data class Library(
    val hearts: List<Track> = emptyList(),
    val events: List<Listen> = emptyList(),
    val searches: List<String> = emptyList(),
    val trails: List<Trail> = emptyList(),
    val learn: Boolean = true,
    val smart: Boolean = true,
    val calm: Boolean = false,
    val economy: Boolean = false,
    val stamps: List<Track> = emptyList()

) {
    val recent get() = events.filterNot { it.skipped }.map { it.song }.distinctBy { it.id }
    fun knows(t: Track) = learn && (hearts.any { it.id == t.id } || events.any { it.song.id == t.id && !it.skipped })
    fun rememberSearch(q: String) = if (!learn || q.isBlank()) {
        this
    } else {
        copy(searches = (listOf(q.trim().take(128)) + searches.filterNot { it.equals(q.trim(), true) }).take(24))
    }
    fun heard(song: Track, ms: Long, manual: Boolean, now: Long): Library {
        if (!learn || ms < 1200L) return this
        val meaningful = min(30000L, if (song.seconds > 0) song.seconds * 500L else 30000L)
        if (!manual && ms < meaningful) return this
        val skipped = manual && ms < meaningful
        return copy(events = (listOf(Listen(song, now, skipped)) + events).take(350), stamps = if (skipped) stamps else earnStamp(stamps, song))
    }
}

// Only ranks real, playable candidates. A session never inserts a manually queued ID twice.
object Taste {
    private val words = Regex("[^\\p{L}\\p{M}\\p{N}]+")
    private fun tokens(s: String) = s.lowercase(Locale.ROOT).split(words).filter { it.length > 1 }.toSet()
    private data class Option(val track: Track, val score: Double, val known: Boolean)
    fun rank(
        pool: List<Track>,
        profile: Library,
        seed: Track? = null,
        excluded: Set<String> = emptySet(),
        distance: Float = .45f,
        limit: Int = 24,
        now: Long = System.currentTimeMillis(),
        choices: Set<String> = emptySet(),
        continuation: Boolean = false
    ): List<Track> {
        val d = distance.coerceIn(0f, 1f)
        val plays = if (profile.learn) profile.events else emptyList()
        val hearts = if (profile.learn) profile.hearts else emptyList()
        val affinity = mutableMapOf<String, Double>()
        val history = mutableMapOf<String, Double>()
        fun record(t: Track, delta: Double) {
            history[t.id] = (history[t.id] ?: 0.0) + delta
            if (t.lead.isNotEmpty()) affinity[t.lead] = (affinity[t.lead] ?: 0.0) + delta
        }
        plays.forEach { record(it.song, (if (it.skipped) -5.0 else 1.7) * exp(-(now - it.at).coerceAtLeast(0L) / 1209600000.0)) }
        hearts.forEach { record(it, 3.0) }
        val recent = plays.take(9).map { it.song.key }.toSet()
        val skipped = plays.take(24).filter { it.skipped }.map { it.song.id }.toSet()
        val known = hearts.map { it.id }.toSet() + plays.filterNot { it.skipped }.map { it.song.id }
        val queries = if (profile.learn) profile.searches.take(10).map(::tokens) else emptyList()
        val source = tokens(seed?.title.orEmpty() + " " + seed?.artist.orEmpty())
        val session = plays.takeWhile { now - it.at in 0..1800000L }.take(8)
        val memo = mutableMapOf<Track, Set<String>>()
        fun tagsFor(t: Track) = memo.getOrPut(t) { traits(t) }
        val anchor = seed?.let(::tagsFor).orEmpty()
        val candidates = pool.asSequence()
            .filter { it.id.isNotBlank() && it.title.isNotBlank() && it.id != seed?.id && it.key != seed?.key && it.id !in excluded }
            .distinctBy { it.id }.distinctBy { it.key }.take(220).mapIndexed { index, song ->
                val terms = tokens(song.title + " " + song.artist)
                val intent = queries.mapIndexed { n, q ->
                    5.0 * q.count { it in terms } / q.size.coerceAtLeast(1) / (1.0 + n * .4)
                }.maxOrNull() ?: 0.0
                val relation = (if (song.lead.isNotEmpty() && song.lead == seed?.lead) 6.0 else 0.0) + 2.0 * terms.count { it in source }
                val tags = tagsFor(song)
                fun close(t: Track): Double = when {
                    song.lead.isNotBlank() && song.lead == t.lead -> 1.0
                    tags.isNotEmpty() && tagsFor(t).any { it in tags } -> .52
                    else -> 0.0
                }
                val current = session.mapIndexed { i, e -> close(e.song) * (if (e.skipped) -8.0 else 15.0) / (1 + i) }.sum().coerceIn(-14.0, 20.0)
                val last = plays.take(24).filterNot { it.skipped }.maxOfOrNull { close(it.song) } ?: 0.0
                val likes = hearts.take(100).maxOfOrNull(::close) ?: 0.0
                val setup = choices.count { it in tags || it.equals(song.lead, true) }.coerceAtMost(3)
                val context = if (continuation) anchor.count { it in tags } * 14.0 + (if (song.lead == seed?.lead) 22.0 else 0.0) else 0.0
                val score = current + last * 6 + likes * 4 + setup * 1.7 + context + 4.0 / (1 + index * .08) + (history[song.id] ?: 0.0).coerceIn(-9.0, 5.0) +
                    (affinity[song.lead] ?: 0.0).coerceIn(-6.0, 6.0) * (1.0 - d) + relation * (1.1 - d) +
                    intent - (if (song.key in recent) 44.0 else 0.0) - (if (song.id in skipped) 40.0 else 0.0) +
                    (if (song.id !in known) 8 * d else 0f) + ((song.id + (now / 21600000L)).hashCode() and 255) / 360.0
                Option(song, score, song.id in known)
            }.toMutableList()
        val result = ArrayList<Track>()
        val counts = mutableMapOf<String, Int>()
        while (result.size < limit && candidates.isNotEmpty()) {
            val explore = if (d >= .8f) true else result.size % (if (d < .3f) 4 else 3) == 1
            val pick = candidates.maxBy { (t, score, familiar) ->
                score - (if (continuation && result.isNotEmpty() && t.lead == seed?.lead) 42.0 else 0.0) + (if (familiar != explore) 10.0 else 0.0) -
                    (if (t.lead != "" && result.lastOrNull()?.lead == t.lead) 9.0 else 0.0) -
                    (counts[t.lead] ?: 0) * 2.8
            }
            candidates.remove(pick)
            result.add(pick.track)
            if (pick.track.lead.isNotEmpty()) counts[pick.track.lead] = 1 + (counts[pick.track.lead] ?: 0)
        }
        if (continuation && seed != null && result.size > 1) {
            val same = result.filter { it.lead == seed.lead }
            val other = result.filterNot { it.lead == seed.lead }
            return same.take(1) + other + same.drop(1)
        }
        return result
    }
}

val languages = listOf("Hindi", "Punjabi", "Bhojpuri", "English", "Haryanvi", "Tamil", "Telugu", "Bengali", "Marathi", "Kannada", "Malayalam", "Urdu", "Gujarati", "Odia")
val genres = listOf("Bollywood", "Pop", "Rock", "Hip-hop", "Lo-fi", "Devotional", "Classical", "Indie", "Folk", "EDM", "Ghazal", "R&B", "Rap")
val moods = listOf("Party", "Chill", "Romance", "Focus", "Workout", "Sad", "Happy", "Sleep", "Travel")
val singers = listOf("Khesari Lal Yadav", "Pawan Singh", "Shilpi Raj", "Arijit Singh", "Diljit Dosanjh", "Shreya Ghoshal", "Karan Aujla", "Anirudh Ravichander", "A. R. Rahman")
private val catalogue = (languages + genres + moods).associateWith { Regex("""(?<![\p{L}\p{M}])""" + Regex.escape(it.lowercase()) + """(?![\p{L}\p{M}])""") }
fun traits(t: Track): Set<String> {
    val s = (t.title + " " + t.artist + " " + t.tags).lowercase()
    val tags = catalogue.filterValues { it.containsMatchIn(s) }.keys.toMutableSet()
    if (listOf("khesari lal", "pawan singh", "shilpi raj", "खेसारी", "भोजपुरी", "arvind akela").any { s.contains(it) }) {
        tags.removeAll(languages)
        tags.add("Bhojpuri")
    }
    if (tags.none { it in languages }) {
        when {
            s.any { it in 'அ'..'௿' } -> tags.add("Tamil")
            s.any { it in 'అ'..'౿' } -> tags.add("Telugu")
            "bollywood" in s -> tags.add("Hindi")
            "punjabi" in s || "diljit dosanjh" in s || "karan aujla" in s -> tags.add("Punjabi")
        }
    }
    if (tags.none { it in moods }) {
        when {
            listOf("dance", "party", "club mix", "dj mix", "पार्टी").any { s.contains(it) } -> tags.add("Party")
            "romantic" in s || "love song" in s -> tags.add("Romance")
            "lofi" in s || "lo-fi" in s -> tags.add("Chill")
            "heartbreak" in s -> tags.add("Sad")
        }
    }
    return tags
}
fun contextualPool(seed: Track, pool: List<Track>): List<Track> {
    val source = traits(seed)
    return pool.filter { song ->
        val tags = traits(song)
        listOf(languages, moods).all { group -> source.none { it in group } || source.any { it in group && it in tags } }
    }
}

fun correction(q: String, options: List<String>): String? {
    val a = q.trim().lowercase()
    if (a.length !in 4..60) return null
    val limit = if (a.length < 7) 1 else 2
    fun distance(b: String): Int {
        var prev = IntArray(a.length + 1) { it }
        for ((i, c) in b.withIndex()) {
            val row = IntArray(prev.size)
            row[0] = i + 1
            for (j in a.indices)row[j + 1] = minOf(prev[j + 1] + 1, row[j] + 1, prev[j] + if (c == a[j]) 0 else 1)
            prev = row
        }
        return prev.last()
    }
    val hit = options.distinct().filter { abs(it.length - a.length) <= limit }.map { it to distance(it.lowercase()) }.minByOrNull { it.second }
    return hit?.takeIf { it.second in 1..limit }?.first
}

internal fun earnStamp(prior: List<Track>, t: Track): List<Track> {
    val tags = traits(t).filter { it in genres || it in languages }.toMutableSet()
    var newArtist = t.lead.isNotBlank()
    for (s in prior) {
        if (s.lead == t.lead) newArtist = false
        if (tags.isNotEmpty()) tags.removeAll(traits(s))
        if (!newArtist && tags.isEmpty()) return prior
    }
    return if (newArtist || tags.isNotEmpty()) (prior + t).takeLast(2500) else prior
}
