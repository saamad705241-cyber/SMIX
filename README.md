# SMIX 2.5.0 · Android

Copyright (C) 2026 Abdul Samad. GPL-3.0. Modified from Meld on 1 January 2027. See [NOTICE.md](NOTICE.md) and [DESIGN.md](DESIGN.md).

## फ़ोन पर इस्तेमाल

Android 7 या नया चाहिए। SMIX 2.4.1 के ऊपर से installation के लिए SMIX-2.5.0.apk खोलें और Update चुनें। App को uninstall करने से उसका निजी data हट जाता है। 2.0 की local Library वही रहती है। 1.x का पुराना database import नहीं होता है।

- पहली बार भाषा, playback और notification चुनें। खाता जोड़ना वैकल्पिक है। Guest में भी Search और playback हैं। गानों की उपलब्धता music provider पर निर्भर है।
- किसी गाने के menu में Download चुनें। पूरा होने पर Library → Downloads में मिलेगा। Internet न होने पर सिर्फ पूरे downloads चल सकते हैं।
- Discover में दाएँ Like, बाएँ Skip, ऊपर Queue और cover पर tap करने से पूरा गाना चलेगा। Undo उसी दौर का आखिरी चुनाव बदलता है।
- Listen Together के लिए दोनों फ़ोन एक ही Wi-Fi पर रखें। एक फ़ोन पर Create room करें, दूसरे पर पूरा code paste करके Join room दबाएँ। Host playback चलाता है। ऐसे Wi-Fi पर काम नहीं करेगा जहाँ आपस में डिवाइस जुड़ नहीं सकते। Code निजी रखें।
- Settings → Backup & restore से Library का JSON save करें। इसमें audio, खाते और passwords शामिल नहीं हैं। Settings → About SMIX → Open source licenses → Export bundled source से इसी build का source ZIP निकाला जा सकता है।

## Windows पर build

1. ZIP को छोटी path में Extract All करें। उदाहरण के लिए C:\Apps\SMIX-2.5.0 में settings.gradle.kts और gradlew.bat साथ दिखने चाहिए।
2. Android Studio और JDK 25 install करें। Android Studio के SDK Manager में Android SDK Platform 37.2 और Android SDK Build-Tools 36.0.0 और 37.0.0 install करें। Show Package Details से versions मिलेंगे। Gradle JDK को JDK 25 पर रखें। Terminal के लिए JAVA_HOME भी इसी JDK folder पर रखें। java -version से जाँचें।
3. Android Studio में File → Open से यही project folder खोलें और Gradle Sync पूरा होने दें। पहली बार Google Maven, Maven Central, Gradle और JitPack तक internet चाहिए। GitHub repository, NDK, metroproto या libopus submodule की ज़रूरत नहीं है।
4. जल्दी जाँचने के लिए Android Studio के Terminal में नीचे की command चलाएँ। Debug app का अलग package com.abdulsamad.smix.dev है।

```powershell
.\gradlew.bat :app:testDebugUnitTest :app:assembleDebug --no-configuration-cache
```

Debug APK app\build\outputs\apk\debug में मिलेगा। Render test की images app\build\qa में बनती हैं। इनके काल्पनिक गाने और रंग केवल tests में हैं।

## Signed update

Android Studio में Build → Generate Signed Bundle / APK → APK → app चुनें। Choose existing से निजी SMIX-release.p12 खोलें। Alias smix-release है। सुरक्षित रखे हुए passwords भरें। Release चुनकर Finish करें। उसी certificate के बिना पुरानी release को update नहीं किया जा सकता। अगली release के लिए app/build.gradle.kts में versionCode को 46 से ऊपर और versionName को आगे बढ़ाएँ। About और Settings का version भी बदलें।

Command line पर signing के लिए KEYSTORE_PATH को project से बाहर की .p12 file की absolute path दें। KEYSTORE_PASSWORD और KEY_PASSWORD को अपने निजी environment में दें। Project या Git में असली passwords न रखें। इनकी गैरमौजूदगी में release output unsigned है। Linux या macOS पर gradlew.bat की जगह ./gradlew चलाएँ।

```powershell
.\gradlew.bat :app:testDebugUnitTest :app:assembleRelease --no-configuration-cache
```

Output app\build\outputs\apk\release में देखें। Distribution के लिए signed APK के साथ इसी version का पूरा source ZIP दें। अपनी signing key, passwords और local.properties कभी साझा न करें।


## Provider setup

Guest playback uses the existing InnerTubeX source. No developer secret is required for guest mode. To enable the optional Google import, register an Android OAuth client for com.abdulsamad.smix with the release signing certificate's SHA-1, enable YouTube Data API v3 and authorize users for the read-only scope in your own project. Debug uses com.abdulsamad.smix.dev and its own certificate. For Spotify register com.abdulsamad.smix://spotify/callback with your developer account and enter the public client ID in the Spotify sheet. This is a PKCE public client. Never enter a client secret. These are optional metadata imports. Spotify songs are matched to the streaming catalog by title and artist. Each refresh requests a page of up to 20 saved Spotify tracks or 50 liked YouTube videos filtered to music. The imported playlists persist locally, authorization lasts for this session. Full bidirectional library sync is outside this version.

See [VERIFY.md](VERIFY.md) for the test procedure and device checklist.

### In-app updates · 2.5.0 and later

Install this build directly over 2.4.1. Do not uninstall first.
SMIX checks the latest public stable release on cold start after onboarding, at
most once per 24 hours. Settings → Check for updates checks on demand. Later
dismisses that version until a manual check or the following release. The app
contains no GitHub token, signing key or password.

To publish the next update:

1. In app/build.gradle.kts raise versionCode above 50 and versionName above
   2.5.0 (for example 51 and 2.5.1). Keep the application ID and original signing
   certificate. Do not use a debug APK. Run the tests and release build above.
2. Verify the signed APK with Android SDK apksigner verify --verbose --print-certs.
   Compare its certificate SHA-256 to the previous official APK. Verify the
   package name, versionCode and versionName with aapt2 dump badging.
3. In https://github.com/saamad705241-cyber/SMIX/releases/new create the matching
   tag v2.5.1 on the commit you built. Add release notes. Attach one universal
   SMIX-2.5.1.apk and its matching source ZIP. Publish as Latest, not a draft or
   pre-release. Do not publish the keystore or signing settings.
4. Confirm the asset has a GitHub API digest of sha256: plus 64 hex digits and
   matches your local SHA-256. If missing, re-upload the asset. Never replace
   an already published build with another binary under the same version.
5. On a phone with the previous updater-enabled release, select Settings →
   Check for updates. Confirm the version, notes and size. Start the download,
   pause, go to the background and resume it using the notification. Confirm
   Install in the Android system installer. Re-open SMIX, check its version
   and confirm the music library and settings survived.

Downloads stay in private, non-backed-up storage. If Android stops the service,
resume via Settings. Denying notifications does not stop the foreground service,
but Android may hide the notification. Android always controls installation and
can ask for confirmation. Settings only opens if installation access is off.
This build is for direct distribution; check store rules before submission.
