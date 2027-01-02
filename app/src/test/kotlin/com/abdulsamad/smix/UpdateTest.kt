package com.abdulsamad.smix
import org.junit.Assert.*
import org.junit.Test
class UpdateTest {
    private val seed = Track("0", "Sunset Party", "Khesari Lal Yadav", "", 200)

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

    @Test fun endlessExcludesSeenAndAlternateUploads() {
        val pool = (1..90).map { seed.copy(id = "id$it", title = "title$it") }
        val results = freshCards(pool + pool.map { it.copy(id = "alt" + it.id) }, pool.take(5), setOf("id6"), setOf(pool[5].key))
        assertEquals(pool.drop(6), results)
    }
}
