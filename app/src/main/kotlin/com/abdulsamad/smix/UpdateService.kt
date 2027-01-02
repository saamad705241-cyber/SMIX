/* Copyright (C) 2027 Abdul Samad. SPDX-License-Identifier: GPL-3.0-only */
package com.abdulsamad.smix

import android.app.*
import android.content.*
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.ServiceCompat
import java.util.Locale
import kotlinx.coroutines.*

private const val UPDATE_CHANNEL = "smix-updates"
internal fun bytesLabel(n: Long): String = when {
    n >= 1048576 -> String.format(Locale.US, "%.1f MB", n / 1048576.0)
    n >= 1024 -> String.format(Locale.US, "%.0f KB", n / 1024.0)
    else -> n.toString() + " B"
}
internal fun UpdateState.detail() = when (phase) {
    Phase.DOWNLOADING -> percent.toString() + "%  ·  " + bytesLabel(rate) + "/s"
    Phase.PAUSED -> "Paused at " + percent + "%"
    Phase.VERIFYING -> "Verifying checksum and signature…"
    Phase.READY -> "Verified · Ready to install"
    Phase.INSTALLING -> if (Updater.confirmation.value != null) "Tap to confirm installation" else "Preparing installation…"
    Phase.FAILED, Phase.INSTALL_ERROR, Phase.CHECK_FAILED -> error
    Phase.CHECK -> "Checking for updates…"
    Phase.CURRENT -> "You’re up to date"
    Phase.OFFER -> "SMIX " + release?.version + " available"
    Phase.IDLE -> ""
}
private fun Context.updateAction(action: String) = PendingIntent.getBroadcast(
    this,
    0,
    Intent(this, UpdateAction::class.java).setAction(action),
    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
)
internal fun updateNotification(ctx: Context, value: UpdateState): Notification {
    val nm = ctx.getSystemService(NotificationManager::class.java)
    if (Build.VERSION.SDK_INT >= 26) nm.createNotificationChannel(NotificationChannel(UPDATE_CHANNEL, "SMIX updates", NotificationManager.IMPORTANCE_LOW).apply { setShowBadge(false) })
    fun show(install: Boolean): PendingIntent {
        val intent = Intent(ctx, MainActivity::class.java).setAction(if (install) INSTALL_UPDATE else OPEN_UPDATE)
            .putExtra("smixUpdate", Updater.token(ctx))
            .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        return PendingIntent.getActivity(ctx, 0, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    }
    val builder = NotificationCompat.Builder(ctx, UPDATE_CHANNEL)
        .setSmallIcon(R.drawable.signal).setContentTitle("SMIX " + value.release?.version.orEmpty())
        .setContentText(value.detail()).setContentIntent(show(false)).setOnlyAlertOnce(true).setShowWhen(false)
        .setStyle(NotificationCompat.BigTextStyle().bigText(value.detail()))
        .setVisibility(NotificationCompat.VISIBILITY_PRIVATE).setCategory(NotificationCompat.CATEGORY_PROGRESS)
    fun resume(label: String) {
        val call = Intent(ctx, UpdateService::class.java).setAction(RESUME_UPDATE)
        val pending = if (Build.VERSION.SDK_INT >= 26) {
            PendingIntent.getForegroundService(ctx, 99, call, PendingIntent.FLAG_IMMUTABLE)
        } else {
            PendingIntent.getService(ctx, 99, call, PendingIntent.FLAG_IMMUTABLE)
        }
        builder.addAction(R.drawable.signal, label, pending)
    }
    when (value.phase) {
        Phase.DOWNLOADING -> builder.setOngoing(true).setProgress(100, value.percent, false)
            .addAction(R.drawable.signal, "Pause", ctx.updateAction(PAUSE_UPDATE))

        Phase.VERIFYING -> builder.setOngoing(true).setProgress(100, 100, true)

        Phase.PAUSED -> resume("Resume")

        Phase.FAILED -> resume("Retry")

        Phase.READY, Phase.INSTALL_ERROR -> builder.addAction(R.drawable.signal, "Install", show(true))

        Phase.INSTALLING -> builder.addAction(R.drawable.signal, "Continue", show(false))

        else -> Unit
    }
    if (value.phase in setOf(Phase.DOWNLOADING, Phase.VERIFYING, Phase.PAUSED, Phase.FAILED, Phase.READY, Phase.INSTALL_ERROR)) {
        builder.addAction(R.drawable.signal, "Cancel", ctx.updateAction(CANCEL_UPDATE))
    }
    return builder.setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE).build()
}
internal fun postUpdate(ctx: Context, s: UpdateState) {
    val nm = NotificationManagerCompat.from(ctx)
    if (nm.areNotificationsEnabled()) runCatching { nm.notify(UPDATE_ID, updateNotification(ctx, s)) }
}
class UpdateAction : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        Updater.init(context)
        when (intent.action) {
            Intent.ACTION_MY_PACKAGE_REPLACED -> return

            PAUSE_UPDATE -> if (Updater.state.value.phase in setOf(Phase.DOWNLOADING, Phase.PAUSED)) Updater.stop(context, false)

            CANCEL_UPDATE -> Updater.stop(context, true)

            INSTALL_STATUS -> Updater.result(context, intent)
        }
    }
}
class UpdateService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var task: Job? = null

    @Volatile private var closing = false
    override fun onBind(intent: Intent?): IBinder? = null
    override fun onCreate() {
        super.onCreate()
        Updater.init(this)
        Updater.attach(this)
    }
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val previous = Updater.state.value
        if (task?.isActive == true) return START_NOT_STICKY
        val r = previous.release
        if (r == null || previous.phase !in setOf(Phase.OFFER, Phase.PAUSED, Phase.FAILED)) {
            stopSelf(startId)
            return START_NOT_STICKY
        }
        closing = false
        val initial = UpdateState(Phase.DOWNLOADING, r, updateFile.length())
        try {
            ServiceCompat.startForeground(this, UPDATE_ID, updateNotification(this, initial), if (Build.VERSION.SDK_INT >= 29) ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC else 0)
        } catch (e: Exception) {
            Updater.set(this, previous.copy(phase = Phase.FAILED, error = "Android blocked the background transfer. Open SMIX and retry."))
            stopSelf(startId)
            return START_NOT_STICKY
        }
        Updater.set(this, initial)
        task = scope.launch {
            try {
                withContext(Dispatchers.IO) {
                    transfer(r, updateFile) { bytes, bps ->
                        if (!closing) {
                            scope.launch {
                                if (!closing) {
                                    val status = initial.copy(written = bytes, rate = bps)
                                    Updater.set(this@UpdateService, status)
                                    postUpdate(this@UpdateService, status)
                                }
                            }
                        }
                    }
                }
                val verifying = UpdateState(Phase.VERIFYING, r, r.size)
                Updater.set(this@UpdateService, verifying)
                postUpdate(this@UpdateService, verifying)
                withContext(Dispatchers.IO) { verifyUpdate(applicationContext, updateFile, r) }
                finishWith(UpdateState(Phase.READY, r, r.size))
            } catch (e: Exception) {
                ensureActive()
                if (e is UpdateProblem && e.discard) updateFile.delete()
                finishWith(UpdateState(Phase.FAILED, r, updateFile.length(), error = failureText(e)))
            }
        }
        return START_NOT_STICKY
    }
    private fun finishWith(next: UpdateState) {
        closing = true
        Updater.attach(null)
        Updater.set(this, next)
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_DETACH)
        postUpdate(this, next)
        stopSelf()
    }
    fun halt(cancel: Boolean) {
        if (closing) return
        closing = true
        task?.cancel()
        val current = Updater.state.value
        Updater.attach(null)
        if (cancel) {
            ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
            Updater.clear(this)
            stopSelf()
        } else {
            finishWith(current.copy(phase = Phase.PAUSED, written = updateFile.length(), rate = 0))
        }
    }
    override fun onTimeout(startId: Int, fgsType: Int) {
        halt(false)
    }
    override fun onDestroy() {
        if (!closing) {
            Updater.attach(null)
            val now = Updater.state.value
            if (now.phase in listOf(Phase.DOWNLOADING, Phase.VERIFYING)) {
                val pause = now.copy(phase = Phase.PAUSED, rate = 0, written = updateFile.length())
                Updater.set(this, pause)
                postUpdate(this, pause)
            }
        }
        closing = true
        scope.cancel()
        super.onDestroy()
    }
}
