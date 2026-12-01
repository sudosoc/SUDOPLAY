<div align="center">

<img src="docs/logo.webp" width="108" alt="SUDOPLAY logo">

# SUDOPLAY

**An Android music player for what is on your phone and what is online, with a real equalizer, live themes and a built-in audio editor.**

[![Download](https://img.shields.io/badge/Download-latest%20APK-7cf3e0?style=for-the-badge&logo=android&logoColor=white)](https://sudoplay.sudosoc.com/download)
[![Website](https://img.shields.io/badge/Website-sudoplay.sudosoc.com-b07cff?style=for-the-badge)](https://sudoplay.sudosoc.com)

[![Release](https://img.shields.io/github/v/release/sudosoc/SUDOPLAY?label=version)](https://github.com/sudosoc/SUDOPLAY/releases/latest)
[![Build](https://github.com/sudosoc/SUDOPLAY/actions/workflows/build.yml/badge.svg)](https://github.com/sudosoc/SUDOPLAY/actions/workflows/build.yml)
![Android 8+](https://img.shields.io/badge/Android-8.0%2B-3ddc84)
![Languages](https://img.shields.io/badge/UI-English%20%7C%20العربية-informational)

<a href="https://sudoplay.sudosoc.com"><img src="docs/banner.jpg" alt="SUDOPLAY website with the live player demo" width="860"></a>

</div>

> **بالعربي:** SUDOPLAY مشغّل مزيكا لأندرويد: أغانيك وفولدراتك، وبحث أونلاين وتنزيل، وإكولايزر 10 باند، وأكتر من 80 ثيم، ومحرر صوت ونغمات، وباك اب على Google Drive، وواجهة عربي كاملة. [جرّبه من المتصفح ونزّله من هنا](https://sudoplay.sudosoc.com).

## Screenshots

| Home | Player | Library | Sound studio |
|:---:|:---:|:---:|:---:|
| <img src="docs/screenshots/aurora-home.webp" width="200" alt="Home screen"> | <img src="docs/screenshots/aurora-player.webp" width="200" alt="Now playing screen"> | <img src="docs/screenshots/aurora-library.webp" width="200" alt="Song library"> | <img src="docs/screenshots/aurora-eq.webp" width="200" alt="Sound studio"> |

<p align="center"><img src="docs/themes.webp" alt="The player in six different themes" width="920"></p>

## Features

### Your library
- Songs, albums, artists, folders and playlists, with fast scroll and one search for songs, artists, albums, playlists and settings
- Arabic-aware search (diacritics and letter variants are ignored)
- Home screen you can reorder, with pinned playlists, artists, albums and folders
- Playlist sorting and covers, smart lists, multi-select, undo
- Voice notes and recordings kept apart from the music
- Delete, rename and edit title, artist and album

### Sound
- 10-band parametric equalizer with a live spectrum, ready and saved presets
- Bass, preamp, virtual surround, stereo width, reverb, echo and compressor
- Optional separate sound profile per headphones or speaker
- Loudness matching, crossfade, gapless playback, speed and pitch, A-B loop, skip silence

### Look
- More than 80 app themes: live, glass, gradient, artwork blur, solid and more, or colors taken from the cover
- More than 50 player designs, seek-bar styles, icon families, 20 app logos
- Built-in Arabic and Latin fonts, custom colors, widgets
- Assignable gestures, reorderable player buttons, movable navigation bar

### Online, without an account or API key
- One search across Quran recitations, YouTube, SoundCloud, Audius, the Internet Archive and internet radio
- Downloads with a quality picker, cover and lyrics, resuming across network changes, no duplicates
- Playlist import from YouTube, SoundCloud, Spotify, Deezer, Audius, text, `.m3u` and `.csv`; followed playlists add new songs by themselves
- Offline mode, replay cache and a log of every network request

Online sources belong to third parties and can change or refuse requests; YouTube in particular is best-effort. Spotify links show about the first 100 songs.

### Audio editor and tools
- Trim, remove a middle part, join songs, speed, pitch, volume, fades, effects
- Noise removal, silence trimming, normalize, vocal removal (quality varies), extract audio from video
- Set any part of a song as ringtone, notification or alarm
- Short vertical video clips with cover, lyrics and spectrum; duplicate finder; storage manager

### Everyday
- Synced lyrics, sleep timer, car mode, Android Auto
- Small "Open with" player over other apps, and a share target for links and files
- Backup to a private space in your Google Drive, or to a folder or memory card: incremental, with deletions mirrored
- English and Arabic, with right-to-left layout

## Install

1. [Download the latest APK](https://sudoplay.sudosoc.com/download) and open it.
2. If Android asks, allow your browser to install apps.
3. Tap **Install**. Later versions install over it and keep your data.

Signing certificate (SHA-256): `727a9badae896f420dfca4cceceeadbfcc9eea24186c16a2423b448993dfb3f8`

- **Coming from 0.18.0 or older?** The signing key changed: export a backup, uninstall, install the new APK, then restore.
- **Android Auto:** enable *Unknown sources* in Android Auto's developer settings.

## Privacy

No ads, no analytics and no SUDOPLAY account. Drive backup can only see the app's own private space in your Drive. Full text: [privacy policy](https://sudoplay.sudosoc.com/privacy).

## Built with

Kotlin · Jetpack Compose · Media3 · NewPipeExtractor · OkHttp

Build, test and publishing notes are in [docs/BUILDING.md](docs/BUILDING.md); version history is in [CHANGELOG.md](CHANGELOG.md).

## Developer

**SUDOSOC** (Seif Alsayed Ali) · [GitHub](https://github.com/sudosoc) · [ceo@sudosoc.com](mailto:ceo@sudosoc.com)
