/* Copyright (C) 2026 Abdul Samad. SPDX-License-Identifier: GPL-3.0-only */
@file:OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)

package com.abdulsamad.smix

import androidx.compose.runtime.*
import androidx.compose.ui.graphics.*

val BaseInk = Color(0xff09060e)


val Paper = Color(0xfffdfaff)
val Muted = Color(0xffcbc3d3)
val Gold = Color(0xffd5aeff)
val Iris = Color(0xffd5aeff)
val Hair = Color.White.copy(alpha = .11f)

internal data class AppPalette(val background:Color,val surface:Color,val elevated:Color,val disabled:Color,val shimmer:Color)
internal fun themeFor(a:Color)=AppPalette(lerp(BaseInk,a,.035f),lerp(BaseInk,a,.10f),lerp(BaseInk,a,.16f),lerp(BaseInk,a,.27f),lerp(BaseInk,a,.32f))
internal val LocalPalette=staticCompositionLocalOf { themeFor(Gold) }
val Ink:Color @Composable get()=LocalPalette.current.background
val Night:Color @Composable get()=LocalPalette.current.surface
val Glass:Color @Composable get()=LocalPalette.current.elevated
val TonePink = Color(0xffffb0dc)
val ToneGreen = Color(0xff95e2bd)
val ToneBlue = Color(0xffa0ceff)
val ToneSpotify = Color(0xff1ed760)
val ToneConnected = Color(0xff93ecb3)
val ToneVinyldark = Color(0xff08080b)
val ToneVinyllight = Color(0xff56555f)
val ToneVinylbase = Color(0xff18171b)
val ToneVinyledge = Color(0xff42414b)
val ToneDestructive = Color(0xff9b343e)
val TonePeach = Color(0xffffc7ae)
val ToneAlertsurface = Color(0xff402d35)
val ToneRomance = Color(0xffa74774)
val ToneParty = Color(0xffce543e)
val ToneChill = Color(0xff187b86)
val RecordBlack=Color.Black
val ProviderRed=Color.Red
