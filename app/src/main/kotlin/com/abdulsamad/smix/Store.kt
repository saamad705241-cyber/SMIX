/* Copyright (C) 2026 Abdul Samad. SPDX-License-Identifier: GPL-3.0-only */
package com.abdulsamad.smix

import android.app.Application
import android.content.Context
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.*
import org.json.JSONArray
import org.json.JSONObject

class Smix : Application() {
    var sessionId = 0
    var following = false
    val options by lazy { Options(this) }
    val net by lazy { Connectivity(this) }
    val vault by lazy { Vault(this) }
    val shelf by lazy { Store(this) }
    val source by lazy { MusicSource(this) }
    val playbackError = MutableStateFlow<String?>(null)
    val mixError = MutableStateFlow(false)
    val sleepEnd = MutableStateFlow(0L)
    val signal = MutableStateFlow(0)
    val tint = MutableStateFlow(0xffd5aeff.toInt())
    val station = MutableStateFlow<List<Track>>(emptyList())
}

internal fun Track.toRecord() = JSONArray().put(id).put(title).put(artist).put(image).put(seconds).put(tags)
internal fun JSONArray.track() = Track(getString(0), getString(1), getString(2), getString(3), optInt(4), optString(5, ""))
internal fun JSONArray.songs() = List(length()) { getJSONArray(it).track() }
internal fun List<Track>.records() = JSONArray().also { a -> forEach { a.put(it.toRecord()) } }

internal fun Library.encode() = JSONObject().apply {
    put("hearts", hearts.records())
    put("log", JSONArray().also { a -> events.forEach { a.put(JSONArray().put(it.song.toRecord()).put(it.at).put(it.skipped)) } })
    put("queries", JSONArray(searches))
    put("trails", JSONArray().also { a -> trails.forEach { a.put(JSONArray().put(it.name).put(it.songs.records())) } })
    put("learn", learn)
    put("smart", smart)
    put("calm", calm)
    put("economy", economy)
    put("stamps", stamps.records())
}.toString()

internal fun decode(value: String): Library {
    val o = JSONObject(value)
    val log = o.getJSONArray("log")
    val queries = o.getJSONArray("queries")
    val trails = o.getJSONArray("trails")
    return Library(
        o.getJSONArray("hearts").songs(),
        List(log.length()) { i -> log.getJSONArray(i).let { Listen(it.getJSONArray(0).track(), it.getLong(1), it.getBoolean(2)) } },
        List(queries.length()) { queries.getString(it) },
        List(trails.length()) { i -> trails.getJSONArray(i).let { Trail(it.getString(0), it.getJSONArray(1).songs()) } },
        o.optBoolean("learn", true),
        o.optBoolean("smart", true),
        o.optBoolean("calm"),
        o.optBoolean("economy"),
        o.optJSONArray("stamps")?.songs()?.filter { it.trusted() }?.takeLast(2500).orEmpty()
    )
}

class Store(context: Context) {
    private val disk = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val prefs = context.getSharedPreferences("smix_orbits_v1", Context.MODE_PRIVATE)
    private val changes = Channel<Library>(Channel.CONFLATED)
    private val state = MutableStateFlow(Library())
    val data = state.asStateFlow()
    val loaded = CompletableDeferred<Unit>()
    val writeFailed = MutableStateFlow(false)
    private val waiting = mutableListOf<(Library) -> Library>()
    init {
        disk.launch {
            val raw = prefs.getString("library", null)
            val saved = raw?.let { runCatching { decode(it) }.getOrNull() }
            if (raw != null && saved == null) {
                prefs.edit().putString("backup", raw).commit()
                writeFailed.value = true
            }
            synchronized(waiting) {
                state.value = waiting.fold(saved ?: Library()) { acc, f -> f(acc) }
                if (waiting.isNotEmpty()) changes.trySend(state.value)
                waiting.clear()
                loaded.complete(Unit)
            }
            for (next in changes) {
                writeFailed.value = !runCatching {
                    prefs.edit().putString("library", next.encode()).commit()
                }.getOrDefault(false)
            }
        }
    }
    fun edit(block: (Library) -> Library) {
        synchronized(waiting) {
            if (!loaded.isCompleted) {
                waiting.add(block)
                return
            }
            val next = block(state.value)
            if (next != state.value) {
                state.value = next
                changes.trySend(next)
            }
        }
    }
    fun heart(track: Track) = edit { p ->
        p.copy(hearts = if (p.hearts.any { it.id == track.id }) p.hearts.filterNot { it.id == track.id } else listOf(track) + p.hearts)
    }
    suspend fun cached(): List<Track> = withContext(Dispatchers.IO) {
        runCatching { JSONArray(prefs.getString("catalog", "[]")).songs() }.getOrDefault(emptyList())
    }
    fun cache(songs: List<Track>) {
        disk.launch { prefs.edit().putString("catalog", songs.take(100).records().toString()).apply() }
    }
}
