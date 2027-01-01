/* Copyright (C) 2026 Abdul Samad. SPDX-License-Identifier: GPL-3.0-only */
@file:OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)

package com.abdulsamad.smix

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.SystemClock
import android.util.Base64
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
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
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.Scope
import java.security.SecureRandom
import kotlin.math.*
import kotlinx.coroutines.*
import okhttp3.*
import org.json.*

// Read-only imports. Provider tokens are held in memory, never in exported data.
class Connections(val d: Desk, val scope: CoroutineScope) {
    private val http = OkHttpClient()
    private val access = mutableStateMapOf<String, String>()
    var busy by mutableStateOf("")
    var config by mutableStateOf(false)
    fun names() = access.keys.joinToString(", ")
    fun linked(p: String) = p in access
    fun unlink(p: String) {
        access.remove(p)
        d.info = "Disconnected locally. You can revoke access with " + p
    }
    private val callback = "com.abdulsamad.smix://spotify/callback"
    private val session = d.app.getSharedPreferences("pending_link", 0)
    private fun encoded(data: ByteArray) = Base64.encodeToString(data, Base64.NO_WRAP or Base64.NO_PADDING or Base64.URL_SAFE)
    private fun random() = encoded(ByteArray(48).also { SecureRandom().nextBytes(it) })
    fun spotify() {
        val id = d.opts.get("spotifyId")
        if (id.isBlank()) {
            config = true
            return
        }
        val verifier = random()
        val state = random()
        val challenge = encoded(java.security.MessageDigest.getInstance("SHA-256").digest(verifier.toByteArray()))
        session.edit().putString("state", state).putString("verifier", verifier).putLong("time", System.currentTimeMillis()).apply()
        val uri = Uri.parse("https://accounts.spotify.com/authorize").buildUpon().appendQueryParameter("response_type", "code").appendQueryParameter("client_id", id).appendQueryParameter("scope", "user-library-read").appendQueryParameter("redirect_uri", callback).appendQueryParameter("state", state).appendQueryParameter("code_challenge", challenge).appendQueryParameter("code_challenge_method", "S256").build()
        d.external(Intent(Intent.ACTION_VIEW, uri))
    }
    private fun json(req: Request): JSONObject = http.newCall(req).execute().use { response ->
        check(response.isSuccessful)
        JSONObject(response.body.string())
    }
    fun receive(uri: Uri) {
        if (!uri.isHierarchical || uri.scheme != "com.abdulsamad.smix" || uri.host != "spotify" || uri.path != "/callback") return
        val state = session.getString("state", null) ?: return
        val verifier = session.getString("verifier", null) ?: return
        if (uri.getQueryParameter("state") != state || System.currentTimeMillis() - session.getLong("time", 0) !in 0L..600000L) return
        session.edit().clear().apply()
        val code = uri.getQueryParameter("code") ?: return
        scope.launch {
            busy = "Spotify"
            try {
                val id = d.opts.get("spotifyId")
                val token = withContext(Dispatchers.IO) {
                    val body = FormBody.Builder().add("client_id", id).add("code", code).add("code_verifier", verifier).add("grant_type", "authorization_code").add("redirect_uri", callback).build()
                    json(Request.Builder().url("https://accounts.spotify.com/api/token").post(body).build()).getString("access_token")
                }
                syncLiked("Spotify", token)
            } catch (e: Exception) {
                ensureActive()
                busy = ""
                config = true
                d.info = "Spotify couldn’t connect. Check your app registration."
            }
        }
    }
    fun syncLiked(provider: String, token: String) {
        val yt = provider == "YouTube Music"
        scope.launch {
            busy = provider
            try {
                val songs = withContext(Dispatchers.IO) {
                    val url = if (yt) "https://www.googleapis.com/youtube/v3/videos?part=snippet,contentDetails&myRating=like&maxResults=50" else "https://api.spotify.com/v1/me/tracks?limit=20"
                    val list = json(Request.Builder().url(url).header("Authorization", "Bearer " + token).build()).getJSONArray("items")
                    (0 until list.length()).mapNotNull { i ->
                        val item = list.getJSONObject(i)
                        if (yt) {
                            val s = item.getJSONObject("snippet")
                            if (s.optString("categoryId") != "10") return@mapNotNull null
                            val images = s.getJSONObject("thumbnails")
                            Track(item.getString("id"), s.getString("title"), s.getString("channelTitle"), (images.optJSONObject("high") ?: images.getJSONObject("default")).getString("url"))
                        } else {
                            val track = item.optJSONObject("track") ?: item.optJSONObject("item") ?: return@mapNotNull null
                            val title = track.getString("name")
                            val artist = track.getJSONArray("artists").getJSONObject(0).getString("name")
                            try {
                                d.app.source.search(title + " " + artist).tracks.firstOrNull { it.title.contains(title, true) && it.artist.contains(artist, true) }
                            } catch (_: Exception) {
                                ensureActive()
                                null
                            }
                        }
                    }.distinctBy { it.id }
                }
                access[provider] = token
                if (songs.isNotEmpty()) {
                    d.shelf.edit { lib ->
                        val name = provider + " · Liked"
                        val old = lib.trails.find { it.name == name }
                        lib.copy(trails = listOf(Trail(name, (songs + old?.songs.orEmpty()).distinctBy { it.id })) + lib.trails.filterNot { it == old })
                    }
                }
                d.info = "Connected · " + songs.size + " songs matched"
            } catch (e: Exception) {
                ensureActive()
                d.info = "Library access failed. Check the provider’s permissions."
            } finally {
                busy = ""
            }
        }
    }
}

@Composable fun LinkRows(d: Desk) {
    val context = LocalContext.current
    val c = d.links
    val google by remember { lazy { Identity.getAuthorizationClient(context) } }
    fun failed() {
        d.info = "YouTube authorization unavailable. Check Play services and the app’s OAuth registration."
    }
    val launch = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { res ->
        val token = runCatching { google.getAuthorizationResultFromIntent(res.data).accessToken }.getOrNull()
        if (token != null) c.syncLiked("YouTube Music", token) else failed()
    }
    fun youtube() {
        try {
            val req = AuthorizationRequest.builder().setRequestedScopes(listOf(Scope("https://www.googleapis.com/auth/youtube.readonly"))).build()
            google.authorize(req).addOnSuccessListener { r ->
                val result = r.pendingIntent
                if (result != null) launch.launch(IntentSenderRequest.Builder(result.intentSender).build()) else r.accessToken?.let { c.syncLiked("YouTube Music", it) } ?: failed()
            }.addOnFailureListener { failed() }
        } catch (_: Exception) {
            failed()
        }
    }
    listOf("YouTube Music", "Spotify").forEachIndexed { i, name ->
        Row(
            Modifier.padding(horizontal = 16.dp, vertical = 5.dp).fillMaxWidth().clip(Album).background(Night).clickable(enabled = c.busy.isEmpty()) {
                if (c.linked(name)) {
                    d.choose(name, listOf("Refresh library", "Disconnect"), "") {
                        if (it == "Disconnect") {
                            c.unlink(name)
                        } else if (i == 0) {
                            youtube()
                        } else {
                            c.spotify()
                        }
                    }
                } else if (i == 0) {
                    youtube()
                } else {
                    c.spotify()
                }
            }.heightIn(min = 65.dp).padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(Modifier.size(34.dp).background(if (i == 0) Color.Red else Color(0xff1ed760), CircleShape), contentAlignment = Alignment.Center) {
                if (i == 0) {
                    Glyph(Mark.Play, Color.White, 18.dp)
                } else {
                    Canvas(Modifier.size(23.dp)) {
                        repeat(3) { n -> drawArc(Ink, 245f, 52f, false, Offset(-size.width * .5f, size.height * (.14f + n * .23f)), Size(size.width * 2, size.height * 1.3f), style = Stroke(2.dp.toPx(), cap = StrokeCap.Round)) }
                    }
                }
            }
            Text(name, Modifier.weight(1f).padding(horizontal = 9.dp), fontWeight = FontWeight.Bold)
            if (c.linked(name)) {
                Glyph(Mark.Check, Color(0xff93ecb3))
                Small(ui("Connected"), Color(0xff93ecb3))
            } else if (c.busy == name) {
                CircularProgressIndicator(Modifier.size(19.dp))
            } else {
                Glyph(Mark.Forward)
            }
        }
    }
    if (c.config) {
        var value by remember { mutableStateOf("") }
        ModalBottomSheet(onDismissRequest = { c.config = false }) {
            Subhead("Spotify app setup")
            Hint("The SMIX owner needs to register the callback com.abdulsamad.smix://spotify/callback. Enter the public client ID only.")
            OutlinedTextField(value, { value = it.trim() }, label = { Text("Client ID") }, modifier = Modifier.fillMaxWidth().padding(16.dp))
            Button(onClick = {
                d.opts.set("spotifyId", value)
                c.config = false
                c.spotify()
            }, enabled = value.matches(Regex("[a-zA-Z0-9]{32}")), modifier = Modifier.padding(16.dp)) { Text("Connect") }
        }
    }
}
