<p align="center">
  <img src="8th.jpeg" width="160" alt="8th logo">
</p>

<h1 align="center">8th</h1>

<p align="center">
  Local music player for Android, written 100% in Kotlin.<br>
  No streaming, no accounts: your music, just as it is on your phone.
</p>

<p align="center">
  <a href="https://github.com/xlydevs/8th/releases/latest/download/8th.apk">
    <img src="https://img.shields.io/badge/Download-APK-red?style=for-the-badge&logo=android&logoColor=white" alt="Download APK">
  </a>
</p>

<p align="center"><sub>When you install it, Android will ask for permission to "install unknown apps" (from your browser or file manager). That is normal: the APK is signed by its author and distributed outside Google Play.</sub></p>

<p align="center">
  <a href="https://github.com/xlydevs/8th/actions/workflows/ci.yml"><img src="https://github.com/xlydevs/8th/actions/workflows/ci.yml/badge.svg" alt="CI"></a>
  <img src="https://img.shields.io/badge/Android-API%2024%2B-green" alt="Android API 24+">
  <img src="https://img.shields.io/badge/Kotlin-100%25-7F52FF" alt="Kotlin">
  <img src="https://img.shields.io/badge/License-MIT-yellow" alt="MIT">
</p>

<p align="center"><sub>Spanish version: <a href="README.es.md">README.es.md</a></sub></p>

---

## Features

**Library**
- Album view with covers taken from the metadata, cached on disk.
- Artists, including features (`feat.`, `&`, etc.).
- Adaptive grid: 5 columns on a phone and up to 16 on a tablet or in landscape. The order is saved.
- Music folder (SAF) or loose files, remembered between sessions.

**Search**
- Songs, artists and albums on one screen, case and accent insensitive.
- Artists appear first, with their count: `X albums + N songs` (N are the songs outside those albums).
- Search inside the lyrics you have already downloaded: type a phrase and find the song.

**Artist**
- Page with all their albums and an "Outside albums" row for loose songs.
- Play or shuffle everything by the artist.

**Playback and queue**
- Background playback with a media notification (Media3 + `MediaSessionService`).
- Editable queue: add next or last, remove, reorder and shuffle without stopping playback.
- Custom playlists.

**Lyrics**
- Synced, with the current line highlighted and automatic scrolling.
- Fine sync adjustment (±60 s), `.lrc` import and manual editing.
- Local cache in `8th_lrc/`: once downloaded, they work offline.

**Look**
- Dark theme with dynamic colour taken from the cover of the song that is playing.

**Android Auto**
- Library, albums with covers, all songs, queue and "shuffle all" (`androidx.car.app`).

**YouTube downloader**
- Paste a YouTube or YouTube Music link (song or playlist) and it is saved as MP3 in your music folder, with tags and cover. Uses [yt-dlp](https://github.com/yt-dlp/yt-dlp) and ffmpeg on the phone.
- Downloads keep going in the background, with a progress notification. They can also be started from the computer.
- Download only what you have the right to keep.

**Remote from a computer** (in development)
- The phone serves a web player over WiFi, with PIN pairing. From a computer you can browse the library and lyrics and control playback.

## Install

1. Tap **Download APK** above, or [download `8th.apk`](https://github.com/xlydevs/8th/releases/latest/download/8th.apk) directly. No account, no Play Store.
2. Android asks permission to install apps from your browser or file manager ("Install unknown apps"). Allow it for that app only, then open the downloaded file.
3. Install and open 8th. Pick your music folder (or loose files) and allow notifications so playback keeps going in the background.

Needs Android 7.0 or newer and an arm64 phone. When a new version is out, the app tells you on launch and can download and install it.

### Or paste this to your AI agent

```text
Install 8th on my Android phone, from https://github.com/xlydevs/8th/releases/latest/download/8th.apk.
- If the phone is connected over USB and adb works: download the APK and run `adb install -r 8th.apk`.
- Otherwise: open that link on the phone, allow "install unknown apps" for the browser, install it and tell me to open it.
It needs Android 7.0+ on an arm64 phone. Do not install anything else or change other settings.
```

## Usage

- **Library**: covers from the tags, albums, artists and a grid whose order you can change and keep.
- **Search**: songs, artists and albums at once, with accents ignored; it also searches inside downloaded lyrics.
- **Player**: background playback with the media notification, editable queue, shuffle, playlists and synced lyrics you can shift by up to ±60 s or import from `.lrc`.
- **Android Auto**: library, albums, all songs, queue and shuffle on the car screen.
- **YouTube**: paste a song or playlist link and it is saved as MP3 with tags and cover, in the background.
- **Remote**: the phone serves a web player on your WiFi with PIN pairing (in development).

## Privacy

- Your music does not leave the device. There are no accounts and no analytics of our own.
- To search lyrics, the app sends artist and title to [lrclib.net](https://lrclib.net), `music.163.com` and [lyrics.ovh](https://lyrics.ovh). You can work without them: lyrics you have saved stay available.
- The downloader only talks to YouTube, and only for the links you paste.
- On launch, the app asks GitHub for the latest release to tell you when there is a new version. Nothing about you or your library is sent.

## Stack

`Kotlin` · `Jetpack Compose` · `Media3 (ExoPlayer + MediaSession)` · `androidx.car.app` · `Coroutines` · `OkHttp` · `yt-dlp (youtubedl-android)`

## Structure

```
app/src/main/kotlin/com/xly/u_8th/
├── data/        # Library (MediaStore/SAF), artists, preferences,
│                # cover cache, lyrics (.lrc) and their search
├── domain/      # Models (Song, Playlist, LoopMode)
├── playback/    # Media3 service, queue, player connection,
│                # state shared with Android Auto
├── auto/        # Android Auto: CarAppService and template screens
├── download/    # YouTube → MP3 queue (yt-dlp, ffmpeg, aria2c)
├── ui/          # Compose: theme, components, screens and ViewModel
└── util/        # Search normalisation, formatting, stable hash
```

## Requirements

- Android 7.0 (API 24) or higher.
- An arm64 phone (the release APK is arm64 only; debug builds also target the x86_64 emulator).
- JDK 17 and the Android SDK.

## Build

```sh
./gradlew :app:installDebug       # build and install on the device
./gradlew :app:testDebugUnitTest  # unit tests
./gradlew :app:lintDebug          # lint
```

### Testing Android Auto (Desktop Head Unit)

1. On the phone, turn on Android Auto developer mode (tap "Version" 10 times).
2. In Android Auto: ⋮ › Developer settings › turn on "Unknown sources".
3. ⋮ › "Start head unit server".
4. On your computer:

```sh
adb forward tcp:5277 tcp:5277
"$ANDROID_HOME/extras/google/auto/desktop-head-unit"
```

## License

MIT. See [LICENSE](LICENSE).
