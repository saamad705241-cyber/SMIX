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

val Accent = staticCompositionLocalOf { Gold }
val Simple = staticCompositionLocalOf { false }
val LocalDesk = staticCompositionLocalOf<Desk> { error("No player") }
val LocalShelf = staticCompositionLocalOf { Library() }
val Cut = RoundedCornerShape(20.dp)
val Album = RoundedCornerShape(12.dp)
val ShapeCard = RoundedCornerShape(20.dp)

@Composable fun Small(text: String, color: Color = Muted, modifier: Modifier = Modifier) {
    Text(text, modifier, color, fontSize = 12.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
}

@Composable fun Kicker(text: String, color: Color = Accent.current) {
    Text(text.uppercase(), color = color, fontSize = 10.sp, lineHeight = 14.sp, letterSpacing = 1.65.sp, fontWeight = FontWeight.Black, maxLines = 1, overflow = TextOverflow.Ellipsis)
}

@Composable fun Title(text: String, size: Int = 29, modifier: Modifier = Modifier, lines: Int = 1) {
    Text(
        text, modifier, color = Paper, fontWeight = FontWeight.ExtraBold, fontSize = size.sp, lineHeight = (size + 4).sp, letterSpacing = (-size * .036f).sp,
        maxLines = lines, overflow = TextOverflow.Ellipsis
    )
}
fun Modifier.rim(shape: Shape = ShapeCard) = border(1.dp, Brush.linearGradient(listOf(Paper.copy(.22f), Hair, Paper.copy(.045f))), shape)
fun clock(ms: Long): String {
    val seconds = ms.coerceAtLeast(0) / 1000
    return (seconds / 60).toString() + ":" + (seconds % 60).toString().padStart(2, '0')
}

@Composable fun Art(t: Track, modifier: Modifier, shape: Shape = Album, pixels: Int = 168, ambient: Boolean = false) {
    val ctx = LocalContext.current
    val simple = Simple.current
    val edge = if (simple) min(400, pixels) else pixels
    var attempt by remember(t.id, t.image) { mutableIntStateOf(0) }
    var failed by remember(t.id,t.image) { mutableStateOf(false) }
    LaunchedEffect(failed, attempt) {
        if (failed && attempt < 2 && t.image.isNotBlank()) {
            delay(700L * (attempt + 1))
            failed = false
            attempt++
        }
    }
    val model = remember(t.image, edge, attempt) {
        ImageRequest.Builder(ctx).data(t.image).size(edge, edge).allowHardware(false)
            .memoryCacheKey(t.image + "@" + edge)
            .placeholderMemoryCacheKey(t.image + "@168")
            .build()
    }
    Box(modifier.clip(shape).background(Brush.linearGradient(listOf(LocalPalette.current.shimmer, Night))), contentAlignment = Alignment.Center) {
        if (!ambient) Glyph(if (failed) Mark.Note else Mark.Disc, Accent.current)
        Crossfade(model, animationSpec = if (simple) snap() else tween(240), label = "album") { image -> key(attempt) {
            AsyncImage(image, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop,
                onError = { if(image == model) failed = true },
                onSuccess = { if(image == model) failed = false })
        } }
    }
}

@Composable fun AlbumTone(d: Desk) {
    val now = d.now
    val context = LocalContext.current
    LaunchedEffect(now?.image) {
        if (now?.image.isNullOrBlank()) {
            d.app.tint.value = Gold.toArgb()
            return@LaunchedEffect
        }
        val result = withContext(Dispatchers.IO) {
            val request = ImageRequest.Builder(context).data(now.image).size(56, 56).allowHardware(false).build()
            val bitmap = coil3.SingletonImageLoader.get(context).execute(request).image?.toBitmap() ?: return@withContext null
            val hsv = FloatArray(3)
            val bins = IntArray(36)
            for (y in 0 until bitmap.height) {
                for (x in 0 until bitmap.width) {
                    val pixel = bitmap.getPixel(x, y)
                    android.graphics.Color.colorToHSV(pixel, hsv)
                    if (android.graphics.Color.alpha(pixel) > 180 && hsv[1] > .16f && hsv[2] > .14f) bins[(hsv[0] / 10).toInt().coerceIn(0, 35)]++
                }
            }
            val dominant = bins.indices.maxBy { bins[it] }
            if (bins[dominant] < 10) return@withContext null
            val h = dominant * 10f + 5f
            android.graphics.Color.HSVToColor(floatArrayOf(h, if (h in 200f..285f) .29f else .37f, 1f))
        }
        d.app.tint.value = result ?: Gold.toArgb()
    }
}

@Composable fun AlertLine(message: String, action: String, retry: () -> Unit) {
    Row(Modifier.fillMaxWidth().background(ToneAlertsurface).padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(message, Modifier.weight(1f), color = Paper, fontSize = 13.sp)
        TextButton(onClick = retry) { Text(ui(action)) }
    }
}

@Composable fun Top(name: String, sub: String = "", back: Boolean = false, action: @Composable RowScope.() -> Unit = {}) {
    val d = LocalDesk.current
    Row(
        Modifier.fillMaxWidth().padding(start = if (back) 6.dp else 20.dp, end = 14.dp, top = 10.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (back) Key(Mark.Back, "Back") { d.back() }
        Column(Modifier.weight(1f)) {
            if (sub != "") Kicker(sub)
            Title(
                ui(name),
                if (back) {
                    25
                } else if (name == "Listen Together") {
                    28
                } else {
                    28
                }
            )
        }
        action()
    }
}

@Composable fun Subhead(title: String, action: String = "", click: (() -> Unit)? = null) {
    Row(
        Modifier.fillMaxWidth().padding(start = 20.dp, end = 12.dp, top = 5.dp, bottom = 3.dp).heightIn(min = 42.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Title(ui(title), 21, Modifier.weight(1f))
        if (click != null) TextButton(onClick = click) { Text(ui(action)) }
    }
}

internal fun Modifier.fadedMarquee() = graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
    .drawWithContent {
        drawContent()
        val width = minOf(9.dp.toPx(), size.width / 5)
        if (width > 0f) {
            drawRect(Brush.horizontalGradient(listOf(Color.Transparent, Paper), endX=width), blendMode=BlendMode.DstIn)
            drawRect(Brush.horizontalGradient(listOf(Paper, Color.Transparent), startX=size.width-width, endX=size.width), blendMode=BlendMode.DstIn)
        }
    }.basicMarquee().padding(horizontal=9.dp)
