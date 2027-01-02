# SMIX 2.5.0 · audio

This version uses the 2.4.1 Android application and keeps the update channel, application ID, library data and source licensing. The earlier design draft was reconstructed from available fragments, not imported as a separate complete tree. No upstream UI was added.

The small S and the playback pointer use local vector geometry. The visible listening surface is graphite, mint and warm apricot, with art color on controls. The bottom dock keeps the same four destinations visible. The position chip in the player opens the play order; swiping up on the bottom handle opens the upcoming queue and timed text. PlayerLooks.kt draws the shaped sleeve and progress variants. No moving picture selection, alternate stream, or picture-in-picture.

Journeys.kt contains the daily local selection, doors, blind preview, music stamps, sharing, saved moments, journey planner and older favourites. The duration planner uses nonrepeating tracks, ordered mood bins and a clipped final item. Duration is media time, not wall time. Buffering, inaccurate metadata, manual skips, changing speed or playback errors can change actual elapsed time. The planner reports insufficient inventory instead of duplicating short lists. Mood is estimated from metadata and search context, not audio analysis. Stamps use listening metadata, not automatic language detection. No unlicensed lyric export.

SoundService.kt owns the media session and optional overlap. Preview uses a separate short-lived player while visible. Keepsakes.kt handles local card drawing, excerpt limits and one-off song alarms. The alarm needs system permission on supported versions and uses media volume. Do not rely on it as your only alarm. Downloads are recommended for offline playback.

The India chart uses the music provider's English IN charts metadata and playlist pagination. Only recognized India weekly song chart titles are used. Missing metadata or unavailable playlists are shown as unavailable, not filled with suggested songs.

## Ranking rules

The local profile holds the last 350 listening decisions and 24 submitted search terms. A manual transition after at least 1.2 seconds and before 30 seconds or half a short track is a skip. Time spent paused or buffering is excluded. Likes are explicit positive signals. Listening weight decays with a 14-day time constant. The ranker accounts for matching query terms, lead artist, the seed, recent exposure and skips. A six-hour tie break, artist spacing, ID and title/artist deduplication, plus alternating familiar and exploration slots prevent a fixed loop. The source supplies the candidate pool. With learning off, ranking ignores saved preferences and no new searches or plays are recorded. Queue additions already selected by a listener stay ahead of recommendations.


