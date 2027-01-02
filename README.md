<div align="center">

<img src="public/assets/jellybeat-icon.png" alt="JellyBeat App Icon" width="128" height="128" />

# JellyBeat

**A fast, privacy-first YouTube Music & local audio player for Android.**  
Ad-free streaming, offline downloads, one-tap song recognition, synced lyrics, and a tactile frosted glass interface.

[![Download APK](https://img.shields.io/badge/⬇%20Download%20APK-v8.1.0%20Latest%20Release-38D46A?style=for-the-badge&labelColor=13261E)](https://github.com/Sawon76/JellyBeat/releases/latest)

[![Version](https://img.shields.io/badge/Version-8.1.0-38D46A?style=flat-square&labelColor=13261E)](https://github.com/Sawon76/JellyBeat/releases/latest)
[![Android](https://img.shields.io/badge/Android-7.0%2B%20(API%2024%2B)-38D46A?style=flat-square&logo=android&logoColor=38D46A&labelColor=13261E)](#-requirements)
[![Kotlin](https://img.shields.io/badge/Kotlin-Jetpack%20Compose-38D46A?style=flat-square&logo=kotlin&logoColor=38D46A&labelColor=13261E)](#-under-the-hood)
[![Media3](https://img.shields.io/badge/Audio-Media3%20ExoPlayer-38D46A?style=flat-square&labelColor=13261E)](#-music-and-playback)
[![Ad-Free](https://img.shields.io/badge/Experience-Ad--Free%20%26%20Private-38D46A?style=flat-square&labelColor=13261E)](#-performance-and-security)
[![License: MIT](https://img.shields.io/badge/License-MIT-38D46A?style=flat-square&labelColor=13261E)](LICENSE)

[**Download APK**](#-download--install) · [**Features**](#-features) · [**What to Expect**](#-what-to-expect) · [**Under the Hood**](#-under-the-hood) · [**Privacy**](#-privacy--disclaimer)

</div>

---

## 🌟 What to Expect

**JellyBeat** brings online music discovery and your local audio collection together into one calm, responsive Android app — without ads, clutter, or bloated storage usage:

- **Zero interruptions:** Stream music natively without audio or banner ads, seamlessly mixed with your device's local audio files.
- **Effortless discovery:** Hear a track playing in a cafe or on another device? Tap **Listen & Identify** once to recognize it and play it right from your library.
- **Your playlists, anywhere:** Import existing playlists directly from **YouTube** and **Spotify**, or let **Smart Playlists** automatically curate mixes from your favorite artists.
- **Built for real-world listening:** Crossfade and gapless transitions, automatic Bluetooth reconnect resume, offline Smart Downloads with storage caps, synced lyrics, and a unified frosted-glass UI that stays smooth at 60–120fps.

---

## ✨ Features

*Everything included up to **v8.1.0** (latest update: **Encrypted Short Links, Floating 3D Avatar & UI Polish**):*

### 🚀 Highlights in v8.1.0
- **Encrypted Fixed-Size Short Links & Instant QR:** Share any playlist size via a compact AES-GCM encrypted link and crisp Version 4 QR code with automatic offline fallback
- **Interactive 3D Floating Jellyfish Avatar:** Added a persistent animated mascot companion with mood reactions, gaze tracking, and seasonal festive accessories
- **Unified Playlist Sharing Sheet:** Redesigned Share and Import playlist sheets to match the accent-synced forest-green Playlist Detail UI
- **50%+ Smaller APK via R8 Shrinking:** Enabled R8 code & resource shrinking with safe keep rules, cutting the release APK from ~42 MB down to ~20 MB
- **Single-Shadow Album Art & Tactile Pills:** Flattened content cards to crisp 1dp hairlines, reserved a soft ambient shadow for hero album art, and added `0.95x` tactile press feedback on pills
- **Header Pill, Name & Join Key Polish:** Aligned the connected Listen Together header indicator concentrically, disallowed digits in user names, and auto-capitalized Listen Together session keys
- **Sharper Typography Contrast:** Upgraded small titles and labels to SemiBold (600) for cleaner visual hierarchy
- **Redesigned Responsive Web Portal:** Updated `jellybeat-38cf5.web.app` with Calm Forest Liquid Glass styling, browser AES-GCM playlist preview, and the interactive 3D avatar

### 🚀 Highlights in v8.0.1
- **Auto-Advance Reliability Fix:** Fixed an issue where playback could stay stuck at the end of a song instead of automatically advancing to the next queued track
- **End-of-Track Stall Watchdog:** Added automatic recovery when `AudioTrack` drain hangs at EOF on WSA, emulators, or certain device HALs
- **Safe Repeat & Sleep Transitions:** Preserved single-fire end-of-track handling across Repeat One, Smart Sleep, and Listen Together

### 🚀 Highlights in v8.0.0
- **Step Sync:** Matches upcoming songs to your walking or running pace using on-device BPM analysis and optional ±4% pitch-locked speed nudging
- **Arrive on the Last Note:** Plans a no-repeat trip queue with a 24-hour wheel timer so your finale song finishes right as you arrive
- **Skip Memory:** Learns which songs you finish or skip by time of day for shuffle, autoplay, and smart playlists, with a "Why this song?" panel
- **Living Cover:** Tap album art to reveal a unique, beat-reactive glowing jellyfish coloured from the cover art (long-press to save as PNG)
- **Beat-Reactive Visualizers:** Added a 3-line cover-coloured ribbon wave behind the dock across all main tabs and a smooth iridescent glow in Listen & Identify
- **Cleaner Player & Stability Fixes:** Moved Dislike and EQ into the 3-dot track menu, eliminated mid-song volume jumps, and fixed stuck track-end transitions

### 🚀 Highlights in v7.2.1
- **Optional Google Sign-In & Cloud Sync:** Back up and sync playlists, favorites, listening history, stats, and preferences across devices while staying local-first
- **New Discover tab:** Explore Outside Your Usual, Trending Now, Loved by Others, Most Played, New Releases, and Through the Decades
- **Redesigned music & artist cards:** Portrait 4:5 artwork cards with progressive blur, quick favorite & playlist actions, playlist collages, and circular artist cards
- **Artist detail view:** Tap any artist anywhere in the app to browse their tracks and add or remove them from your chosen artists
- **Upgraded 5-band software Equalizer:** Real-time parametric DSP with 25 presets, Extra Bass control, and an aligned frequency response graph
- **Favorites playlist & cleaner feeds:** Moved Favorites into a dedicated Library playlist and filtered long (> 15 min) and Lo-Fi tracks from Home & Discover
- **Large-screen Now Playing polish:** Unified control alignment across Player & Lyrics views with expanded lyrics space

### 🚀 Highlights in v7.2.0
- **Calm forest-green large-screen UI:** Redesigned 3-column laptop & adaptive tablet workspace with live top-bar search, Up Next rail/drawer, and synced lyrics inside the main player
- **Redesigned mobile Now Playing:** Unified accent-synced backdrop across Song, Lyrics, and Queue tabs with framed album art and the rotating scalloped play button
- **Unified Playlist Import:** Merged YouTube/Spotify link import and From Friend (`.jellybeat` file, share code, QR) into one tabbed Import popup
- **Consistent popups & dialogs:** Redesigned Listen Together, Listen & Identify, Playlist Detail, Create Smart Playlist, Track Options, Add to Playlist, Queue, and Sleep popups for both phones and large screens
- **Refined Calm Light mode & Theme Studio:** Simplified Theme Studio to Calm Dark & Calm Light with an eye-friendly warm-stone palette, soft layer shadows, and improved Lyrics, Queue, and dock legibility

### 🚀 Highlights in v7.1.0
- **Accurate language classification & auto-playlists:** Multi-stage language detection (manual override, metadata, lyrics, script) with a **"Wrong language?"** option on every track, strict language filtering (English, Hindi & Bangla Favorites), and new personalized mixes (Daily Mixes, Discover Weekly, On Repeat, Rediscover, Mood, Time-of-Day, Decade & Genre) with offline caching
- **Similar-song autoplay queue:** Playing from Search starts with only the selected track and queues genuinely similar radio songs — filtering out duplicates, covers, remixes, and slowed/lofi versions while keeping manually queued songs first
- **Redesigned Home UI & skeleton loading:** Unified frosted-glass top action capsule, framed Daylist hero card, horizontally scrollable 3-per-group **Made for you** cards, and smooth shimmer skeleton loading
- **Large-screen spatial glass UI:** Adaptive 2-pane / 3-pane frosted-glass layout for **Tablets, Laptops, and Android TV** with a persistent Library sidebar, dual-hero dashboard, Recent Played / Up Next rail, main-player-style floating bottom bar, and D-pad focus support
- **Stability fixes:** Fixed Queue swipe-to-dismiss ghost rows and playback startup stability

### 💞 Listen Together *(New in v7.0)*
- **Real-time two-device playback sync:** Generate a private 8-character session key (valid for `1 hour`, `24 hours`, `7 days`, or `30 days`), share it with your partner, and hear the exact same song at the exact same moment
- **Automatic Partner Playlist Sharing *(New in v7.0.1)*:** Connected partners can automatically view each other's playlists inside the Listen Together sheet — expand to preview songs, tap **Play**, or tap **Save** to copy any playlist straight into your own Library (with a **Share My Playlists** privacy toggle on both devices)
- **Shared controls, latest action wins:** Either person can pick a song, play, pause, seek, or skip — changes sync cleanly across both devices with server-clock drift correction (`> 1.5 s`), conflict-free revision transactions, and single-leader auto-advance
- **Partner presence & privacy:** Shows your partner's name and live online/offline status across the Listen Together sheet, Now Playing screen, and Mini-Player; hides the session key automatically while your partner is connected; either user can leave anytime and the host can revoke the key
- **Pause Partner Sharing:** Toggle sharing on or off from either device to stay connected without syncing playback, then catch right back up when resumed
- **Smart interruption handling:** Incoming phone calls, unplugged headphones, or audio focus loss pause only your device — when the call ends, playback automatically resumes and resyncs to your partner's live track and timestamp
- **Background & screen-off sync:** Runs inside the playback service so syncing continues seamlessly with the screen off or app in the background, and automatically restores active sessions after restarts or reconnects

### 🎧 Music and Playback
- **Native YouTube Music player** with no ads
- **Local music** playback alongside online tracks in one unified library
- **Crossfade and gapless playback** for smooth, uninterrupted transitions
- **Full queue control:** drag to reorder, play next, add, and remove songs effortlessly
- **Smart playback:** automatically pauses for incoming calls and unplugged headphones, and can auto-resume when your Bluetooth device reconnects
- **Hide short songs:** automatically hides and skips clips, ringtones, and voice notes shorter than your chosen threshold (`30 s`, `60 s` default, `90 s`, `2 min`, or custom) across lists, search, queues, and Android Auto
- **Resume where you left off** across app restarts
- **Smooth volume resume:** resuming from pause fades audio back in gradually over `900 ms` with a gentle ease-in curve instead of jumping straight back to full volume
- **Smart Sleep:** accent-washed popup sheet matching Listen & Identify with pill controls, tactile horizontal Liquid Glass slider (`10–100 min`, snapping every `5 min` with major `10 min` ticks and haptic feedback), live `mm:ss` countdown badge, and **Smart Finish** — when the timer hits zero, the current song finishes naturally at full volume and pauses cleanly without fade-out, cuts, or starting the next track, running reliably on elapsed realtime inside the playback service

### 🔍 Discovery
- **Listen & Identify:** tap once to name a song playing around you and jump straight to playback
- **Smart search** for songs, artists, albums, and playlists with instant offline + live suggestions
- **Personalized recommendations** tailored to your listening habits and favorite artists
- **Dislike button:** disliked songs are filtered out and won't be suggested again
- **Smart Playlist:** auto-build dynamic or snapshot playlists from your favorite artists with pin-to-lock track positions

### 📥 Library and Offline
- **Playlist sharing with JellyBeat friends:** share and import playlists with **tap-to-open links** (`jellybeat-38cf5.web.app` via verified Android App Links, payload kept in the `#fragment`), **`.jellybeat` files**, **`JB1:` copy-paste share codes** (with CRC32 checksum & multi-part splitting), and **offline QR codes** — complete with **Import Preview** and smart romanized matching
- **Playlist import** directly from **YouTube** and **Spotify** links
- **Music downloads** for reliable offline listening anywhere
- **Smart downloads:** configurable **Wi-Fi only** mode and **storage size limits** for automatic offline caching
- **Listening history and stats** with `Today`, `7D`, `30D`, and `All Time` views, interactive 24-hour activity bars, top songs, and top artists

### 🔊 Sound and Lyrics
- **Redesigned equalizer** with presets, a live frequency response curve, vertical 5-band graphic EQ faders (double-tap to center), toggle-style Liquid Glass sliders, and bass boost
- **Audio normalization** *(experimental)* powered by EBU R128 loudness analysis for consistent volume across tracks
- **Synced lyrics** fetched from multiple providers with fine-grained timing offset controls
- **Offline romanized lyrics:** shows pronunciation spellings directly beneath every non-Latin word (Bangla, Hindi, Urdu, Punjabi, Tamil, Telugu, Arabic, Russian, Greek, Thai, Korean, Japanese, Chinese & more) with an **`Aa On / Aa Off`** toggle — 100% offline, never alters original lyrics

### 🎨 Design
- **Clean, unified interface** across every screen with Apple-style continuous corners (squircles), accent-synced OKLCH gradients, frosted smoked-glass sheets, a smooth bottom black-to-transparent dock fade, and tactile Liquid Glass toggles & sliders
- **Upgraded Liquid Glass Floating Dock** with luminous frosted-glass translucency, real-time live-backdrop refraction in the overhanging bubble rims, continuous pinched-in dock curvature, convex corner icon refraction with 5-tap spectral chromatic dispersion, pixel-exact partial solid-fill & accent-color transitions for icons inside the bubble, and generous horizontal end-tab travel
- **Redesigned Settings & Appearance** with a top search bar, organized category groups, Theme Studio window previews, glowing accent swatches, and **4 switchable Mascot App Icons *(New in v7.0.2)*** (**Mint**, **Ocean**, **Violet**, **Berry**) that update your app drawer, home screen shortcuts, navigation rail logo, and notifications
- **Animated Mascot Splash & Onboarding *(New in v7.0.2)*:** launches directly into a looping animated mascot matching your selected Settings app icon (no static Android 12+ icon flash), with a smooth GPU-accelerated shrink-and-glide transition into the first-launch name onboarding screen
- **Refined Now Playing utility strip *(New in v7.0.2)*:** uniform single-line action pills (`Playlist`, `Dislike`, `Smart Sleep`, `EQ`) with clean spacing and horizontal scroll fallback so labels never wrap on narrow displays
- **Update indicator badge:** shows a small orange dot on the Settings button whenever a newer version is available
- **Home screen, lock screen, and notification widgets** with expressive album artwork and quick controls

### ⚡ Performance and Security
- **Data saver mode** and adjustable streaming/download audio quality
- **Small cache** footprint with smart maintenance to save device storage
- **Fast, reliable sync** for music streams, metadata, and synced lyrics — with automatic anonymous YouTube Music web session bootstrapping and retry handling so catalog discovery stays rock-solid
- **Quiet background updates** for runtime extractors and in-app release checks
- **Improved security** with strict input sanitization, private listening sessions, and local-first data storage

---

## 📱 Requirements

| Requirement | Minimum | Recommended |
| :--- | :--- | :--- |
| **Android Version** | Android 7.0 Nougat (**API 24**) | Android 13+ (**API 33+**) for hardware AGSL Liquid Glass refraction & 24dp backdrop blur |
| **Architecture** | `arm64-v8a`, `armeabi-v7a`, `x86_64` | `arm64-v8a` |
| **Network** | Optional (100% functional offline for local & downloaded tracks) | Wi-Fi / Mobile Data for streaming, lyrics & Listen-to-Identify |

---

## 🛠 Under the Hood

- **UI & Graphics:** 100% **Jetpack Compose** (Material 3 + custom design tokens), hardware `GraphicsLayer` backdrop blur, custom **AGSL `RuntimeShader`** refractive Liquid Glass dock (with graceful fallback on API < 33), and OKLCH WCAG-contrast-checked dynamic theming.
- **Audio Engine:** **AndroidX Media3 (ExoPlayer)** with custom PCM audio processing, EBU R128 loudness metering, gapless preparation, crossfade controller, and Android Auto `MediaLibraryService` support.
- **Streaming & Extraction:** Resilient multi-client routing with **OkHttp**, **NewPipeExtractor**, and on-demand background **yt-dlp / FFmpeg** runtime components.
- **Local Persistence:** **Room** SQLite database + **Jetpack DataStore** Preferences for playlists, smart-playlist rules, playback state, loudness gain cache, and listening analytics.
- **Lyrics & Recognition:** **LRCLIB** time-synced lyrics integration + native microphone PCM acoustic fingerprinting for **Listen & Identify**.

---

## 📲 Download & Install

No building required — ready-to-install APKs are published directly in [**GitHub Releases**](https://github.com/Sawon76/JellyBeat/releases/latest):

1. Go to the [**Releases**](https://github.com/Sawon76/JellyBeat/releases/latest) section of this repository to download the latest **`JellyBeat v_8.1.0.apk`**.
2. Open the downloaded `.apk` on your Android device and tap **Install** *(allow "Install unknown apps" if prompted by Android)*.
3. Once installed, JellyBeat also supports **in-app update checks** so staying on the latest release is effortless.

---

## 🔒 Privacy & Disclaimer

- **Privacy-First by Design:** Your playlists, listening history, favorites, and stats live locally on your device. Enable **Private Session** anytime in Settings or Search to pause history and recommendation tracking. JellyBeat contains **zero advertising or analytics SDKs**.
- **License:** Distributed under the [**MIT License**](LICENSE).
- **Disclaimer:** JellyBeat is an independent project developed for personal and educational use. It is not affiliated with, endorsed by, or sponsored by YouTube, Google, or Spotify. Please support artists and respect the Terms of Service and copyright laws applicable in your region.

---

<div align="center">
  <sub>Made with ❤️ for music lovers · <b>JellyBeat v8.1.0</b></sub>
</div>
