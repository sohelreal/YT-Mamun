# YT Player Android v18.0

Professional, ad-free YouTube Music Premium & Video Player for Android with smooth playback, zero-stutter fullscreen/popup transitions, background audio, and automatic WebView decoder health recovery.

## What's Fixed in v18.0
- **Fixed getting stuck after several songs:** Added clean MediaCodec teardown (`__ytTeardown()` + `clearHistory()`) on every track switch, preventive `BackgroundWebView` recycling every 6 tracks to keep Chromium's MediaCodec pool and Polymer heap fresh, `onRenderProcessGone()` crash auto-recovery, and a 10-second track-start watchdog.
- **Fixed white box & playback stop when minimizing:** Removed `setLayerType(LAYER_TYPE_HARDWARE)` and `MaterialCardView` rounded-corner GPU clipping over `WebView`. Minimizing now GPU-scales the video stage (`scaleX/scaleY = 0.50f`) under a crisp 1:1 sibling `popupControlsHost`—so the WebView never resizes, never turns white, and never stops playing.
- **Fixed fullscreen-to-normal start-stop loop:** Eliminated redundant `bringToFront()` view-tree reorders and competing `mp.playVideo()`/`video.play()` calls. Added a post-rotation MediaCodec oscillation guard (`onDecoderOscillation`) that cleanly resets the decoder at the exact timestamp if Chromium stalls after orientation change.
- **Professional UI polish:** Added a hairline progress bar (`miniProgressBar`) on the mini-player and a clean buffering spinner (`videoBufferingSpinner`) inside the video stage, while keeping the YT Music Premium Home page (Quick picks 4-row grid, Listen again, Trending songs, Mixed for you, Recommended music videos, Bangla Natok & Dramas).
