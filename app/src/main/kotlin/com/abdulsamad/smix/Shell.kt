/* Copyright (C) 2026 Abdul Samad. SPDX-License-Identifier: GPL-3.0-only */
@file:OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)

package com.abdulsamad.smix

import android.os.Build
import android.os.SystemClock
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.*
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.imageResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.*
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.media3.common.Player
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.allowHardware
import coil3.toBitmap
import kotlin.math.*
import kotlinx.coroutines.*

data class Choice(val title: String, val options: List<String>, val selected: String, val change: (String) -> Unit)
val LocalStage = staticCompositionLocalOf<SharedTransitionScope?> { null }
val LocalPage = staticCompositionLocalOf<AnimatedVisibilityScope?> { null }

@Composable fun Modifier.flight(id: String): Modifier {
    val stage = LocalStage.current ?: return this
    val page = LocalPage.current ?: return this
    if (Simple.current) return this
    return with(stage) { this@flight.sharedElement(rememberSharedContentState(id), page, boundsTransform = { _, _ -> tween(320) }) }
}
val rootPages = listOf(Page.Home, Page.Search, Page.Library, Page.Room)
val tints = listOf(Gold, TonePink, ToneGreen, ToneBlue)

@Composable fun PlayShape(pause: Boolean, c: Color, dp: Dp) {
    val x by animateFloatAsState(if (pause) 1f else 0f, if (Simple.current) snap() else tween(170), label = "play")
    Canvas(Modifier.size(dp)) {
        val u = size.width / 24f
        fun v(a: Float, b: Float) = (a + (b - a) * x) * u
        val path = Path().apply {
            moveTo(5 * u, 3 * u)
            lineTo(v(13f, 10f), v(7.5f, 3f))
            lineTo(v(13f, 10f), v(16.5f, 21f))
            lineTo(5 * u, 21 * u)
            close()
            moveTo(v(12.8f, 14f), v(7.35f, 3f))
            lineTo(v(21f, 19f), v(12f, 3f))
            lineTo(v(21f, 19f), v(12f, 21f))
            lineTo(v(12.8f, 14f), v(16.65f, 21f))
            close()
        }
        drawPath(path, c)
    }
}

@Composable fun Scene(index: Int, mod: Modifier) {
    val bitmap = ImageBitmap.imageResource(R.drawable.illustrations)
    Canvas(mod) {
        val w = bitmap.width
        val h = bitmap.height
        val start = if (index == 0) {
            0
        } else if (index <= 2) {
            h / 2
        } else {
            h * 735 / 1000
        }
        val end = if (index == 0) {
            h / 2
        } else if (index <= 2) {
            h * 733 / 1000
        } else {
            h
        }
        drawImage(bitmap, srcOffset = IntOffset(if (index == 2 || index == 4) w / 2 else 0, start + 1), srcSize = IntSize(if (index == 0) w else w / 2, end - start - 2), dstSize = IntSize(size.width.roundToInt(), size.height.roundToInt()))
    }
}

@Composable fun position(d: Desk, period: Long = 240): Long {
    val player = d.player
    val owner = LocalLifecycleOwner.current
    var pos by remember(d.now?.id) { mutableLongStateOf(0L) }
    LaunchedEffect(owner, player, d.now?.id) {
        owner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (isActive && player != null) {
                pos = player.currentPosition.coerceAtLeast(0)
                delay(if (d.running) period else 500)
            }
        }
    }
    return pos
}

@Composable fun Studio(d: Desk) {
    val lib by d.shelf.data.collectAsStateWithLifecycle()
    val tone by d.app.tint.collectAsStateWithLifecycle()
    val motion = androidx.compose.ui.platform.LocalView.current
    var animations by remember { mutableStateOf(animationsEnabled()) }
    DisposableEffect(motion) {
        val observer = object : android.database.ContentObserver(android.os.Handler(android.os.Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) {
                animations = animationsEnabled()
            }
        }
        val resolver = motion.context.contentResolver
        resolver.registerContentObserver(Settings.Global.getUriFor(Settings.Global.ANIMATOR_DURATION_SCALE), false, observer)
        onDispose { resolver.unregisterContentObserver(observer) }
    }
    val simple = lib.calm || !animations || remember { d.app.getSystemService(android.app.ActivityManager::class.java).isLowRamDevice }
    val chosen = tints.getOrElse(d.opts.get("tint").toIntOrNull() ?: 0) { Gold }
    if (d.opts.on("match", true)) AlbumTone(d)
    val accent by animateColorAsState(if (d.opts.on("match", true) && d.now != null) Color(tone) else if(d.now==null) Gold else chosen, if (simple) snap() else tween(320), label = "tone")
    val toast = remember { SnackbarHostState() }
    val vault = rememberSaveableStateHolder()
    val error by d.app.playbackError.collectAsStateWithLifecycle()
    val disk by d.shelf.writeFailed.collectAsStateWithLifecycle()
    val note by d.app.vault.notice.collectAsStateWithLifecycle()
    val online by d.app.net.status.collectAsStateWithLifecycle()
    val act = LocalContext.current as? MainActivity
    LaunchedEffect(note) {
        if (note != null) {
            d.info = note
            d.app.vault.notice.value = null
        }
    }
    LaunchedEffect(disk) { if (disk) d.info = "Library could not be saved" }
    LaunchedEffect(d.info) {
        d.info?.let {
            toast.showSnackbar(it)
            d.info = null
        }
    }
    LaunchedEffect(online) { if (online && !d.welcome && !d.testing && (d.frontError || d.app.station.value.isEmpty())) d.refresh() }
    BackHandler(!d.welcome && (d.page != Page.Home || d.sheet != null)) { d.back() }
    CompositionLocalProvider(LocalPalette provides themeFor(accent)) {
    MaterialExpressiveTheme(colorScheme = darkColorScheme(primary = accent, onPrimary = Ink, surface = Night, onSurface = Paper, onSurfaceVariant = Muted, surfaceContainer = Night, surfaceContainerHigh = Glass, surfaceContainerHighest = Glass, secondary = accent, onSecondary = Ink, primaryContainer = Glass, onPrimaryContainer = Paper, background = Ink, onBackground = Paper, secondaryContainer=Glass, onSecondaryContainer=Paper, surfaceVariant=Glass, outlineVariant=Hair, surfaceContainerLow=Night, surfaceContainerLowest=Ink, tertiary=accent)) {
        CompositionLocalProvider(Accent provides accent, LocalIconVariant provides d.opts.on("alternateIcons", false), Simple provides simple, LocalContentColor provides Paper, LocalDesk provides d, LocalShelf provides lib) {
            val edge = false
            Box(Modifier.fillMaxSize().background(Ink)) {
                if (!d.welcome) {
                    Box(
                        Modifier.fillMaxSize().background(
                            Brush.verticalGradient(
                                listOf(
                                    accent.copy(
                                        if (d.page == Page.Player) {
                                            .38f
                                        } else if (d.page == Page.Lyrics) {
                                            .25f
                                        } else {
                                            .105f
                                        }
                                    ),
                                    Ink
                                )
                            )
                        )
                    )
                }
                Column(Modifier.fillMaxSize().then(if (edge) Modifier else Modifier.windowInsetsPadding(WindowInsets.safeDrawing).imePadding()), horizontalAlignment = Alignment.CenterHorizontally) {
                    if (!edge && d.linkFailed) AlertLine("Player disconnected", "Reconnect", d::connect)
                    if (!edge && error != null && d.page != Page.Player) AlertLine(error!!, "Retry", d::toggle)
                    if (d.welcome) {
                        Setup(d)
                    } else {
                        Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.BottomCenter) {
                            SharedTransitionLayout(modifier = Modifier.fillMaxSize()) {
                                CompositionLocalProvider(LocalStage provides this) {
                                    AnimatedContent(d.page, Modifier.fillMaxSize(), transitionSpec = {
                                        val entering = targetState
                                        val leaving = initialState
                                        val dir = if (d.reverse) -1 else 1
                                        val vertical = listOf(Page.Queue, Page.Lyrics, Page.Player)
                                        when {
                                            simple -> fadeIn(snap()) togetherWith fadeOut(snap())
                                            entering in vertical -> (slideInVertically(tween(320)) { it } + fadeIn(tween(180))) togetherWith fadeOut(tween(210))
                                            leaving in vertical -> (fadeIn(tween(220)) togetherWith (slideOutVertically(tween(310)) { it } + fadeOut(tween(230)))).apply { targetContentZIndex = -1f }
                                            entering in rootPages && leaving in rootPages -> fadeIn(tween(180, 110)) togetherWith fadeOut(tween(115))
                                            else -> (fadeIn(tween(240)) + slideInHorizontally(tween(300)) { dir * it / 6 }) togetherWith (fadeOut(tween(140)) + slideOutHorizontally(tween(240)) { -dir * it / 7 })
                                        }
                                    }, label = "screen") { page ->
                                        CompositionLocalProvider(LocalPage provides this) {
                                            vault.SaveableStateProvider(page.name) {
                                                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
                                                    Box(Modifier.fillMaxHeight().widthIn(max = if (edge) 3200.dp else 840.dp).fillMaxWidth()) {
                                                        when (page) {
                                                            Page.Home -> Home()

                                                            Page.Charts -> Charts(d)

                                                            Page.Roop -> Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
                                                                Top("Player Style", back = true)
                                                                Roop(d)
                                                            }

                                                            Page.Drive -> Drive(d)

                                                            Page.Studio -> MusicStudio(d)

                                                            Page.Search -> Search()

                                                            Page.Library -> Collection()

                                                            Page.Orbit -> Orbit()

                                                            Page.Player -> PlayerPage()

                                                            Page.Queue -> UpNext()

                                                            Page.Lyrics -> Words(d)

                                                            Page.Room -> RoomPage(d)

                                                            Page.Discover -> Discover(d)

                                                            Page.Picks -> LazyColumn {
                                                                item { Top(d.caption, back = true) }
                                                                items(d.slate) { song -> SongRow(song, onClick = { d.play(song, d.slate) }) }
                                                            }

                                                            else -> SettingsPage(page)
                                                        }
                                                    }
                                                    if (page in rootPages && !WindowInsets.isImeVisible) {
                                                        Column(Modifier.align(Alignment.BottomCenter), horizontalAlignment = Alignment.CenterHorizontally) {
                                                            d.now?.let { Mini(it) }
                                                            Spacer(Modifier.height(82.dp))
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                            if (d.page in rootPages && !WindowInsets.isImeVisible) Dock(d.page)
                        }
                    }
                }
                SnackbarHost(toast, Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 78.dp))
                Dialogs()
                d.preview?.let { PreviewDialog(d, it) }
                d.letter?.let { Letter(d, it) }
                d.excerpt?.let { Excerpt(d, it) }
                d.alarm?.let { Wake(d, it) }
                d.pick?.let { choice ->
                    ModalBottomSheet(onDismissRequest = { d.pick = null }, containerColor = Night) {
                        LazyColumn(Modifier.fillMaxWidth().heightIn(max = 460.dp)) {
                            item { Subhead(choice.title) }
                            items(choice.options) { opt ->
                                Line(opt, if (choice.selected == opt) Mark.Check else Mark.Disc, active = choice.selected == opt) {
                                    d.pick = null
                                    choice.change(opt)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

}
@Composable fun overlaySpace(d: Desk) = if (WindowInsets.isImeVisible) {
    20.dp
} else if (d.now == null) {
    102.dp
} else {
    184.dp
}

@Composable fun Dock(page: Page) {
    val d = LocalDesk.current
    val a = Accent.current
    val simple = Simple.current
    val h = LocalHapticFeedback.current
    BoxWithConstraints(Modifier.padding(horizontal = 10.dp, vertical = 7.dp).widthIn(max = 480.dp).fillMaxWidth().height(68.dp).clip(CircleShape).background(lerp(Night, a, .115f).copy(.965f)).rim(CircleShape).padding(5.dp)) {
        val cell = maxWidth / 4
        val x by animateDpAsState(cell * rootPages.indexOf(page).coerceAtLeast(0), if (simple) snap() else spring(.84f, 630f), label = "pill")
        Box(Modifier.offset(x = x).width(cell).fillMaxHeight().clip(CircleShape).background(Brush.linearGradient(listOf(lerp(a, Paper, .18f), a))))
        Row {
            rootPages.forEachIndexed { i, to ->
                val active = to == page
                val c = if (active) Ink else Paper
                val label = ui(if (to == Page.Room) "Together" else to.name)
                Column(
                    Modifier.width(cell).fillMaxHeight().clip(CircleShape).clickable(role = Role.Tab) {
                        if (!simple && d.opts.on("haptic", true)) h.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        d.go(to)
                    }.semantics { selected = active },
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Glyph(listOf(Mark.Home, Mark.Find, Mark.Stacks, Mark.People)[i], c, 22.dp, active && i == 0)
                    Text(label, fontSize = if (cell < 76.dp) 10.sp else 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.SemiBold, color = c, maxLines = 1)
                }
            }
        }
    }
}

@Composable fun Mini(t: Track, preview: Boolean = false) {
    val d = LocalDesk.current
    val a = Accent.current
    val pos = position(d)
    val total = d.player?.duration?.takeIf { it > 0 } ?: t.seconds * 1000L
    val simple = Simple.current
    var lift by remember(t.id) { mutableFloatStateOf(0f) }
    val rise by animateFloatAsState(lift, if (simple) snap() else spring(.92f, 900f), label = "lift")
    val gesture = Modifier.graphicsLayer { translationY = rise }.pointerInput(t.id, d.opts.on("swipe", true)) {
        var delta = Offset.Zero
        detectDragGestures(onDragStart = { delta = Offset.Zero }, onDragCancel = { lift = 0f }, onDragEnd = {
            lift = 0f
            if (delta.y < -36.dp.toPx() && abs(delta.y) > abs(delta.x)) {
                d.go(Page.Player)
            } else if (abs(delta.x) > 54.dp.toPx() && d.opts.on("swipe", true)) {
                d.step(delta.x < 0)
            }
        }) { c, by ->
            delta += by
            lift = if (!simple && abs(delta.y) > abs(delta.x)) delta.y.coerceIn(-70.dp.toPx(), 0f) else 0f
            c.consume()
        }
    }
    Row(Modifier.widthIn(max = 730.dp).fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp).clip(Album).background(lerp(Night, a, .19f).copy(.92f)).rim(Album).then(gesture).clickable { d.go(Page.Player) }.padding(start = 9.dp, end = 3.dp, top = if (d.opts.get("mini") == "Compact") 2.dp else 8.dp, bottom = if (d.opts.get("mini") == "Compact") 2.dp else 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Art(t, Modifier.size(48.dp).then(if (preview) Modifier else Modifier.flight("current")), RoundedCornerShape(7.dp))
        Column(Modifier.weight(1f).padding(horizontal = 11.dp)) {
            Title(t.title, 16, if (Simple.current) Modifier else Modifier.basicMarquee())
            Small(t.artist)
            Spacer(Modifier.height(5.dp))
            Box(Modifier.fillMaxWidth().height(3.dp).background(Muted.copy(.22f), CircleShape)) {
                Box(Modifier.fillMaxWidth((pos / total.coerceAtLeast(1).toFloat()).coerceIn(0f, 1f)).fillMaxHeight().background(a, CircleShape))
            }
        }
        Key(if (d.running) Mark.Pause else Mark.Play, if (d.running) "Pause" else "Play", action = d::toggle)
        Key(Mark.Next, "Next", enabled = d.safeNext()) { d.step(true) }
    }
}
fun animationsEnabled() = Build.VERSION.SDK_INT < 26 || android.animation.ValueAnimator.areAnimatorsEnabled()
