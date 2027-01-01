# SMIX 2.3 · Android

Copyright (C) 2027 Abdul Samad. **Created, developed and maintained by Abdul Samad.** Licensed under GPL-3.0. Required third-party notices and license details are in [NOTICE.md](NOTICE.md).

## फ़ोन पर इस्तेमाल

Android 7 या नया चाहिए। SMIX 2.2.0 की ऊपर से installation के लिए SMIX-2.3.apk खोलें और Update चुनें। App को uninstall करने से उसका निजी data हट जाता है। 2.0 की local Library वही रहती है। 1.x का पुराना database import नहीं होता है।

- पहली बार भाषा, playback और notification चुनें। खाता जोड़ना वैकल्पिक है। Guest में भी Search और playback हैं। गानों की उपलब्धता music provider पर निर्भर है।
- किसी गाने के menu में Download चुनें। पूरा होने पर Library → Downloads में मिलेगा। Internet न होने पर सिर्फ पूरे downloads चल सकते हैं।
- Discover में दाएँ Like, बाएँ Skip, ऊपर Queue और cover पर tap करने से पूरा गाना चलेगा। Undo उसी दौर का आखिरी चुनाव बदलता है।
- Listen Together के लिए दोनों फ़ोन एक ही Wi-Fi पर रखें। एक फ़ोन पर Create room करें, दूसरे पर पूरा code paste करके Join room दबाएँ। Host playback चलाता है। ऐसे Wi-Fi पर काम नहीं करेगा जहाँ आपस में डिवाइस जुड़ नहीं सकते। Code निजी रखें।
- Settings → Backup & restore से Library का JSON save करें। इसमें audio, खाते और passwords शामिल नहीं हैं। Settings → About SMIX → Open source licenses → Export bundled source से इसी build का source ZIP निकाला जा सकता है।

## Windows पर build

1. ZIP को छोटी path में Extract All करें। उदाहरण के लिए C:\Apps\SMIX-2.3 में settings.gradle.kts और gradlew.bat साथ दिखने चाहिए।
2. Android Studio और JDK 25 install करें। Android Studio के SDK Manager में Android SDK Platform 37.2 और Android SDK Build-Tools 36.0.0 और 37.0.0 install करें। Show Package Details से versions मिलेंगे। Gradle JDK को JDK 25 पर रखें। Terminal के लिए JAVA_HOME भी इसी JDK folder पर रखें। java -version से जाँचें।
3. Android Studio में File → Open से यही project folder खोलें और Gradle Sync पूरा होने दें। पहली बार Google Maven, Maven Central, Gradle और JitPack तक internet चाहिए। GitHub repository, NDK, metroproto या libopus submodule की ज़रूरत नहीं है।
4. जल्दी जाँचने के लिए Android Studio के Terminal में नीचे की command चलाएँ। Debug app का अलग package com.abdulsamad.smix.dev है।

```powershell
.\gradlew.bat :app:testDebugUnitTest :app:assembleDebug --no-configuration-cache
```

Debug APK app\build\outputs\apk\debug में मिलेगा। Render test की images app\build\qa में बनती हैं। इनके काल्पनिक गाने और रंग केवल tests में हैं।

## Signed update

Android Studio में Build → Generate Signed Bundle / APK → APK → app चुनें। Choose existing से निजी SMIX-release.p12 खोलें। Alias smix-release है। सुरक्षित रखे हुए passwords भरें। Release चुनकर Finish करें। उसी certificate के बिना पुरानी release को update नहीं किया जा सकता। अगली release के लिए app/build.gradle.kts में versionCode को 47 से ऊपर और versionName को आगे बढ़ाएँ। About और Settings का version भी बदलें।

Command line पर signing के लिए KEYSTORE_PATH को project से बाहर की .p12 file की absolute path दें। KEYSTORE_PASSWORD और KEY_PASSWORD को अपने निजी environment में दें। Project या Git में असली passwords न रखें। इनकी गैरमौजूदगी में release output unsigned है। Linux या macOS पर gradlew.bat की जगह ./gradlew चलाएँ।

```powershell
.\gradlew.bat :app:testDebugUnitTest :app:assembleRelease --no-configuration-cache
```

Output app\build\outputs\apk\release में देखें। Distribution के लिए signed APK के साथ इसी version का पूरा source ZIP दें। अपनी signing key, passwords और local.properties कभी साझा न करें।


## Provider setup

Guest playback uses the existing InnerTubeX source. No developer secret is required for guest mode. To enable the optional Google import, register an Android OAuth client for com.abdulsamad.smix with the release signing certificate's SHA-1, enable YouTube Data API v3 and authorize users for the read-only scope in your own project. Debug uses com.abdulsamad.smix.dev and its own certificate. For Spotify register com.abdulsamad.smix://spotify/callback with your developer account and enter the public client ID in the Spotify sheet. This is a PKCE public client. Never enter a client secret. These are optional metadata imports. Spotify songs are matched to the streaming catalog by title and artist. Each refresh requests a page of up to 20 saved Spotify tracks or 50 liked YouTube videos filtered to music. The imported playlists persist locally, authorization lasts for this session. Full bidirectional library sync is outside this version.

See [VERIFY.md](VERIFY.md) for the test procedure and device checklist.


## Project identity

SMIX is an independent Android music app project created and maintained by **Abdul Samad**. This repository is the official source repository published by the project owner. Product and release support: see the repository Issues page. Third-party components remain separately credited in NOTICE.md and their applicable license files.

## Release status

This source archive includes the 2.3 player tray and vinyl artwork treatment, Discover mood filters and session likes, incremental recommendation loading, and the updated Daily Mix presentation. The video resolver/control items listed as incomplete in PATCH-NOTES.md are not claimed as completed. A signed APK and physical-device verification are separate release steps; no signing key is included in this source archive.
