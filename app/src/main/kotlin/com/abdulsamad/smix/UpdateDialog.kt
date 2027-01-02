/* Copyright (C) 2027 Abdul Samad. SPDX-License-Identifier: GPL-3.0-only */
package com.abdulsamad.smix

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle

@Composable internal fun UpdateRow(d: Desk) {
    val current by Updater.state.collectAsStateWithLifecycle()
    Line("Check for updates", Mark.Download, current.release?.version ?: d.app.installedBuild, active = current.release != null) {
        Updater.check(d.app, true)
    }
}

@Composable internal fun UpdateHost(activity: MainActivity, d: Desk) {
    val app = d.app
    val s by Updater.state.collectAsStateWithLifecycle()
    val showing by Updater.showing.collectAsStateWithLifecycle()
    val installer by Updater.confirmation.collectAsStateWithLifecycle()
    val fromNotification by Updater.requestInstall.collectAsStateWithLifecycle()
    val lifecycle by activity.lifecycle.currentStateFlow.collectAsState()
    val active = lifecycle.isAtLeast(Lifecycle.State.RESUMED)
    var permission by rememberSaveable { mutableStateOf(false) }
    var noPermission by rememberSaveable { mutableStateOf(false) }
    var notice by rememberSaveable { mutableStateOf(false) }
    val notifications = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        notice = !it
        Updater.start(app)
    }
    fun download() {
        notice = !NotificationManagerCompat.from(app).areNotificationsEnabled()
        if (Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(app, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            notifications.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            Updater.start(app)
        }
    }
    fun install() {
        if (app.canInstallUpdate()) {
            permission = false
            noPermission = false
            Updater.install(app)
        } else {
            permission = true
        }
    }

    // Android can kill and recreate the app when the per-source permission changes.
    fun returned() {
        val pending = app.updates.getLong("permission", 0L)
        if (pending == 0L) return
        app.updates.edit().remove("permission").apply()
        if (System.currentTimeMillis() - pending !in 0..600000) return
        Updater.open(app)
        permission = false
        if (app.canInstallUpdate()) install() else noPermission = true
    }
    val settings = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { returned() }
    LifecycleResumeEffect(Unit) {
        Updater.init(app)
        returned()
        onPauseOrDispose {}
    }
    LaunchedEffect(d.welcome) {
        Updater.init(app)
        if (!d.welcome) Updater.check(app, false)
    }
    LaunchedEffect(fromNotification, active) {
        if (active && fromNotification) {
            Updater.requestInstall.value = false
            if (s.phase == Phase.READY || s.phase == Phase.INSTALL_ERROR) install()
        }
    }
    LaunchedEffect(installer, active) {
        val request = installer
        if (active && request != null) {
            Updater.confirmation.value = null
            runCatching { activity.startActivity(request) }.onFailure {
                Updater.set(app, s.copy(phase = Phase.INSTALL_ERROR, error = "Android installer could not open. Tap Install to retry."))
            }
        }
    }
    if (!showing || !active) return
    val accent = Accent.current
    val apk = s.release
    fun dismiss() {
        permission = false
        noPermission = false
        Updater.later(app)
    }
    val installing = s.phase == Phase.INSTALLING
    val title = when (s.phase) {
        Phase.IDLE, Phase.CHECK -> "SMIX updates"
        Phase.OFFER -> "Update available"
        Phase.CURRENT -> "You’re up to date"
        Phase.CHECK_FAILED -> "Couldn’t check for updates"
        Phase.FAILED -> "Download failed"
        Phase.READY -> "Ready to install"
        Phase.PAUSED -> "Download paused"
        Phase.INSTALLING -> "Installing SMIX"
        Phase.INSTALL_ERROR -> "Install again"
        else -> "Updating SMIX"
    }
    MaterialTheme(colorScheme = darkColorScheme(primary = accent, onPrimary = Ink, surface = Night, onSurface = Paper, onSurfaceVariant = Muted)) {
        AlertDialog(
            onDismissRequest = { if (permission) permission = false else dismiss() },
            shape = RoundedCornerShape(28.dp),
            containerColor = Night,
            title = { Text(if (permission) "Allow SMIX to install updates" else title, fontSize = 23.sp, fontWeight = FontWeight.Bold, color = Paper) },
            text = {
                Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    if (permission) {
                        Text(if (Build.VERSION.SDK_INT < 26) "Android 7 needs Unknown sources enabled in Security for this update. You can turn it back off after installing." else "Android needs your approval to install this update. Turn on “Allow from this source” for SMIX, then go back. Only use it for updates you requested.")
                    } else {
                        if (apk != null) {
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                Text("SMIX " + apk.version, fontSize = 18.sp, color = accent, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                                Text(bytesLabel(apk.size), color = Muted)
                            }
                            if (s.phase == Phase.OFFER) {
                                Text("What’s new", color = Paper, fontWeight = FontWeight.Bold)
                                Text(apk.notes, fontSize = 15.sp, lineHeight = 21.sp, color = Muted)
                            }
                        }
                        if (s.phase in setOf(Phase.DOWNLOADING, Phase.PAUSED, Phase.FAILED)) {
                            LinearProgressIndicator(progress = { s.percent / 100f }, modifier = Modifier.fillMaxWidth(), color = accent, trackColor = Glass)
                            Text(bytesLabel(s.written) + " downloaded", fontSize = 13.sp, color = Muted)
                        }
                        if (s.phase in listOf(Phase.INSTALLING, Phase.CHECK, Phase.VERIFYING)) LinearProgressIndicator(modifier = Modifier.fillMaxWidth(), color = accent)
                        if (s.phase != Phase.OFFER) Text(s.detail(), fontWeight = FontWeight.Medium, color = Paper)
                        if (s.error.isNotBlank() && s.detail() != s.error) Text(s.error, color = Muted)
                        if (noPermission) Text("Installation is off. Tap Install to try again, or choose Later.")
                        if (notice && s.phase in listOf(Phase.DOWNLOADING, Phase.PAUSED, Phase.READY)) Text("Notifications are off. You can return to Settings → Check for updates to see progress.", fontSize = 14.sp)
                        if (s.phase in listOf(Phase.DOWNLOADING, Phase.PAUSED, Phase.FAILED, Phase.READY, Phase.INSTALL_ERROR)) {
                            TextButton(onClick = {
                                Updater.stop(app, true)
                                dismiss()
                            }) { Text("Cancel download", color = Muted) }
                        }
                    }
                }
            },
            confirmButton = {
                when {
                    permission -> Button(onClick = {
                        if (app.canInstallUpdate()) {
                            install()
                        } else {
                            app.updates.edit().putLong("permission", System.currentTimeMillis()).apply()
                            runCatching { settings.launch(
                                    if (Build.VERSION.SDK_INT >= 26) {
                                        Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:" + app.packageName))
                                    } else {
                                        Intent(Settings.ACTION_SECURITY_SETTINGS)
                                    }
                                ) }.onFailure {
                                app.updates.edit().remove("permission").apply()
                                permission = false
                                noPermission = true
                            }
                        }
                    }) { Text("Open settings") }

                    s.phase == Phase.OFFER -> Button(onClick = ::download) { Text("Update") }

                    s.phase == Phase.DOWNLOADING -> Button(onClick = { Updater.stop(app, false) }) { Text("Pause") }

                    s.phase == Phase.PAUSED || s.phase == Phase.FAILED -> Button(onClick = ::download) { Text(if (s.phase == Phase.PAUSED) "Resume" else "Retry") }

                    s.phase == Phase.READY || s.phase == Phase.INSTALL_ERROR -> Button(onClick = ::install) { Text("Install") }

                    s.phase == Phase.CHECK_FAILED -> Button(onClick = { Updater.check(app, true) }) { Text("Retry") }

                    s.phase == Phase.CURRENT || s.phase == Phase.IDLE -> Button(onClick = ::dismiss) { Text("OK") }

                    else -> Unit
                }
            },
            dismissButton = {
                if (s.phase !in setOf(Phase.CURRENT, Phase.IDLE)) {
                    TextButton(onClick = { if (permission) permission = false else dismiss() }) {
                        Text(
                            when {
                                s.phase == Phase.OFFER || permission || s.phase in listOf(Phase.READY, Phase.INSTALL_ERROR) -> "Later"
                                installing -> "Close"
                                s.phase == Phase.CHECK || s.phase == Phase.CHECK_FAILED -> "Close"
                                else -> "Hide"
                            }
                        )
                    }
                }
            }
        )
    }
}
