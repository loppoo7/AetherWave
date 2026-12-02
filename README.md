# AetherWave v1.0.0 — Liquid Glass Music Player

AetherWave is an Android music-player foundation built with Kotlin, Jetpack Compose, Media3, Room and Hilt.

## Existing v0.3.0 data and playback foundation

### Local library and Room

- `TrackEntity` / `TrackDao` persist track metadata, favorites (`isLiked`), listening history (`lastPlayedAt`), and offline-download state (`isDownloaded`, `localFilePath`).
- `PlaylistEntity`, `PlaylistTrackCrossRef`, and `PlaylistDao` provide local playlist creation, rename, deletion, and track membership.
- `AetherWaveDatabase` is registered through Hilt in `DatabaseModule`.
- `MediaStoreAudioSource` scans on-device music using the Android audio-library permission. It returns `content://` URIs rather than depending on deprecated filesystem paths.

### Streaming cache and offline downloads

- A singleton Media3 `SimpleCache` with `LeastRecentlyUsedCacheEvictor` is capped at 1 GiB.
- `CacheDataSource` wraps `RefreshingResolvingDataSource`, so the stable `aetherwave://` URI is checked in cache before NewPipe resolves a potentially expired CDN URL. Fully cached streams can therefore be replayed without URL extraction. `RoutedAudioDataSource` bypasses this network cache for local `content://` and `file://` items so local library playback does not duplicate the user's own files into cache.
- Local `content://` and `file://` media are supported by `DefaultDataSource`, including common FLAC, WAV and MP3 files supported by Media3's extractors/decoders.
- `OfflineAudioDownloadManager` reads through the same caching pipeline and also writes an app-private audio file under `files/offline-audio/`. The absolute file path is persisted to Room and is used by `TrackMediaItem` for explicit offline playback.
- The 1 GiB LRU cache is temporary/evictable; user-requested offline files are stored separately in app-private files and remain until removed or app data is cleared.

### LRCLIB synced lyrics

- `LrcLibApi` implements the stable `/api/get` and `/api/search` endpoints.
- `LyricsParser` handles multiple timestamps per line, fractional seconds, signed `[offset:]` headers, and returns sorted `LyricLine(timestampMs, text)` values annotated `@Immutable`.
- The repository tries the exact track signature first and falls back to LRCLIB search when the exact endpoint returns 404.

### Repository

`MusicRepository` / `MusicRepositoryImpl` combine YouTube Music Innertube `WEB_REMIX` Home and song-only search, MediaStore scan for the Library Local Files tab, Room favorites/history/playlists/downloads, and LRCLIB lyrics lookup. NewPipeExtractor is reserved for stream URL/cipher fallback during playback; it is not used for Home or Search discovery. UI code can depend on the domain interface rather than data-layer classes.

## Runtime permission for local audio

Request `MediaStoreAudioSource.requiredReadPermission()` at runtime before calling `scanLocalAudio()`. This resolves to `READ_MEDIA_AUDIO` on Android 13+ and `READ_EXTERNAL_STORAGE` on older supported Android versions. The scanner throws a clear `SecurityException` if the permission has not been granted.

## GitHub Actions build

`.github/workflows/build.yml` runs on push, pull request and manual dispatch. It installs JDK 17 and Gradle 9.5.0, generates `gradle-wrapper.jar` on the runner with `gradle wrapper`, runs `./gradlew testDebugUnitTest assembleDebug`, and uploads `app/build/outputs/apk/debug/app-debug.apk` as the `AetherWave-v1.0.0-debug-apk` artifact.

The repository intentionally does not bundle `gradle-wrapper.jar`; running the workflow generates it on the GitHub runner. For a local command-line build, generate the wrapper once with an installed Gradle 9.5.0, or open the project in Android Studio and use its Gradle tooling.

## Build versions

- JDK 17
- Android Gradle Plugin 9.3.1
- Gradle 9.5.0
- Kotlin Gradle Plugin 2.4.21 / KSP 2.3.12 (pinned explicitly for AGP 9 built-in Kotlin)
- Media3 1.11.1
- Room 2.8.5
- NewPipeExtractor 0.27.1
- Retrofit 3.0.0

## Engineering notes and constraints

- Float PCM is an output preference, not a guarantee of bit-perfect playback or a hardware-native sample rate. The actual path depends on the Android audio policy, device audio HAL, DAC, route and source.
- YouTube extraction remains dependent on upstream YouTube player/cipher behavior and NewPipeExtractor updates. It is not an official YouTube Music API.
- Only media fully downloaded through `OfflineAudioDownloadManager` is guaranteed available offline as a standalone file. Automatically cached stream segments are LRU-managed and may be evicted.
- Downloaded audio files are stored inside the app's private files directory, not the public Downloads folder. They are removed when app data is cleared or the app is uninstalled.
- NewPipeExtractor is GPL-3.0; review licensing obligations before distributing the application.

## Verification status

The LRC parser was compiled independently with a minimal Compose annotation stub and exercised with timestamp, repeated timestamp, fractional-second and offset samples. ZIP structure and YAML/Gradle source configuration are inspected. **A full Android Gradle build has not been run in this environment** because it has no installed Gradle distribution/Android SDK and outbound dependency downloads are unavailable. The GitHub Actions workflow is included to run the authoritative `assembleDebug` build; build success is not claimed until that workflow passes.

## v1.0.0 — UI and navigation layer

The v1.0.0 UI layer builds on the v0.3.0 playback, local database, cache, MediaStore, and LRCLIB modules. The app version remains `1.0.0`; these are updates to the existing release line, not a 2.0.0 version bump.

- **Home:** YouTube Music `FEmusic_home` feed with Quick Picks, trending and recommended tracks; local MediaStore files are not shown on Home.
- **Search:** YouTube Music results with a 400 ms debounce and playlist insertion.
- **Library:** local playlists, a dedicated Local Files tab (tracks shorter than 30 seconds are filtered out), completed downloads, and liked songs.
- **Now Playing:** artwork-derived palette background, format badge, seek control, shuffle/repeat, like, offline download, and synchronized-lyrics view with tap-to-seek and active-line auto-scroll.
- **Persistent mini-player and floating navigation:** glass surfaces remain above scrollable screen content.
- **Permissions:** Android 13+ requests `READ_MEDIA_AUDIO` and `POST_NOTIFICATIONS`; Android 8–12 requests `READ_EXTERNAL_STORAGE`. The Home scan action can request audio access again after a denial.

### Build

The GitHub Actions workflow installs the pinned Gradle 9.5.0 distribution, generates the wrapper because `gradle-wrapper.jar` is not committed in this project, runs unit tests and `assembleDebug`, and uploads `app-debug.apk` as the `AetherWave-v1.0.0-debug-apk` artifact.

For this archive, the source and project configuration were statically inspected. A full Android Gradle build was not run in the packaging environment because it has no Android SDK and no installed Gradle distribution. The first authoritative compile/test result will be the GitHub Actions run after the archive is pushed.

## Playback stability and Up Next (v1.0.0 patch)

- **Crash containment.** `RoutedAudioDataSource` is the outermost audio data source. It converts every non-IO runtime exception from the resolver, cache or extractor into `IOException`. Media3's Loader would otherwise wrap such an exception as `UnexpectedLoaderException` and rethrow it on the main thread, which crashes the app.
- **Service lifecycle.** `AetherWavePlaybackService` releases only its `MediaSession` on destroy. The app-wide `ExoPlayer` singleton is no longer released, so the next service start gets a working player.
- **Reconnect.** `PlaybackController` listens for `MediaController` disconnection, clears the stale controller and rebuilds the connection on the next command.
- **Retry layer.** A failed track is re-prepared once. Re-preparing re-runs stream resolution: Innertube first, then NewPipeExtractor.
- **Innertube parsing.** All JSON access is type-checked. `/next` (radio queue) and section titles read from `header` are supported.
- **Up Next / auto-radio.** Playing a YouTube track loads its related queue through `/next`. When fewer than 3 items remain in the live queue, the next radio batch is appended. Duplicates are skipped.
- **Playback options.** Sleep timer (15, 30, 45, 60 minutes or end of track), playback speed (0.75x to 2x), pitch, and skip silence. The options sheet opens from the `⋯` button on Now Playing.

- **Up Next sheet.** The UP NEXT button on Now Playing lists the live queue. Each row can be tapped to jump, moved up or down, or removed.
- **Lyric share.** The SHARE button sends the currently highlighted synced lyric line.

- **Explore.** The EXPLORE tab loads `FEmusic_explore` sections (charts, moods, new releases) and shows your most-played tracks at the top.
- **Most played.** Each track start increments `playCount` in Room. Database version 2 adds the column through `MIGRATION_1_2`, so existing libraries and playlists are kept.

- **Loudness normalization.** `/player` returns `playerConfig.audioConfig.loudnessDb` for each track. `LoudnessRegistry` converts it into a volume that is applied after the track resolves. The Normalize volume switch is in the playback options sheet. Local files are never changed.
- **Visual system.** Neutral graphite and off-white palettes replace the indigo tints. Glass edges use the 0.75 dp micro-specular border. The ambient mesh is calmer. The Now Playing artwork has a shadow tinted by the cover palette. Swipe the artwork to change tracks and swipe the top bar down to close.

Not yet implemented: backup import/export (needs a file picker), drag-to-reorder (up/down buttons are used instead), and a dynamic accent that follows each album cover across the whole app.

## Ported from Auralys (partial)

- **Sound style.** Normal, Sped up, Nightcore, and Slowed, set through speed and pitch presets. These are approximations and do not include reverb.
- **Loudness target.** Quiet, Balanced, Loud, and Aggressive set the headroom used by normalization. Volume never exceeds 1, so the Loud and Aggressive presets only change the result for quiet tracks.
- **Sleep timer fade-out.** The volume ramps down over the last minute before playback pauses. Resume restores the normal volume.
- **Glass tiers.** `GlassTier` G1, G2, and G3 control the rim width and tint strength of liquid glass surfaces.
- **Palette.** Dark and light backgrounds, surfaces, and text now use the Horizon values from the reference app. Error colors are included.

Refraction and blur were already provided by haze-glass, so they were not ported again.

- **Pure / Lossless.** When enabled, local files play with neutral speed and pitch, no silence skipping, and no normalization. The user's settings are kept and return when a YouTube track plays. YouTube streams are lossy and are not affected.

## Crash report

If the app crashes, the stack trace is saved to the app's private storage. The next time the app opens, a dialog shows the report with a Copy button. Send that text to the developer.

## 1.3 — preview design applied

- **Vector icons.** Toolbar, bottom bar, Now Playing controls, and mini player use vector icons (`AwGlyph`) instead of text characters. Glyphs without an icon fall back to text.
- **Pill bottom bar.** The bottom navigation uses a full pill shape.
- The palette, glass tiers, and crash report from 1.2 are included.

## 1.4

- **Crash fix (Android 10).** NewPipeExtractor v0.27.1 calls `URLDecoder.decode(String, Charset)`, which Android 10 lacks. Core library desugaring now provides it. The audio data sources also convert `Error`s into playback errors, so a failure like this no longer closes the app.
- **Black launch screen.** The window background is black, so the white flash on start is gone.
- **Lighter navigation.** The ambient background is static. The continuous animation was redrawing the whole screen every frame.
- **Icons.** Icon strokes are slightly heavier.

## 1.5

- **Playback.** Stream resolution tries the Auralys client set first: ANDROID_VR, IOS, and ANDROID_MUSIC, each with its own User-Agent. WEB_REMIX and NewPipeExtractor follow as fallbacks.
- **Status messages** appear at the top of Now Playing, not in the middle.
- **Language.** Settings > Language switches between System, English, and Bahasa Indonesia. Some labels (Settings rows, options sheet) are still English-only.

## 1.5

- **Playback.** Stream resolution tries the Auralys client set first: ANDROID_VR, IOS, and ANDROID_MUSIC, each with its own User-Agent. WEB_REMIX and NewPipeExtractor follow as fallbacks.
- **Status messages** appear at the top of Now Playing, not in the middle.
- **Language.** Settings > Language switches between System, English, and Bahasa Indonesia. Some labels (Settings rows, options sheet) are still English-only.

## 1.6

- **Persistent playback notification** uses a high-importance channel, so it appears at the top of the notification shade. Android may still place media controls in its own media panel.
- **In-app messages** return to their original place at the bottom of Now Playing.

## 1.7

- **Build fixes.** The playback notification channel is created in code with high importance. The duplicate import in Settings is removed.
- **Performance.** Release builds use R8 code shrinking and resource shrinking. Test performance on the release APK, since the debug APK is always slower.

## 1.8

- **Icons.** Every glyph in the app is drawn with Material Rounded icons (`AwGlyph`), using the same stroke weight and corner style everywhere. The Compose BOM manages the icon library version.

## 1.9

- **Settings hub.** Settings is split into Appearance, Sound & playback, Language, and About. Each option is connected to a feature that works.
- **Saved playback options.** Normalization, loudness target, Pure / Lossless, skip silence, speed, pitch, and sound style are saved and restored when the app starts.

## 2.0

- **Auto-skip on error.** If a song cannot be played, the queue moves to the next one. Toggle: Settings > Sound & playback.
- **Haptic feedback.** A light vibration on play, pause, and skip. Toggle: Settings > Sound & playback.
- **Instrumental breaks in lyrics.** A music note fills from the bottom up during gaps of 6 seconds or more between lyric lines, and at the start of a track.

## 2.1

- **SponsorBlock.** Skips sponsor, intro, outro, and non-music segments in YouTube videos. Toggle: Settings > Integrations.
- **ListenBrainz scrobbling.** Sends listens after half the track (or four minutes) has played, and a now-playing update when a track starts. Needs a user token in Settings > Integrations. Last.fm is not included yet, since it needs an API key.
- **Accent color.** Default, Ocean, Mint, Amber, and Rose. Set in Settings > Appearance.
- **Language fix.** Indonesian is stored as "id", so the app switches language correctly.
- **Error details.** Playback errors show the error code and its cause on screen.

## 2.2

- **Build fix.** A stray `@Composable` annotation on the lyric row interface caused a compile error. It is removed.
- **Faster song start.** The mobile player clients run at the same time instead of one after another, each with an 8-second timeout.
- **Faster app start.** The player and audio cache are created on first playback. Explore loads only when its screen opens.
- **Less idle work.** Playback position updates every 1.5 seconds while paused, instead of every 450 ms.

## 2.3

- **Auto-skip is off by default.** It is an option in Settings > Sound & playback.
- **Clearer playback errors.** When a song cannot be played, the message lists the step that failed, for example each Innertube client's reason, then NewPipe's error. Use this text to diagnose stream failures.

## 2.4

- **NewPipe fallback fixed.** The stream lookup builds the link from the video ID. The URL route called `URLDecoder.decode(String, Charset)`, which Android 10 does not have, so every song failed at that step.
- **Square cover.** The Now Playing artwork is a square that scales to the screen width instead of a cropped strip.
- Innertube clients are still blocked by YouTube's "not a bot" check on this account, so playback depends on the NewPipe fallback.

## 2.5

- **Dynamic Island.** A floating pill at the top of the screen shows the current song over other apps while music plays. Tap it to open AetherWave, or use its button to play or pause. Turn it on in Settings > Appearance. It needs the "Display over other apps" permission, which the app asks for. The pill appears when the app leaves the foreground and disappears when it returns.

## 2.6

- **Dynamic Island.** The pill shows an animated equaliser, the song title, and a play or pause button.
- **Tap to expand.** The card shows the current lyric, the next line, a progress bar, and previous and next buttons.
- **Drag to move.** Drag the island anywhere on the screen. The position is saved when you let go.
- **Position preview.** Settings > Appearance > Dynamic Island > Customize shows a screen frame where you can drag the island to set its place.

## 2.7

- **Build fixes.** The `height` modifier is imported in Settings, and the lyric list reads a nullable value safely.

## 2.8

- **Dynamic Island look.** Black pill like the Auralys preview. Compact shows the cover with an equaliser on the left and bars on the right. Tap to expand into a card with title, artist, the current lyric, a progress bar with times, and previous, play or pause, and next buttons.
- **Style and corners.** Settings > Appearance > Dynamic Island > Customize has Classic or Glass styles, and a corner roundness slider. The preview matches the overlay.

## 2.9

- **Animations work with developer options off.** The island's motion runs on the display's frame clock, not on the system animation scale. Entry, expand and collapse, text changes, button bounce, and the equaliser all animate.
- **Blur on press.** Pressing the island blurs the content behind it slightly. It needs Android 12 or newer. On older versions, the press has no blur.

## 3.0

- **Dynamic Island cover art.** The island shows the song's cover. Until it loads, the equaliser shows.
- **Dynamic Island motion.** Expanding uses an ease with a small overshoot, so it settles like a spring.
- **Material You (new, off by default).** Settings > Appearance > Material You. Colours follow the wallpaper on Android 12 and newer. Liquid Glass is still a separate setting, off by default.
- Not tested on a device. Check the island, the cover, and both settings after installing.

## 3.0 (update)

- **Material You is the default theme.** The colours follow the wallpaper on Android 12 and newer, and the app uses its usual palette on older versions. There is no switch for it.
- **Settings** keep only the Liquid Glass switch, which is off by default.

## 3.1

- **Build fixes.** The island's corner radius is converted to a float. Two frame callbacks in the island animation have explicit types, so the compiler no longer reports a recursive type error.

## 3.2

- **Smaller island.** The compact pill is 190 × 40 dp, instead of a wide bar. Expanded, it is 300 dp wide.
- **Spinning cover.** The cover is a circle that turns once every 6 seconds while the song plays, and stops when paused. The motion runs on the frame clock.

## 3.3

- **Material You layers.** With Material You on, the page uses the lowest surface tone, cards sit one step above, and raised elements use the highest tone. This follows the layered look in the preview.
- The preview's icon and bottom-bar changes were already in place from earlier versions.
- Not yet done: the hero card's gradient and an accent taken from the album cover.

## 3.3 (update)

- **Now playing hero on Home.** A card at the top of Home shows the song that is playing, with its cover, title, artist, progress, and previous, play or pause, and next buttons. It uses a gradient from the theme's container colours.

## 3.4

- **Theme from artwork (on by default).** The app's colours come from the cover of the song that is playing. It works on every Android version. The old Material You switch is replaced by this option.
- **Blurred cover behind Now Playing.** The cover sits behind the controls. Blur applies on Android 12 and newer; older versions show it softened.
- **Pure black.** A solid black background for dark mode, for OLED screens.
- **Settings > Appearance** is reorganised into THEME and DISPLAY sections, with clearer labels.
- **Indonesian.** The locale is set as the default when the language changes, so formatting follows the chosen language too.

## 3.5

- **Build fix.** `luminance()` is imported in the theme, so the artwork colour scheme compiles.

## 3.6

- **Island.** Tapping the island fades the compact pill away and opens the card. Collapsing brings the compact pill back. The compact pill is 190 dp wide and the card is 280 dp.
- **Smooth theme colours.** When the song changes, the cover-based colours glide to the new ones over 0.7 seconds.

## 3.7

- **Build fix.** `getValue` is imported so the animated cover colours can be used as delegated properties.

## 3.7.1

- **Hero card removed from Home.**
- **Island width.** Settings > Appearance > Dynamic Island > Customize has a width slider for the compact pill, from 150 to 260 dp (default 190).
- **Performance.** The unused hero card code is removed. Island animations stay stopped while the island is hidden.

## 3.7.2

- **Island comes back.** If the system takes the island away (for example while a game or another app is in front), it is built again on the next playback update. Opening a game or app no longer makes it disappear.
- **Island width.** The compact pill and the expanded card use fixed widths, so they no longer stretch to the full screen.

## 3.7.3

- **No more restarts when settings change.** Changing the island, the artwork theme, pure black, or the accent colour no longer restarts the activity. Spamming these switches no longer makes the app stop responding. Changing the language still restarts once, and only when the language really changes.
- **Island detection.** The island is rebuilt only after the system actually removes it, not on the first layout pass. This stops a rebuild loop that could cause lag.
- **Island never crashes on add.** If the system refuses the overlay window, the island is skipped instead of closing the app.
- **Memory.** The track lookup table, the cover loudness cache, the sponsor segment cache, and the radio seed list are all capped, so they cannot grow without limit.

## 3.8

- **Explore icon** is now a compass, not a star.
- **Indonesian and English.** About 40 labels that were written in English in the code (crash, playlists, Explore, Library, Now Playing options, and more) now come from string resources, so they follow the language setting. The island's Previous and Next buttons follow it too.
- **Dynamic Island turns on by itself.** After you grant "Display over other apps", the island is switched on as soon as you return to the app.
- The Now Playing redesign and a full theme pass across all screens are not in this version yet.

## 3.8.1

- **Now Playing redesign.** The title and artist sit left-aligned, with the like and share buttons beside them. The bottom row has Download, Lyrics, and Queue. The play button is larger. The lyric share now lives in a helper that both places use.
- The lyrics view, the queue, the options sheet, and playback are unchanged.

## 3.8.2

- **Build fix.** The crash dialog reads its strings in composable scope, not inside the Copy click handler. Its hint line is now translated as well.

## 3.8.3

- **Island stays under the status bar.** It is placed at least 4 dp below the status bar, at start-up and while it is dragged.
- **Smooth expand and collapse.** The pill's background is clipped and grows to the card's size, and the card fades in. Collapsing runs the same motion in reverse. The window returns to the pill's size when the card is closed, so the empty area does not block touches on apps below.

## 3.8.4

- **Island sits directly under the status bar.** The earlier offset is gone, and the island no longer moves up or down. Dragging moves it sideways only. The status bar height is read from the system, with a 24 dp fallback.

## 3.8.5

- **Pill expands on tap.** The window is a small wrapper, and the pill inside it grows and shrinks frame by frame. The earlier clipping method is removed, because it caused the sudden jumps.
- **The window is resized once at each end**: it grows to the card before opening, and shrinks back to the pill after closing.

## 3.8.6

- **Expanded island spans the screen.** The card is the screen width minus 16 dp on each side, and its contents stretch to fit.
- **Lyrics stay in sync.** The playback position is advanced on every frame while a song plays, instead of updating only every 450 ms. The highlighted line and the instrumental break now move smoothly.

## 3.9

- **Bottom nav.** One indicator slides under the selected tab on a soft spring. The tab background is removed from the items.
- **Lyrics light up word by word.** The active line's words turn bright as the line is sung. LRCLIB gives one time per line, so the words share that time evenly.
- Layout of the lyrics screen is unchanged, and the full-screen blurred lyrics layout from the reference video is not done yet.

## 3.9

- **Bottom navigation uses vector icons.** Home, Search, Explore, and Library are now Material Rounded icons instead of text characters. The sliding indicator is unchanged.
- **Lyrics view.** Lyrics are left-aligned. The active line is bright and larger, and its words light up in order across the time the line lasts. The line timing comes from the next line's start, or 4 seconds if there is none.
- Other screens are not restyled in this version.

## 3.9 (update)

- **Consistent corner shapes.** Every Material 3 component (cards, sheets, dialogs, buttons) uses one set of rounded corners, 12 to 32 dp.
- Per-screen redesign of Home, Search, Explore, Library, Settings, and Now Playing is not included yet. It needs device testing first.

## 3.9 (build fix)

- **Build fix.** The island's window reference is typed as a FrameLayout. The bottom bar imports `size`.

## 3.10

- **Badge removed.** The OPUS STREAM / AAC label is no longer shown on Now Playing.
- **Options sheet redesigned.** Settings sit in grouped cards: Playback, Sound, and Sleep timer. Tempo & pitch is one row with its values; tapping it opens a dialog with a speed slider, pitch choice, Reset, and Done.
- **Lyric timing per song.** A new row in the options sheet moves lyrics earlier or later in 250 ms steps, up to ±5 seconds. The setting is saved for each song.
- **Lyrics header.** The artwork, title, and artist appear above the lyrics.

## 3.11

- **Lyrics page animation.** The active line springs to full size and the others fade smoothly. The highlight moves 120 ms ahead of each timestamp, so it lands with the voice.
- The provider list and word-level timing from ArchiveTune and Auralys are not included yet. Those need reading their endpoints in source before porting.
