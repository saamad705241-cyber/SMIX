/* Copyright (C) 2027 Abdul Samad. SPDX-License-Identifier: GPL-3.0-only */
package com.abdulsamad.smix

import android.content.Context
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.os.Build
import android.os.StatFs
import androidx.core.content.pm.PackageInfoCompat
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import java.security.MessageDigest
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.*
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import org.json.JSONObject

internal const val RELEASES = "https://api.github.com/repos/saamad705241-cyber/SMIX/releases"
internal const val DAY_MS = 86400000L
internal fun checkDue(last: Long, now: Long) = last == 0L || now - last >= DAY_MS
internal class UpdateProblem(val reason: String, val discard: Boolean = false) : IOException(reason)
internal fun failUpdate(reason: String, discard: Boolean = false): Nothing = throw UpdateProblem(reason, discard)
internal data class BuildTag(val major: Int, val minor: Int, val patch: Int) : Comparable<BuildTag> {
    override fun compareTo(other: BuildTag) = compareValuesBy(this, other, BuildTag::major, BuildTag::minor, BuildTag::patch)
    override fun toString() = listOf(major, minor, patch).joinToString(".")
}
internal fun parseVersion(label: String): BuildTag {
    val match = Regex("""[vV]?(0|[1-9][0-9]{0,7})\.(0|[1-9][0-9]{0,7})\.(0|[1-9][0-9]{0,7})""").matchEntire(label.trim()) ?: failUpdate("This release uses an unsupported version tag.")
    return BuildTag(match.groupValues[1].toInt(), match.groupValues[2].toInt(), match.groupValues[3].toInt())
}
internal data class Release(val version: String, val notes: String, val size: Long, val asset: Long, val sha: String) {
    fun encode() = JSONObject().put("version", version).put("notes", notes).put("size", size).put("asset", asset).put("sha", sha).toString()
    companion object {
        fun restore(s: String): Release = JSONObject(s).run { Release(getString("version"), getString("notes"), getLong("size"), getLong("asset"), getString("sha")) }
    }
}
internal fun readRelease(json: String, current: String): Release? {
    val data = JSONObject(json)
    if (data.optBoolean("draft") || data.optBoolean("prerelease")) return null
    val tag = parseVersion(data.getString("tag_name"))
    if (tag <= parseVersion(current)) return null
    val assets = data.getJSONArray("assets")
    val files = List(assets.length()) { assets.getJSONObject(it) }.filter { it.optString("state") == "uploaded" && it.optString("name").endsWith(".apk", true) }
    val apk = files.singleOrNull { it.optString("name").equals("SMIX-" + tag + ".apk", true) } ?: files.singleOrNull() ?: failUpdate("The release needs one universal SMIX APK.")
    val size = apk.getLong("size")
    val id = apk.getLong("id")
    if (size !in 1L..1073741824L || id < 1) failUpdate("The release APK has an invalid size or identifier.")
    val sha = apk.optString("digest")
    if (!sha.matches(Regex("sha256:[0-9a-fA-F]{64}"))) failUpdate("The release has no valid SHA-256 checksum. Ask the publisher to re-upload the APK.")
    return Release(tag.toString(), data.optString("body").trim().take(3200).ifEmpty { "No release notes provided." }, size, id, sha.drop(7).lowercase())
}
internal val releaseHttp by lazy {
    OkHttpClient.Builder().connectTimeout(15, TimeUnit.SECONDS).readTimeout(30, TimeUnit.SECONDS)
        .followSslRedirects(false).addNetworkInterceptor { chain ->
            val uri = chain.request().url
            if (!uri.isHttps || uri.port != 443 || uri.host !in setOf("api.github.com", "github.com", "release-assets.githubusercontent.com", "objects.githubusercontent.com", "github-releases.githubusercontent.com")) failUpdate("Untrusted update address.", true)
            chain.proceed(chain.request())
        }.build()
}
private fun releaseRequest(path: String, accept: String) = Request.Builder().url(RELEASES + path)
    .header("Accept", accept).header("Accept-Encoding", "identity").header("User-Agent", "SMIX-Android-Updates")
private fun checkHttp(r: Response) {
    when (r.code) {
        200, 206 -> return
        403, 429 -> failUpdate("GitHub has limited requests. Try again later.")
        404 -> failUpdate("No public release or APK was found. Check again later.", true)
        416 -> failUpdate("This partial download expired. Retry to start over.", true)
        else -> failUpdate("The update server returned HTTP " + r.code + ". Try again.")
    }
}
internal fun latestRelease(current: String): Release? {
    val request = releaseRequest("/latest", "application/vnd.github+json").build()
    releaseHttp.newCall(request).execute().use { r ->
        checkHttp(r)
        val raw = r.body.source().apply { if (request(2000001L)) failUpdate("The release response is too large.") }.readByteArray()
        if (raw.size > 2000000) failUpdate("The release response is too large.")
        return readRelease(raw.toString(Charsets.UTF_8), current)
    }
}
internal fun failureText(e: Exception): String = when {
    e is UpdateProblem -> e.reason
    generateSequence<Throwable>(e) { it.cause }.any { it.message?.contains("ENOSPC") == true || it.message?.contains("No space left") == true } -> "Not enough storage. Free some space and retry."
    e is java.net.UnknownHostException || e is java.net.ConnectException -> "No internet. Reconnect and retry."
    e is java.net.SocketTimeoutException -> "Download server timed out. Please retry."
    e is IOException -> "Connection interrupted. Check your internet and retry."
    e is org.json.JSONException -> "GitHub returned invalid release information. Try again later."
    else -> "Update failed. Please try again."
}
internal fun checkSpace(file: File, bytes: Long) {
    if (StatFs(file.parent!!).availableBytes < bytes + 8L * 1024 * 1024) failUpdate("Not enough storage. Free some space and retry.")
}
internal fun acceptedOffset(status: Int, offset: Long, range: String?, total: Long): Long {
    // Some GitHub CDNs drop Range and send the entire APK. Never append a 200.
    if (status == 200) return 0
    if (status != 206 || offset !in 1 until total || range != "bytes " + offset + "-" + (total - 1) + "/" + total) failUpdate("Invalid partial download. Retry to start over.", true)
    return offset
}
internal suspend fun transfer(
    release: Release,
    file: File,
    client: OkHttpClient = releaseHttp,
    progress: (Long, Long) -> Unit
) {
    if (file.length() > release.size) file.delete()
    val offset = file.length()
    if (offset == release.size) return
    checkSpace(file, 2 * release.size - offset)
    val request = releaseRequest("/assets/" + release.asset, "application/octet-stream").apply {
        if (offset > 0) header("Range", "bytes=" + offset + "-")
    }.build()
    val call = client.newCall(request)
    val job = currentCoroutineContext().job
    val stop = CoroutineScope(currentCoroutineContext()).launch(start = CoroutineStart.UNDISPATCHED) {
        try {
            awaitCancellation()
        } finally {
            call.cancel()
        }
    }
    try {
        call.execute().use { r ->
            checkHttp(r)
            var n = acceptedOffset(r.code, offset, r.header("Content-Range"), release.size)
            val length = r.body.contentLength()
            if (length >= 0 && length != release.size - n) failUpdate("The APK size changed. Check for updates again.", true)
            if (n == 0L) checkSpace(file, release.size * 2)
            RandomAccessFile(file, "rw").use { out ->
                out.setLength(n)
                out.seek(n)
                var stamp = System.nanoTime()
                var last = n
                val buffer = ByteArray(65536)
                val source = r.body.byteStream()
                while (true) {
                    job.ensureActive()
                    val count = source.read(buffer)
                    if (count < 0) break
                    if (n + count > release.size) failUpdate("The APK is larger than expected.", true)
                    out.write(buffer, 0, count)
                    n += count
                    val now = System.nanoTime()
                    if (now - stamp >= 500000000 || n == release.size) {
                        progress(n, (n - last) * 1000000000L / (now - stamp).coerceAtLeast(1))
                        stamp = now
                        last = n
                    }
                }
                out.fd.sync()
                if (n != release.size) failUpdate("Download incomplete. Retry to resume.")
            }
        }
    } finally {
        stop.cancel()
    }
}
internal fun sha256(file: File): String {
    val hash = MessageDigest.getInstance("SHA-256")
    val buffer = ByteArray(131072)
    file.inputStream().buffered().use { stream ->
        while (true) {
            val n = stream.read(buffer)
            if (n < 0) break
            hash.update(buffer, 0, n)
        }
    }
    return hash.digest().joinToString("") { (it.toInt() and 255).toString(16).padStart(2, '0') }
}

@Suppress("DEPRECATION")
internal fun PackageInfo.signers() = if (Build.VERSION.SDK_INT >= 28) signingInfo?.apkContentsSigners else signatures
internal data class Identity(val id: String, val code: Long, val version: String, val certificates: Set<String>)
internal fun PackageInfo.identity() = Identity(packageName, PackageInfoCompat.getLongVersionCode(this), versionName.orEmpty(), signers().orEmpty().map { it.toCharsString() }.toSet())
internal fun validateUpdate(installed: Identity, archive: Identity, version: String) {
    if (archive.id != installed.id) failUpdate("This APK is for a different app.", true)
    if (installed.certificates.isEmpty() || archive.certificates != installed.certificates) failUpdate("Signing key mismatch. Only the original SMIX signing key is accepted.", true)
    if (archive.code <= installed.code || archive.version != version || parseVersion(version) <= parseVersion(installed.version)) failUpdate("Version mismatch. A higher versionCode and matching release version are required.", true)
}

@Suppress("DEPRECATION")
internal fun verifyUpdate(ctx: Context, file: File, release: Release) {
    if (!file.isFile || file.length() != release.size || sha256(file) != release.sha) failUpdate("Corrupted download. SHA-256 verification failed. Retry to download again.", true)
    val flags = if (Build.VERSION.SDK_INT >= 28) PackageManager.GET_SIGNING_CERTIFICATES else PackageManager.GET_SIGNATURES
    val pm = ctx.packageManager
    val current = pm.getPackageInfo(ctx.packageName, flags).identity()
    val incoming = pm.getPackageArchiveInfo(file.absolutePath, flags) ?: failUpdate("Invalid or unsigned APK. Download it again.", true)
    validateUpdate(current, incoming.identity(), release.version)
}
