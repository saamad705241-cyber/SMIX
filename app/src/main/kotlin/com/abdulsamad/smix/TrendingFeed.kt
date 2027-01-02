/* Copyright (C) 2027 Abdul Samad. SPDX-License-Identifier: GPL-3.0-only */
package com.abdulsamad.smix

import android.content.Context
import android.util.AtomicFile
import java.io.File
import java.io.IOException
import java.time.Instant
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject

internal const val TRENDING_FEED = "https://raw.githubusercontent.com/saamad705241-cyber/SMIX/main/data/trending.json"
internal data class ChartEntry(val id: String, val title: String, val artist: String, val rank: Int, val movement: Int?, val released: String)
internal data class ChartTab(val name: String, val source: String, val entries: List<ChartEntry>)
internal data class ChartSnapshot(val updated: Instant, val tabs: List<ChartTab>)
internal fun parseChart(raw: String): ChartSnapshot {
    val json = JSONObject(raw)
    require(json.getInt("schema") == 1)
    val updated = Instant.parse(json.getString("updatedAt"))
    require(updated <= Instant.now().plusSeconds(600))
    val tabs = listOf("top" to "Top in India", "new" to "New & Hot", "reels" to "Viral on Reels").map { (key, name) ->
        val obj = json.getJSONObject(key)
        val list = obj.getJSONArray("songs")
        require(list.length() <= 100)
        val entries = List(list.length()) { i ->
            val e = list.getJSONObject(i)
            ChartEntry(e.getString("id"), e.getString("title"), e.getString("artist"), e.getInt("rank"), if (e.isNull("movement")) null else e.getInt("movement"), e.optString("releaseDate"))
        }
        require(entries.all { it.id.isNotBlank() && it.title.isNotBlank() && it.artist.isNotBlank() && it.rank in 1..100 })
        require(entries.distinctBy { it.id }.size == entries.size)
        require(entries.distinctBy { it.rank }.size == entries.size)
        ChartTab(name, obj.getString("source"), entries)
    }
    require(tabs.first().entries.isNotEmpty())
    return ChartSnapshot(updated, tabs.filter { it.name != "Viral on Reels" || it.entries.isNotEmpty() })
}

private fun chartWords(s: String) = java.text.Normalizer.normalize(s, java.text.Normalizer.Form.NFKC)
    .lowercase(java.util.Locale.ROOT).replace(Regex("[^\\p{L}\\p{N}]+"), " ").trim()
internal fun chartMatch(entry: ChartEntry, song: Track): Boolean {
    // Do not trade accuracy for more rows: different mixes/versions and ambiguous artist names are skipped.
    fun title(s: String) = chartWords(s.replace(Regex("(?i)\\s*\\(?from\\s+[\"“].*"), "").replace(Regex("(?i)\\s*\\((official audio|official video)\\)"), ""))
    fun artists(s: String) = s.split(Regex("(?i)\\s*(?:,|&|feat\\.?|featuring|\\s+and\\s+)\\s*")).map(::chartWords).filter { it.isNotBlank() }.toSet()
    val expected = artists(entry.artist)
    val actual = artists(song.artist)
    return title(entry.title) == title(song.title) && expected.isNotEmpty() && actual.containsAll(expected)
}

internal class TrendingFeed(context: Context, private val music: MusicSource) {
    private val data = AtomicFile(File(context.filesDir, "trending-feed.json"))
    private val matches = AtomicFile(File(context.filesDir, "trending-matches.json"))
    private companion object { val lock = Mutex(); val download = Mutex() }
    private val http = OkHttpClient.Builder().callTimeout(20, TimeUnit.SECONDS).build()
    suspend fun cached(): ChartSnapshot? = withContext(Dispatchers.IO) { runCatching { parseChart(data.readFully().toString(Charsets.UTF_8)) }.getOrNull() }
    suspend fun refresh(): ChartSnapshot = withContext(Dispatchers.IO) {
        http.newCall(Request.Builder().url(TRENDING_FEED).build()).execute().use { response ->
            if (!response.isSuccessful) throw IOException("Chart update is temporarily unavailable.")
            val body = response.body
            val bytes = body.byteStream().use { stream ->
                val out = java.io.ByteArrayOutputStream()
                val buffer = ByteArray(8192)
                while (out.size() <= 1_000_000) {
                    val n = stream.read(buffer)
                    if (n < 0) break
                    out.write(buffer, 0, n)
                }
                out.toByteArray()
            }
            if (bytes.size > 1_000_000) throw IOException("Invalid chart response")
            val parsed = parseChart(bytes.toString(Charsets.UTF_8))
            return@use download.withLock {
            val old = cached()
            if (old != null && parsed.updated < old.updated) return@withLock old
            write(data, bytes)
            parsed
            }
        }
    }
    suspend fun saved(entry: ChartEntry): Track? = withContext(Dispatchers.IO) {
        val key = entry.id + "|" + entry.title + "|" + entry.artist
        lock.withLock { readMatches().optJSONArray(key)?.let { runCatching { it.track() }.getOrNull() } }?.takeIf { chartMatch(entry, it) }
    }
    suspend fun match(entry: ChartEntry): Track? = withContext(Dispatchers.IO) {
        val key = entry.id + "|" + entry.title + "|" + entry.artist
        val saved = lock.withLock { readMatches().optJSONArray(key)?.let { runCatching { it.track() }.getOrNull() } }
        if (saved != null && chartMatch(entry, saved)) return@withContext saved
        val song = music.search(entry.title + " " + entry.artist).tracks.firstOrNull { chartMatch(entry, it) } ?: return@withContext null
        lock.withLock {
            val all = readMatches()
            if (all.length() > 500) all.keys().asSequence().take(all.length() - 500).toList().forEach { all.remove(it) }
            all.put(key, song.toRecord())
            write(matches, all.toString().toByteArray())
        }
        song
    }
    private fun readMatches() = runCatching { JSONObject(matches.readFully().toString(Charsets.UTF_8)) }.getOrElse { JSONObject() }
    private fun write(file: AtomicFile, bytes: ByteArray) {
        val stream = file.startWrite()
        try { stream.write(bytes); file.finishWrite(stream) } catch (e: Exception) { file.failWrite(stream); throw e }
    }
}
