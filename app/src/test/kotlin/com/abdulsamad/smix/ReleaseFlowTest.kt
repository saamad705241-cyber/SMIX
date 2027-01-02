/* Copyright (C) 2027 Abdul Samad. SPDX-License-Identifier: GPL-3.0-only */
package com.abdulsamad.smix

import android.content.Intent
import android.os.Build
import java.io.File
import kotlinx.coroutines.*
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Smix::class)
class ReleaseFlowTest {
    private val ctx get() = RuntimeEnvironment.getApplication()

    @org.junit.Before fun disk() {
        org.robolectric.shadows.ShadowStatFs.registerStats(ctx.noBackupFilesDir, 200000, 160000, 150000)
    }
    private val sha = "a".repeat(64)
    private val installed = Identity("com.abdulsamad.smix", 48, "2.4.0", setOf("owner"))
    private val candidate = installed.copy(code = 49, version = "2.4.1")
    private fun data(): JSONObject {
        val item = JSONObject().put("id", 147L).put("name", "SMIX-2.4.1.apk").put("state", "uploaded").put("size", 12L).put("digest", "sha256:" + sha)
        return JSONObject().put("assets", JSONArray().put(item)).put("body", "Download in the background").put("tag_name", "v2.4.1")
    }

    @Test fun stableReleaseAndDailyGate() {
        val actual = readRelease(data().toString(), installed.version)!!
        assertEquals("2.4.1", actual.version)
        assertEquals(12L, actual.size)
        assertEquals("Download in the background", actual.notes)
        assertEquals(actual, Release.restore(actual.encode()))
        assertNull(readRelease(data().toString(), "2.4.1"))
        assertNull(readRelease(data().toString(), "2.5.0"))
        assertNull(readRelease(data().put("prerelease", true).toString(), "2.4.0"))
        assertNull(readRelease(data().put("draft", true).toString(), "2.4.0"))
        assertTrue(parseVersion("v2.10.0") > parseVersion("2.9.9"))
        assertTrue(checkDue(0, 1234))
        assertFalse(checkDue(10000, 10001))
        assertFalse(checkDue(10000, 10000 + DAY_MS - 1))
        assertTrue(checkDue(10000, 10000 + DAY_MS))
    }

    @Test fun rejectUnknownChecksumAndAmbiguousApks() {
        val bad = data()
        val items = bad.getJSONArray("assets")
        items.getJSONObject(0).remove("digest")
        assertThrows(UpdateProblem::class.java) { readRelease(bad.toString(), "2.4.0") }
        val split = data()
        val choices = split.getJSONArray("assets")
        choices.getJSONObject(0).put("name", "arm.apk")
        choices.put(JSONObject(choices.getJSONObject(0).toString()).put("name", "x86.apk"))
        assertThrows(UpdateProblem::class.java) { readRelease(split.toString(), "2.4.0") }
    }

    @Test fun rejectOtherSignerPackageAndRollback() {
        validateUpdate(installed, candidate, "2.4.1")
        for (wrong in listOf(candidate.copy(code = 48), candidate.copy(code = 47), candidate.copy(version = "3.0.0"), candidate.copy(id = "other"), candidate.copy(certificates = emptySet()), candidate.copy(certificates = setOf("other")))) {
            assertThrows(UpdateProblem::class.java) { validateUpdate(installed, wrong, "2.4.1") }
        }
    }

    @Test fun resumeWithoutRepeatingThePrefix() {
        val path = File(ctx.noBackupFilesDir, "range-test.apk")
        val bytes = ByteArray(154000) { (it % 213).toByte() }
        path.writeBytes(bytes.copyOfRange(0, 67000))
        val release = Release("2.4.1", "", bytes.size.toLong(), 147, sha)
        val client = OkHttpClient.Builder().addInterceptor { chain ->
            val request = chain.request()
            assertEquals(RELEASES + "/assets/147", request.url.toString())
            assertEquals("bytes=67000-", request.header("Range"))
            assertNull(request.header("Authorization"))
            Response.Builder().request(request).protocol(Protocol.HTTP_1_1).message("Partial")
                .code(206).header("Content-Range", "bytes 67000-153999/154000")
                .body(bytes.copyOfRange(67000, 154000).toResponseBody()).build()
        }.build()
        var done = 0L
        runBlocking { transfer(release, path, client) { n, _ -> done = n } }
        assertArrayEquals(bytes, path.readBytes())
        assertEquals(154000L, done)
        assertEquals(100, UpdateState(Phase.READY, release, done).percent)
        path.delete()
    }

    @Test fun retryServerIgnoringRangeAndCorruption() {
        val file = File(ctx.noBackupFilesDir, "retry.apk")
        file.writeText("abc")
        val release = Release("2.4.1", "", 3, 147, sha256(file))
        assertEquals("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad", release.sha)
        file.writeText("ab")
        val client = OkHttpClient.Builder().addInterceptor { chain ->
            Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).message("OK")
                .code(200).body("abc".toResponseBody()).build()
        }.build()
        runBlocking { transfer(release, file, client) { _, _ -> } }
        assertEquals("abc", file.readText())
        file.writeText("abX")
        val issue = assertThrows(UpdateProblem::class.java) { verifyUpdate(ctx, file, release) }
        assertTrue(issue.discard)
        assertTrue(issue.reason.contains("SHA-256"))
        file.delete()
    }

    @Test fun invalidRangeStorageAndConnectionErrors() {
        assertThrows(UpdateProblem::class.java) { acceptedOffset(206, 3, "bytes 0-3/4", 4) }
        assertThrows(UpdateProblem::class.java) { checkSpace(File(ctx.filesDir, "x"), Long.MAX_VALUE / 3) }
        assertTrue(failureText(java.net.UnknownHostException()).contains("internet"))
        assertTrue(failureText(java.io.IOException("ENOSPC")).contains("storage"))
    }

    @Test fun notificationActions() {
        val r = Release("2.4.1", "", 100, 123, sha)
        val transfer = updateNotification(ctx, UpdateState(Phase.DOWNLOADING, r, 55, 2048))
        assertEquals(55, transfer.extras.getInt(android.app.Notification.EXTRA_PROGRESS))
        assertEquals(listOf("Pause", "Cancel"), transfer.actions.map { it.title.toString() })
        assertTrue(transfer.extras.getCharSequence(android.app.Notification.EXTRA_TEXT).toString().contains("55%"))
        val ready = updateNotification(ctx, UpdateState(Phase.READY, r, 100))
        assertTrue(ready.actions.any { it.title.toString() == "Install" })
        val paused = updateNotification(ctx, UpdateState(Phase.PAUSED, r, 55))
        assertEquals("Resume", paused.actions.first().title)
    }

    @Test fun pendingInstallAndAbortedResult() {
        val r = Release("2.4.1", "", 100, 231, sha)

        Updater.init(ctx)
        Updater.set(ctx, UpdateState(Phase.INSTALLING, r, 100))
        ctx.updates.edit().putInt("session", 42).commit()
        fun result(id: Int, status: Int) = Intent(INSTALL_STATUS).putExtra(android.content.pm.PackageInstaller.EXTRA_SESSION_ID, id).putExtra(android.content.pm.PackageInstaller.EXTRA_STATUS, status)
        Updater.result(ctx, result(41, 1))
        assertEquals(Phase.INSTALLING, Updater.state.value.phase)
        Updater.result(ctx, result(42, -1).putExtra(Intent.EXTRA_INTENT, Intent("system-confirmation")))
        assertNotNull(Updater.confirmation.value)
        Updater.result(ctx, result(42, android.content.pm.PackageInstaller.STATUS_FAILURE_ABORTED))
        assertEquals(Phase.INSTALL_ERROR, Updater.state.value.phase)
        assertTrue(Updater.state.value.error.contains("cancelled"))
        Updater.clear(ctx)
    }

    @Test fun downloadVerifyAndSubmitToInstaller() {
        val pm = ctx.packageManager
        val mock = org.robolectric.Shadows.shadowOf(pm)
        fun info(version: String, number: Long, owner: String) = android.content.pm.PackageInfo().apply {
            packageName = ctx.packageName
            versionName = version
            longVersionCode = number
            val signer = android.content.pm.Signature(owner.toByteArray())
            signingInfo = android.content.pm.SigningInfo().also { org.robolectric.Shadows.shadowOf(it).setSignatures(arrayOf(signer)) }
        }
        val old = info("2.4.0", 48, "owner")
        val newer = info("2.4.1", 49, "owner")
        mock.installPackage(old)
        val apk = ctx.updateFile
        val payload = ByteArray(50000) { it.toByte() }
        apk.writeBytes(payload)
        val r = Release("2.4.1", "Updates", apk.length(), 147, sha256(apk))
        apk.writeBytes(payload.take(300).toByteArray())
        val http = OkHttpClient.Builder().addInterceptor { chain ->
            Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).message("Partial")
                .code(206).header("Content-Range", "bytes 300-49999/50000").body(payload.copyOfRange(300, 50000).toResponseBody()).build()
        }.build()
        runBlocking { transfer(r, apk, http) { _, _ -> } }
        mock.setPackageArchiveInfo(apk.absolutePath, info("2.4.1", 49, "bad"))
        assertThrows(UpdateProblem::class.java) { verifyUpdate(ctx, apk, r) }
        mock.setPackageArchiveInfo(apk.absolutePath, newer)
        verifyUpdate(ctx, apk, r)
        stageUpdate(ctx, r)
        val id = ctx.updates.getInt("session", -1)
        assertTrue(id >= 0)
        assertEquals(ctx.packageName, pm.packageInstaller.getSessionInfo(id)!!.appPackageName)
        Updater.result(ctx, Intent(INSTALL_STATUS).putExtra(android.content.pm.PackageInstaller.EXTRA_SESSION_ID, id).putExtra(android.content.pm.PackageInstaller.EXTRA_STATUS, 0))
        assertFalse(apk.exists())
    }
}
