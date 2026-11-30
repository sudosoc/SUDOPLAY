# SUDOPLAY

Android music player (Kotlin, Jetpack Compose, Media3) — local library, 10-band parametric EQ, live themes, and an online tab (Quran, YouTube, SoundCloud, Audius, archive.org, radio) with no account or API key.

**Download:** grab the APK from the [Releases](../../releases) page and sideload it. A release is built automatically from `main` whenever `versionName` in `app/build.gradle.kts` is new.

---

## Done (v0.1)
- Local library from MediaStore (songs / albums / artists), search, sort, shuffle
- Background playback + notification/lock-screen controls + artwork, audio focus, headset unplug pause
- Queue (play next, add to queue, jump, remove), shuffle, repeat, speed 0.5x–2x
- Favorites + playlists (JSON store), sleep timer (runs inside the service)
- Theme engine: 17 themes across Solid / Glass / Artwork-blur styles + Material You

## Done (v0.2)
- Equalizer (device bands, 10 presets) + bass boost, surround, loudness gain — runs in the service, persists
- Lyrics: embedded MP3 (ID3 USLT) or `.lrc` next to the song (Android 11+: choose the music folder in Settings), synced highlight, tap a line to seek
- Browse tab: artists + folders
- Smart lists driven by play stats: recently played, most played, recently added, never played
- Gapless playback comes from ExoPlayer for files with proper gapless metadata

## Done (v0.3)
- Settings tab (Appearance / Extras / Properties / Features) replaces the Style tab
- 68 app themes in 6 styles (Glass, Gradient, Artwork blur, Solid, Soft, Outline) + 17 player-page themes (vinyl spin, halo ring, full bleed, polaroid, card stack, neon glow, animated aurora, ...)
- Player gestures: double-tap play/pause, swipe next/previous, long-press + drag to seek, long-press the cover to change it
- Cover editor: 18 built-in covers or any photo from the device, pan/zoom to position, per song or whole album
- Sleep timer shows a live countdown on its button, +5 min while running

## v0.17.0
- **Multi-select**: touch and hold a song (or use *Select* in its menu) to tick several in any list; a bar offers Play, Playlist, Next, Queue, Favorite, Download and More (remove from playlist / delete from phone depending on the screen).
- **One menu system**: song / playlist / online / sort / gesture menus are now bottom sheets in the theme (no popups cut off by the screen edge); every dialog shares one themed look; four dialogs that had their own colours were unified.
- **Undo** for deleting a playlist and removing songs from a playlist.
- **Replay cache** for streamed songs (size 0–2 GB, clear button), **streaming quality** (Auto / High / Data saver) and **Offline mode** (also automatic without internet; online-only songs are dimmed and skipped).
- **Tags inside downloads**: title, artist, cover and lyrics are written into MP3 (ID3v2.3) and M4A (iTunes atoms) files; any file that cannot be handled or fails a playback check is restored untouched.
- Playlist and library saves happen off the main thread, atomically.
- Arabic: ~100 more strings; screen-reader names for icon buttons.
- Fixed: duplicate "Player" section in Settings.

## v0.17.1
- Every three-dot button opens the same themed sheet: songs, albums (tile ⋮ + long-press), artists, folders, playlists, online results, Discover previews, queue rows and the player itself (new ⋮ for the playing song).
- Multi-select also works in online search results and Discover playlist previews.
- Queue: move up/down, play next, remove, save as playlist, clear.
- Skeleton loading rows, predictive back gesture, sheets follow the app's RTL setting even inside the player.

## v0.18.0
- Fixed a crash when opening an online search result or starting a download
- Sound studio: ready presets, saved presets and an on/off switch in every section; one sound everywhere unless "per output" is turned on
- Online: results stay between screens, "Load more", cancellable loading, expired links refreshed, online songs kept in the queue
- Downloads on Android 8/9 go to the shared Music folder; retry looks the song up again; delete/rename asks Android for permission
- "All files access" is no longer requested

## v0.23.0
- Backup to a private space in Google Drive, or to a folder (phone, memory card, USB drive): settings, playlists, pictures, lyrics, songs and recordings. Incremental: only new or changed files are sent, moved files are not sent again, and files deleted from the phone are removed from the backup. A large number of missing files, a damaged list or another phone's backup is asked about first. Manual, daily, weekly or monthly; Wi-Fi only by default; interrupted runs resume. Restore brings back what is missing
- Pin playlists, artists, albums and folders to Home
- Sort inside a playlist (title, artist, newest, longest, or your own order); choose a playlist picture or get a collage of its songs
- Voice notes and recordings have their own Library section and stay out of the music (can be switched off)
- The SUDOPLAY logo is the default app icon; the share and "open with" entries and notifications follow the chosen logo
- Fixed joining songs and the waveform in the audio editor

### Google Drive registration (publisher, once)
Users only choose their Google account and allow access. Before that works, whoever publishes the app registers it with Google once; the app holds no key or password:
1. In [Google Cloud Console](https://console.cloud.google.com) create a project and enable **Google Drive API**
2. Configure the OAuth consent screen (scope `drive.appdata`) and add the accounts that will use it as test users, or publish it
3. Create an **OAuth client ID** of type **Android** with package `com.sudosoc.sudoplay` and the release certificate's SHA-1 (`keytool -list -v -keystore <keystore>`)

## v0.22.0
- Share → SUDOPLAY: a YouTube (or other) link opens a small window to play, queue, download or add to a playlist; a playlist link can be added and followed. Audio and video files can be shared to the small player too
- Followed playlists: new songs are added automatically (about twice a day and on opening the app) and optionally downloaded; songs already on the phone are not downloaded again, and nothing is ever removed. Spotify links show only about the first 100 songs
- Song rows: swipe right / left for configurable actions; "jump to the playing song" in long lists; pull to refresh
- One search for songs, artists, albums, playlists and settings, with online search on request
- Queue shows the time left and the end time; shorter song menu with a "More" section
- "Open with" player: keeps playing in the background with its own notification, waveform seeking, skip silence, remembered speed
- Audio editor: noise removal (light / medium / strong) for steady background noise in recordings
- Storage page: clear caches separately, or choose which downloaded and saved files to delete
- Less common settings moved under "Advanced"; one-time tips for gestures and tools

## v0.21.1
- Tapping the Settings tab again goes back to the main settings page
- Settings section titles are shown in Arabic

## v0.21.0
- "Open with SUDOPLAY" plays the file in a small window over the calling app (seek, speed, save to phone, edit, ringtone, share, open in the app)
- Audio editor redesign: zoomable waveform with time marks, undo / redo, loop and "hear the ending", compare with the original
- New editor tools: one-tap styles, remove a middle part, trim silence, normalize, vocal removal (stereo songs; quality varies), reverse, pitch that follows speed, M4A bit rate choice
- Audio tools page: edit any audio or video file, extract the sound of a video, make ringtones, join songs with an optional crossfade, find duplicates
- A newly made file can be shared or played at once; its length is checked before it is saved

## v0.20.0
- Audio editor: cut, speed, pitch, volume, fades, 10-band EQ, reverb, echo, stereo width and compressor; the result is written into an M4A or WAV file (new copy or in place of the original), so other players hear it too
- Set as ringtone, notification or alarm from any part of a song. On dual-SIM phones a single line can be set directly on Android 17+; on older versions the tone is saved and chosen in the phone's sound settings
- Library tab (songs, albums, artists, folders, playlists) with search and fast scroll; separate tabs can still be switched on
- Drag to reorder playlists and the queue, add several songs to a playlist, undo queue removals
- Open audio files from other apps; favorite button on the notification
- Missing or damaged files are skipped with a message; same-named albums stay apart; rotation keeps the open page
- Effects that depend on the phone's hardware (bass boost, virtualizer, loudness, device equalizer) apply to playback only and are not part of edited files

## v0.19.0
- Downloads: failed and unfinished items stay in the list (also after reopening offline) and can be retried; Android's background time limit pauses them cleanly
- Playback resumes from a headset or car Play button after the app was closed; real two-player crossfade
- Android Auto / media browser: songs, recently added and playlists, with voice search
- Playlists, play counts and bookmarks follow songs after files move or after restoring a backup on another phone
- Delete songs from the phone, edit title / artist / album, export a playlist as .m3u
- Optional daily check for a new release
- Smaller release build (R8) signed with a fixed key; tests, lint and an emulator smoke test in CI; weekly check that online sources still work

**Upgrading from 0.18.0 or older:** the signing key changed, so export a backup, uninstall, install the new APK and restore. Later versions install over it.

**Android Auto with a sideloaded APK:** enable *Unknown sources* in Android Auto's developer settings.

## Roadmap
- v0.3.x: crossfade, ReplayGain, tag editor, lyrics for FLAC/M4A
- v0.3: streaming without API keys — NewPipeExtractor (YouTube/SoundCloud), internet radio (radio-browser), direct URLs
- v0.4: Listen Together over LAN, smart playlists, car mode, stats, widget, Android Auto
- More themes: just add an entry in `ui/Theme.kt`

## Build
`./gradlew assembleRelease` → `app/build/outputs/apk/release/app-release.apk`
`./gradlew testDebugUnitTest lintDebug` runs the tests and lint; `connectedDebugAndroidTest` needs a phone or emulator.

Signing: put the keystore path and password in `keystore.properties` (`storeFile`, `storePassword`, `keyAlias`) or in `SIGNING_STORE_FILE` / `SIGNING_PASSWORD`; without them the debug key is used. For GitHub releases add the repository secrets `SIGNING_KEYSTORE_BASE64` and `SIGNING_PASSWORD`. Keep the keystore backed up: without it, updates cannot be installed over the app.

## v0.4

- **Sound studio**: tap the EQ chip to switch the whole sound engine on/off, long-press it to open the studio. Live spectrum of what is playing with a draggable EQ curve, 10 scenes + your own saved scenes, preamp / bass / loudness, virtual surround (auto / headphones / speakers), stereo width, reverb (room / damping / mix) and echo (delay / feedback / mix). Width, reverb and echo run in a built-in DSP processor, so they sound the same on every phone.
- **Player page**: drag down to close (follows the finger), drag the mini player up to open it, swipe the mini player sideways for next / previous. Rubber-band stretch while swiping or scrubbing, themed gesture badge.
- **Speed & Sleep chips**: tap = on/off, hold and slide = pick a value from a wide range, hold and release = menu. Sleep has "End of song".
- **Appearance**: 37 player themes shown as live previews of the real page, 13 seek-bar styles, 5 icon families, choose which player buttons are visible. Popup menus share one themed look.
- **Real haptics** through the system Vibrator with adjustable strength and a test button.
- **Extras**: minimum track length, hidden folders, rescan, .lrc access, covers reset. Library refreshes by itself; the queue and position are restored on launch.

## v0.5

- Tapping the media notification (anywhere except its buttons) opens the app straight on the player.
- Setting to hide the gesture badge and keep only the rubber stretch.
- Navigation bar: choose which tabs show and put it at the bottom, top, left or right.
- Gifts: A-B loop, pitch (key shift), skip silence, sleep-timer fade-out, shake to skip, mono switch, "Mix for you" smart list, your stats, share a song, backup / restore of everything.

## v0.6

- **Audio engine**: ReplayGain-style loudness matching (analysed once per song, cached), crossfade (fade dip around song boundaries, not a true overlap), night-mode compressor, balance and channel swap, soft clipper.
- **See the sound**: live spectrum, spectrogram and oscilloscope in the studio; the seek bar can show the song's real waveform.
- **Car mode**: big landscape UI for a head unit (Never / Auto / Always).
- **Video clip maker**: pick a part of a song, get a vertical 9:16 MP4 (720p/1080p) with cover, title, synced lyrics and live spectrum, built with MediaCodec. Also saves a still frame as PNG.
- **Gesture editor and button order**: assign an action to every gesture; drag player buttons into any order with a live preview.
- **Colors from the cover**: the whole app follows the playing song.
- **Widgets**: small, large and square, six themes.
- **Auto lyrics** (opt-in): LRCLIB lookup, with a Network log showing every request.
- **Gifts**: lecture mode (resume position/speed on long audio), sound profile per headphones/speaker, resume when headphones connect, bookmarks, song info, duplicate finder, listening-hours chart, app shortcuts (Shuffle all / Resume / Car mode), clip maker, network log, night mode.

## v0.7

- **Icon styles**: 5 new families — Contour (outline-only), Heavy, Glass (translucent fill + line), Bubble, Ink (sharp, mitered) — 10 in total.
- **Parametric EQ**: 5 peaking bands (frequency / gain / Q) in the built-in DSP, with presets (Clear vocals, Warm, Bright, Cut mud, Quran / speech).
- **Themes**: Sakeenah, Madinah Dawn, Desert Night, Nile, Soft Sand, Soft Slate, Emerald Line, Red Line; 5 new player themes; seek styles Stairs, Zigzag, Tape.
- **Search** ignores Arabic diacritics and alef/yaa/taa-marbuta variants; new sorts (Most played, Longest); friendlier empty state.

## v0.8 — Online (no account, no API key)

New **Online** tab (can be hidden from Appearance → Navigation bar):
- **SoundCloud** search and streaming (HLS AAC) through NewPipeExtractor.
- **YouTube** search through NewPipeExtractor. Playback depends on YouTube accepting the request (it often blocks datacenter IPs and increasingly asks for tokens), so treat it as best-effort; when a stream is refused the app says so.
- **Radio** from the community radio-browser.info directory (empty search = most popular).
- **Link**: paste a YouTube/SoundCloud page or any direct audio / HLS stream.
- Online tracks can be queued (Play next / Add to queue), show their cover in the player and notification, and every request is listed in the Network log. Audio itself streams straight from its source.
- `OnlineLiveTest` (ignored by default) probes the extractors against the live internet.

## v0.9 — one search for everything, and downloads

- **Online tab** is now a single search box: a song, a sheikh, a surah, or a pasted link (YouTube / SoundCloud / archive.org page / any direct audio or HLS link). Results arrive per source as they finish, with a source filter (All, Quran, SoundCloud, YouTube, Archive, Radio), recent searches, per-source retry.
- **Quran** source: every reciter and surah from mp3quran.net (cached, searched locally, Arabic-aware: "الشيخ العفاسي سورة الكهف", "عبد الباسط"). A reciter opens a list of mushafs / surahs with Play all.
- **Archive**: archive.org audio search; an item opens its tracks.
- **Downloads**: pick the quality (every format/bitrate the source offers), optionally put the file in a playlist (existing or new) — or "Download all" for a whole reciter/album. Saved to Music/SUDOPLAY (shows up in the library), 2 at a time, with a foreground notification, progress list and cancel. SoundCloud HLS is stitched into a normal .m4a.
- Unit tests for the Quran search against a copy of the real directory.

## v0.10 — more sources, source filters, smarter results

- **Sources list**: "Sources n/6" opens a checklist (Quran, YouTube, SoundCloud, Audius, Archive, Radio); tap a chip to switch a source on/off, hold a chip to search only that one. Saved between launches. Radio is off by default (noisy for song searches).
- **Audius** added (open network, full-length tracks, no key).
- **Top matches**: the best hit of every source side by side, duplicates removed; each source keeps its own section with "Only <source>".
- **YouTube fallback**: if YouTube refuses a stream (it often blocks anonymous access), the same song is looked up on SoundCloud / Audius (title+artist+length matching) and played from there, with a note saying so.
- **Search suggestions** (opt-in, off by default — it sends the typed text to Google's suggest service; shown in the Network log).
- **Find online** on any library song, **Download** action for the playing online song (gesture/button action), **favorite sheikhs** on the Online page, Quran radio shortcut.

## v0.11 — Sound studio, live themes, tidier settings

- **Sound studio rebuilt**: one live graph (spectrum behind, true combined EQ curve, 10 draggable band dots) and five tabs — EQ, Sound, Space, Dynamics, Output. Parametric EQ now has 10 bands with Bell / Low shelf / High shelf / High-pass / Low-pass / Notch, 0.1 dB gain steps, Q 0.3–20, ±6/12/18 dB view, auto headroom, 16 presets, and a soft-limiter switch. The DSP uses double-precision biquads. Old 5-band settings migrate automatically. The phone's built-in graphic EQ moved to a collapsed card.
- **Live themes**: 14 animated app themes (Aurora, Rain, Fireflies, Neon/Golden Pulse, Lava, Snow, Code rain, Bokeh, Ripples, Embers, Nebula, Sakeenah Lights, Northern Lights) and 14 matching player themes. Setting: Still / Moving / With music (pulses and glows follow the bass).
- **Settings reorganised** into Look & feel · Listening · Your stuff, with a hint under every option: Appearance, Sound & playback, Gestures & feedback, Car & launch, Library & files, Online & privacy, Backup & about.
- Cross-fade between tabs and settings pages, highlighted nav tab, branded settings header.

## v0.11.1

- **One-tap download**: "Download" in the Online menu, "Download all" and the player's download action now start immediately with the best quality. If the source lists no qualities, the stream the app plays is used; if that fails, the same song is found on SoundCloud / Audius. "Download… (choose quality)" keeps the picker, and its Download button is never disabled any more.

## v0.12 — Downloads tab, playlist import, Discovery, fonts & colors
- **Living Download button** at the top of the player for online songs: pulses while the song is not on the phone, shows a progress ring while it downloads, then turns into "On your phone".
- **Downloads tab** (can be switched off in Settings → Navigation bar): running downloads on top, then everything saved in Music/SUDOPLAY. Play, shuffle, select several, add them to a playlist, delete.
- **Cover + lyrics saved with every download** (Settings → Online → "Save cover & lyrics with downloads"; lyrics come from lrclib.net and send only title + artist). Optional "Download on Wi-Fi only".
- **Import playlists** (Playlists → Import, or paste a playlist link in the Online search box): YouTube / YouTube Music, SoundCloud, Spotify (public playlists/albums, first ~100 songs), Deezer, Audius, pasted "Artist - Title" lines, `.m3u` and Exportify-style `.csv` files.
- **Online songs live inside playlists**: play them without downloading (found by link, or searched by name on your enabled sources), download one or the whole playlist, and every row shows an **ONLINE** or **ON DEVICE** tag. Downloading flips the row by itself; deleting the file flips it back.
- **Discovery** on the Online tab: trending songs by genre, playlists to import with one tap (charts, Arabic, Egypt, lofi, workout…), Audius trending, and an opt-in "For you" built from your most-played artists (sends only artist names to Deezer).
- **Fonts & colors** (Settings → Appearance): 19 fonts built in (Cairo, Tajawal, Almarai, Noto Kufi, Changa, Reem Kufi, El Messiri, Lemonada, Marhey, Amiri, Rubik, Poppins, Space Grotesk, JetBrains Mono + system families), text size, 24 text colors and 24 accent colors + custom `#RRGGBB`, with a low-contrast warning.
- Backups now include online songs of your playlists.

## v0.13 — logo pack, About, developer card
- **20 logos** (Settings → Appearance → App logo & icon). The chosen logo is the launcher icon (one launcher entry per logo, switched at runtime), and shows in Settings and About. Default: the SUDOPLAY mark; "Classic" is the old icon.
- **About** page: what the app does, privacy, under the hood, source link; and at the bottom **About the developer** — a card with photo, the SUDOSOC wordmark, name, and GitHub / portfolio / email links.
- Settings home regrouped (Look & feel, Listening, Your stuff, About); "Online & privacy" is now "Online & downloads"; backup page is just backup & restore.

## v0.13.1 — proper names for pasted links, working YouTube playlists, simpler icons
- A pasted YouTube / SoundCloud link now gets its real title, artist, cover and lyrics when downloaded (no more "YouTube (1)").
- Public YouTube playlists import again (read straight from the playlist page, with a NewPipe fallback). Import result shows as a toast.
- "On your phone" / "ONLINE" text replaced by a small icon: phone = on this phone, cloud = online.
- Downloads tab: finished jobs no longer clutter "In progress"; "Fix name, cover & lyrics…" on any downloaded song.
- Bottom bar labels never wrap.

## v0.13.2 — small polish
- Long-press any song (library or online) to open its menu; "Plays next" / "Added to queue" confirmations.
- Favorites show a small heart in lists; "Unknown artist" instead of "<unknown>".
- Online results already saved on the phone show the phone icon.
- Downloads: retry a failed download (or all failed), search inside Downloads when the list is long.

## v0.14.0 — Home dashboard
- New **Home** tab (first tab; switch it off in Settings → Tabs): greeting, quick buttons, and sections of covers — Continue listening, Made for you, Most played, Favorites, Recently added, Downloaded, Haven't heard yet, Your numbers.
- Tap the pencil to **reorder** sections (arrows) or **hide** them (eye); the choice is remembered.

## v0.14.1 — open before you add, no double downloads
- Playlists in Discover (and pasted playlist links) now **open as a list** — play, shuffle, play any song; nothing is saved until you tap "Add to my playlists". "Download all" is there too.
- A download can't start twice: repeated taps, "Download all" over songs already downloading, or songs already on the phone are skipped with a message. The player chip shows "Finding the best source…" right away.
- Playlists: rename, and a confirmation before deleting.

## v0.15.0 — Arabic, safer, easier
- **Arabic UI** (Settings → Language, or follows the phone) with right-to-left layout; the player screen stays left-to-right. Text not translated yet stays English.
- **Welcome pages** on first launch (language, what the app does, permission note) and a **What's new** box after updates.
- **Search inside Settings**, a "Your name" field for the Home greeting, **Report a problem** (shares the last crash log + phone model).
- **Crash log** kept on the phone; **friendlier errors** for YouTube / network problems; an **Offline** bar; the app reopens on the last tab; Songs sort is remembered.
- **Backup**: restore asks first and keeps a safety copy; shows the last backup date.
- Downloads: Cancel all, storage used. Home: Resume button, long-press a cover for a menu. Favorites toast, Rescan button when the library is empty, confirm before clearing history, loading spinner on the mini player, accessibility labels.
- NewPipeExtractor 0.26.0 → 0.26.5.
- Code: Settings and Now Playing screens split into smaller files.

## v0.16.0 — downloads that behave
- **No more duplicates:** a song already on the phone (same file, or same title + artist + length in the library) is not downloaded again. Choosing a playlist adds the existing song to it instead. Adding an online song to a playlist uses the phone's copy when there is one, and says "Already in …" if it was there.
- **Plays from the phone first:** opening a song from Discover / search / a playlist plays your local copy when you have one.
- **Switching mobile data ⇄ Wi-Fi no longer kills a download:** it resumes from the byte it reached (or restarts with a fresh link if the old one expired), and waits — "Waiting for Wi-Fi / network" — instead of failing. Streams retry up to 8 times.
- **Unfinished downloads survive closing the app** and restart on the next launch.
- A song that can't play is skipped to the next one, with a message.
