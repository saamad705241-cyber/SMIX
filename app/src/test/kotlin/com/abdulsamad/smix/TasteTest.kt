package com.abdulsamad.smix

import org.junit.Assert.*
import org.junit.Test

class TasteTest {
    private val now = 1800000000000L
    private val songs = List(16) { Track("t$it", "Title $it", "Artist$it", "", 200) }
    private fun rank(p: Library, seed: Track? = null) = Taste.rank(songs, p, seed, now = now)

    @Test fun rejectsDuplicatesAndQueuedSongs() {
        val result = Taste.rank(songs + songs + songs[0].copy(id = "different"), Library(), songs[4], setOf("t1", "t9"))
        assertEquals(13, result.size)
        assertEquals(result.size, result.distinctBy { it.key }.size)
        assertTrue(result.none { it.id in listOf("t1", "t4", "t9") })
    }

    @Test fun ignoresBufferingAndDoesNotCountShortInterruptions() {
        val p = Library()
        assertEquals(p, p.heard(songs[0], 2100, false, now))
        assertEquals(p, p.heard(songs[1], 1000, true, now))
    }

    @Test fun shortManualSkipDemotes() {
        val p = Library().heard(songs.first(), 4000, true, now)
        assertTrue(p.events.first().skipped)
        assertEquals(songs[0], rank(p).last())
    }

    @Test fun replayAvoidance() {
        val p = Library().heard(songs[0], 67000, true, now)
        assertFalse(p.events.first().skipped)
        assertFalse(songs[0] in rank(p).take(4))
    }

    @Test fun controlsAndPrivacy() {
        val p = Library(learn = false)
        assertEquals(p, p.rememberSearch("one").heard(songs[1], 100000L, true, now))
        assertEquals(rank(p), rank(p.copy(hearts = songs.reversed().take(6), searches = listOf("artist4"))))
    }

    @Test fun learnsFromLikesAndQueries() {
        val t = songs.last()
        assertTrue(rank(Library(hearts = listOf(t))).take(2).contains(t))
        assertTrue(rank(Library().rememberSearch("Artist15")).take(3).contains(t))
    }

    @Test fun freshSlotAndBounds() {
        val p = Library(hearts = songs.take(8))
        val r = rank(p)
        assertTrue(r[0] in p.hearts)
        assertTrue(r[1] !in p.hearts)
        assertEquals(3, Taste.rank(songs, p, limit = 3).size)
    }

    @Test fun anchorArtistAndExposure() {
        val seed = Track("seed", "An unrelated title", "Artist15", "")
        assertTrue(rank(Library(), seed).indexOf(songs.last()) < 4)
        val profile = Library(events = List(14) { Listen(songs[it % 2], now, false) })
        assertTrue(rank(profile).first().id !in listOf("t0", "t1"))
    }

    @Test fun noInventedTracks() {
        assertTrue(Taste.rank(emptyList(), Library(hearts = songs)).isEmpty())
    }

    @Test fun disablingLearningHidesFamiliarity() {
        val profile = Library(hearts = songs.take(3), learn = false)
        assertFalse(profile.knows(songs.first()))
        assertEquals(rank(Library()), rank(profile))
    }
}
