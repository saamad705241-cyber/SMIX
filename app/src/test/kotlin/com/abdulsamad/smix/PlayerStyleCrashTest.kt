/* Copyright (C) 2026 Abdul Samad. SPDX-License-Identifier: GPL-3.0-only */
@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class,androidx.compose.animation.ExperimentalSharedTransitionApi::class)
package com.abdulsamad.smix

import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.animation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import org.junit.Test
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.*
import org.robolectric.annotation.*
import java.util.concurrent.TimeUnit

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[35],application=Smix::class,qualifiers="w412dp-h915dp")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PlayerStyleCrashTest {
 @Test fun settingsEntryWithPlayback()=render(false)
 @Test fun playerSheetWithPlayback()=render(true)
 private fun render(sheet:Boolean){
  org.robolectric.shadows.ShadowChoreographer.setPaused(true)
  org.robolectric.shadows.ShadowChoreographer.setFrameDelay(java.time.Duration.ofMillis(16))
  val owner=Robolectric.buildActivity(ComponentActivity::class.java).setup()
  val app=owner.get().application as Smix
  val d=Desk(app)
  d.testing=true;d.welcome=false
  d.now=Track("fixturetest","Local test track","Test artist","",210)
  d.queue=listOf(d.now!!.media());d.running=true
  d.opts.set("match",false)
  d.opts.set("roop","Sitara")
  owner.get().setContent {
   CompositionLocalProvider(LocalDesk provides d,LocalShelf provides Library(),Simple provides false){
    MaterialTheme {
     SharedTransitionLayout {
      CompositionLocalProvider(LocalStage provides this){
       AnimatedVisibility(true){
        CompositionLocalProvider(LocalPage provides this){
         if(sheet){
          Box(Modifier.fillMaxSize()){Cover(d,d.now!!,"Sitara")}
          ModalBottomSheet(onDismissRequest={},sheetState=rememberModalBottomSheetState(skipPartiallyExpanded=true)){
           Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())){Roop(d)}
          }
         }else Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())){Roop(d)}
        }
       }
      }
     }
    }
   }
  }
  try{
   repeat(25){Shadows.shadowOf(Looper.getMainLooper()).idleFor(32,TimeUnit.MILLISECONDS);Thread.sleep(20)}
   val root=owner.get().window.decorView
   assertTrue(root.width>0)
   val bitmap=Bitmap.createBitmap(root.width,root.height,Bitmap.Config.ARGB_8888)
   root.draw(Canvas(bitmap));bitmap.recycle()
  }finally{owner.pause().stop().destroy()}
 }
}
