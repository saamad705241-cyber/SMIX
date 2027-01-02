/* Copyright (C) 2027 Abdul Samad. SPDX-License-Identifier: GPL-3.0-only */
package com.abdulsamad.smix

import androidx.compose.ui.graphics.toArgb
import androidx.core.graphics.ColorUtils
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[35])
class PaletteAuditTest {
    @Test fun controlsAndTextHaveContrast() {
        for (accent in tints + TonePeach) {
            val palette = themeFor(accent)
            for (surface in listOf(palette.background,palette.surface,palette.elevated,palette.disabled)) {
                for (text in listOf(Paper,Muted)) {
                    assertTrue(ColorUtils.calculateContrast(text.toArgb(),surface.toArgb()) >= 4.5)
                }
            }
            assertTrue(ColorUtils.calculateContrast(palette.background.toArgb(),accent.toArgb()) >= 4.5)
        }
    }
    @Test fun allSurfacesFollowArt() {
        val first=themeFor(Gold)
        val second=themeFor(ToneGreen)
        assertNotEquals(first.background, second.background)
        assertNotEquals(first.surface, second.surface)
        assertNotEquals(first.elevated, second.elevated)
        assertNotEquals(first.shimmer, second.shimmer)
        assertNotEquals(first.disabled, second.disabled)
    }
    @Test fun allIconPathsCanBeDrawn() {
        Mark.entries.forEach { assertFalse(it.name,it.shape.isEmpty) }
    }
}
