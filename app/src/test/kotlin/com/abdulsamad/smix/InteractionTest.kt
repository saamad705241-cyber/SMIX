/* Copyright (C) 2026 Abdul Samad. SPDX-License-Identifier: GPL-3.0-only */
package com.abdulsamad.smix
import android.net.Uri
import android.util.Base64
import androidx.media3.datasource.DataSpec
import java.net.*
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.*
import org.robolectric.annotation.*
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Smix::class)
class InteractionTest {
    @Test fun swipe() {
        assertEquals(Verdict.Like, direction(96f, 10f, 80f))
        assertEquals(Verdict.Skip, direction(-99f, -30f, 80f))
        assertEquals(Verdict.Queue, direction(32f, -130f, 80f))
        assertNull(direction(30f, -14f, 80f))
        assertNull(direction(-6f, 140f, 80f))
    }

    @Test fun roundUndoAndFeedback() {
        val app = RuntimeEnvironment.getApplication() as Smix
        val d = Desk(app)
        val song = Track("123456789ab", "Fixture", "Test", "")
        val round = Round(d)
        round.decided.add(song to Verdict.Like)
        round.decided.removeAt(0)
        assertTrue(round.decided.isEmpty())
        round.decided.add(song to Verdict.Queue)
        round.commit()
        assertEquals(listOf(song), round.queued)
        assertTrue(song.id in round.seen)
    }

    @Test fun localOnly() {
        val d = Desk(RuntimeEnvironment.getApplication() as Smix)
        d.app.net.status.value = false
        val t = Track("123456789ab", "Fixture", "Test", "")
        assertFalse(d.ready(t))
        val s = SongData(d.app, mediaHttp)
        val spec = DataSpec(Uri.parse("smix://listen/" + t.id))
        assertThrows(java.io.IOException::class.java) { s.open(spec) }
        val f = d.app.vault.file(t.id)
        try {
            f.writeBytes(byteArrayOf(11, 22, 33))
            assertTrue(d.ready(t))
            assertEquals(3L, s.open(spec))
            val bytes = ByteArray(3)
            assertEquals(3, s.read(bytes, 0, 3))
            assertArrayEquals(f.readBytes(), bytes)
        } finally {
            s.close()
            f.delete()
        }
    }

    @Test fun roomFrames() {
        val secret = byteArrayOf(-64, -88, 1, 33) + ByteArray(16) { it.toByte() }
        val key = Base64.encodeToString(secret, 11)
        assertNull(roomKey("incomplete"))
        assertNull(roomKey(Base64.encodeToString(ByteArray(20), 11)))
        assertArrayEquals(secret, roomKey(key))
        val host = InetAddress.getLoopbackAddress()
        ServerSocket(0, 1, host).use { listener ->
            Socket(host, listener.localPort).use { a ->
                listener.accept().use { b ->
                    a.soTimeout = 1500
                    b.soTimeout = 1500
                    val tx = RoomWire(a, secret)
                    val rx = RoomWire(b, secret)
                    tx.send(JSONObject().put("position", 200))
                    assertEquals(200, rx.read().getInt("position"))
                    rx.send(JSONObject().put("playing", true))
                    assertTrue(tx.read().getBoolean("playing"))
                }
            }
        }
    }

    @Test fun importedRecords() {
        val t = Track("123456789ab", "Test", "Artist", "https://i.ytimg.com/a")
        assertTrue(t.trusted())
        assertFalse(t.copy(image = "file:///private").trusted())
        assertFalse(t.copy(id = "../").trusted())
        val lib = Library(hearts = listOf(t), events = listOf(Listen(t, 500L, true)), trails = listOf(Trail("one", listOf(t))))
        assertEquals(lib, decode(lib.encode()))
    }
}
