# SMIX 2.5.0 (50) verification guide

Use JDK 25, Gradle 9.9.4 and Android SDK 37.2. See README for the commands. The expected release certificate SHA-256 is 5171dd2839115e31197c287a314c260074d83126d10abf5b95c2db39860278b6.

The debug tests cover ranking, metadata, the idle playback service, local-only data reads, swipe direction, session choices, room code checks, a loopback room message, export data and Compose rendering on Robolectric API 35. The rendering test writes PNGs under app/build/qa with local test artwork. It checks for empty or duplicate frames. It does not test audio, remote services, login, gesture timing or device performance.

Device checks before distribution:

- Install on top of 2.4.1. Check playlists, history, preferences, downloads and the update channel.
- Play material you are authorized to use; check headset controls, focus, lock screen, crossfade, clipping and background playback. Try airplane mode.
- Test queues from charts, source list, hiding/restoring a song, all cover and seek styles, each studio route and the share sheet. Compare official chart ranking with the current India weekly listing. Check synced lyrics only where available.
- Test a short journey against the clock and a downloaded alarm while locked. Test reboot, notification denial and exact-alarm permission changes. Verify low memory, landscape and reduced motion.
- Check sign-in with your registered provider IDs. Join a room using two devices on the same network.

### Updater acceptance checks
Use a private local fixture for negative cases, never a test release on the public channel.
ReleaseFlowTest covers release gating, daily throttling, GitHub asset selection,
offline and storage errors, resumed and restarted downloads, checksum, package,
signer, versionCode, session creation, pending user action, notification controls
and installer cancellation. Robolectric does not perform a real OS replacement.
Test the full flow with two signed APKs on API 24, 26 and 35+ before a broad rollout.
Also check blocked installs, denial of notification permission, process death,
overnight interruption, insufficient storage, and Settings after a manual install.
