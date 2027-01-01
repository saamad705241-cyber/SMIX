/* Copyright (C) 2027 Abdul Samad. SPDX-License-Identifier: GPL-3.0-only */
package com.abdulsamad.smix

import android.app.*
import android.content.*
import android.net.*
import androidx.compose.runtime.*
import androidx.media3.datasource.*
import java.io.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import okhttp3.OkHttpClient
import org.json.*

/** Small UI preferences, kept separate from the original 2.0 library. */
class Options(ctx: Context) {
    val prefs = ctx.getSharedPreferences("smix_setup", 0)
    private val values = mutableStateMapOf<String, String>().apply { prefs.all.forEach { (k, v) -> put(k, v.toString()) } }
    fun get(key: String, fallback: String = "") = values[key] ?: fallback
    fun on(key: String, fallback: Boolean = false) = get(key, fallback.toString()) == "true"
    fun set(key: String, v: Any) {
        values[key] = v.toString()
        prefs.edit().putString(key, v.toString()).apply()
    }
}
fun Context.connected(): Boolean {
    val m = getSystemService(ConnectivityManager::class.java)
    val c = m.getNetworkCapabilities(m.activeNetwork)
    return c?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true && c.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
}
class Connectivity(private val app: Smix) {
    val status = MutableStateFlow(app.connected())
    init {
        val cm = app.getSystemService(ConnectivityManager::class.java)
        cm.registerDefaultNetworkCallback(object : ConnectivityManager.NetworkCallback() {
            override fun onLost(network: Network) {
                status.value = app.connected()
            }
            override fun onCapabilitiesChanged(network: Network, c: NetworkCapabilities) {
                status.value = app.connected()
            }
        })
    }
}

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
class Vault(private val app: Smix) {
    private val folder = File(app.filesDir, "offline").apply { mkdirs() }
    private val work = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val jobs = mutableMapOf<String, Job>()
    private val http = OkHttpClient()
    val busy = MutableStateFlow(setOf<String>())
    val songs = MutableStateFlow(emptyList<Track>())
    val notice = MutableStateFlow<String?>(null)
    private fun safe(id: String) = id.matches(Regex("[a-zA-Z0-9_-]{1,96}"))
    fun file(id: String) = File(folder, if (safe(id)) "$id.audio" else "invalid")
    fun has(id: String) = file(id).length() > 0
    private fun index(id: String) = File(folder, "$id.json")
    init {
        work.launch {
            val list = folder.listFiles().orEmpty().filter { it.extension == "json" }.sortedByDescending { it.lastModified() }.mapNotNull { f ->
                runCatching { JSONArray(f.readText()).track().takeIf { it.id == f.nameWithoutExtension && has(it.id) } }.getOrNull()
            }
            songs.update { (it + list).distinctBy { t -> t.id } }
        }
    }
    fun remove(t: Track) {
        if (!safe(t.id)) return
        work.launch {
            if (file(t.id).delete() || !has(t.id)) {
                index(t.id).delete()
                songs.update { a -> a.filterNot { it.id == t.id } }
                notice.value = "Download removed"
            } else {
                notice.value = "Unable to remove download"
            }
        }
    }
    fun cancel(id: String) {
        synchronized(jobs) { jobs[id]?.cancel() }
    }
    fun download(t: Track) {
        if (!safe(t.id) || has(t.id)) return
        if (!app.net.status.value) {
            notice.value = "Connect to download music"
            return
        }
        synchronized(jobs) {
            if (t.id in jobs) return
            busy.update { it + t.id }
            val j = work.launch(start = CoroutineStart.LAZY) {
                val tmp = File(folder, t.id + ".partial")
                val meta = File(folder, t.id + ".meta")
                val pipe = StreamPipe(app, http)
                try {
                    val expected = pipe.open(DataSpec(Uri.parse("smix://save/" + t.id)))
                    val buf = ByteArray(65536)
                    var done = 0L
                    tmp.outputStream().buffered().use { out ->
                        while (true) {
                            ensureActive()
                            val n = pipe.read(buf, 0, buf.size)
                            if (n < 0) break
                            out.write(buf, 0, n)
                            done += n
                        }
                    }
                    ensureActive()
                    if (done == 0L || (expected >= 0 && expected != done)) throw EOFException()
                    meta.writeText(t.toRecord().toString())
                    if (!meta.renameTo(index(t.id)) || !tmp.renameTo(file(t.id))) throw IOException()
                    songs.update { listOf(t) + it.filterNot { s -> s.id == t.id } }
                    notice.value = "Downloaded " + t.title
                    if (app.options.on("downloadNotice", true)) {
                        runCatching {
                            val m = app.getSystemService(NotificationManager::class.java)
                            if (android.os.Build.VERSION.SDK_INT >= 26) m.createNotificationChannel(NotificationChannel("offline", "Downloads", NotificationManager.IMPORTANCE_LOW))
                            val b = if (android.os.Build.VERSION.SDK_INT >= 26) Notification.Builder(app, "offline") else Notification.Builder(app)
                            m.notify(t.id.hashCode(), b.setSmallIcon(R.drawable.signal).setAutoCancel(true).setContentTitle("Available offline").setContentText(t.title).setContentIntent(PendingIntent.getActivity(app, 1, Intent(app, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)).build())
                        }
                    }
                } catch (e: CancellationException) {
                    notice.value = "Download cancelled"
                } catch (e: Exception) {
                    notice.value = "Download failed. Check storage and connection."
                } finally {
                    runCatching { pipe.close() }
                    tmp.delete()
                    meta.delete()
                    synchronized(jobs) { jobs.remove(t.id) }
                    busy.update { it - t.id }
                }
            }
            jobs[t.id] = j
            j.start()
        }
    }
}

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
class SongData(private val app: Smix, private val client: OkHttpClient) : DataSource {
    private var delegate: DataSource? = null
    private val observers = mutableListOf<TransferListener>()
    override fun addTransferListener(listener: TransferListener) {
        observers.add(listener)
    }
    override fun getUri() = delegate?.uri
    override fun read(buffer: ByteArray, offset: Int, length: Int) = delegate!!.read(buffer, offset, length)
    override fun close() {
        delegate?.close()
        delegate = null
    }
    override fun open(spec: DataSpec): Long {
        val id = spec.uri.lastPathSegment ?: throw IOException()
        val offline = app.vault.has(id)
        if (!offline && !app.net.status.value) throw IOException("Only downloads are available offline")
        val source: DataSource = if (offline) FileDataSource() else StreamPipe(app, client)
        delegate = source
        observers.forEach(source::addTransferListener)
        return source.open(if (offline) spec.withUri(Uri.fromFile(app.vault.file(id))) else spec)
    }
}
