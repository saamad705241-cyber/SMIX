/* Copyright (C) 2026 Abdul Samad. SPDX-License-Identifier: GPL-3.0-only */
@file:OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class, ExperimentalSharedTransitionApi::class)

package com.abdulsamad.smix

import android.os.Build
import android.os.SystemClock
import androidx.activity.compose.BackHandler
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.*
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.*
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.*
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.*
import androidx.compose.ui.unit.*
import androidx.compose.ui.zIndex
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.media3.common.Player
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.allowHardware
import coil3.toBitmap
import kotlin.math.*
import kotlinx.coroutines.*

val sleeves = listOf("Sitara", "Saadgi", "Vinyl", "Aasman", "Alfaaz")
val strokes = listOf("Lehar", "Dhadkan", "Sargam", "Taal", "Moti")
internal fun starRadius(theta: Double) = .461 + .013 * cos(8 * theta) + .009 * cos(4 * theta)
private object Star : Shape {
    override fun createOutline(size: androidx.compose.ui.geometry.Size, layoutDirection: LayoutDirection, density: Density): Outline {
        val path = Path()
        for (i in 0..192) {
            val theta = PI * i / 96
            val r = starRadius(theta) / max(abs(cos(theta)), abs(sin(theta)))
            val x = size.width * (.5 + r * cos(theta)).toFloat()
            val y = size.height * (.5 + r * sin(theta)).toFloat()
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        path.close()
        return Outline.Generic(path)
    }
}

@Composable fun Cover(d: Desk, t: Track, style: String) {
    val simple = Simple.current
    val items = d.queue
    val next = remember(items, d.index) { (1..3).map { items.getOrNull(d.index + it)?.track() } }
    val tint = Accent.current
    BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        val edge = minOf(maxWidth, maxHeight)
        Crossfade(t, animationSpec = if (simple) snap() else tween(280), label = "record") { song ->
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                when (style) {
                    "Vinyl" -> Sleeve(song, d)

                    "Aasman" -> Art(song, Modifier.fillMaxSize().flight("current"), Cut, 800)

                    "Alfaaz" -> {
                        val lines by produceState(emptyList<com.metrolist.innertubex.pages.LyricLine>(), song.id) {
                            if (!d.testing) {
                                try {
                                    value = d.app.source.words(song.id)
                                } catch (e: Exception) {
                                    ensureActive()
                                }
                            }
                        }
                        val at = position(d, 220)
                        val current = lines.indexOfLast { it.startMillis in 0..at }.coerceAtLeast(0)
                        if (lines.none { it.startMillis >= 0 }) {
                            Art(song, Modifier.size(edge * .85f).flight("current"), Album, 640)
                        } else {
                            Column(Modifier.fillMaxSize().padding(12.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.Center) {
                                (current - 1..current + 2).forEach { i ->
                                    lines.getOrNull(i)?.let { line ->
                                        Text(
                                            line.text,
                                            Modifier.fillMaxWidth().clickable(enabled = line.startMillis >= 0) { d.player?.seekTo(line.startMillis) }.padding(vertical = 7.dp),
                                            color = if (i == current) tint else Muted,
                                            fontSize = if (i == current) 29.sp else 19.sp,
                                            lineHeight = 33.sp,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                }
                            }
                        }
                    }

                    "Saadgi" -> Art(song, Modifier.size(edge).flight("current").shadow(10.dp, Album), Album, 820)

                    else -> {
                        val side = edge * .73f
                        listOf(-36f, 29f, -17f).forEachIndexed { i, rot ->
                            val future = next[i]
                            val m = Modifier.size(side).rotate(rot).alpha(.30f + i * .08f)
                            if (future == null) Box(m.clip(Album).background(tint.copy(.30f))) else Art(future, m, Album, 300)
                        }
                        Art(song, Modifier.size(side * 1.09f).flight("current").shadow(12.dp, Star), Star, 840)
                    }
                }
            }
        }
    }
}

@Composable fun Rhythm(d: Desk, value: Float, c: Color, simple: Boolean) {
    val kind = d.opts.get("seek", strokes.first())
    val phase = if (d.running && !simple && kind != strokes.last()) rememberInfiniteTransition(label = "beat").animateFloat(0f, 1f, infiniteRepeatable(tween(1600, easing = LinearEasing)), label = "pulse") else remember { mutableFloatStateOf(0f) }
    val ink = Paper.copy(.26f)
    Canvas(Modifier.fillMaxWidth().height(26.dp)) {
        val x = size.width * value
        val y = size.height / 2
        val v = phase.value
        val w = 3.dp.toPx()
        when (kind) {
            "Lehar" -> {
                val path = Path()
                val n = (size.width / 2.dp.toPx()).toInt().coerceAtLeast(2)
                val wavelength = 30.dp.toPx()
                val amplitude = 2.3.dp.toPx()
                repeat(n + 1) { i ->
                    val u = i * size.width / n
                    val h = if (d.running && !simple && u < x) sin((u / wavelength - v) * 2 * PI).toFloat() * amplitude else 0f
                    if (i == 0) path.moveTo(u, y + h) else path.lineTo(u, y + h)
                }
                drawPath(path, Brush.horizontalGradient(0f to c, value to c, value to ink, 1f to ink), style = Stroke(w, cap = StrokeCap.Round))
            }

            "Taal", "Moti" -> {
                val count = (size.width / 6.dp.toPx()).toInt().coerceAtLeast(2)
                repeat(count + 1) { i ->
                    val u = size.width * i / count
                    val a = if (u <= x) c else ink
                    if (kind == "Moti") {
                        drawCircle(a, 1.9.dp.toPx(), Offset(u, y))
                    } else {
                        val h = (3 + abs(sin(i * 1.18f + v * 6.28f)) * 5).dp.toPx()
                        drawLine(a, Offset(u, y - h), Offset(u, y + h), w, StrokeCap.Round)
                    }
                }
            }

            else -> {
                drawLine(ink, Offset(0f, y), Offset(size.width, y), w)
                drawLine(c, Offset(0f, y), Offset(x, y), w, StrokeCap.Round)
                if (kind == "Dhadkan") drawCircle(c.copy(.26f), (7 + abs(sin(v * 6.28f)) * 5).dp.toPx(), Offset(x, y))
                if (kind == "Sargam" && d.running && !simple) {
                    repeat(2) {
                        val u = (v + it * .5f) % 1f
                        val center = Offset(x + (u * 9).dp.toPx(), y - u * 12.dp.toPx())
                        drawCircle(c.copy(1f - u), 2.6.dp.toPx(), center)
                        drawLine(c.copy(1f - u), center + Offset(2.dp.toPx(), 0f), center + Offset(2.dp.toPx(), -6.dp.toPx()), 1.5.dp.toPx())
                    }
                }
            }
        }
    }
}

@Composable fun Roop(d: Desk) {
    val p = d.opts
    d.now?.let { t ->
        // A preview may live in a dialog window. Shared elements must never cross layout roots,
        // and a preview must not compete with the real player for the "current" artwork key.
        CompositionLocalProvider(LocalStage provides null, LocalPage provides null) {
            Box(Modifier.fillMaxWidth().height(208.dp).padding(8.dp)) { Cover(d, t, p.get("roop", sleeves.first())) }
        }
        Row(Modifier.padding(horizontal = 18.dp), verticalAlignment = Alignment.CenterVertically) {
            Title(t.title, 18, Modifier.weight(1f))
            Key(if (d.running) Mark.Pause else Mark.Play, "Play or pause", action = d::toggle)
        }
        Box(Modifier.padding(horizontal = 22.dp)) { Wave(t) }
    }
    listOf("Cover" to "roop", "Seek bar" to "seek").forEach { (label, k) ->
        val entries = if (k == "roop") sleeves else strokes
        Group(label)
        FlowRow(Modifier.fillMaxWidth().padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(9.dp)) {
            entries.forEach { option -> FilterChip(selected = p.get(k, entries.first()) == option, onClick = { p.set(k, option) }, label = { Text(styleName(option)) }, modifier = Modifier.heightIn(min = 48.dp)) }
        }
    }
}

internal fun styleName(key:String) = when(key) {
    "Sitara" -> "Star stack"
    "Saadgi" -> "Classic"
    "Aasman" -> "Full art"
    "Alfaaz" -> "Synced lyrics"
    "Lehar" -> "Wave"
    "Dhadkan" -> "Pulse"
    "Sargam" -> "Notes"
    "Taal" -> "Bars"
    "Moti" -> "Beads"
    else -> key
}
