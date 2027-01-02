/* Copyright (C) 2026 Abdul Samad. SPDX-License-Identifier: GPL-3.0-only */
package com.abdulsamad.smix

import java.util.Calendar
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Smix::class)
class StudioTest {
    private val demo = Track("abcdef01234", "Test one", "Artist A", "", 190, "Hindi Rock")

    @Test fun strictIndiaChart() {
        assertTrue(indiaChart("Weekly Top Songs – India"))
        assertFalse(indiaChart("Weekly Top Songs – Indonesia"))
        assertFalse(indiaChart("Daily Top Songs India"))
        assertFalse(indiaChart("Top Music Videos India"))
    }

    @Test fun nothingInvented() {
        assertTrue(journeyTracks(List(5) { emptyList() }, 30).isEmpty())
        assertTrue(journeyTracks(List(5) { listOf(demo) }, 30).isEmpty())
        assertTrue(journeyLengths(listOf(demo), 30).isEmpty())
    }

    @Test fun progressiveTimedMix() {
        val bands = List(5) { i -> List(14) { Track("song" + i + "x" + it, "Track $i-$it", "Tester $i", "", 168 + (it * 37) % 72) } }
        val plan = journeyPlan("Sleep", "Workout")
        assertEquals("Sleep", plan.first())
        assertEquals("Workout", plan.last())
        assertTrue(plan.distinct().size >= 4)
        assertEquals(plan.reversed(), journeyPlan("Workout", "Sleep"))
        for (minutes in listOf(15, 30, 45, 60)) {
            val tracks = journeyTracks(bands, minutes)
            assertTrue("songs for $minutes", tracks.isNotEmpty())
            val indices = tracks.map { song -> bands.indexOfFirst { song in it } }
            assertEquals(0, indices.first())
            assertEquals(4, indices.last())
            assertEquals(indices.sorted(), indices)
            assertEquals(tracks.size, tracks.distinctBy { it.key }.size)
            val lengths = journeyLengths(tracks, minutes)
            assertEquals(minutes * 60, lengths.sum())
            for ((i, song)in tracks.withIndex()) {
                assertTrue(lengths[i] in 1..song.seconds)
                val item = song.media(bounded = true, limitMs = 1000L * lengths[i])
                assertEquals(lengths[i] * 1000L, item.clippingConfiguration.endPositionMs)
            }
        }
    }

    @Test fun passportAndMigration() {
        val l = Library().heard(demo, 31000L, false, 900L)
        assertEquals(listOf(demo), l.stamps)
        assertEquals(l, decode(l.encode()))
        val before = org.json.JSONObject(l.encode()).apply { remove("stamps") }
        assertEquals(l.events, decode(before.toString()).events)
        val alt = demo.copy(id = "new00000000", title = "Song 2")
        assertEquals(1, l.heard(alt, 60000, false, 901L).stamps.size)
        val fresh = alt.copy(tags = "Tamil")
        assertEquals(2, l.heard(fresh, 60000, false, 901L).stamps.size)
        assertTrue(Library().heard(demo, 2400L, true, 900L).stamps.isEmpty())
    }

    @Test fun timeWindows() {
        val day = 86400000L
        val now = 100L * day
        val other = demo.copy(id = "new00000000", title = "Song 2")
        val history = Library(hearts = listOf(demo), events = listOf(Listen(demo, now - 21 * day, false), Listen(other, now - 2 * day, false), Listen(demo, now, true)))
        assertEquals(listOf(demo), memories(history, now))
        assertEquals(listOf(other), weekRecap(history, now))
        val date = Calendar.getInstance(java.util.TimeZone.getTimeZone("UTC")).apply {
            clear()
            set(2026, 11, 31, 23, 59, 0)
        }
        assertEquals(60000L, alarmTime(0, 0, date) - date.timeInMillis)
        val n = today(date)
        date.add(Calendar.MINUTE, 1)
        assertNotEquals(n, today(date))
    }

    @Test fun cardsArePrivatePngFiles() {
        val app = RuntimeEnvironment.getApplication() as Smix
        val uri = renderCard(app, "Card title", "Writer", "A note for you", 0xff7aaabb.toInt())
        assertEquals("content", uri.scheme)
        assertEquals(app.packageName + ".cards", uri.authority)
        val file = java.io.File(java.io.File(app.cacheDir, "cards"), requireNotNull(uri.lastPathSegment))
        val bytes = file.readBytes()
        assertArrayEquals(byteArrayOf(-119, 80, 78, 71, 13, 10, 26, 10), bytes.copyOf(8))
        val dim = java.nio.ByteBuffer.wrap(bytes, 16, 8)
        assertEquals(1080, dim.int)
        assertEquals(1350, dim.int)
    }
}
