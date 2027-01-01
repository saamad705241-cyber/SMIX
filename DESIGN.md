# SMIX 2.3.0 design and playback notes

The Android implementation uses the seven approved SMIX boards as its reference. The S is a vector. The hero and room artwork are illustrations. Actual song rows and the player use the same Track.image from provider metadata. There are no sample song lists in the production catalog.

- Setup.kt, Accounts.kt and Settings.kt implement the setup sequence, optional authorization, appearance, playback controls, local data management and About. Interface language selection also configures catalog locale. An Android text processing app can translate the current line when explicitly requested. Romanization uses Android ICU where available.
- Shell.kt owns the dock, the shared transition scope, tab timing, app motion policy and live progress. Ink #0B0810, panels #1F1929, text #FDFAFF, lilac #D5AEFF. Album colors are estimated from the most populated chromatic hue bin.
- Transport.kt and MediaViews.kt show the switch only after decoding and comparing frames of a matching official video. Audio remains the service clock. With different durations, a second audio stream fades in. Shared timed lines estimate intro length. Without reliable timing, half of excess duration is used as an approximation.
- Discover.kt uses a separate, clipped 15-second preview. Actions are held until completion or exit so Undo does not remove existing likes. Recommendations draw from actual provider results. A short catalog can produce a shorter round.
- Rooms.kt is a private local network session. The code contains an IPv4 endpoint and an ephemeral key. Messages use AES-GCM, bounded frames and local address checks. The host shares playback state and a window of up to 12 tracks with up to six guests over TCP port 47138. Each guest resolves streams independently. The room does not broadcast audio. Anyone holding the code on this network can join until the host leaves. There is no Internet room server, push messaging provider or crash telemetry.

## 2.3 preferences

Selected music languages, genres, artists and moods remain on this device. Home uses ordinary catalog searches for the selected sections. Related song queries include artist and inferred language and mood. Ranking happens locally using recent session signals (30 minutes), history, likes, searches and explicit preferences. Some metadata lacks usable context. Empty sections are omitted. The source export is under Open source licenses.

## Ranking rules

The local profile holds the last 350 listening decisions and 24 submitted search terms. A manual transition after at least 1.2 seconds and before 30 seconds or half a short track is a skip. Time spent paused or buffering is excluded. Likes are explicit positive signals. Listening weight decays with a 14-day time constant. The ranker accounts for matching query terms, lead artist, the seed, recent exposure and skips. A six-hour tie break, artist spacing, ID and title/artist deduplication, plus alternating familiar and exploration slots prevent a fixed loop. The source supplies the candidate pool. With learning off, ranking ignores saved preferences and no new searches or plays are recorded. Queue additions already selected by a listener stay ahead of recommendations.


## Historical project comparison for 2.0

The reference was the attached Meld tree and the previous SMIX 1.1.1 source. This was a source and interaction comparison. The reference app was not launched side by side on a device. Standard Android back, media, search and accessibility conventions remain.

| Area | Reference code reviewed | SMIX 2.0 implementation |
|---|---|---|
| Identity and splash | Launcher aliases and icon picker, adaptive icons, notification | One amber twin-orbit mark, hand-drawn 24-unit controls, one entry activity, platform splash and a solid notification silhouette |
| Home | HomeScreen, HomeContent, shelves and speed dial | One editorial lead cut with an angled jacket and grooves, one Orbit entry, a compact horizontal row, then a list of duration-labelled songs |
| Navigation | FloatingNavigationBar, separated search and text tabs | Four positions on a single asymmetric Material 3 toolbar. Only the active label expands. Settings stays off the music dock. |
| Discovery | Speed dial and random surprise action | Orbit uses a 270-degree distance dial, a song as the anchor and an inspectable route of up to three songs. Turning it never starts playback. The listener chooses to play or save the route. |
| Search and suggestions | SearchScreen, provider chips and categories | Debounced live song matches, editable query, recent terms and direct play-next actions. Enter opens paginated results. |
| Song lists and menu | YTItemCards, SongMenu | Consistent portrait sleeves, selected-track pulse, duration, long press or three-dot sheet, set membership and the option to build an orbit |
| Library | LibraryContent, category shelves and sort registry | Three segments for likes, personal sets and history. Add songs to a named set, save a route or capture the upcoming queue. |
| Mini player | MiniPlayer and style variants | Slim accent-tinted bar with one dominant play key and a skip key. The whole jacket opens the player. |
| Player | PlayerScreen, PlayerPrimaryControls and player layouts | Layered jacket, single reach zone with a morphing play surface, like next to title, wavy seek, and separate speed, sleep, save, Orbit and menu row. Wide screens put the sleeve alongside transport. |
| Queue | QueueScreen and queue bottom sheet | Separate full-page running order, current item, explicit manual priority, suggestions labelled individually, move earlier, remove, save, clear and revisit earlier songs |
| Settings and About | SharedSettingsScreen, AboutScreen | Four practical preferences and clear-history confirmation. One icon-only Instagram action. Developer appears in About. Source credits are in Open source licenses. |
| Playback | Old PlayerConnection, MusicService and radio coordinator | New ExoPlayer session, independent source pipe, audio focus, noisy-output pause, Media3 notification, bounded segment channel, error retry, warm next URL and a recommendation tail. |
| Privacy | Prior service registry and settings | Independent local library with no credentials, analytics, updater or account sync. Source requests and optional sharing still require external services. |

