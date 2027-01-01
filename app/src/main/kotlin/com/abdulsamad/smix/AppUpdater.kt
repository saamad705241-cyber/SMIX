/* Copyright (C) 2027 Abdul Samad. SPDX-License-Identifier: GPL-3.0-only */
package com.abdulsamad.smix

import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.net.Uri
import android.os.Build
import androidx.core.content.FileProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

class AppUpdater(private val context: Context) {
    var status by mutableStateOf("Updates are checked automatically")
        private set
    var latestVersion by mutableStateOf<String?>(null)
        private set
    var changelog by mutableStateOf("")
        private set
    var progress by mutableIntStateOf(0)
        private set
    var checking by mutableStateOf(false)
        private set
    var downloading by mutableStateOf(false)
        private set
    var downloaded by mutableStateOf(false)
        private set
    private var apkFile: File? = null
    private var downloadUrl: String? = null
    private var expectedDigest: String? = null
    private val prefs = context.getSharedPreferences("smix_updates", Context.MODE_PRIVATE)

    fun check(scope: CoroutineScope, force: Boolean = false, autoDownload: Boolean = true) {
        if (checking || downloading) return
        scope.launch {
            val last = prefs.getLong("last_check", 0L)
            if (!force && System.currentTimeMillis() - last < CHECK_INTERVAL) return@launch
            checking = true
            status = "Checking for updates…"
            try {
                val release = withContext(Dispatchers.IO) { fetchLatestRelease() }
                prefs.edit().putLong("last_check", System.currentTimeMillis()).apply()
                val current = context.packageManager.getPackageInfo(context.packageName, 0).versionName.orEmpty()
                val tag = release.optString("tag_name").removePrefix("v").removePrefix("V")
                val asset = release.optJSONArray("assets")
                    ?.let { list -> (0 until list.length()).map { list.getJSONObject(it) } }
                    ?.firstOrNull { it.optString("name").endsWith(".apk", true) }
                if (asset == null) {
                    latestVersion = null
                    status = "No APK is attached to the latest GitHub release."
                    return@launch
                }
                if (compareVersions(tag, current) <= 0) {
                    latestVersion = null
                    status = "You're using the latest version."
                    return@launch
                }
                latestVersion = tag
                changelog = release.optString("body").take(5000)
                downloadUrl = asset.optString("browser_download_url").takeIf { it.startsWith("https://") }
                expectedDigest = asset.optString("digest").removePrefix("sha256:").takeIf { it.matches(Regex("[0-9a-fA-F]{64}")) }
                if (downloadUrl == null) {
                    status = "The release APK download link is unavailable."
                    return@launch
                }
                status = "SMIX $tag is available. Downloading in the background…"
                if (autoDownload) download(scope)
            } catch (e: Exception) {
                status = "Update check failed. Check your connection and try again."
            } finally {
                checking = false
            }
        }
    }

    private fun fetchLatestRelease(): JSONObject {
        val connection = URL(RELEASE_API).openConnection() as HttpURLConnection
        try {
            connection.connectTimeout = 15000
            connection.readTimeout = 20000
            connection.setRequestProperty("Accept", "application/vnd.github+json")
            connection.setRequestProperty("X-GitHub-Api-Version", "2022-11-28")
            connection.setRequestProperty("User-Agent", "SMIX-Android-Updater")
            if (connection.responseCode !in 200..299) error("GitHub release request failed: ${connection.responseCode}")
            return JSONObject(connection.inputStream.bufferedReader().use { it.readText() })
        } finally {
            connection.disconnect()
        }
    }

    private suspend fun download(scope: CoroutineScope) {
        val url = downloadUrl ?: return
        if (downloading) return
        downloading = true
        downloaded = false
        progress = 0
        try {
            val file = withContext(Dispatchers.IO) {
                val folder = File(context.cacheDir, "updates").apply { mkdirs() }
                val target = File(folder, "SMIX-update.apk")
                val connection = URL(url).openConnection() as HttpURLConnection
                try {
                    connection.connectTimeout = 15000
                    connection.readTimeout = 30000
                    connection.setRequestProperty("User-Agent", "SMIX-Android-Updater")
                    if (connection.responseCode !in 200..299) error("APK download failed: ${connection.responseCode}")
                    val total = connection.contentLengthLong
                    var count = 0L
                    connection.inputStream.buffered().use { input ->
                        FileOutputStream(target).buffered().use { output ->
                            val buffer = ByteArray(64 * 1024)
                            while (true) {
                                val read = input.read(buffer)
                                if (read < 0) break
                                output.write(buffer, 0, read)
                                count += read
                                if (total > 0) {
                                    val value = ((count * 100) / total).toInt().coerceIn(0, 100)
                                    withContext(Dispatchers.Main) { progress = value }
                                }
                            }
                            output.flush()
                        }
                    }
                    if (target.length() == 0L) error("Downloaded APK is empty")
                    val actual = sha256(target)
                    expectedDigest?.let { if (!actual.equals(it, true)) error("APK checksum verification failed") }
                    verifyPackageAndSignature(target)
                    target
                } finally {
                    connection.disconnect()
                }
            }
            apkFile = file
            downloaded = true
            progress = 100
            status = "SMIX ${latestVersion.orEmpty()} is downloaded and verified. Ready to install."
        } catch (e: Exception) {
            downloaded = false
            status = e.message?.takeIf { it.contains("verification", true) || it.contains("package", true) }
                ?: "Download failed. Tap Check for updates to retry."
        } finally {
            downloading = false
        }
    }

    private fun verifyPackageAndSignature(file: File) {
        @Suppress("DEPRECATION")
        val archive = context.packageManager.getPackageArchiveInfo(file.absolutePath, PackageInfo.GET_SIGNING_CERTIFICATES)
            ?: error("Downloaded file is not a valid Android APK")
        if (archive.packageName != context.packageName) error("APK package does not match SMIX")
        @Suppress("DEPRECATION")
        val installed = context.packageManager.getPackageInfo(context.packageName, PackageInfo.GET_SIGNING_CERTIFICATES)
        val archiveVersion = if (Build.VERSION.SDK_INT >= 28) archive.longVersionCode else archive.versionCode.toLong()
        val installedVersion = if (Build.VERSION.SDK_INT >= 28) installed.longVersionCode else installed.versionCode.toLong()
        if (archiveVersion <= installedVersion) error("Downloaded APK is not a newer SMIX version")
        if (Build.VERSION.SDK_INT >= 28) {
            val a = archive.signingInfo?.apkContentsSigners.orEmpty().map { sha256(it.toByteArray()) }.toSet()
            val b = installed.signingInfo?.apkContentsSigners.orEmpty().map { sha256(it.toByteArray()) }.toSet()
            if (a.isEmpty() || b.isEmpty() || a != b) error("APK signing certificate does not match this installation")
        } else {
            @Suppress("DEPRECATION")
            val a = archive.signatures.orEmpty().map { sha256(it.toByteArray()) }.toSet()
            @Suppress("DEPRECATION")
            val b = installed.signatures.orEmpty().map { sha256(it.toByteArray()) }.toSet()
            if (a.isEmpty() || b.isEmpty() || a != b) error("APK signing certificate does not match this installation")
        }
    }

    fun install() {
        val file = apkFile
        if (file == null || !file.exists()) {
            status = "Download the update first."
            return
        }
        try {
            if (Build.VERSION.SDK_INT >= 26 && !context.packageManager.canRequestPackageInstalls()) {
                status = "Allow SMIX to install updates, then tap Install Now."
                val settings = Intent(android.provider.Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}"))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                context.startActivity(settings)
                return
            }
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
            val intent = Intent(Intent.ACTION_VIEW)
                .setDataAndType(uri, "application/vnd.android.package-archive")
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
            status = "Android installer opened. Confirm the update to finish."
        } catch (e: Exception) {
            status = "Could not open Android installer. Please try again."
        }
    }

    private fun sha256(file: File): String = file.inputStream().buffered().use { input ->
        val digest = MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(64 * 1024)
        while (true) {
            val read = input.read(buffer)
            if (read < 0) break
            digest.update(buffer, 0, read)
        }
        digest.digest().joinToString("") { "%02x".format(it) }
    }

    private fun sha256(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

    private fun compareVersions(a: String, b: String): Int {
        fun parts(value: String) = Regex("\\d+").findAll(value).map { it.value.toLongOrNull() ?: 0L }.toList()
        val left = parts(a)
        val right = parts(b)
        for (i in 0 until maxOf(left.size, right.size)) {
            val x = left.getOrElse(i) { 0L }
            val y = right.getOrElse(i) { 0L }
            if (x != y) return x.compareTo(y)
        }
        return 0
    }

    companion object {
        private const val CHECK_INTERVAL = 6L * 60L * 60L * 1000L
        private const val RELEASE_API = "https://api.github.com/repos/saamad705241-cyber/SMIX/releases/latest"
    }
}
