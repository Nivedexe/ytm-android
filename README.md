<div align="center">
  <img src="app/src/main/res/mipmap-xxxhdpi/ic_launcher.png" alt="YTM Mobile app icon" width="96">
  <h1>YTM Mobile</h1>
  <p><strong>YouTube Music in a fast, native Android app — with Liquid Glass UI and Android Auto.</strong></p>
  <p>Built in Kotlin with Jetpack Compose and Media3 / ExoPlayer. No WebView wrapper player, a 14.4 MiB APK, offline downloads, and native car integration.</p>

  <p>
    <a href="https://github.com/Nivedexe/ytm-android/releases/latest"><img src="https://img.shields.io/github/v/release/Nivedexe/ytm-android?style=flat-square&color=ff4e45" alt="Latest release"></a>
    <a href="https://github.com/Nivedexe/ytm-android/releases"><img src="https://img.shields.io/github/downloads/Nivedexe/ytm-android/total?style=flat-square&color=ff4e45" alt="Downloads"></a>
    <img src="https://img.shields.io/badge/platform-Android%208.0%2B%20%7C%20Android%20Auto-333?style=flat-square" alt="Platforms: Android 8.0+ | Android Auto">
    <img src="https://img.shields.io/badge/APK%20size-14.4%20MiB-333?style=flat-square" alt="APK size: 14.4 MiB">
    <a href="LICENSE"><img src="https://img.shields.io/github/license/Nivedexe/ytm-android?style=flat-square&color=333" alt="License: GPL-3.0"></a>
  </p>

  <p>
    <a href="https://github.com/Nivedexe/ytm-android/releases/latest">Download APK</a> ·
    <a href="#features">Features</a> ·
    <a href="#android-auto">Android Auto</a> ·
    <a href="#why-ytm-mobile">Comparison</a> ·
    <a href="#installation">Installation</a> ·
    <a href="#building-from-source">Build from source</a> ·
    <a href="https://github.com/Nivedexe/ytm-android/issues">Issues</a>
  </p>
</div>

<p align="center">
  <img src="docs/screenshots/hero.jpg" alt="YTM Mobile showing Now Playing, Home feed with Liquid Glass dock, word-synced karaoke lyrics, and Up Next queue with radio mood chips" width="100%">
</p>

## Why YTM Mobile

Many mobile clients wrap the YouTube Music website inside a browser shell. **YTM Mobile** renders its UI natively in **Jetpack Compose** and streams audio directly through **Media3 / ExoPlayer** and `InnerTubeClient`, keeping the APK compact and enabling native background playback, offline audio storage, DSP effects, and full **Android Auto** head-unit browsing.

| Capability | YTM Mobile (`v6.0`) | YouTube Music (Mobile Browser) | WebView Wrapper Apps |
| --- | --- | --- | --- |
| Release APK size | **14.4 MiB** | Browser runtime | Varies (bundled web assets) |
| Rendering UI | Native Jetpack Compose | DOM / Browser | Browser / WebView |
| Audio engine | Native Media3 / ExoPlayer | Browser `<audio>` | Browser `<audio>` |
| Android Auto browse & voice search | **Yes (`MediaLibraryService`)** | No | No / Limited |
| Background & lock-screen controls | Yes (`MediaSession`) | Often interrupted without workarounds | Varies |
| Offline downloads (`.m4a` / `.opus`) | Yes (with `.lrc`/`.txt` lyrics) | No | No |
| Hardware 5-band EQ & Bass Boost | Yes | No | No |
| Paste Spotify / Apple / Shazam / TikTok links | Yes | No | No |
| Spotify playlist importer | URL + OAuth PKCE + CSV | No | No |
| License | **GPL-3.0** | Proprietary | Varies |

## Table of contents

- [Why YTM Mobile](#why-ytm-mobile)
- [Features](#features)
- [Android Auto](#android-auto)
- [Screenshots](#screenshots)
- [Installation](#installation)
- [Usage](#usage)
- [Building from source](#building-from-source)
- [Notes & Privacy](#notes--privacy)
- [Contributing](#contributing)
- [License](#license)
- [Acknowledgements](#acknowledgements)
- [Star History](#star-history)

## Features

**Listening & Discovery**
- **Personalized Home Feed:** Browse Speed Dial (lockup grid and carousel formats), Listen Again, Quick Picks, Mixes, and mood/genre filter chips with continuation pagination and customizable hidden shelves.
- **Explore & Live Search:** Browse New Releases, Charts, Moods & Genres, and Podcasts, with debounced live search suggestions across Songs, Videos, Albums, Playlists, and Artists.
- **Full Library & Large Playlists:** Signed-in access to Liked Songs, Saved Playlists, Albums, Subscribed Artists, and Listening History, with automatic continuation loading past 100 tracks (including vote-sorted playlists).
- **Queue, Radio & Community:** Drag-and-drop queue reordering, persistent radio mood chips (`Familiar`, `Popular`, `Discover`, `Deep cuts`, `Party`, `Chill`), song Like/Dislike, and track Comments.

**Playback & Audio Engine**
- **High-Quality Streaming & Live HLS:** Selects highest-bitrate Opus / AAC streams or adaptive HLS (`DefaultTrackSelector` enforcing top audio bitrate for `High` quality), plus dedicated **Live HLS** radio support (live-edge resume and paused segment cutoff so background bandwidth drops to zero while paused).
- **Fast Transitions & Car Reliability:** Prefetches the next queue track's stream URL in the background (`StreamPrefetchCache`) with tuned `DefaultLoadControl` buffering, cross-track position guards so switching songs over Bluetooth/car audio always starts cleanly at `0:00`, and multi-stage HLS / fresh-link mid-song cutoff recovery.
- **Audio DSP & Playback Controls:** 5-band Android `Equalizer` with 9 presets (`Flat`, `Bass Boost`, `Pop`, `Rock`, `Jazz`, `Classical`, `Vocal`, `Electronic`, `Custom`), Bass Boost, Loudness Enhancer volume normalization, playback speed (`0.5x–2.0x`), Skip Silence, Crossfade (`Linear`, `Smooth`, `Bass swap`), Sleep Timer, Smart Double-Tap Previous/Rewind, and optional SponsorBlock (off by default for music).
- **Content Filtering:** Optional `Hide Explicit` filter across feeds, search, and queues, plus YouTube Restricted Mode toggle.

**Lyrics & Liquid Glass UI**
- **Synced Karaoke Lyrics:** Word-level and line-level synced lyrics with smooth blur/fade transitions, interactive tap-to-seek lines, per-track timing offset (`±3000 ms`), font size control, and optional English translation / romanization.
- **Liquid Glass Themes:** Built-in themes including `Ocean Glass` (default), `ytm-rs`, `Apple Music`, `Spicy`, `Material 3`, `Classic OLED`, `Emerald`, and `Light Frosted`, plus **Clear** (light blur + RGB chromatic edge dispersion) and **Regular** frosted glass styles rendered with Compose + Haze (`androidx.compose` / AGSL where supported), animated artwork backdrop, audio visualizer, and adaptive `NavigationRail` layout on tablets and foldables.

**External Links & Playlist Transfer**
- **Paste Links to Play:** Paste any **Spotify** track/album, **Apple Music** song/album, **Shazam**, **TikTok** video/sound/short link, or **YouTube / YTM** link into Search to resolve and jump straight into playback or open the album/playlist.
- **Spotify & CSV Playlist Importer:** Paste a public **Spotify playlist URL** (no login required), connect via official **Spotify OAuth 2.0 PKCE**, or import a **CSV** file. Includes local YouTube Music track matching, confidence review, manual replacement search, duplicate controls, and batched YouTube Music playlist creation with resume/retry — see [SPOTIFY_IMPORT_SETUP.md](SPOTIFY_IMPORT_SETUP.md).

**Offline Downloads**
- Save individual tracks or entire albums/playlists in `.m4a` (AAC) or `.opus` (`.webm`), optionally embed/export timed `.lrc` or plain `.txt` lyrics, organize into per-playlist folders, auto-download Liked Songs, and export to Android's public `Music/YTM Mobile` folder via `MediaStore`.

## Android Auto

`PlaybackService` extends Media3's **`MediaLibraryService`** (`MediaLibrarySession` + `automotive_app_desc.xml`) with native browse, voice search, and car head-unit sync:

| Car Browse Root / Feature | What It Does |
| --- | --- |
| **Home** | Grouped YouTube Music shelves (Quick Picks, Speed Dial, Playlists, Albums), falling back to Downloads when offline |
| **Playlists** | Grid view of your saved YouTube Music playlists |
| **Library** | Sub-folders for **Liked Songs**, **Recently Played**, and **Saved Albums** |
| **Downloads** | Offline-ready downloaded tracks playable with zero mobile signal |
| **Google Assistant / Voice Search** | `onSearch` & `onGetSearchResult` searching both local offline downloads and YouTube Music |
| **Steering-Wheel Controls** | `AutoForwardingPlayer` (`ForwardingPlayer`) dispatches Next / Previous hardware keys directly to `PlayerController` or headless car queue |
| **Resumption & Headless Mode** | Starts music from the car screen even if the phone app is closed (`LastPlayedStore`), syncs back when the app opens, and keeps playing if the phone UI is swiped away while Android Auto is connected |

> **Important for Sideloaded APKs:** Android Auto hides sideloaded apps by default. On your phone, open **Android Auto** settings -> scroll down and tap **Version** 10 times to unlock Developer mode -> open the **3-dot menu** -> **Developer settings** -> enable **Unknown sources**.

## Screenshots

1. **Now Playing:** Dynamic album-artwork backdrop, visualizer, Like/Dislike/Lyrics/Comments frosted pills, capsule scrubber, and Liquid Glass bottom tray.
2. **Home Feed:** Personalized Mixes & Listen Again grid with the single-row floating Liquid Glass navigation dock + mini player.
3. **Karaoke Lyrics:** Word-by-word animated sweep synced lyrics with inline timing offset (`-0.2s` / `+0.0s` / `+0.2s`) and `S / M / L` font size selector.
4. **Up Next & Queue:** Drag-to-reorder queue tracks and persistent radio mood chips (`All`, `Familiar`, `Popular`, `Discover`, `Deep cuts`).

<sub>*Android Auto car screen & Settings showcase captures coming soon in `docs/screenshots/`.*</sub>

## Installation

Download the latest release APK from [GitHub Releases](https://github.com/Nivedexe/ytm-android/releases/latest).

<details open>
<summary><b>Android APK (`v6.0`)</b></summary>

1. Download `YTM-Mobile-6.0.apk` from [Releases](https://github.com/Nivedexe/ytm-android/releases/tag/v6.0).
2. Verify SHA-256 (optional): `46F7F77737605A764C7F525E3E20E4A50F2D1F450EC50AAB48D77D898CFEEF2D`.
3. Open the APK on Android 8.0+ (`minSdk 26`) and allow installation from your browser/file manager if prompted.
4. *(For Android Auto)* Enable **Unknown sources** inside Android Auto **Developer settings**.

</details>

## Usage

| To… | Do this |
| --- | --- |
| **Sign in to YouTube Music** | Tap the top-right account avatar -> **Sign in** (or paste browser `SAPISID` cookies for fallback sign-in). |
| **Play Spotify / Apple / Shazam / TikTok links** | Open **Search** and paste the track, album, or short link directly into the search bar. |
| **Import a Spotify playlist** | Paste a Spotify playlist URL into **Search** or **Library › Import playlists**, or use OAuth PKCE / CSV import. |
| **Customize Liquid Glass & themes** | **Account › Settings › Appearance** to pick from 8 themes, switch `Clear` / `Regular` glass, or toggle dynamic artwork colors. |
| **Shape audio & EQ** | **Now Playing › 3-dot menu › Equalizer & Sound** or **Settings › Audio & Playback**. |
| **Adjust synced lyrics** | Tap **Lyrics** in Now Playing and use the timing offset (`±ms`) or font size controls, or visit **Settings › Lyrics**. |

## Building from source

Requires **JDK 17** and **Android SDK (API 35)**.

```bash
git clone https://github.com/Nivedexe/ytm-android.git
cd ytm-android
```

1. Ensure `ANDROID_HOME` (or `sdk.dir` in `local.properties`) points to your Android SDK.
2. *(Optional)* Add `SPOTIFY_CLIENT_ID=<your-spotify-client-id>` to `local.properties` if building with Spotify OAuth PKCE enabled (not required for Spotify URL or CSV import; see [SPOTIFY_IMPORT_SETUP.md](SPOTIFY_IMPORT_SETUP.md)).
3. Run the JVM unit test suite (`68` tests across `19` suites) and build the release APK:

```bash
./gradlew testDebugUnitTest assembleRelease
```

On Windows PowerShell:

```powershell
.\gradlew.bat testDebugUnitTest assembleRelease --console=plain
```

Output APK is written to `app/build/outputs/apk/release/app-release.apk`.

## Notes & Privacy

- All browsing, playback, and library calls talk directly to YouTube Music (`music.youtube.com` / `www.youtube.com` InnerTube APIs) from your device.
- Google cookies and Spotify OAuth tokens (when used) are stored locally in Android private preferences / Keystore-backed storage and are never sent to third-party servers.
- This is an unofficial open-source YouTube Music client; upstream API changes on YouTube Music or third-party link/lyrics services can affect availability.

## Contributing

Bug reports, feature suggestions, and pull requests are welcome! Open an [Issue](https://github.com/Nivedexe/ytm-android/issues) or submit a PR against `main`.

## License

YTM Mobile is licensed under the **GNU General Public License v3.0 (GPL-3.0)** — see [LICENSE](LICENSE). Everyone is free to use, study, modify, and redistribute this software under GPL-3.0.

## Acknowledgements

- [grapedjuice/ytm-rs (Aeri)](https://github.com/grapedjuice/aeri) for InnerTube API research, playback resilience patterns, external link handling, and README layout inspiration.
- [kagantemizkan/expo-android-glass-view](https://github.com/kagantemizkan/expo-android-glass-view) for Liquid Glass refraction/chromatic aberration inspiration.
- AndroidX **Media3** (`ExoPlayer`, `MediaLibraryService`, HLS), **Jetpack Compose**, **Haze** (`chrisbanes/haze`), **Coil 3**, and **OkHttp**.

## Star History

<a href="https://www.star-history.com/?repos=Nivedexe%2Fytm-android&type=date&legend=bottom-right">
 <picture>
   <source media="(prefers-color-scheme: dark)" srcset="https://api.star-history.com/chart?repos=Nivedexe/ytm-android&type=date&theme=dark&legend=bottom-right" />
   <source media="(prefers-color-scheme: light)" srcset="https://api.star-history.com/chart?repos=Nivedexe/ytm-android&type=date&legend=bottom-right" />
   <img alt="Star History Chart" src="https://api.star-history.com/chart?repos=Nivedexe/ytm-android&type=date&legend=bottom-right" />
 </picture>
</a>

## Contributors

<a href="https://github.com/Nivedexe/ytm-android/graphs/contributors">
  <img src="https://contrib.rocks/image?repo=Nivedexe/ytm-android&columns=20&max=60" alt="Contributors" />
</a>
