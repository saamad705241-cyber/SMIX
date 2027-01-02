/* Copyright (C) 2027 Abdul Samad. SPDX-License-Identifier: GPL-3.0-only */
package com.abdulsamad.smix

import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.json.JSONObject

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[35])
class TrendingFeedTest {
    private val song = ChartEntry("1", "Evening Road", "Test Artist", 1, null, "2026-12-25")
    @Test fun rejectsWrongArtistAndDifferentVersions() {
        assertTrue(chartMatch(song, Track("a", "Evening Road", "Test Artist", "")))
        assertFalse(chartMatch(song, Track("a", "Evening Road", "Other Artist", "")))
        assertFalse(chartMatch(song, Track("a", "Evening Road (Remix)", "Test Artist", "")))
        assertFalse(chartMatch(song, Track("a", "Evening Roads", "Test Artist", "")))
        assertFalse(chartMatch(song, Track("a", "Evening Road", "Test Artist Tribute", "")))
        assertTrue(chartMatch(song, Track("a", "Evening Road (From \"Test Film\")", "Test Artist", "")))
    }
    @Test fun preservesSourceRanksAndHidesEmptyReels() {
        val chart = parseChart(fixture)
        assertEquals(listOf("Top in India", "New & Hot"), chart.tabs.map { it.name })
        assertEquals(9, chart.tabs.first().entries.first().rank)
        assertEquals(-2, chart.tabs.first().entries.first().movement)
        assertEquals("Apple Music · India", chart.tabs.first().source)
    }
    @Test fun rejectsEmptyCorruptAndFutureFeeds() {
        for (text in listOf("{}", JSONObject(fixture).put("updatedAt", "2999-01-01T00:00:00Z").toString(), fixture.replace("\"rank\":9", "\"rank\":0"))) {
            assertTrue(runCatching { parseChart(text) }.isFailure)
        }
    }
    private val fixture = """{"schema":1,"updatedAt":"2026-12-31T10:00:00Z","top":{"source":"Apple Music · India","songs":[{"id":"1","title":"Evening Road","artist":"Test Artist","rank":9,"movement":-2}]},"new":{"source":"Apple Music · India","songs":[]},"reels":{"source":"SMIX editorial","songs":[]}}"""
}
