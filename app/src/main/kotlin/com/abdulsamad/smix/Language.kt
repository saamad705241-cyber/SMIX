/* Copyright (C) 2026 Abdul Samad. SPDX-License-Identifier: GPL-3.0-only */
package com.abdulsamad.smix
import androidx.compose.runtime.Composable

// Translate interface labels only. Track titles, artist names and provider text remain untouched.
private val hindi = mapOf(
    "Welcome to SMIX" to "SMIX में स्वागत है", "Your privacy" to "आपकी निजता", "Notifications" to "सूचनाएँ",
    "Language & lyrics" to "भाषा और गीत के बोल", "Playback" to "प्लेबैक", "Link your music" to "संगीत खाता जोड़ें",
    "You’re all set" to "सब तैयार है", "Get started" to "शुरू करें", "Continue" to "आगे बढ़ें", "Agree & continue" to "सहमत हूँ, आगे बढ़ें",
    "Continue as guest" to "बिना खाते के आगे बढ़ें", "Open SMIX" to "SMIX खोलें", "Connected" to "जुड़ा हुआ है", "Linked accounts" to "जुड़े खाते",
    "App language" to "ऐप की भाषा", "Music region" to "संगीत का क्षेत्र", "Lyrics language" to "बोल की भाषा", "Show translation" to "अनुवाद दिखाएँ",
    "Romanized lyrics" to "रोमन लिपि में बोल", "Audio quality" to "ऑडियो की गुणवत्ता",
    "Cast to speakers" to "स्पीकर पर सुनें", "Headphones" to "हेडफ़ोन", "Pause on disconnect" to "हटाने पर रोकें", "Resume on connect" to "जोड़ने पर फिर चलाएँ",
    "Supported links" to "समर्थित लिंक", "Home" to "होम", "Search" to "खोजें", "Library" to "लाइब्रेरी", "Together" to "साथ सुनें",
    "Your library" to "आपकी लाइब्रेरी", "Liked" to "पसंद", "Playlists" to "प्लेलिस्ट", "History" to "इतिहास", "Downloads" to "डाउनलोड",
    "Good morning" to "सुप्रभात", "Good afternoon" to "नमस्ते", "Good evening" to "शुभ संध्या", "Made for you" to "आपके लिए",
    "In rotation" to "आज के गाने", "Recently played" to "हाल ही में सुने", "Picked for you" to "आपके लिए चुने गए", "See all" to "सभी देखें",
    "Discover" to "नए गाने", "Like" to "पसंद", "Skip" to "छोड़ें", "Queue" to "कतार", "Undo" to "वापस लें", "Play all" to "सभी चलाएँ",
    "Keep discovering" to "और गाने देखें", "Tap the cover to play the full song" to "पूरा गाना सुनने के लिए कवर छुएँ",
    "Now playing" to "अभी चल रहा है", "Lyrics" to "बोल", "Device" to "डिवाइस", "Up next" to "आगे", "Save" to "सहेजें",
    "Played earlier" to "पहले सुने", "Autoplay" to "अपने आप चलाएँ", "Recently added" to "हाल ही में जोड़े", "Browse by mood" to "मूड से खोजें",
    "From your library" to "आपकी लाइब्रेरी से", "Suggestions" to "सुझाव", "Songs or artists" to "गाने या कलाकार",
    "Listen Together" to "साथ सुनें", "Create room" to "रूम बनाएँ", "Join room" to "रूम में आएँ", "Shared queue" to "साझी कतार",
    "Settings" to "सेटिंग्स", "Search settings" to "सेटिंग्स खोजें", "Appearance" to "रंग और रूप", "Your music" to "आपका संगीत", "Connections" to "कनेक्शन", "Manage" to "प्रबंधन",
    "Player & queue" to "प्लेयर और कतार", "Equalizer" to "इक्वलाइज़र", "Content & language" to "सामग्री और भाषा",
    "Accounts & integrations" to "खाते और सेवाएँ", "Devices & Android Auto" to "डिवाइस और Android Auto", "Storage & downloads" to "स्टोरेज और डाउनलोड",
    "Backup & restore" to "बैकअप और बहाली", "Privacy" to "निजता", "Advanced" to "अतिरिक्त", "About SMIX" to "SMIX के बारे में",
    "Match album colors" to "एल्बम के रंग अपनाएँ", "Reduce motion" to "एनिमेशन कम करें", "Player style" to "प्लेयर का रूप", "Mini player" to "मिनी प्लेयर",
    "Navigation" to "नेविगेशन", "Font & text size" to "फ़ॉन्ट और आकार", "Sleep timer" to "स्लीप टाइमर", "Headphone controls" to "हेडफ़ोन नियंत्रण",
    "Avoid repeats" to "दोहराव से बचें", "Playback speed" to "गाने की गति", "Controls" to "नियंत्रण", "Swipe to change track" to "स्वाइप से गाना बदलें",
    "Light haptics" to "हल्का कंपन", "View downloads" to "डाउनलोड देखें", "Find music" to "गाने खोजें", "Retry" to "फिर कोशिश करें",
    "Source code" to "सोर्स कोड", "Report a bug" to "समस्या बताएँ", "Privacy Policy" to "निजता नीति", "Open source licenses" to "ओपन सोर्स लाइसेंस",
    "Release notes" to "इस संस्करण में नया", "Credits" to "श्रेय", "You’re offline" to "आप ऑफ़लाइन हैं",
    "Bring your library into SMIX." to "अपनी लाइब्रेरी SMIX में लाएँ।", "Sign in directly with your provider." to "अपने खाते की सेवा पर सीधे साइन इन करें।"
)

@Composable fun ui(label: String): String = if (LocalDesk.current.opts.get("language") == "हिन्दी") hindi[label] ?: label else label
