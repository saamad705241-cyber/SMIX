/* Copyright (C) 2026 Abdul Samad. SPDX-License-Identifier: GPL-3.0-only */
@file:OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)

package com.abdulsamad.smix

import android.content.Intent
import android.os.Build
import android.os.SystemClock
import android.util.Base64
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.gestures.detectDragGestures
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
import java.io.*
import java.net.*
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec
import kotlin.math.*
import kotlinx.coroutines.*
import org.json.JSONObject

private const val PORT = 47138
private val random = SecureRandom()
private const val ROOM_FLAGS = Base64.URL_SAFE or Base64.NO_PADDING or Base64.NO_WRAP
internal fun roomKey(code: String): ByteArray? = runCatching {
    require(code.matches(Regex("[a-zA-Z0-9_-]{27}")))
    val data = Base64.decode(code, ROOM_FLAGS)
    require(data.size == 20 && Base64.encodeToString(data, ROOM_FLAGS) == code && InetAddress.getByAddress(data.copyOf(4)).isSiteLocalAddress)
    data
}.getOrNull()
private fun address(): InterfaceAddress = NetworkInterface.getNetworkInterfaces().toList().filter { it.isUp && !it.isLoopback }.sortedByDescending { it.name.startsWith("wlan") }.flatMap { it.interfaceAddresses }.first { it.address is Inet4Address && it.address.isSiteLocalAddress }
private fun InterfaceAddress.contains(ip: InetAddress): Boolean {
    if (ip !is Inet4Address || !ip.isSiteLocalAddress) return false
    val a = address.address
    val b = ip.address
    return (0 until networkPrefixLength.toInt()).all { bit -> (a[bit / 8].toInt() xor b[bit / 8].toInt()) and (128 shr bit % 8) == 0 }
}

// Only exchange track metadata. Each listener resolves and plays its own stream.
internal class RoomWire(socket: Socket, secret: ByteArray) {
    val input = DataInputStream(socket.getInputStream())
    val output = DataOutputStream(socket.getOutputStream())
    val key = SecretKeySpec(secret, 4, 16, "AES")
    fun send(data: JSONObject) {
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.ENCRYPT_MODE, key)
        val bytes = c.doFinal(data.toString().toByteArray())
        require(bytes.size <= 65535 && c.iv.size == 12)
        output.writeShort(bytes.size)
        output.write(c.iv)
        output.write(bytes)
        output.flush()
    }
    fun read(): JSONObject {
        val size = input.readUnsignedShort()
        val iv = ByteArray(12).also { input.readFully(it) }
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, iv))
        return JSONObject(String(c.doFinal(ByteArray(size).also { input.readFully(it) }), Charsets.UTF_8))
    }
}
class RoomLink(private val d: Desk, private val scope: CoroutineScope) {
    var code by mutableStateOf("")
    var host by mutableStateOf(false)
    var busy by mutableStateOf(false)
    var count by mutableIntStateOf(1)
    var error by mutableStateOf("")
    var synced by mutableStateOf(false)
    private var job: Job? = null

    @Volatile private var server: ServerSocket? = null
    private val sockets = java.util.concurrent.CopyOnWriteArraySet<Socket>()
    private val requests = java.util.concurrent.ArrayBlockingQueue<Track>(10)
    fun leave() {
        job?.cancel()
        job = null
        runCatching { server?.close() }
        server = null
        sockets.forEach { runCatching { it.close() } }
        sockets.clear()
        requests.clear()
        busy = false
        code = ""
        count = 1
        host = false
        synced = false
        d.app.following = false
    }
    fun suggest(t: Track) {
        if (host) {
            d.add(t, false)
        } else if (requests.offer(t)) {
            d.info = "Sent to host"
        } else {
            d.info = "Try again in a moment"
        }
    }
    private fun snapshot() = JSONObject().put("tracks", d.queue.drop(d.index).take(12).map { it.track() }.filter { it.trusted() }.records()).put("at", d.player?.currentPosition ?: 0L).put("playing", d.player?.isPlaying == true).put("count", count).put("speed", d.speed.toDouble())
    private fun follow(data: JSONObject, lag: Long) {
        val p = d.player ?: return
        val tracks = data.getJSONArray("tracks").songs()
        require(tracks.size <= 12 && tracks.all { it.trusted() })
        count = data.getInt("count").coerceIn(1, 7)
        if (tracks.isEmpty()) {
            p.pause()
            synced = true
            return
        }
        if (!d.ready(tracks.first())) {
            p.pause()
            synced = false
            return
        }
        val run = data.getBoolean("playing")
        val time = data.getLong("at").coerceIn(0, 86400000) + (if (run) lag.coerceAtMost(500) else 0)
        if (p.currentMediaItem?.mediaId != tracks.first().id) {
            p.setMediaItems(tracks.map { it.media() }, 0, time)
            p.prepare()
        } else {
            val next = p.currentMediaItemIndex + 1
            if (p.items().drop(next).map { it.mediaId } != tracks.drop(1).map { it.id }) p.replaceMediaItems(next, p.mediaItemCount, tracks.drop(1).map { it.media() })
            if (abs(p.currentPosition - time) > 480 && p.playbackState == Player.STATE_READY) p.seekTo(time)
        }
        val speed = data.optDouble("speed", 1.0).toFloat().coerceIn(.5f, 2f)
        if (p.playbackParameters.speed != speed) p.setPlaybackSpeed(speed)
        p.playWhenReady = run
        synced = p.playbackState == Player.STATE_READY && abs(p.currentPosition - time) < 650
    }
    fun start(invite: String?) {
        if (busy) return
        leave()
        busy = true
        error = ""
        job = scope.launch(Dispatchers.IO) {
            try {
                val local = address()
                if (invite == null) {
                    val secret = local.address.address + ByteArray(16).also { random.nextBytes(it) }
                    ServerSocket(PORT, 6, local.address).use { listener ->
                        server = listener
                        withContext(Dispatchers.Main) {
                            host = true
                            code = Base64.encodeToString(secret, ROOM_FLAGS)
                            busy = false
                            synced = true
                        }
                        while (isActive) {
                            val s = listener.accept()
                            if (!local.contains(s.inetAddress) || sockets.size >= 6) {
                                s.close()
                                continue
                            }
                            sockets.add(s)
                            launch {
                                var joined = false
                                try {
                                    s.use {
                                        s.soTimeout = 6000
                                        val wire = RoomWire(s, secret)
                                        while (isActive) {
                                            val challenge = random.nextLong()
                                            wire.send(JSONObject().put("challenge", challenge))
                                            val data = wire.read()
                                            require(data.getLong("challenge") == challenge)
                                            require(data.getString("type") == "follow")
                                            val result = withContext(Dispatchers.Main) {
                                                if (!joined) {
                                                    count++
                                                    joined = true
                                                    if (d.opts.on("inviteNotice")) d.info = "A listener joined your room"
                                                }
                                                data.optJSONArray("request")?.track()?.takeIf { it.trusted() }?.let { d.add(it, false) }
                                                snapshot().put("nonce", data.getLong("nonce"))
                                            }
                                            wire.send(result)
                                        }
                                    }
                                } catch (e: Exception) {
                                    ensureActive()
                                } finally {
                                    sockets.remove(s)
                                    if (joined) withContext(Dispatchers.Main) { count = max(1, count - 1) }
                                }
                            }
                        }
                    }
                } else {
                    val secret = requireNotNull(roomKey(invite))
                    val ip = InetAddress.getByAddress(secret.copyOf(4))
                    require(local.contains(ip) && ip != local.address)
                    Socket().use { s ->
                        sockets.add(s)
                        s.connect(InetSocketAddress(ip, PORT), 4500)
                        s.soTimeout = 6000
                        val wire = RoomWire(s, secret)
                        while (isActive) {
                            val challenge = wire.read().getLong("challenge")
                            val nonce = random.nextLong()
                            val sent = SystemClock.elapsedRealtime()
                            wire.send(JSONObject().put("challenge", challenge).put("nonce", nonce).put("type", "follow").put("request", requests.poll()?.toRecord()))
                            val response = wire.read()
                            require(nonce == response.getLong("nonce"))
                            withContext(Dispatchers.Main) {
                                d.app.following = true
                                code = invite
                                busy = false
                                follow(response, (SystemClock.elapsedRealtime() - sent) / 2)
                            }
                            delay(900)
                        }
                    }
                }
            } catch (e: Exception) {
                ensureActive()
                withContext(Dispatchers.Main) {
                    error = if (invite == null) "Connect to Wi-Fi and try again." else "Room unavailable. Check the code and Wi-Fi."
                    leave()
                }
            }
        }
    }
}

@Composable fun RoomPage(d: Desk) {
    val room = d.room
    val context = LocalContext.current
    val clip = context.getSystemService(android.content.ClipboardManager::class.java)
    var input by rememberSaveable { mutableStateOf("") }
    var joining by rememberSaveable { mutableStateOf(false) }
    val access = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok -> if (ok) room.start(if (joining) input else null) else room.error = "Local network access is required." }
    fun start(join: Boolean) {
        joining = join
        val perm = "android.permission.ACCESS_LOCAL_NETWORK"
        if (Build.VERSION.SDK_INT >= 37 && context.checkSelfPermission(perm) != 0) access.launch(perm) else room.start(if (join) input else null)
    }
    val simple = Simple.current
    Column(Modifier.fillMaxSize()) {
        Top("Listen Together") { Key(Mark.People, "Room details") { d.info = "Use the same Wi-Fi. The host controls playback." } }
        if (room.code.isEmpty()) {
            Column(Modifier.verticalScroll(rememberScrollState()).padding(bottom = overlaySpace(d)).padding(horizontal = 18.dp)) {
                Scene(0, Modifier.fillMaxWidth().height(146.dp).clip(Cut))
                Hint("Play together on the same Wi-Fi. Share your code only with people you trust.")
                MainButton("Create room", !room.busy) { start(false) }
                Group("Have a code?")
                val shake = remember { Animatable(0f) }
                LaunchedEffect(room.error) { if (room.error.isNotEmpty() && !simple) listOf(10f, -10f, 6f, -6f, 0f).forEach { shake.animateTo(it, tween(45)) } }
                OutlinedTextField(input, {
                    input = it.trim().take(40)
                    room.error = ""
                }, Modifier.fillMaxWidth().padding(vertical = 12.dp).graphicsLayer { translationX = shake.value }, singleLine = true, shape = Album, placeholder = { Text("Room code") }, trailingIcon = {
                    Key(Mark.Paste, "Paste code") {
                        input = clip.primaryClip?.getItemAt(0)?.text?.toString().orEmpty().trim().take(40)
                        room.error = ""
                    }
                })
                MainButton("Join room", roomKey(input) != null && !room.busy) { start(true) }
                if (room.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                if (room.error.isNotBlank()) Hint(room.error)
            }
        } else {
            LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp)) {
                item {
                    Row(Modifier.fillMaxWidth().padding(bottom = 12.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(if (room.synced) "●  In sync" else "Syncing…", color = Accent.current)
                        Small(room.count.toString() + " listening")
                    }
                    Box(Modifier.fillMaxWidth().height(148.dp).clip(Cut)) {
                        Scene(0, Modifier.matchParentSize())
                        Box(Modifier.matchParentSize().background(Brush.horizontalGradient(listOf(Ink.copy(.46f), Color.Transparent))))
                        Column(Modifier.fillMaxWidth().padding(15.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Title(if (room.host) "Your room" else "Listening room", 23, Modifier.weight(1f))
                                Key(Mark.Share, "Invite") { d.external(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, room.code), "Invite to SMIX")) }
                            }
                            Row {
                                repeat(room.count) { i ->
                                    val scale = remember { Animatable(if (simple) 1f else .8f) }
                                    LaunchedEffect(i) { if (!simple) scale.animateTo(1f, tween(210)) }
                                    Box(Modifier.size(38.dp).scale(scale.value).background(Accent.current, CircleShape), contentAlignment = Alignment.Center) { Text(if (i == 0) "H" else (i + 1).toString(), color = Ink, fontWeight = FontWeight.Bold) }
                                }
                            }
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Small("Room code")
                            Text(room.code, fontSize = 14.sp)
                        }
                        Key(Mark.Copy, "Copy room code") {
                            clip.setPrimaryClip(android.content.ClipData.newPlainText("SMIX", room.code))
                            d.info = "Room code copied"
                        }
                    }
                    Subhead("Now playing")
                    d.now?.let { SongRow(it, onClick = { d.go(Page.Player) }, actions = {}) } ?: Hint("Waiting for a song")
                    Subhead("Shared queue", "Add") {
                        val options = (d.shelf.data.value.hearts + d.app.station.value).distinctBy { it.id }.take(35)
                        if (options.isEmpty()) {
                            d.go(Page.Search)
                        } else {
                            val labels = options.mapIndexed { i, t -> (i + 1).toString() + ". " + t.title + " · " + t.artist }
                            d.choose("Suggest a song", labels, "") { name -> room.suggest(options[labels.indexOf(name)]) }
                        }
                    }
                }
                items(d.queue.drop(d.index + 1)) { m -> SongRow(m.track(), onClick = { if (room.host) d.jump(d.queue.indexOf(m)) else d.menu(m.track()) }) }
            }
            OutlinedButton(onClick = { room.leave() }, modifier = Modifier.padding(bottom = overlaySpace(d)).padding(horizontal = 16.dp, vertical = 6.dp).fillMaxWidth().height(48.dp)) { Text("Leave room") }
        }
    }
}
