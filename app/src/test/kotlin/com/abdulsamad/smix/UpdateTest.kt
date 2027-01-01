package com.abdulsamad.smix
import org.junit.Assert.*
import org.junit.Test
class UpdateTest {
    private val seed = Track("0", "Sunset Party", "Khesari Lal Yadav", "", 200)

    @Test fun matchOnlySameRecording() {
        assertTrue(sameRecording(seed, "Sunset Party (Official Lyric Video)", listOf(seed.artist), 204))
        assertTrue(sameRecording(seed, "Sunset Party (Official Music Video)", listOf(seed.artist), 258))
        assertFalse(sameRecording(seed, "Sunset Party Remix", listOf(seed.artist), 200))
        assertFalse(sameRecording(seed, "Sunset Party", listOf("Other artist"), 200))
        assertFalse(sameRecording(seed, "Sunset Party", listOf(seed.artist), 360))
    }

    @Test fun contextAndOrder() {
        val same = seed.copy(id = "1", title = "Next Party")
        val similar = Track("2", "Party", "Shilpi Raj", "", 220)
        val wrong = similar.copy(id = "3", title = "Sad")
        val list = contextualPool(seed, listOf(wrong, similar, same, similar.copy(id = "4", artist = "Other", tags = "Hindi")))
        assertEquals(listOf(similar, same), list)
        assertEquals(same, Taste.rank(list, Library(), seed, continuation = true).first())
    }

    @Test fun typo() {
        assertEquals("Punjabi", correction("Punjbi", languages))
        assertNull(correction("Tamil", languages))
        assertNull(correction("Unrelated", genres))
    }

    @Test fun tasteAndSession() {
        val first = seed.copy(id = "5", title = "Joy", artist = "One", tags = "Punjabi")
        val second = first.copy(id = "6", title = "Glow", artist = "Two", tags = "Tamil")
        val pool = listOf(first, second)
        assertEquals(second, Taste.rank(pool, Library(), choices = setOf("Tamil", "Two")).first())
        val current = Library(events = listOf(Listen(first.copy(id = "7", title = "Past"), System.currentTimeMillis(), false)))
        assertEquals(first, Taste.rank(pool, current, choices = setOf("Tamil", "Two")).first())
    }

    @Test fun frameGate() {
        val still = IntArray(336) { 0xff323232.toInt() }
        assertFalse(movingFrames(still, still.copyOf()))
        assertFalse(movingFrames(still, IntArray(336) { if (it < 10) 0 else still[it] }))
        assertTrue(movingFrames(still, IntArray(336) { 0xffc0b050.toInt() }))
    }

    @Test fun introAlignment() {
        val a = (1..5).map { com.metrolist.innertubex.pages.LyricLine("sample$it", it * 2000L, it * 2000L + 300) }
        assertEquals(19000L, lyricOffset(a, a.map { it.copy(startMillis = it.startMillis + 19000) }))
        assertNull(lyricOffset(a, a.take(2)))
        assertNull(lyricOffset(a, a.mapIndexed { i, v -> v.copy(startMillis = i * 9500L) }))
    }
}
