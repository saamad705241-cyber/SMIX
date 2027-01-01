# SMIX 2.3 — merged release notes

This release merges the stable SMIX 2.3 source with the requested-changes source preview. The preview changes were applied to the matching Kotlin files; unchanged files were retained from the stable source.

## Included in the merged source
- Now Playing: added a vinyl disc peeking from behind the album sleeve; its rotation is visually active during playback and static while paused.
- Player tray: changed to a slim bottom row with Lyrics, an Up next card that opens Queue, and Sleep.
- Discover: added mood filters (For you, Party, Chill, Romance), a session Liked list with Play all, a contextual “Because you played…” line, and background batch loading that appends fresh recommendations as the listener approaches the end of the current batch.
- Daily Mix: replaced the fixed hero artwork with artwork from a song in the current mix, rotating the selected cover by day.
- Home Discover entry: removed the fixed “10 song previews” count.
- Branding: removed the visible Meld mention from setup privacy copy. Source/license attribution remains in the Open source licenses section and source notices.

## Not yet implemented or verified (do not advertise as complete)
- Meld's authoritative YouTube Music counterpart resolver and its segment-based audio/video position map are not ported into SMIX. Current SMIX still uses its existing official-music-video search and approximate/alignment logic.
- Video mode's complete requested control set (10-second seek buttons, previous/next, like and PiP/fullscreen polish) has not been completed.
- Discover's background pagination, ranking quality, mood-specific result quality, and no-repeat behavior need runtime testing against the live provider.
- Daily Mix artwork rotation is deterministic by day over the current song batch; it is not yet a server-refreshed daily playlist/mood model.
- Exact shared-element player entrance, sleeve-to-video container transform, and all reduced-motion animation checks remain unverified.
- No APK was built. The environment has Java 21, no Android SDK/ADB, and could not download Gradle 9.9.4 because network DNS is unavailable.
- No release keystore was included. A signed update APK preserving the existing install and app data cannot be produced without the original SMIX release signing key.

## Required before public distribution
Run the README/VERIFY.md test procedure on the configured Android build machine, use the original `smix-release` signing key, verify the resulting APK certificate against the installed app, and test playback/video/Discover on a physical device.
