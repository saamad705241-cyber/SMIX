/* Copyright (C) 2027 Abdul Samad. SPDX-License-Identifier: GPL-3.0-only */
package com.abdulsamad.smix

import android.app.*
import android.content.*
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.ContextCompat
import java.io.File
import java.io.IOException
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow

internal enum class Phase { IDLE, CHECK, CURRENT, CHECK_FAILED, OFFER, DOWNLOADING, PAUSED, FAILED, VERIFYING, READY, INSTALLING, INSTALL_ERROR }
internal data class UpdateState(
    val phase: Phase = Phase.IDLE,
    val release: Release? = null,
    val written: Long = 0,
    val rate: Long = 0,
    val error: String = ""
) {
    val percent get() = release?.let { (written * 100 / it.size).coerceIn(0, 100).toInt() } ?: 0
}
internal const val OPEN_UPDATE = "smix.update.OPEN"
internal const val INSTALL_STATUS = "smix.update.RESULT"
internal const val PAUSE_UPDATE = "smix.update.PAUSE"
internal const val CANCEL_UPDATE = "smix.update.CANCEL"
internal const val INSTALL_UPDATE = "smix.update.INSTALL"
internal const val RESUME_UPDATE = "smix.update.RESUME"
internal const val UPDATE_ID = 9462
internal val Context.updates get() = getSharedPreferences("smix_release_check", Context.MODE_PRIVATE)
internal val Context.updateFile get() = File(noBackupFilesDir, "release.apk")
internal val Context.installedBuild get() = packageManager.getPackageInfo(packageName, 0).versionName.orEmpty()
@Suppress("DEPRECATION")
internal fun Context.canInstallUpdate(): Boolean = runCatching {
    if (Build.VERSION.SDK_INT >= 26) {
        packageManager.canRequestPackageInstalls()
    } else {
        android.provider.Settings.Secure.getInt(contentResolver, "install_non_market_apps", 0) == 1
    }
}.getOrDefault(false)

internal object Updater {
    val state = MutableStateFlow(UpdateState())

    // Only a system notification created by this app may shortcut the Install button.
    fun token(ctx: Context): String = ctx.updates.getString("launchToken", null) ?: java.util.UUID.randomUUID().toString().also { ctx.updates.edit().putString("launchToken", it).apply() }
    fun route(ctx: Context, intent: Intent) {
        if (intent.action !in listOf(OPEN_UPDATE, INSTALL_UPDATE)) return
        if (intent.getStringExtra("smixUpdate") != token(ctx)) return
        open(ctx, intent.action == INSTALL_UPDATE)
        intent.action = null
    }
    val showing = MutableStateFlow(false)
    val confirmation = MutableStateFlow<Intent?>(null)
    val requestInstall = MutableStateFlow(false)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var loaded = false
    private var checking: Job? = null
    private var service: UpdateService? = null
    private var installing: Job? = null
    private var epoch = 0L

    // Main thread only. The file length is the resume checkpoint, not a UI snapshot.
    // An interrupted transfer never promotes itself to verified or installable.
    fun init(ctx: Context) {
        if (loaded) return
        val app = ctx.applicationContext
        loaded = true
        val prefs = app.updates
        if (prefs.getString("build", "") != app.installedBuild) {
            prefs.edit().remove("later").putString("build", app.installedBuild).apply()
        }
        val release = runCatching { Release.restore(prefs.getString("release", "").orEmpty()) }.getOrNull()
        if (release == null || runCatching { parseVersion(release.version) <= parseVersion(app.installedBuild) }.getOrDefault(true)) {
            if (release != null || app.updateFile.exists()) clear(app)
            return
        }
        val phase = when (prefs.getString("phase", "")) {
            "READY" -> if (app.updateFile.length() == release.size) Phase.READY else Phase.PAUSED
            "OFFER" -> Phase.OFFER
            "INSTALLING", "INSTALL_ERROR" -> Phase.INSTALL_ERROR
            "FAILED" -> Phase.FAILED
            else -> Phase.PAUSED
        }
        val message = when (phase) {
            Phase.INSTALL_ERROR -> "Installation did not finish. Tap Install to retry."
            Phase.FAILED -> prefs.getString("reason", "Download interrupted.").orEmpty()
            else -> ""
        }
        state.value = UpdateState(phase, release, app.updateFile.length(), error = message)
        if (phase == Phase.PAUSED) postUpdate(app, state.value)
    }
    internal fun set(ctx: Context, v: UpdateState) {
        val before = state.value
        state.value = v
        if (before.phase == v.phase && before.error == v.error && before.release == v.release) return
        val p = ctx.updates.edit().putString("phase", v.phase.name).putString("reason", v.error)
        if (v.release == null) p.remove("release") else p.putString("release", v.release.encode())
        p.apply()
    }
    fun open(ctx: Context, install: Boolean = false) {
        init(ctx)
        showing.value = true
        if (install) requestInstall.value = true
    }
    fun check(ctx: Context, manual: Boolean) {
        val app = ctx.applicationContext
        init(app)
        if (manual) showing.value = true
        val old = state.value
        val p = app.updates
        val now = System.currentTimeMillis()
        if (checking?.isActive == true || old.phase in listOf(Phase.INSTALLING, Phase.VERIFYING, Phase.DOWNLOADING)) return
        if (!manual && !checkDue(p.getLong("last", 0), now)) return
        // A manual check can replace a paused download only if a different asset is published.

        p.edit().putLong("last", now).apply()
        val attempt = ++epoch
        if (old.release == null) set(app, UpdateState(Phase.CHECK))
        checking = scope.launch {
            try {
                val next = withContext(Dispatchers.IO) { latestRelease(app.installedBuild) }
                if (attempt != epoch) return@launch
                if (!manual && old.phase in listOf(Phase.READY, Phase.PAUSED, Phase.INSTALL_ERROR, Phase.FAILED)) return@launch
                if (next == null) {
                    if (old.release == null) {
                        set(app, UpdateState(Phase.CURRENT))
                    } else {
                        set(app, old.copy(error = "No newer public release. Your existing download is retained."))
                    }
                } else {
                    if (next.asset == old.release?.asset && next.sha == old.release.sha) {
                        set(app, old.copy(release = next, error = if (old.phase == Phase.FAILED) old.error else ""))
                    } else {
                        clear(app)
                        set(app, UpdateState(Phase.OFFER, next))
                    }
                    if (manual || p.getString("later", "") != next.version) showing.value = true
                }
            } catch (e: Exception) {
                ensureActive()
                if (attempt == epoch) {
                    val message = failureText(e)
                    if (old.release == null) set(app, UpdateState(Phase.CHECK_FAILED, error = message)) else set(app, old.copy(error = message))
                    if (!manual && old.release == null) showing.value = false
                }
            }
        }
    }
    fun later(ctx: Context) {
        if (state.value.phase == Phase.OFFER) ctx.updates.edit().putString("later", state.value.release?.version).apply()
        showing.value = false
    }
    fun start(context: Context) {
        val app = context.applicationContext
        init(app)
        val s = state.value
        if (s.release == null || s.phase !in setOf(Phase.OFFER, Phase.FAILED, Phase.PAUSED)) return
        epoch++
        runCatching { ContextCompat.startForegroundService(app, Intent(app, UpdateService::class.java).setAction(RESUME_UPDATE)) }
            .onFailure { set(app, s.copy(phase = Phase.FAILED, error = "Android could not start the download. Open SMIX and retry.")) }
    }
    fun attach(s: UpdateService?) {
        service = s
    }
    fun stop(ctx: Context, cancel: Boolean) {
        init(ctx)
        epoch++
        checking?.cancel()
        if (state.value.phase in setOf(Phase.INSTALLING, Phase.CHECK)) return
        service?.halt(cancel) ?: run {
            if (cancel) {
                clear(ctx)
            } else if (state.value.release != null) {
                val pause = state.value.copy(phase = Phase.PAUSED, rate = 0, written = ctx.updateFile.length())
                set(ctx, pause)
                postUpdate(ctx, pause)
            }
        }
    }
    fun clear(ctx: Context) {
        ctx.updateFile.delete()
        ctx.getSystemService(NotificationManager::class.java).cancel(UPDATE_ID)
        ctx.updates.edit().remove("session").remove("permission").remove("attemptAt").apply()
        confirmation.value = null
        requestInstall.value = false
        set(ctx, UpdateState())
    }
    fun install(ctx: Context) {
        val app = ctx.applicationContext
        val s = state.value
        if (installing?.isActive == true || s.phase !in listOf(Phase.READY, Phase.INSTALL_ERROR)) return
        val release = s.release ?: return
        if (!app.canInstallUpdate()) {
            set(app, s.copy(phase = Phase.INSTALL_ERROR, error = "Install permission is off. Try again when you’re ready."))
            return
        }
        epoch++
        set(app, s.copy(phase = Phase.INSTALLING, error = ""))
        app.getSystemService(NotificationManager::class.java).cancel(UPDATE_ID)
        installing = scope.launch {
            try {
                withContext(Dispatchers.IO) {
                    verifyUpdate(app, app.updateFile, release)
                    checkSpace(app.updateFile, release.size)
                    stageUpdate(app, release)
                }
            } catch (e: Exception) {
                ensureActive()
                if (e is UpdateProblem && e.discard) {
                    app.updateFile.delete()
                    set(app, UpdateState(Phase.FAILED, release, error = e.reason))
                } else {
                    set(
                        app,
                        s.copy(
                            phase = Phase.INSTALL_ERROR,
                            error = if (e is SecurityException) {
                                "Android blocked the installation. Check the install permission."
                            } else if (e is UpdateProblem || e is IOException) {
                                failureText(e)
                            } else {
                                "Could not start the installer. Tap Install to retry."
                            }
                        )
                    )
                }
                postUpdate(app, state.value)
            }
        }
    }
    fun result(ctx: Context, intent: Intent) {
        init(ctx)
        val prefs = ctx.updates
        val id = intent.getIntExtra(PackageInstaller.EXTRA_SESSION_ID, -1)
        if (id < 0 || id != prefs.getInt("session", -1)) return
        val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)
        if (status == PackageInstaller.STATUS_SUCCESS) {
            clear(ctx)
            showing.value = false
            return
        }
        if (status == PackageInstaller.STATUS_PENDING_USER_ACTION) {
            @Suppress("DEPRECATION")
            val action = intent.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)
            if (action != null) {
                confirmation.value = action
                showing.value = true
                postUpdate(ctx, state.value)
                return
            }
        }
        confirmation.value = null
        prefs.edit().remove("session").apply()
        val message = when (status) {
            PackageInstaller.STATUS_FAILURE_STORAGE -> "Not enough space for installation. Free some space and retry."
            PackageInstaller.STATUS_FAILURE_BLOCKED -> "Installation blocked by Android. Check device restrictions."
            PackageInstaller.STATUS_FAILURE_ABORTED -> "Installation cancelled. You can install later."
            PackageInstaller.STATUS_FAILURE_CONFLICT -> "This installation conflicts with the installed app or its signing key."
            PackageInstaller.STATUS_FAILURE_INCOMPATIBLE -> "This APK is incompatible with your device."
            PackageInstaller.STATUS_FAILURE_INVALID -> "Android rejected the update. Download a valid release."
            else -> "Installation did not finish. Try again."
        }
        set(ctx, state.value.copy(phase = Phase.INSTALL_ERROR, error = message))
        postUpdate(ctx, state.value)
        showing.value = true
    }
}
// Only Android can authorize the replacement. Session results go back to
// an explicit, private receiver, even if the player activity is recreated.
internal fun stageUpdate(ctx: Context, release: Release) {
    val pm = ctx.packageManager.packageInstaller
    val prefs = ctx.updates
    val prior = prefs.getInt("session", -1)
    if (prior >= 0) runCatching { pm.abandonSession(prior) }
    val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
        setAppPackageName(ctx.packageName)
        setSize(release.size)
        if (Build.VERSION.SDK_INT >= 31) setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_REQUIRED)
    }
    val id = pm.createSession(params)
    try {
        pm.openSession(id).use { session ->
            ctx.updateFile.inputStream().use { apk ->
                session.openWrite("base.apk", 0, release.size).use { output ->
                    val count = apk.copyTo(output, 131072)
                    if (count != release.size) failUpdate("APK changed while preparing installation.", true)
                    session.fsync(output)
                }
            }
            val result = Intent(ctx, UpdateAction::class.java).setAction(INSTALL_STATUS)
            val flags = PendingIntent.FLAG_UPDATE_CURRENT or (if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0)
            val pending = PendingIntent.getBroadcast(ctx, id, result, flags)
            check(prefs.edit().putInt("session", id).putLong("attemptAt", System.currentTimeMillis()).commit())
            session.commit(pending.intentSender)
        }
    } catch (e: Exception) {
        runCatching { pm.abandonSession(id) }
        throw e
    }
}
