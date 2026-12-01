<div align="center">

<a href="https://sudoplay.sudosoc.com"><img src="docs/hero.webp" alt="SUDOPLAY: the home screen, the player and the equalizer changing themes" width="900"></a>

### Your phone's music and the web's, in a player that looks alive

[![Download](https://img.shields.io/badge/⬇_Download-latest_APK-7cf3e0?style=for-the-badge&logo=android&logoColor=white)](https://sudoplay.sudosoc.com/download)
[![Website](https://img.shields.io/badge/▶_Try_it_in_your_browser-sudoplay.sudosoc.com-b07cff?style=for-the-badge)](https://sudoplay.sudosoc.com)

[![Release](https://img.shields.io/github/v/release/sudosoc/SUDOPLAY?label=version&color=b07cff)](https://github.com/sudosoc/SUDOPLAY/releases/latest)
[![Build](https://github.com/sudosoc/SUDOPLAY/actions/workflows/build.yml/badge.svg)](https://github.com/sudosoc/SUDOPLAY/actions/workflows/build.yml)
![Android 8+](https://img.shields.io/badge/Android-8.0%2B-3ddc84)
![Kotlin](https://img.shields.io/badge/Kotlin-Jetpack_Compose-7f52ff?logo=kotlin&logoColor=white)
![Languages](https://img.shields.io/badge/UI-English_%2B_Arabic-informational)

[Screenshots](#-screenshots) · [Features](#-features) · [Install](#-install) · [Privacy](#-privacy) · [Build](#-build-it-yourself)

</div>

---

<table>
<tr>
<td width="33%" valign="top"><h3>🎛️ Sound you shape</h3>A 10-band parametric equalizer with a live spectrum, reverb, surround, compressor and a profile per headphones.</td>
<td width="33%" valign="top"><h3>🎨 Looks you choose</h3>More than 80 app themes and 50 player designs, many of them moving with the music.</td>
<td width="33%" valign="top"><h3>🌍 Music beyond the phone</h3>Search several online sources at once, download, and bring your playlists. No account, no API key.</td>
</tr>
<tr>
<td valign="top"><h3>✂️ Editor inside</h3>Cut, join, clean noise, change speed and pitch, make ringtones and short video clips.</td>
<td valign="top"><h3>☁️ Backup that stays yours</h3>To a private space in your Google Drive, or to a folder. Only what changed is sent.</td>
<td valign="top"><h3>🔒 Nothing watching</h3>No ads, no analytics, no SUDOPLAY account, and a log of every network request.</td>
</tr>
</table>

## 📱 Screenshots

| Home | Player | Library | Sound studio |
|:---:|:---:|:---:|:---:|
| <img src="docs/screenshots/home.webp" width="200" alt="Home screen"> | <img src="docs/screenshots/player.webp" width="200" alt="Now playing screen"> | <img src="docs/screenshots/library.webp" width="200" alt="Song library"> | <img src="docs/screenshots/eq.webp" width="200" alt="Sound studio"> |

### One player, many moods

<p align="center"><img src="docs/themes.webp" alt="The player in six different themes" width="920"></p>

## ✨ Features

<details open>
<summary><b>📚 Your library</b></summary>

- Songs, albums, artists, folders and playlists, with fast scroll
- One search for songs, artists, albums, playlists and settings, aware of Arabic diacritics and letter variants
- A home screen you can reorder, with pinned playlists, artists, albums and folders
- Playlist sorting and covers, smart lists, multi-select and undo
- Voice notes and recordings kept apart from the music
- Delete, rename, and edit title, artist and album

</details>

<details>
<summary><b>🎛️ Sound</b></summary>

- 10-band parametric equalizer with a live spectrum, ready and saved presets
- Bass, preamp, virtual surround, stereo width, reverb, echo and compressor
- Optional separate sound profile per headphones or speaker
- Loudness matching, crossfade, gapless playback, speed and pitch, A-B loop, skip silence

</details>

<details>
<summary><b>🎨 Look and feel</b></summary>

- Live, glass, gradient, artwork-blur and solid themes, or colors taken from the cover
- Player designs, seek-bar styles, icon families and 20 app logos
- Built-in Arabic and Latin fonts, custom colors and widgets
- Assignable gestures, reorderable player buttons, movable navigation bar

</details>

<details>
<summary><b>🌍 Online</b></summary>

- One search across Quran recitations, YouTube, SoundCloud, Audius, the Internet Archive and internet radio
- Downloads with a quality picker, cover and lyrics, resuming across network changes, without duplicates
- Playlist import from YouTube, SoundCloud, Spotify, Deezer, Audius, text, `.m3u` and `.csv`
- Followed playlists add new songs by themselves
- Offline mode and a replay cache

> Online sources belong to third parties and can change or refuse requests; YouTube in particular is best-effort. Spotify links show about the first 100 songs.

</details>

<details>
<summary><b>✂️ Audio editor and tools</b></summary>

- Trim, remove a middle part, join songs, change speed, pitch and volume, add fades and effects
- Noise removal, silence trimming, normalize, vocal removal (quality varies), audio from a video
- Set any part of a song as ringtone, notification or alarm
- Short vertical video clips with cover, lyrics and spectrum
- Duplicate finder and storage manager

</details>

<details>
<summary><b>🚗 Everyday</b></summary>

- Synced lyrics, sleep timer, car mode, Android Auto
- A small "Open with" player over other apps, and a share target for links and files
- Incremental backup to Google Drive, a folder or a memory card, with deletions mirrored
- English and Arabic, with right-to-left layout

</details>

## 📦 Install

| 1 | 2 | 3 |
|:---:|:---:|:---:|
| [**Download the APK**](https://sudoplay.sudosoc.com/download) and open it | If Android asks, allow your browser to install apps | Tap **Install** |

Later versions install over it and keep your data. SUDOPLAY tells you when a new release is out; Android always asks before installing it.

- **Coming from 0.18.0 or older?** The signing key changed: export a backup, uninstall, install the new APK, then restore.
- **Android Auto:** enable *Unknown sources* in Android Auto's developer settings.

<details>
<summary>Check that your APK is genuine</summary>

Signing certificate (SHA-256):

```
727a9badae896f420dfca4cceceeadbfcc9eea24186c16a2423b448993dfb3f8
```

</details>

## 🔒 Privacy

No ads, no analytics and no SUDOPLAY account. Drive backup can only see the app's own private space in your Drive. Full text: [privacy policy](https://sudoplay.sudosoc.com/privacy).

## 🛠 Build it yourself

Kotlin · Jetpack Compose · Media3 · NewPipeExtractor · OkHttp

Build, test and publishing notes are in [docs/BUILDING.md](docs/BUILDING.md); version history is in [CHANGELOG.md](CHANGELOG.md).

---

<div align="center">

Made by **SUDOSOC** (Seif Alsayed Ali)

[GitHub](https://github.com/sudosoc) · [ceo@sudosoc.com](mailto:ceo@sudosoc.com) · [sudoplay.sudosoc.com](https://sudoplay.sudosoc.com)

</div>
