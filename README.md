# YT Player Android v18.1

Ad-free YouTube Music Premium & Video Player for Android with zero-stutter fullscreen, smooth popup minimization, background audio, and automatic WebView decoder recovery.

## What's Fixed in v18.1
- **Zero-Resize GPU Fullscreen (Fixes Fullscreen → Normal Stutter/Stop):** Locked `MainActivity` to portrait in `AndroidManifest.xml` and replaced `requestedOrientation` + `LayoutParams` resizing with a pure 90-degree GPU transform (`rotation = 90f`, `scaleX/scaleY`) on a permanently fixed 16:9 video stage (`fixedStageWidthPx × fixedStageHeightPx`), paired with a crisp 1:1 rotated `fullscreenControlsHost` overlay. Entering and exiting fullscreen now never resizes `WebView` or resets Chromium's hardware `MediaCodec`, completely eliminating slow motion and play-stop-play stalls.
- **Keeps all v18.0 improvements:** WebView decoder recycling every 6 tracks, `onRenderProcessGone()` auto-recovery, 10s track-start watchdog, GPU-scaled floating popup without white box, single native playing bar, mini-player hairline progress bar, and the YT Music Premium Home screen.
