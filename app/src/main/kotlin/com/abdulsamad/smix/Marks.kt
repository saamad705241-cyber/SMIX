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

// A single 24-unit grid. Cut diagonals, rounded terminal caps and open contours.
enum class Mark(val data: String, val solid: Boolean = false) {
    Roop("M12 2 C13 8 16 11 22 12 C16 13 13 16 12 22 C11 16 8 13 2 12 C8 11 11 8 12 2 Z M3 5 L6 2 M18 22 L21 19"),
    Home("M3 11 Q3 9 5 7 L10 3.5 Q12 2 14 3.5 L19 7 Q21 9 21 11 V17 Q21 21 17 21 H15 V16 Q15 14 12 14 Q9 14 9 16 V21 H7 Q3 21 3 17 Z"),
    Find("M18.5 10.5 A8 8 0 1 1 2.5 10.5 A8 8 0 1 1 18.5 10.5 Z M16.5 16.5 L21.6 21.6 M6.5 11 Q7 7 11 6.5"),
    Orbit("M20 7 Q23 7 21 11 C17 17 4 20 3 17 C2 15 3 14 5 12 M6 15 A7.5 7.5 0 1 1 9 19 M11 12 H13"),
    Stacks("M3 5 Q3 3 5 3 H8 V21 H5 Q3 21 3 19 Z M12 4 V20 M15 6 L19 5 L22 19 L18 20 Z"),
    People("M13 8 A4.4 4.4 0 1 1 4.2 8 A4.4 4.4 0 1 1 13 8 Z M2 20 Q2 15 8.6 15 Q15 15 15 20 M17 4.3 C21 5 21 11 17 12 M17.7 15.5 Q22 16 22 20"),
    Shuffle("M3 6 H6 Q8 6 10 9 L14 15 Q16 18 18 18 H22 M19 15 L22 18 L19 21 M3 18 H6 Q8 18 10 15 M14 9 Q16 6 18 6 H22 M19 3 L22 6 L19 9"),
    Headset("M3 16 V12 A9 9 0 0 1 21 12 V16 M3 13 Q3 12 5 12 H7 V21 H5 Q3 21 3 19 Z M21 13 Q21 12 19 12 H17 V21 H19 Q21 21 21 19 Z"),
    Download("M12 3 V16 M6 10 L12 16 L18 10 M3 21 H21"),
    Lyrics("M3 3 H21 V21 H3 Z M7 8 H17 M7 12 H17 M7 16 H13"),
    Devices("M10 16 H2 V4 H19 V7 M6 16 V20 M3 20 H10 M14 10 H22 V21 H14 Z"),
    Paste("M8 4 H5 V22 H20 V4 H16 M8 3 H16 V6 H8 Z M12 10 V18 M9 15 L12 18 L15 15"),
    Copy("M8 8 H21 V21 H8 Z M4 16 H3 V3 H16 V4"),
    Bell("M3 17 Q6 15 6 10 A6 6 0 0 1 18 10 Q18 15 21 17 Z M10 20 Q12 23 14 20"),
    Globe("M22 12 A10 10 0 0 1 2 12 A10 10 0 0 1 22 12 M2 12 H22 M12 2 Q4 12 12 22 Q20 12 12 2"),
    Shield("M12 2 L21 6 V11 Q20 19 12 22 Q4 19 3 11 V6 Z M8 12 L11 15 L16 9"),
    Note("M9 17 V5 L21 3 V15 M9 17 A3.5 3 0 1 1 2 17 A3.5 3 0 1 1 9 17 M21 15 A3.5 3 0 1 1 14 15 A3.5 3 0 1 1 21 15"),
    Expand("M3 9 V3 H9 M15 3 H21 V9 M21 15 V21 H15 M3 15 V21 H9"),
    Picture("M2 4 H22 V20 H2 Z M12 11 H19 V17 H12 Z"),
    Trash("M3 6 H21 M9 3 H15 M5 6 L7 21 H17 L19 6 M10 10 V17 M14 10 V17"),
    Code("M7 7 L2 12 L7 17 M17 7 L22 12 L17 17 M14 3 L10 21"),
    Instagram("M8 3 H16 Q21 3 21 8 V16 Q21 21 16 21 H8 Q3 21 3 16 V8 Q3 3 8 3 M16 12 A4 4 0 1 1 8 12 A4 4 0 1 1 16 12 M17 7 V7.35"),
    Cloud("M2 7 Q9 2 17 5 M20 6 L22 7 M5 11 Q10 7 16 10 M9 15 Q12 13 15 15 M12 20 V19.6 M2 2 L22 22"),
    Gear("M3 6 H10 M16 6 H21 M3 17 H7 M13 17 H21 M16 6 A3 3 0 1 1 10 6 A3 3 0 1 1 16 6 Z M13 17 A3 3 0 1 1 7 17 A3 3 0 1 1 13 17 Z"),
    Play("M6 4 Q6 1 9 3 L21 10 Q23.5 12 21 14 L9 21 Q6 23 6 20 Z", true),
    Pause("M4 5 Q4 3 6 3 H8 Q10 3 10 5 V19 Q10 21 8 21 H6 Q4 21 4 19 Z M14 5 Q14 3 16 3 H18 Q20 3 20 5 V19 Q20 21 18 21 H16 Q14 21 14 19 Z", true),
    Next("M3 5 Q3 3 5 4 L15 10.5 Q17 12 15 13.5 L5 20 Q3 21 3 19 Z M18 5 Q20 3 21 5 V19 Q20 21 18 19 Z", true),
    Prev("M21 5 Q21 3 19 4 L9 10.5 Q7 12 9 13.5 L19 20 Q21 21 21 19 Z M6 5 Q4 3 3 5 V19 Q4 21 6 19 Z", true),
    Heart("M12 21 C9 18 2 14 2 9 C2 3 9 1 12 7 C15 1 22 3 22 9 C22 14 15 18 12 21 Z"),
    Queue("M3 5 H21 M3 12 H11 M3 19 H9 M15 11 L22 15.5 L15 20 Z"),
    More("M4 10 A2 2 0 1 0 4.01 10 M12 10 A2 2 0 1 0 12.01 10 M20 10 A2 2 0 1 0 20.01 10", true),
    Down("M4 9 L11 15 Q12 16 13 15 L20 9"),
    Back("M14 4 L6 12 L14 20 M7 12 H21"),
    Up("M5 12 L12 5 L19 12 M12 6 V21"),
    Cross("M5 5 L19 19 M19 5 L5 19"),
    Plus("M4 12 H20 M12 4 V20"),
    After("M3 6 H19 M3 12 H11 M3 18 H8 M16 12 V21 M11.5 16.5 H20.5"),
    Save("M6 3 H18 Q20 3 20 5 V21 L12 16 L4 21 V5 Q4 3 6 3 Z"),
    Wave("M2 10 V14 M7 6 V18 M12 2.5 V21.5 M17 6 V18 M22 10 V14"),
    Clock("M21 12 A9 9 0 0 1 3 12 A9 9 0 0 1 21 12 Z M12 7 V12 L16 14"),
    Moon("M14 3 A9 9 0 1 0 21 14 Q11 17 14 3 M19 3 V8 M16.5 5.5 H21.5"),
    Repeat("M3 11 V9 Q3 6 6 6 H20 L16 2 M21 13 V15 Q21 18 18 18 H4 L8 22"),
    Check("M4 12 L10 18 L21 6"),
    Forward("M10 5 L17 12 L10 19"),
    Reset("M4 4 V10 H10 M4 10 A8.5 8.5 0 1 1 6 18"),
    Arrow("M5 19 L19 5 M6 5 H19 V18"),
    List("M4 5 H20 M4 12 H20 M4 19 H14"),
    Share("M4 11 V20 H20 V11 M12 15 V3 M7 8 L12 3 L17 8"),
    Disc("M21 12 A9 9 0 0 1 3 12 A9 9 0 0 1 21 12 Z M14.2 12 A2.2 2.2 0 0 1 9.8 12 A2.2 2.2 0 0 1 14.2 12 Z M6 11 Q7 7 11 6"),
    Info("M21 12 A9 9 0 0 1 3 12 A9 9 0 0 1 21 12 Z M12 11 V17 M12 7 V7.5");

    val shape by lazy { PathParser().parsePathString(data).toPath() }
}

@Composable fun Glyph(mark: Mark, color: Color = LocalContentColor.current, size: Dp = 23.dp, filled: Boolean = false) {
    Canvas(Modifier.size(size)) {
        val scale = min(this.size.width, this.size.height) / 24f
        scale(scale, scale, Offset.Zero) {
            drawPath(mark.shape, color, style = if (mark.solid || filled) Fill else Stroke(1.95f, cap = StrokeCap.Round, join = StrokeJoin.Round))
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
