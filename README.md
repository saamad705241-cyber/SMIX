# SMIX 2.3 for Android

**Created, developed, and maintained by Abdul Samad.**  
SMIX is an independent Android music app project. This repository is the official source repository published by the project owner.

Copyright (C) 2027 Abdul Samad. Licensed under **GPL-3.0**. Required third-party notices and license details are preserved in [NOTICE.md](NOTICE.md) and the applicable bundled license files.

## Project status

This source archive includes the SMIX 2.3 player tray and vinyl artwork treatment, Discover mood filters and session likes, incremental recommendation loading, and the updated Daily Mix presentation.

The following items are **not yet complete or verified**: the authoritative YouTube Music counterpart resolver and segment-based audio/video position mapping; the full requested video control set; live-provider Discover ranking and no-repeat behavior; and several player transition and reduced-motion checks. See [PATCH-NOTES.md](PATCH-NOTES.md).

A signed APK and physical-device verification are separate release steps. No release signing key is included in this repository.

## Requirements

- Android 7.0 (API 24) or newer.
- Android Studio with the Android SDK.
- JDK 25 for the Gradle build.
- Android SDK Platform 37.2 and Build-Tools 36.0.0 and 37.0.0, as required by this project configuration.
- Internet access for the first Gradle sync/build to download dependencies from Google Maven, Maven Central, Gradle Plugin Portal, and JitPack.

## Build a debug APK on Windows

1. Clone or download this repository.
2. Open the project root in Android Studio. The root folder contains `settings.gradle.kts` and `gradlew.bat`.
3. Install the required SDK packages in Android Studio's SDK Manager.
4. Set the Gradle JDK to JDK 25. Make sure `JAVA_HOME` points to the same JDK.
5. Allow Gradle Sync to finish.
6. In the Android Studio Terminal, run:

```powershell
.\\gradlew.bat :app:testDebugUnitTest :app:assembleDebug --no-configuration-cache
```

The debug APK is generated at:

```
app\\build\\outputs\\apk\\debug\\app-debug.apk
```

The debug build uses the separate application ID `com.abdulsamad.smix.dev`.

## Build on Linux or macOS

After installing the same JDK and Android SDK packages, run:

```bash
./gradlew :app:testDebugUnitTest :app:assembleDebug --no-configuration-cache
```

## Create a signed release APK

In Android Studio, choose **Build → Generate Signed Bundle / APK → APK**, select the `app` module, and use the original SMIX release signing key. The configured alias is `smix-release`.

For command-line signing, set these environment variables in your private build environment:

- `KEYSTORE_PATH`: absolute path to your private PKCS#12 keystore.
- `KEYSTORE_PASSWORD`: keystore password.
- `KEY_PASSWORD`: key password (may be the same as the keystore password).

Then run:

```powershell
.\\gradlew.bat :app:testDebugUnitTest :app:assembleRelease --no-configuration-cache
```

If no keystore environment variables are provided, the release output is **unsigned**. Never commit or share the keystore, passwords, `local.properties`, or private credentials. A signed update must use the same signing certificate as the already-installed app; without the original key, an update that preserves the existing app installation cannot be signed.

## App usage

- On first launch, choose language, playback, and notification preferences. Account connection is optional; guest mode supports Search and playback.
- Track availability depends on the configured music provider.
- Use a track's menu to download it. Completed downloads appear in **Library → Downloads**. Only completed downloads can play without an internet connection.
- In Discover, swipe right to Like and left to Skip. Swipe up to open Queue; tap the artwork to play the full track. Undo reverses the most recent choice in the current session.
- For Listen Together, connect both devices to the same Wi-Fi network. Create a room on one device, then enter the full room code on the other device and choose Join room. The host controls playback. This may not work on networks that isolate devices from one another. Keep room codes private.
- Use **Settings → Backup & restore** to export a Library JSON backup. It does not contain audio files, account credentials, or passwords.
- **Settings → About SMIX → Open source licenses → Export bundled source** exports the editable source archive for that build.

## Optional provider setup

Guest playback uses the existing InnerTubeX source and does not require a developer API secret.

Optional Google import requires an Android OAuth client for `com.abdulsamad.smix`, configured with the release signing certificate SHA-1, YouTube Data API v3 enabled, and the read-only authorization scope. Debug uses `com.abdulsamad.smix.dev` and its own signing certificate.

For Spotify, register `com.abdulsamad.smix://spotify/callback` with your developer account and enter the public client ID in the Spotify sheet. This is a PKCE public client; never enter a client secret. These are optional metadata imports. Spotify tracks are matched to the streaming catalog by title and artist. Full bidirectional library synchronization is outside this version.

## Verification

Follow [VERIFY.md](VERIFY.md) for the test procedure and device checklist.

## Project identity and third-party notices

SMIX is an independent project created and maintained by **Abdul Samad**. Third-party components remain separately credited in [NOTICE.md](NOTICE.md) and their applicable license files. SMIX is not presented as affiliated with Google, YouTube, Spotify, or any other third-party service.

## Support

For project questions or bug reports, use the repository's GitHub Issues page. Please include the app version, Android version, device model, and reproducible steps. Do not attach passwords, tokens, signing keys, or private account data.
