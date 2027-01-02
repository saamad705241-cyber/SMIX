/* Copyright (C) 2026 Abdul Samad. SPDX-License-Identifier: GPL-3.0-only */
package com.abdulsamad.smix

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.min

// Lucide 0.468.0, 24-unit grid. See assets/Lucide-LICENSE.txt.
enum class Mark(val data: String, val solid: Boolean = false) {
    Roop("M21 4L14 4|M10 4L3 4|M21 12L12 12|M8 12L3 12|M21 20L16 20|M12 20L3 20|M14 2L14 6|M8 10L8 14|M16 18L16 22"),
    Home("M15 21v-8a1 1 0 0 0-1-1h-4a1 1 0 0 0-1 1v8|M3 10a2 2 0 0 1 .709-1.528l7-5.999a2 2 0 0 1 2.582 0l7 5.999A2 2 0 0 1 21 10v9a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2z"),
    Find("M3.0 11.0a8.0 8.0 0 1 0 16.0 0a8.0 8.0 0 1 0 -16.0 0Z|m21 21-4.3-4.3"),
    Orbit("m16.24 7.76-1.804 5.411a2 2 0 0 1-1.265 1.265L7.76 16.24l1.804-5.411a2 2 0 0 1 1.265-1.265z|M2.0 12.0a10.0 10.0 0 1 0 20.0 0a10.0 10.0 0 1 0 -20.0 0Z"),
    Stacks("M4.0 3.0H10.0Q11.0 3.0 11.0 4.0V20.0Q11.0 21.0 10.0 21.0H4.0Q3.0 21.0 3.0 20.0V4.0Q3.0 3.0 4.0 3.0Z|M7 3v18|M20.4 18.9c.2.5-.1 1.1-.6 1.3l-1.9.7c-.5.2-1.1-.1-1.3-.6L11.1 5.1c-.2-.5.1-1.1.6-1.3l1.9-.7c.5-.2 1.1.1 1.3.6Z"),
    People("M16 21v-2a4 4 0 0 0-4-4H6a4 4 0 0 0-4 4v2|M5.0 7.0a4.0 4.0 0 1 0 8.0 0a4.0 4.0 0 1 0 -8.0 0Z|M22 21v-2a4 4 0 0 0-3-3.87|M16 3.13a4 4 0 0 1 0 7.75"),
    Shuffle("m18 14 4 4-4 4|m18 2 4 4-4 4|M2 18h1.973a4 4 0 0 0 3.3-1.7l5.454-8.6a4 4 0 0 1 3.3-1.7H22|M2 6h1.972a4 4 0 0 1 3.6 2.2|M22 18h-6.041a4 4 0 0 1-3.3-1.8l-.359-.45"),
    Headset("M3 14h3a2 2 0 0 1 2 2v3a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2v-7a9 9 0 0 1 18 0v7a2 2 0 0 1-2 2h-1a2 2 0 0 1-2-2v-3a2 2 0 0 1 2-2h3"),
    Download("M21 15v4a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2v-4|M7 10 12 15 17 10|M12 15L12 3"),
    Lyrics("M17 6.1H3|M21 12.1H3|M15.1 18H3"),
    Devices("M18 8V6a2 2 0 0 0-2-2H4a2 2 0 0 0-2 2v7a2 2 0 0 0 2 2h8|M10 19v-3.96 3.15|M7 19h5|M18.0 12.0H20.0Q22.0 12.0 22.0 14.0V20.0Q22.0 22.0 20.0 22.0H18.0Q16.0 22.0 16.0 20.0V14.0Q16.0 12.0 18.0 12.0Z"),
    Paste("M15 2H9a1 1 0 0 0-1 1v2c0 .6.4 1 1 1h6c.6 0 1-.4 1-1V3c0-.6-.4-1-1-1Z|M8 4H6a2 2 0 0 0-2 2v14a2 2 0 0 0 2 2h12a2 2 0 0 0 2-2M16 4h2a2 2 0 0 1 2 2v2M11 14h10|m17 10 4 4-4 4"),
    Copy("M10.0 8.0H20.0Q22.0 8.0 22.0 10.0V20.0Q22.0 22.0 20.0 22.0H10.0Q8.0 22.0 8.0 20.0V10.0Q8.0 8.0 10.0 8.0Z|M4 16c-1.1 0-2-.9-2-2V4c0-1.1.9-2 2-2h10c1.1 0 2 .9 2 2"),
    Bell("M10.268 21a2 2 0 0 0 3.464 0|M3.262 15.326A1 1 0 0 0 4 17h16a1 1 0 0 0 .74-1.673C19.41 13.956 18 12.499 18 8A6 6 0 0 0 6 8c0 4.499-1.411 5.956-2.738 7.326"),
    Globe("M2.0 12.0a10.0 10.0 0 1 0 20.0 0a10.0 10.0 0 1 0 -20.0 0Z|M12 2a14.5 14.5 0 0 0 0 20 14.5 14.5 0 0 0 0-20|M2 12h20"),
    Shield("M20 13c0 5-3.5 7.5-7.66 8.95a1 1 0 0 1-.67-.01C7.5 20.5 4 18 4 13V6a1 1 0 0 1 1-1c2 0 4.5-1.2 6.24-2.72a1.17 1.17 0 0 1 1.52 0C14.51 3.81 17 5 19 5a1 1 0 0 1 1 1z|m9 12 2 2 4-4"),
    Note("M9 18V5l12-2v13|M3.0 18.0a3.0 3.0 0 1 0 6.0 0a3.0 3.0 0 1 0 -6.0 0Z|M15.0 16.0a3.0 3.0 0 1 0 6.0 0a3.0 3.0 0 1 0 -6.0 0Z"),
    Expand("M8 3H5a2 2 0 0 0-2 2v3|M21 8V5a2 2 0 0 0-2-2h-3|M3 16v3a2 2 0 0 0 2 2h3|M16 21h3a2 2 0 0 0 2-2v-3"),
    Picture("M2 10h6V4|m2 4 6 6|M21 10V7a2 2 0 0 0-2-2h-7|M3 14v2a2 2 0 0 0 2 2h3|M13.0 14.0H21.0Q22.0 14.0 22.0 15.0V20.0Q22.0 21.0 21.0 21.0H13.0Q12.0 21.0 12.0 20.0V15.0Q12.0 14.0 13.0 14.0Z"),
    Trash("M3 6h18|M19 6v14c0 1-1 2-2 2H7c-1 0-2-1-2-2V6|M8 6V4c0-1 1-2 2-2h4c1 0 2 1 2 2v2|M10 11L10 17|M14 11L14 17"),
    Code("M16 18 22 12 16 6|M8 6 2 12 8 18"),
    Instagram("M7.0 2.0H17.0Q22.0 2.0 22.0 7.0V17.0Q22.0 22.0 17.0 22.0H7.0Q2.0 22.0 2.0 17.0V7.0Q2.0 2.0 7.0 2.0Z|M16 11.37A4 4 0 1 1 12.63 8 4 4 0 0 1 16 11.37z|M17.5 6.5L17.51 6.5"),
    Cloud("M12 20h.01|M8.5 16.429a5 5 0 0 1 7 0|M5 12.859a10 10 0 0 1 5.17-2.69|M19 12.859a10 10 0 0 0-2.007-1.523|M2 8.82a15 15 0 0 1 4.177-2.643|M22 8.82a15 15 0 0 0-11.288-3.764|m2 2 20 20"),
    Gear("M12.22 2h-.44a2 2 0 0 0-2 2v.18a2 2 0 0 1-1 1.73l-.43.25a2 2 0 0 1-2 0l-.15-.08a2 2 0 0 0-2.73.73l-.22.38a2 2 0 0 0 .73 2.73l.15.1a2 2 0 0 1 1 1.72v.51a2 2 0 0 1-1 1.74l-.15.09a2 2 0 0 0-.73 2.73l.22.38a2 2 0 0 0 2.73.73l.15-.08a2 2 0 0 1 2 0l.43.25a2 2 0 0 1 1 1.73V20a2 2 0 0 0 2 2h.44a2 2 0 0 0 2-2v-.18a2 2 0 0 1 1-1.73l.43-.25a2 2 0 0 1 2 0l.15.08a2 2 0 0 0 2.73-.73l.22-.39a2 2 0 0 0-.73-2.73l-.15-.08a2 2 0 0 1-1-1.74v-.5a2 2 0 0 1 1-1.74l.15-.09a2 2 0 0 0 .73-2.73l-.22-.38a2 2 0 0 0-2.73-.73l-.15.08a2 2 0 0 1-2 0l-.43-.25a2 2 0 0 1-1-1.73V4a2 2 0 0 0-2-2z|M9.0 12.0a3.0 3.0 0 1 0 6.0 0a3.0 3.0 0 1 0 -6.0 0Z"),
    Play("M6 3 20 12 6 21 6 3Z"),
    Pause("M15.0 4.0H17.0Q18.0 4.0 18.0 5.0V19.0Q18.0 20.0 17.0 20.0H15.0Q14.0 20.0 14.0 19.0V5.0Q14.0 4.0 15.0 4.0Z|M7.0 4.0H9.0Q10.0 4.0 10.0 5.0V19.0Q10.0 20.0 9.0 20.0H7.0Q6.0 20.0 6.0 19.0V5.0Q6.0 4.0 7.0 4.0Z"),
    Next("M5 4 15 12 5 20 5 4Z|M19 5L19 19"),
    Prev("M19 20 9 12 19 4 19 20Z|M5 19L5 5"),
    Heart("M19 14c1.49-1.46 3-3.21 3-5.5A5.5 5.5 0 0 0 16.5 3c-1.76 0-3 .5-4.5 2-1.5-1.5-2.74-2-4.5-2A5.5 5.5 0 0 0 2 8.5c0 2.3 1.5 4.05 3 5.5l7 7Z"),
    Queue("M21 15V6|M18.5 18a2.5 2.5 0 1 0 0-5 2.5 2.5 0 0 0 0 5Z|M12 12H3|M16 6H3|M12 18H3"),
    More("M11.0 12.0a1.0 1.0 0 1 0 2.0 0a1.0 1.0 0 1 0 -2.0 0Z|M18.0 12.0a1.0 1.0 0 1 0 2.0 0a1.0 1.0 0 1 0 -2.0 0Z|M4.0 12.0a1.0 1.0 0 1 0 2.0 0a1.0 1.0 0 1 0 -2.0 0Z"),
    Down("m6 9 6 6 6-6"),
    Back("m12 19-7-7 7-7|M19 12H5"),
    Up("m5 12 7-7 7 7|M12 19V5"),
    Cross("M18 6 6 18|m6 6 12 12"),
    Plus("M5 12h14|M12 5v14"),
    After("M11 12H3|M16 6H3|M16 18H3|M18 9v6|M21 12h-6"),
    Save("m19 21-7-4-7 4V5a2 2 0 0 1 2-2h10a2 2 0 0 1 2 2v16z"),
    Wave("M2 10v3|M6 6v11|M10 3v18|M14 8v7|M18 5v13|M22 10v3"),
    Clock("M2.0 12.0a10.0 10.0 0 1 0 20.0 0a10.0 10.0 0 1 0 -20.0 0Z|M12 6 12 12 16 14"),
    Moon("M12 3a6 6 0 0 0 9 9 9 9 0 1 1-9-9Z"),
    Repeat("m17 2 4 4-4 4|M3 11v-1a4 4 0 0 1 4-4h14|m7 22-4-4 4-4|M21 13v1a4 4 0 0 1-4 4H3"),
    Check("M20 6 9 17l-5-5"),
    Forward("m9 18 6-6-6-6"),
    Reset("M3 12a9 9 0 1 0 9-9 9.75 9.75 0 0 0-6.74 2.74L3 8|M3 3v5h5"),
    Arrow("M7 7h10v10|M7 17 17 7"),
    List("M4 12L20 12|M4 6L20 6|M4 18L20 18"),
    Share("M4 12v8a2 2 0 0 0 2 2h12a2 2 0 0 0 2-2v-8|M16 6 12 2 8 6|M12 2L12 15"),
    Disc("M2.0 12.0a10.0 10.0 0 1 0 20.0 0a10.0 10.0 0 1 0 -20.0 0Z|M6 12c0-1.7.7-3.2 1.8-4.2|M10.0 12.0a2.0 2.0 0 1 0 4.0 0a2.0 2.0 0 1 0 -4.0 0Z|M18 12c0 1.7-.7 3.2-1.8 4.2"),
    Info("M2.0 12.0a10.0 10.0 0 1 0 20.0 0a10.0 10.0 0 1 0 -20.0 0Z|M12 16v-4|M12 8h.01"),
    Trending("M22 7 13.5 15.5 8.5 10.5 2 17|M16 7 22 7 22 13"),
    Hot("M8.5 14.5A2.5 2.5 0 0 0 11 12c0-1.38-.5-2-1-3-1.072-2.143-.224-4.054 2-6 .5 2.5 2 4.9 4 6.5 2 1.6 3 3.5 3 5.5a7 7 0 1 1-14 0c0-1.153.433-2.294 1-3a2.5 2.5 0 0 0 2.5 2.5z"),
    Books("m16 6 4 14|M12 6v14|M8 8v12|M4 4v16"),
    GroupRound("M18 21a8 8 0 0 0-16 0|M5.0 8.0a5.0 5.0 0 1 0 10.0 0a5.0 5.0 0 1 0 -10.0 0Z|M22 20c0-3.37-2-6.5-4-8a5 5 0 0 0-.45-8.3");
    val shape by lazy { Path().apply {
        data.split('|').forEach { segment -> addPath(PathParser().parsePathString(segment).toPath()) }
    } }
}

@Composable fun Glyph(mark: Mark, color: Color = LocalContentColor.current, size: Dp = 23.dp, filled: Boolean = false) {
    val alternate = LocalIconVariant.current
    val glyph = if (!alternate) mark else when(mark) {
        Mark.Trending -> Mark.Hot
        Mark.Stacks -> Mark.Books
        Mark.People -> Mark.GroupRound
        Mark.Disc -> Mark.Roop
        else -> mark
    }
    Canvas(Modifier.size(size)) {
        val scale = min(this.size.width, this.size.height) / 24f
        scale(scale, scale, Offset.Zero) {
            drawPath(glyph.shape, color, style = if (filled && mark == Mark.Heart) Fill else Stroke(2f, cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
    }
}

@Composable fun Key(
    mark: Mark,
    label: String,
    tint: Color = Paper,
    background: Color = Color.Transparent,
    size: Dp = 48.dp,
    icon: Dp = 23.dp,
    filled: Boolean = false,
    enabled: Boolean = true,
    action: () -> Unit
) {
    IconButton(
        onClick = action,
        enabled = enabled,
        modifier = Modifier.size(size).semantics { contentDescription = label }
            .background(background, CircleShape)
    ) {
        if (mark == Mark.Play || mark == Mark.Pause) {
            PlayShape(mark == Mark.Pause, tint, icon)
        } else {
            Glyph(mark, tint.copy(alpha = if (enabled) tint.alpha else .48f), icon, filled)
        }
    }
}

internal val LocalIconVariant = compositionLocalOf { false }
