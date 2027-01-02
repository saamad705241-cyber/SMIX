/* Copyright (C) 2027 Abdul Samad. SPDX-License-Identifier: GPL-3.0-only */
package com.abdulsamad.smix

import android.os.Looper
import androidx.compose.runtime.BroadcastFrameClock
import androidx.compose.runtime.Recomposer
import androidx.compose.ui.platform.ComposeView
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
import android.view.View
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.ui.semantics.*
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.*
import org.robolectric.annotation.*
import java.util.concurrent.TimeUnit

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[35],application=Smix::class,qualifiers="w412dp-h915dp")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class StyleEntryTest {
    private fun tree(view:View):SemanticsNode? {
        val method=view.javaClass.methods.firstOrNull { it.name.startsWith("getSemanticsOwner") && it.parameterCount==0 }
        if(method!=null) return (method.invoke(view) as SemanticsOwner).rootSemanticsNode
        if(view is ViewGroup) for(i in 0 until view.childCount) tree(view.getChildAt(i))?.let { return it }
        return null
    }
    private fun nodes(node:SemanticsNode):List<SemanticsNode> = listOf(node)+node.children.flatMap(::nodes)
    private fun click(page:Page) {
        org.robolectric.shadows.ShadowChoreographer.setPaused(true)
        org.robolectric.shadows.ShadowChoreographer.setFrameDelay(java.time.Duration.ofMillis(16))
        val owner=Robolectric.buildActivity(ComponentActivity::class.java).setup()
        val activity=owner.get()
        val d=Desk(activity.application as Smix)
        d.testing=true
        d.welcome=false
        d.now=Track("fixturetest","Local test track","Test artist","",210)
        d.queue=listOf(d.now!!.media())
        d.running=true
        d.go(page)
        val clock=BroadcastFrameClock()
        val recomposer=Recomposer(activity.lifecycleScope.coroutineContext+clock)
        activity.lifecycleScope.launch(clock) { recomposer.runRecomposeAndApplyChanges() }
        val view=ComposeView(activity)
        view.setParentCompositionContext(recomposer)
        activity.setContentView(view)
        view.setContent { Studio(d) }
        var frame=0L
        fun settle() {
            repeat(36) {
                androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications()
                frame+=32_000_000
                clock.sendFrame(frame)
                Shadows.shadowOf(Looper.getMainLooper()).idleFor(32,TimeUnit.MILLISECONDS)
                Thread.sleep(15)
            }
        }
        try {
            settle()
            val root=tree(activity.window.decorView)!!
            val target=nodes(root).first { node ->
                val c=node.config
                val label=c.getOrNull(SemanticsProperties.ContentDescription).orEmpty()+c.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text }
                "Player Style" in label && c.contains(SemanticsActions.OnClick)
            }
            assertTrue(target.config[SemanticsActions.OnClick].action!!.invoke())
            settle()
            if(page==Page.Settings) assertEquals(Page.Roop,d.page)
            else {
                val windows=android.view.inspector.WindowInspector.getGlobalWindowViews() + activity.window.decorView
                assertTrue("Expected a Player Style window", windows.flatMap { view -> tree(view)?.let(::nodes).orEmpty() }.any { n ->
                    n.config.getOrNull(SemanticsProperties.Text)?.any { it.text=="Star stack" }==true
                })
            }
        } finally { view.disposeComposition(); recomposer.cancel(); owner.pause().stop().destroy() }
    }
    @Test fun settingsClick()=click(Page.Settings)
    @Test fun playerClick()=click(Page.Player)
}
