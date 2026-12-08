# YT Player Android v17.2

Ad-free YouTube Music Premium & Video Player for Android with smooth playback, background audio, floating popup, and a native 4-tab layout.

## What's Fixed in v17.2
- **Fixed video playback pausing / not playing:** Removed the Activity-level `AudioManager` focus request that conflicted with Chromium WebView's native audio focus and caused self-pausing. Added reliable `loadeddata`/`canplay` autoplay and instant post-ad resume.
- **Fixed double playing bar & duplicate YouTube controls:** Hid all `m.youtube.com` mobile controls (`#player-control-container`, `ytm-custom-control`, `.player-controls-overlay`, `.progress-bar-line`, `.ytm-autonav-bar`, etc.) and added a transparent native touch layer (`normalVideoTouchOverlay`) where single-tap toggles play/pause and double-tap left/right seeks `-10s`/`+10s`.
- **Default YT Music Premium Home Page:** Redesigned Home with an ambient dark crimson header gradient, YT Music mood/language pills (`All`, `Relax`, `Energize`, `Workout`, `Bengali`, `Hindi`, `English`, `Podcasts`, `Drama`, `Movies`), **Listen again** square shelf, **Quick picks** 4-row swipeable song grid, **Trending songs** & **Mixed for you** square shelves, plus **Recommended music videos** and **Bangla Natok & Dramas** wide shelves.
- **4-Tab Navigation:** `Home` (YT Music Premium) | `Explore` (Native vertical video feed) | `Search` (Fast native search + optional Web toggle) | `Library` (History | Saved | Continue).
- **Cleaner Up Next:** Filters out long jukebox/compilation mixes when playing single music tracks.
