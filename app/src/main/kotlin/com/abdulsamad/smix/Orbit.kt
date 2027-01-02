/* Copyright (C) 2026 Abdul Samad. SPDX-License-Identifier: GPL-3.0-only */
@file:OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)

package com.abdulsamad.smix

import android.os.Build
import android.os.SystemClock
import androidx.activity.compose.BackHandler
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.*
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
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
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.Player
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.allowHardware
import coil3.toBitmap
import kotlin.math.*
import kotlinx.coroutines.*

@Composable private fun RadiusDial(seed: Track) {
    val d = LocalDesk.current
    val accent = Accent.current
    val palette=LocalPalette.current
    val value = d.radius
    val feedback = LocalHapticFeedback.current
    val simple = Simple.current
    val change: (Float) -> Unit = { next ->
        if (!simple && d.opts.on("haptic", true) && (d.radius * 6).toInt() != (next * 6).toInt()) feedback.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.TextHandleMove)
        d.radius = next.coerceIn(0f, 1f)
    }
    val update by rememberUpdatedState(change)
    Box(
        Modifier.size(240.dp).semantics {
            contentDescription = "Discovery distance"
            progressBarRangeInfo = ProgressBarRangeInfo(value, 0f..1f)
            setProgress {
                update(it)
                true
            }
        }.pointerInput(Unit) {
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false)
                val center = Offset(size.width / 2f, size.height / 2f)
                fun set(p: Offset) {
                    val delta = p - center
                    if (delta.getDistance() < center.x * .5f) return
                    val angle = (atan2(delta.y, delta.x) * 180f / PI.toFloat() + 360f - 135f) % 360f
                    update(if (angle > 315) 0f else (angle / 270f).coerceIn(0f, 1f))
                }
                if ((down.position - center).getDistance() > center.x * .55f) {
                    down.consume()
                    set(down.position)
                    do {
                        val e = awaitPointerEvent()
                        val point = e.changes.firstOrNull { it.id == down.id } ?: break
                        point.consume()
                        set(point.position)
                    } while (point.pressed)
                }
            }
        },
        contentAlignment = Alignment.Center
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val radius = size.width * .425f
            val center = this.center
            fun point(f: Float, r: Float): Offset {
                val radians = (135 + f * 270) * PI / 180
                return center + Offset(cos(radians).toFloat(), sin(radians).toFloat()) * r
            }
            drawCircle(Brush.radialGradient(listOf(accent.copy(.26f), Color.Transparent)))
            val corner = center - Offset(radius, radius)
            val extent = Size(radius * 2, radius * 2)
            drawArc(palette.elevated, 135f, 270f, false, corner, extent, style = Stroke(11.dp.toPx(), cap = StrokeCap.Round))
            drawArc(accent, 135f, 270f * value, false, corner, extent, style = Stroke(9.dp.toPx(), cap = StrokeCap.Round))
            for (i in 0..36) {
                val f = i / 36f
                drawLine(
                    if (f <= value) accent else Muted.copy(.45f),
                    point(f, radius * .85f),
                    point(f, radius * (if (i % 6 == 0) .74f else .81f)),
                    1.5.dp.toPx(),
                    StrokeCap.Round
                )
            }
            val handle = point(value, radius)
            drawCircle(accent.copy(.21f), 18.dp.toPx(), handle)
            drawCircle(Paper, 11.dp.toPx(), handle)
            drawCircle(palette.background, 5.dp.toPx(), handle)
        }
        Art(seed, Modifier.size(126.dp).shadow(14.dp, CircleShape), CircleShape, 320)
        Row(Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(bottom = 6.dp), horizontalArrangement = Arrangement.SpaceBetween) {
            Small("Close", Muted)
            Kicker((value * 100).roundToInt().toString() + "%")
            Small("Far out", Muted)
        }
    }
}

@Composable fun Orbit() {
    val d = LocalDesk.current
    val profile = LocalShelf.current
    val live by d.app.station.collectAsStateWithLifecycle()
    val seeds = remember(live, profile, d.now, d.focus) { (listOfNotNull(d.focus, d.now) + (if (profile.learn) profile.hearts.take(18) + profile.recent.take(10) else emptyList()) + live.take(20)).distinctBy { it.id } }
    val seed = d.focus ?: seeds.firstOrNull()
    LaunchedEffect(seed) { if (d.focus == null && seed != null) d.setSeed(seed) }
    val step = (d.radius * 10).roundToInt()
    val neighbors = d.orbitPool
    val suggested by produceState<List<Track>>(emptyList(), seed, live, neighbors, profile, step) {
        if (seed == null) {
            value = emptyList()
            return@produceState
        }
        delay(70)
        value = withContext(Dispatchers.Default) {
            val familiar = if (profile.learn) profile.hearts.take(50) + profile.recent.take(25) else emptyList()
            val pool = (neighbors + live + familiar).distinctBy { it.id }
            val orbit = pool.sortedBy { t ->
                val near = t.lead == seed.lead || profile.knows(t)
                val radius = when {
                    near -> 0
                    t in neighbors -> 4
                    else -> 9
                }
                abs(radius - step) * 180 + ((t.id + seed.id + step).hashCode() and 127)
            }
            val ranked = Taste.rank(orbit, profile, seed, distance = step / 10f, limit = 16)
            if (step >= 7) ranked.sortedBy { if (it.lead == seed.lead || profile.knows(it)) 1 else 0 }.take(3) else ranked.take(3)
        }
    }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 22.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        item { Top("Mix builder", "Discovery dial", back = true) }
        if (seed == null) {
            item { Blank(Mark.Orbit, "Pick a starting song", "Find a song and open its menu to build a mix from it.", "Find a song") { d.go(Page.Search) } }
        } else {
            item {
                Title(seed.title, 19, Modifier.padding(horizontal = 20.dp))
                Small(seed.artist, Muted, Modifier.padding(horizontal = 20.dp))
                RadiusDial(seed)
                Text("Drag the ring to move from familiar to new.", color = Muted, fontSize = 13.sp, modifier = Modifier.padding(10.dp))
                if (d.orbitLoading) LinearProgressIndicator(Modifier.width(152.dp))
                if (d.orbitError) AlertLine("Related songs unavailable. Using current picks.", "Retry") { d.setSeed(seed) }
            }
            if (suggested.isNotEmpty() && suggested.none { it.id == seed.id }) {
                item {
                    Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        MixButton("Play route") { d.play(suggested.first(), suggested) }
                        Spacer(Modifier.weight(1f))
                        TextButton(onClick = { d.save(suggested) }) {
                            Glyph(Mark.Save, size = 19.dp)
                            Text("  Save")
                        }
                    }
                }
                items(suggested, key = { it.id }) { SongRow(it, onClick = { d.play(it, suggested) }) }
            } else if (!d.orbitLoading) {
                item { Small("No other tracks nearby. Try another starting song.") }
            }
            if (seeds.size > 1) {
                item { Subhead("Start somewhere else") }
                item { Rail(seeds.filterNot { it.id == seed.id }) { d.setSeed(it) } }
            }
        }
    }
}
