/* Copyright (C) 2026 Abdul Samad. SPDX-License-Identifier: GPL-3.0-only */
package com.abdulsamad.smix

import android.graphics.*
import android.net.Uri
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.ui.platform.ComposeView
import java.io.File
import java.util.concurrent.TimeUnit
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.*
import org.robolectric.annotation.*

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w360dp-h780dp-xhdpi", application = Smix::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
class ScreenTest {
    // Exercise Coil and accent extraction on locally generated test patterns.
    private fun jacket(dir: File, i: Int): String {
        val file = File(dir, "swatch-$i.png")
        val bitmap = Bitmap.createBitmap(480, 480, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val hue = (213f + i * 79) % 360
        fun tint(delta: Float, s: Float, v: Float) = Color.HSVToColor(floatArrayOf((hue + delta + 360f) % 360f, s, v))
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        p.shader = LinearGradient(0f, 0f, 260f, 480f, tint(30f, .84f, .25f), tint(-40f, .6f, .95f), Shader.TileMode.CLAMP)
        canvas.drawPaint(p)
        canvas.rotate(12f + i * 29, 240f, 240f)
        p.shader = RadialGradient(180f, 115f, 259f, intArrayOf(Color.WHITE, tint(-80f, .47f, 1f), tint(65f, .76f, .5f), tint(30f, .88f, .11f)), floatArrayOf(0f, .31f, .76f, 1f), Shader.TileMode.CLAMP)
        canvas.drawCircle(233f, 203f, 152f, p)
        p.shader = null
        p.color = 0x89fffafa.toInt()
        p.style = Paint.Style.STROKE
        p.strokeWidth = 1.7f
        for (n in 0..42) {
            val y = 190f + n * 5.8f
            canvas.drawOval(-110f, y, 490f + n * 4f, y + 175f, p)
        }
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        bitmap.recycle()
        return Uri.fromFile(file).toString()
    }

    @Test fun profileIntentOpensInstagram() {
        val app = RuntimeEnvironment.getApplication() as Smix
        val desk = Desk(app)
        instagram(desk)
        val intent = Shadows.shadowOf(app).nextStartedActivity
        assertEquals("com.instagram.android", intent.`package`)
        assertEquals("https://www.instagram.com/_samad02/", intent.dataString)
        assertTrue(intent.flags and android.content.Intent.FLAG_ACTIVITY_NEW_TASK != 0)
    }

    @Test fun allScreensRenderWithOfflineFixtures() = renderScreens(true)
    @Test fun idleDestinations() = renderScreens(false)

    private fun renderScreens(playing: Boolean) {
        // Drive vsync with idleFor so continuous animations cannot advance virtual time forever.
        org.robolectric.shadows.ShadowChoreographer.setPaused(true)
        org.robolectric.shadows.ShadowChoreographer.setFrameDelay(java.time.Duration.ofMillis(16))
        val owner = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        val activity = owner.get()
        val app = activity.application as Smix
        val d = Desk(app)
        d.testing = true
        d.welcome = false
        d.app.net.status.value = true
        d.opts.set("match", true)
        d.shelf.edit { it.copy(calm = true) }
        // Synthetic metadata only. No service, audio, account or remote calls.
        val titles = listOf("Blue Meridian", "Sundial", "Radio Bloom", "Night Ferry", "Linear Light", "West of April", "Slow Gold", "Sea Glass", "Hollow Moon", "Daybreak", "Plum Rain", "Night Letter", "Low Tide", "Red Sun", "Signals", "June Sky")
        val artists = listOf("Aster Vale", "North Forty", "Glass Letters", "Halcyon Bay", "Lake Elio", "Rose Radar")
        val tracks = List(titles.size) { Track("fixture$it", titles[it], artists[it % 6], jacket(activity.cacheDir, it), 200 + it) }
        app.station.value = tracks
        d.now = if(playing) tracks[0] else null
        d.running = playing
        d.focus = tracks[0]
        d.queue = tracks.take(5).map {
            val item = it.media()
            item.buildUpon().setMediaMetadata(item.mediaMetadata.buildUpon().setArtworkUri(Uri.parse(it.image)).build()).build()
        }
        d.results = MusicSource.Results(tracks.take(1), null)
        d.query = "Blue"
        d.orbitPool = tracks.drop(1)
        d.shelf.edit { it.copy(hearts = tracks.take(3)) }

        val root = activity.window.decorView
        val looper = Shadows.shadowOf(Looper.getMainLooper())
        val files = File(if(playing) "build/playing" else "build/idle").apply { mkdirs() }
        val hashes = mutableSetOf<Int>()
        val screens = listOf(Page.Home, Page.Roop, Page.Drive, Page.Charts, Page.Studio, Page.Search, Page.Orbit, Page.Library, Page.Player, Page.Queue, Page.Settings, Page.About, Page.Appearance, Page.LyricsOptions, Page.Content, Page.Equalizer, Page.PreferencesMusic, Page.Playback, Page.Room, Page.Lyrics, Page.Discover, Page.Accounts, Page.Privacy, Page.Storage, Page.Devices, Page.Release, Page.Access, Page.Advanced, Page.Picks).filter { playing || it !in listOf(Page.Player, Page.Lyrics) }
        val cases = screens.map { it.name } + routes.indices.map { "MusicStudio$it" } + (if (playing) (1..4).map { "CoverTest$it" } else emptyList()) + (0..9).map { "Setup" + it } + listOf("Offline", "Failure", "Empty", "Downloads", "Loading", "ActiveRoom", "Summary")
        for (name in cases) {
            val page = screens.find { it.name == name }
            d.welcome = name.startsWith("Setup")
            if (d.welcome) d.setup = name.last().digitToInt()
            if (page != null) d.go(page)
            if (name.startsWith("MusicStudio")) {
                d.go(Page.Studio)
                d.studio = routes[name.last().digitToInt()]
            }
            if (name.startsWith("CoverTest")) {
                d.opts.set("roop", sleeves[name.last().digitToInt()])
                d.go(Page.Player)
            }
            when (name) {
                "Offline" -> {
                    d.go(Page.Home)
                    app.net.status.value = false
                }

                "Failure" -> {
                    app.net.status.value = true
                    d.go(Page.Search)
                    d.results = MusicSource.Results(emptyList(), null)
                    d.searchError = true
                }

                "Empty" -> {
                    d.shelf.edit { it.copy(hearts = emptyList()) }
                    d.collection(0)
                }

                "Downloads" -> d.downloadPage()

                "Loading" -> {
                    d.go(Page.Home)
                    d.loading = true
                    app.station.value = emptyList()
                }

                "ActiveRoom" -> {
                    d.room.code = "local-render-fixture"
                    d.room.count = 3
                    d.room.synced = true
                    d.go(Page.Room)
                }

                "Summary" -> {
                    d.welcome = true
                    d.setup = 9
                    d.opts.set("region", "Brazil")
                }
            }
            val content = ComposeView(activity)
            activity.setContentView(content)
            content.setContent { Studio(d) }
            repeat(12) {
                looper.idleFor(160, TimeUnit.MILLISECONDS)
                Thread.sleep(65)
            }
            looper.idleFor(320, TimeUnit.MILLISECONDS)
            assertTrue(root.width > 0 && root.height > 0)
            val bitmap = Bitmap.createBitmap(root.width, root.height, Bitmap.Config.ARGB_8888)
            root.draw(Canvas(bitmap))
            val pixels = IntArray(bitmap.width * bitmap.height)
            bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
            assertTrue("Empty " + name, (pixels.indices step 73).map { pixels[it] }.distinct().size > 12)
            assertTrue("Duplicate " + name, hashes.add(pixels.contentHashCode()))
            File(files, name + ".png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
            bitmap.recycle()
            content.disposeComposition()
        }
        owner.pause().stop().destroy()
    }
}
