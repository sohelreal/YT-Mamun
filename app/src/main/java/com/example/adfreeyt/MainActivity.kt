package com.example.adfreeyt

import android.Manifest
import android.annotation.SuppressLint
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.LruCache
import android.view.GestureDetector
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.Executors
import java.util.regex.Pattern

class MainActivity : AppCompatActivity() {

    private enum class MainTab(val index: Int, val label: String) {
        HOME(0, "YT Music"),
        EXPLORE(1, "Explore"),
        SEARCH(2, "Search"),
        LIBRARY(3, "Library")
    }

    private enum class LibraryTab { HISTORY, SAVED, CONTINUE }
    private enum class PlayerTab { UP_NEXT, RELATED, LYRICS }

    // Top bar & tab containers
    private lateinit var headerTitleText: TextView
    private lateinit var btnRefreshHome: ImageView
    private lateinit var btnOpenSearch: ImageView
    private lateinit var btnCloseApp: ImageView
    private lateinit var loadingBar: ProgressBar

    // Tab 0: YT Music Premium Home
    private lateinit var homeTabView: View
    private lateinit var homeSectionsRecycler: RecyclerView
    private lateinit var homeLoadingState: View
    private lateinit var homeErrorState: View
    private lateinit var btnHomeRetry: TextView

    // Tab 1: Explore (Native Vertical Feed)
    private lateinit var exploreTabView: View
    private lateinit var exploreFeedRecycler: RecyclerView
    private lateinit var exploreLoadingState: View
    private lateinit var exploreErrorState: View
    private lateinit var btnExploreRetry: TextView

    // Tab 2: Search
    private lateinit var searchTabView: View
    private lateinit var searchInput: EditText
    private lateinit var btnClearSearchInput: ImageView
    private lateinit var btnSearchModeToggle: TextView
    private lateinit var recentSearchSection: View
    private lateinit var recentSearchChipsContainer: LinearLayout
    private lateinit var btnClearRecentSearches: TextView
    private lateinit var searchResultsRecycler: RecyclerView
    private lateinit var browseWebView: WebView
    private lateinit var searchLoadingState: View
    private lateinit var searchEmptyState: TextView

    // Tab 3: Library
    private lateinit var libraryTabView: View
    private lateinit var tabLibHistory: TextView
    private lateinit var tabLibSaved: TextView
    private lateinit var tabLibContinue: TextView
    private lateinit var btnClearHistory: TextView
    private lateinit var libraryEmptyText: TextView
    private lateinit var libraryRecycler: RecyclerView

    // Mini Player UI
    private lateinit var miniProgressBar: ProgressBar
    private lateinit var miniPlayerBar: View
    private lateinit var miniThumb: ImageView
    private lateinit var miniTitle: TextView
    private lateinit var miniArtist: TextView
    private lateinit var miniPlayPause: ImageView
    private lateinit var btnMiniClose: ImageView

    // Bottom Navigation
    private lateinit var navHome: View
    private lateinit var navExplore: View
    private lateinit var navSearch: View
    private lateinit var navLibrary: View
    private lateinit var iconHome: ImageView
    private lateinit var iconExplore: ImageView
    private lateinit var iconSearch: ImageView
    private lateinit var iconLibrary: ImageView
    private lateinit var labelHome: TextView
    private lateinit var labelExplore: TextView
    private lateinit var labelSearch: TextView
    private lateinit var labelLibrary: TextView

    // Hardware-Safe Video Stage Host + Sibling 1:1 Popup Controls
    private lateinit var rootFrame: FrameLayout
    private lateinit var floatingVideoPopup: FrameLayout
    private lateinit var popupVideoSlot: FrameLayout
    private lateinit var webViewContainer: FrameLayout
    private lateinit var videoBufferingSpinner: ProgressBar
    private lateinit var normalVideoTouchOverlay: View
    private lateinit var popupControlsHost: FrameLayout
    private lateinit var popupDragOverlay: View
    private lateinit var btnPopupClose: ImageView
    private lateinit var btnPopupPlayPause: ImageView
    private lateinit var btnToggleFullscreen: ImageView
    private lateinit var fullscreenTouchCatcher: View
    private lateinit var fullscreenControlsOverlay: View
    private lateinit var fsTitle: TextView
    private lateinit var btnFsExit: ImageView
    private lateinit var btnFsPrev: ImageView
    private lateinit var btnFsRewind: ImageView
    private lateinit var btnFsPlayPause: ImageView
    private lateinit var btnFsForward: ImageView
    private lateinit var btnFsNext: ImageView
    private lateinit var fsSeekBar: SeekBar
    private lateinit var fsCurrentTime: TextView
    private lateinit var fsTotalTime: TextView

    // Dynamically recyclable BackgroundWebView (prevents MediaCodec exhaustion & OOM hangs)
    private var playerWebView: BackgroundWebView? = null
    private var backgroundPlayEnabled = true
    private var tracksPlayedOnCurrentWebView = 0
    private var hasReceivedStateForCurrentTrack = false
    private var hasRetriedCurrentTrack = false
    private var lastOscillationReloadMs = 0L
    private var lastStageLpWidth = -999
    private var lastStageLpHeight = -999

    // Full-Screen Now Playing UI + Unified Player Header Views
    private lateinit var nowPlayingOverlay: View
    private lateinit var playerTopBar: View
    private lateinit var mediaStageContainer: FrameLayout
    private lateinit var songArtContainer: View
    private lateinit var playerAlbumArt: ImageView
    private lateinit var btnModeSong: TextView
    private lateinit var btnModeVideo: TextView
    private lateinit var btnBgPlayToggle: ImageView
    private lateinit var playerUnifiedRecycler: RecyclerView
    private lateinit var playerHeaderView: View

    private lateinit var playerSeekBar: SeekBar
    private lateinit var txtCurrentTime: TextView
    private lateinit var txtTotalTime: TextView
    private lateinit var txtMixBadge: TextView
    private lateinit var playerTitle: TextView
    private lateinit var playerArtist: TextView
    private lateinit var btnShuffle: ImageView
    private lateinit var btnPrev: ImageView
    private lateinit var btnPlayPauseCircle: View
    private lateinit var iconPlayPauseCircle: ImageView
    private lateinit var btnNext: ImageView
    private lateinit var btnRepeat: ImageView
    private lateinit var btnLike: ImageView
    private lateinit var txtLikeLabel: TextView
    private lateinit var btnDislike: ImageView
    private lateinit var btnSaveTrack: View
    private lateinit var txtSaveLabel: TextView
    private lateinit var btnShareTrack: View
    private lateinit var btnFullscreenPill: View
    private lateinit var playerTabUpNext: TextView
    private lateinit var playerTabRelated: TextView
    private lateinit var playerTabLyrics: TextView
    private lateinit var relatedSubChipsScroll: View
    private lateinit var relChipAll: TextView
    private lateinit var relChipArtist: TextView
    private lateinit var relChipMusic: TextView
    private lateinit var relChipMovies: TextView
    private lateinit var relChipNatoks: TextView
    private lateinit var relChipTrending: TextView
    private lateinit var playerLyricsBox: View
    private lateinit var txtPlayerLyrics: TextView
    private lateinit var btnSearchLyrics: TextView
    private lateinit var playerFeedLoading: View
    private lateinit var playerFeedError: View
    private lateinit var txtPlayerFeedError: TextView
    private lateinit var btnPlayerRetry: TextView

    // Adapters
    private lateinit var homeSectionAdapter: HomeSectionAdapter
    private lateinit var exploreFeedAdapter: VerticalVideoAdapter
    private lateinit var searchResultsAdapter: VerticalVideoAdapter
    private lateinit var libraryAdapter: LibraryTrackAdapter
    private lateinit var playerFeedAdapter: PlayerFeedAdapter

    // Navigation & feed state
    private var activeMainTab = MainTab.HOME
    private var activeHomeChipKey = "ALL"
    private var activeExploreChipKey = "ALL"
    private var activeLibraryTab = LibraryTab.HISTORY
    private var activePlayerTab = PlayerTab.UP_NEXT
    private var activeRelatedFilter = PlayerSectionType.RECOMMENDED_FOR_YOU
    private var isWebSearchMode = false
    private var browseWebInitialized = false
    private var lastSearchQuery = ""
    private var searchRequestGen = 0

    // Playback state
    private var currentTrack: TrackItem? = null
    private var isPlaying = false
    private var isSongMode = false
    private var isVideoFullscreen = false
    private var isInFloatingPopup = false
    private var isPlaybackDismissed = false
    private var isRepeatOn = false
    private var isShuffleOn = false
    private var isLiked = false
    private var isUserSeeking = false
    private var currentPositionSec = 0.0
    private var currentDurationSec = 0.0
    private var savedPopupX = -1f
    private var savedPopupY = -1f
    private var lastEndedVideoId: String? = null
    private var lastSmartMixVideoId: String? = null
    private var currentMixLabel: String = "Up Next"
    private var customView: View? = null
    private var customViewCallback: WebChromeClient.CustomViewCallback? = null
    private var pendingFullscreenWasPlaying = false

    private val uiHandler = Handler(Looper.getMainLooper())
    private var pendingResizeRecoverRunnable: Runnable? = null
    private var pendingSmartMixRunnable: Runnable? = null
    private var pendingTrackLoadRunnable: Runnable? = null
    private var pendingWatchdogRunnable: Runnable? = null

    private val hideFsControlsRunnable = Runnable {
        if (isVideoFullscreen && !isUserSeeking) {
            fullscreenControlsOverlay.visibility = View.GONE
        }
    }

    private val pendingNotifRunnable = Runnable {
        val t = currentTrack ?: return@Runnable
        if (!isPlaying && !isPlaybackDismissed && backgroundPlayEnabled) {
            lastNotifTitle = t.title
            lastNotifArtist = t.artist
            lastNotifPlaying = false
            updatePlaybackNotification(t.title, t.artist, false)
        }
    }

    // Data stores
    private val savedTracks = mutableListOf<TrackItem>()
    private val persistentHistory = mutableListOf<TrackItem>()
    private val continueWatchingList = mutableListOf<TrackItem>()
    private val homeSectionsMap = linkedMapOf<HomeSectionType, HomeCarouselSection>()
    private val exploreVideos = mutableListOf<TrackItem>()
    private val sessionBackStack = mutableListOf<TrackItem>()
    private var sessionIndex = -1
    private val smartUpNextQueue = mutableListOf<TrackItem>()
    private val relatedQueue = mutableListOf<TrackItem>()
    private var lastProgressSaveMs = 0L

    // Executors & Thumbnail Cache
    private val networkExecutor = Executors.newFixedThreadPool(4)
    private val playerExecutor = Executors.newFixedThreadPool(2)
    private val ioExecutor = Executors.newSingleThreadExecutor()
    private val imageExecutor = Executors.newFixedThreadPool(4)
    private val imageCache: LruCache<String, Bitmap> = object : LruCache<String, Bitmap>(
        (Runtime.getRuntime().maxMemory() / 8L).coerceAtMost(36L * 1024L * 1024L).toInt()
    ) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount
    }
    private val pendingThumbs = HashMap<String, CopyOnWriteArrayList<ImageView>>()
    private val thumbDiskDir: java.io.File by lazy {
        java.io.File(cacheDir, "thumbs").also { it.mkdirs() }
    }
    private var thumbWritesSinceTrim = 0

    // Diffing guards for UI & notification updates
    private var lastUiSecond = -1
    private var lastUiDurSecond = -1
    private var lastIconPlaying: Boolean? = null
    private var lastNotifTitle = ""
    private var lastNotifArtist = ""
    private var lastNotifPlaying: Boolean? = null

    private val adUrlPatterns = listOf(
        "doubleclick.net",
        "googlesyndication.com",
        "googleadservices.com",
        "adservice.google",
        "pagead2.googlesyndication",
        "static.doubleclick.net",
        "s0.2mdn.net",
        "/pagead/",
        "/api/stats/ads",
        "/ptracking",
        "youtube.com/get_midroll_",
        "youtube.com/api/stats/qoe?adformat",
        "googleads.g.doubleclick.net"
    )

    private val browseEnhancerScript = """
        (function() {
            if (window.__browseEnhanced) return;
            window.__browseEnhanced = true;
            const style = document.createElement('style');
            style.textContent = `
                ytm-mobile-topbar-renderer,
                ytm-pivot-bar-renderer,
                ytm-promoted-sparkles-web-renderer,
                ytm-promoted-sparkles-text-search-renderer,
                ytm-promoted-video-renderer,
                ad-slot-renderer,
                ytm-statement-banner-renderer,
                ytm-banner-promo-renderer,
                ytmusic-nav-bar,
                ytmusic-pivot-bar-renderer,
                ytmusic-mealbar-promo-renderer {
                    display: none !important;
                }
                body, ytm-app {
                    background-color: #0F0F0F !important;
                    padding-top: 0 !important;
                }
            `;
            (document.head || document.documentElement).appendChild(style);

            document.addEventListener('click', function(e) {
                const link = e.target.closest('a[href]');
                if (!link) return;
                const href = link.getAttribute('href') || '';
                const match = href.match(/(?:watch\?v=|shorts\/|youtu\.be\/)([a-zA-Z0-9_-]{11})/);
                if (match && window.BrowseBridge) {
                    e.preventDefault();
                    e.stopPropagation();
                    const container = link.closest('ytm-video-with-context-renderer, ytm-compact-video-renderer, ytm-media-item, ytmusic-responsive-list-item-renderer, ytm-rich-item-renderer') || link.parentElement;
                    let title = '';
                    let artist = '';
                    if (container) {
                        const titleEl = container.querySelector('h3, h4, .media-item-headline, .title');
                        const subEl = container.querySelector('.ytm-badge-and-byline-item-byline, .secondary-flex-columns, .subhead');
                        if (titleEl) title = titleEl.innerText.trim();
                        if (subEl) artist = subEl.innerText.split('•')[0].trim();
                    }
                    window.BrowseBridge.onVideoClicked(match[1], title, artist);
                }
            }, true);
        })();
    """.trimIndent()

    // Bulletproof, zero-white-box, zero-oscillation player script:
    // - Forces pure #000 background on all root containers and hides ALL mobile YouTube UI, dialogs, and controls
    // - Single-source play/pause (never fights mp.playVideo() against video.play())
    // - Post-rotation oscillation detector asks Android for one clean decoder reset instead of looping start-stop
    // - Exposes __ytTeardown() to release MediaCodec buffers cleanly before switching tracks
    private val playerEnhancerScript = """
        (function() {
            if (window.__playerEnhanced) return;
            window.__playerEnhanced = true;

            try {
                Object.defineProperty(document, 'hidden', { get: () => false, configurable: true });
                Object.defineProperty(document, 'visibilityState', { get: () => 'visible', configurable: true });
                document.addEventListener('visibilitychange', function(e) {
                    e.stopImmediatePropagation();
                }, true);
            } catch (e) {}

            const style = document.createElement('style');
            style.textContent = `
                html, body, ytm-app, #app, .page-container {
                    margin: 0 !important;
                    padding: 0 !important;
                    background: #000 !important;
                    background-color: #000 !important;
                    overflow: hidden !important;
                    height: 100% !important;
                    width: 100% !important;
                }
                ytm-mobile-topbar-renderer,
                ytm-pivot-bar-renderer,
                ytm-watch-metadata,
                ytm-single-column-watch-next-results-renderer,
                ytm-item-section-renderer,
                ytm-engagement-panel-section-list-renderer,
                ytm-comments-entry-point-header-renderer,
                ytm-dialog,
                tp-yt-paper-dialog,
                ytm-mealbar-promo-renderer,
                ytm-consent-bump-v2-renderer,
                ytm-banner-promo-renderer,
                .watch-below-the-player,
                #player-control-container,
                #player-control-overlay,
                ytm-custom-control,
                .player-controls-overlay,
                .player-controls-content,
                .player-controls-top,
                .player-controls-middle,
                .player-controls-bottom,
                .player-controls-background,
                .player-controls-background-container,
                .player-controls-pb,
                .progress-bar-line,
                .ytm-progress-bar,
                .time-display,
                .ytm-autonav-bar,
                .ytm-autonav-toggle-button-container,
                .ytm-paid-content-overlay,
                .ytp-ad-overlay-container,
                .ytp-ad-message-container,
                .ytp-chrome-top,
                .ytp-chrome-bottom,
                .ytp-gradient-top,
                .ytp-gradient-bottom,
                .ytp-cued-thumbnail-overlay,
                .ytp-large-play-button,
                .ytp-pause-overlay,
                .ytp-endscreen-content,
                .ytp-ce-element,
                .ytp-watermark,
                .ytp-title,
                .ytp-bezel,
                .ytp-spinner,
                .ytp-unmute {
                    display: none !important;
                    opacity: 0 !important;
                    visibility: hidden !important;
                    pointer-events: none !important;
                }
                #player-container-id, .player-container, #movie_player, .html5-video-player, .html5-video-container {
                    position: fixed !important;
                    top: 0 !important;
                    left: 0 !important;
                    right: 0 !important;
                    bottom: 0 !important;
                    width: 100vw !important;
                    height: 100vh !important;
                    max-width: 100vw !important;
                    max-height: 100vh !important;
                    background: #000 !important;
                }
                video, .video-stream, .html5-main-video {
                    position: fixed !important;
                    top: 0 !important;
                    left: 0 !important;
                    width: 100vw !important;
                    height: 100vh !important;
                    max-width: 100vw !important;
                    max-height: 100vh !important;
                    object-fit: contain !important;
                    background: #000 !important;
                }
            `;
            (document.head || document.documentElement).appendChild(style);

            let cachedVideo = null;
            function getVideo() {
                if (!cachedVideo || !cachedVideo.isConnected) {
                    cachedVideo = document.querySelector('video');
                }
                return cachedVideo;
            }

            function getPlayer() {
                return document.getElementById('movie_player') || document.querySelector('.html5-video-player');
            }

            function getActiveVideoId() {
                const m = (location.href || '').match(/[?&]v=([a-zA-Z0-9_-]{11})/);
                if (m) return m[1];
                try {
                    const mp = getPlayer();
                    if (mp && typeof mp.getVideoData === 'function') {
                        const vd = mp.getVideoData();
                        if (vd && vd.video_id) return vd.video_id;
                    }
                } catch (e) {}
                return '';
            }

            window.__userPaused = false;
            window.__autoPlayAttempts = 0;
            window.__lastAutoPlayVid = '';
            window.__lastAdSeekTime = 0;
            window.__wasAdShowing = false;
            window.__endedFiredVid = '';
            window.__lastProgressSec = -1;
            window.__stalledTicks = 0;
            window.__resizeGraceUntil = 0;
            window.__oscillationPauses = [];

            window.__ytTeardown = function() {
                try {
                    if (window.__ytAdTimer) clearInterval(window.__ytAdTimer);
                    if (window.__ytSyncTimer) clearInterval(window.__ytSyncTimer);
                    const v = getVideo();
                    if (v) {
                        v.pause();
                        v.removeAttribute('src');
                        v.load();
                    }
                } catch (e) {}
            };

            window.__ytPlay = function() {
                window.__userPaused = false;
                window.__stalledTicks = 0;
                const v = getVideo();
                if (v) {
                    v.muted = false;
                    v.controls = false;
                    v.playsInline = true;
                }
                const mp = getPlayer();
                try {
                    if (mp && typeof mp.unMute === 'function') mp.unMute();
                    if (mp && typeof mp.playVideo === 'function') {
                        mp.playVideo();
                        return;
                    }
                } catch (e) {}
                if (v && v.paused) {
                    v.play().catch(() => {});
                }
            };

            window.__ytPause = function() {
                window.__userPaused = true;
                window.__stalledTicks = 0;
                window.__oscillationPauses = [];
                const mp = getPlayer();
                try {
                    if (mp && typeof mp.pauseVideo === 'function') {
                        mp.pauseVideo();
                        return;
                    }
                } catch (e) {}
                const v = getVideo();
                if (v && !v.paused) v.pause();
            };

            window.__ytTogglePlayPause = function() {
                const v = getVideo();
                if (!v) return;
                if (v.paused) window.__ytPlay(); else window.__ytPause();
            };

            window.__ytSeek = function(sec) {
                window.__stalledTicks = 0;
                window.__oscillationPauses = [];
                const mp = getPlayer();
                try {
                    if (mp && typeof mp.seekTo === 'function') {
                        mp.seekTo(sec, true);
                        return;
                    }
                } catch (e) {}
                const v = getVideo();
                if (v) v.currentTime = sec;
            };

            window.__ytRecoverAfterResize = function(shouldPlay) {
                window.__resizeGraceUntil = Date.now() + 8000;
                window.__oscillationPauses = [];
                const v = getVideo();
                if (!v) return;
                v.style.width = '100vw';
                v.style.height = '100vh';
                v.style.top = '0px';
                v.style.left = '0px';
                if (shouldPlay && !window.__userPaused && !v.ended && v.paused) {
                    window.__ytPlay();
                }
            };

            const SKIP_SELECTOR = '.ytp-ad-skip-button, .ytp-ad-skip-button-modern, .ytp-skip-ad-button, button[aria-label^="Skip"], .ytp-ad-overlay-close-button';
            function neutralizeAds() {
                const skipBtn = document.querySelector(SKIP_SELECTOR);
                if (skipBtn) skipBtn.click();
                const mp = getPlayer();
                const video = getVideo();
                if (!video || !mp) return;
                try {
                    if (typeof mp.setAutonav === 'function') mp.setAutonav(false);
                } catch (e) {}

                const isAd = mp.classList.contains('ad-showing') || mp.classList.contains('ad-interrupting');
                if (isAd) {
                    window.__wasAdShowing = true;
                    if (!video.muted) video.muted = true;
                    const now = Date.now();
                    if (now - window.__lastAdSeekTime > 2000 && isFinite(video.duration) && video.duration > 1 && video.duration < 300 && video.currentTime < video.duration - 0.5) {
                        window.__lastAdSeekTime = now;
                        video.currentTime = video.duration;
                    }
                } else {
                    if (video.muted) video.muted = false;
                    if (window.__wasAdShowing) {
                        window.__wasAdShowing = false;
                        if (!window.__userPaused && video.paused && !video.ended) {
                            window.__ytPlay();
                        }
                    }
                }
            }

            let last = { v: '', t: '', a: '', s: -1, d: -1, p: null };

            function pushStateNow(video) {
                if (!video || !window.PlayerBridge) return;
                const activeVid = getActiveVideoId();
                let title = '';
                let artist = '';
                const mp = getPlayer();
                try {
                    if (mp && typeof mp.getVideoData === 'function') {
                        const vd = mp.getVideoData();
                        if (vd) {
                            title = vd.title || '';
                            artist = vd.author || '';
                        }
                    }
                } catch (e) {}
                if (!title && navigator.mediaSession && navigator.mediaSession.metadata) {
                    title = navigator.mediaSession.metadata.title || '';
                    artist = navigator.mediaSession.metadata.artist || '';
                }
                if (!title) {
                    title = (document.title || '').replace(' - YouTube', '').trim();
                }

                const cur = isFinite(video.currentTime) ? video.currentTime : 0;
                const dur = isFinite(video.duration) ? video.duration : 0;
                const playing = !video.paused && !video.ended;

                if (cur < dur - 2 && window.__endedFiredVid === activeVid) {
                    window.__endedFiredVid = '';
                }

                const sec = Math.floor(cur);
                const dsec = Math.floor(dur);
                if (activeVid !== last.v || title !== last.t || artist !== last.a || sec !== last.s || dsec !== last.d || playing !== last.p) {
                    last = { v: activeVid, t: title, a: artist, s: sec, d: dsec, p: playing };
                    window.PlayerBridge.onStateUpdate(activeVid, title, artist, cur, dur, playing);
                }
                if (video.ended && activeVid && window.__endedFiredVid !== activeVid) {
                    window.__endedFiredVid = activeVid;
                    window.PlayerBridge.onTrackEnded();
                }
            }

            function attachVideoListeners(video) {
                if (!video || video.__ytListenersAttached) return;
                video.__ytListenersAttached = true;
                video.controls = false;
                video.removeAttribute('controls');
                video.playsInline = true;

                const tryAutoStart = () => {
                    if (!window.__userPaused && video.paused && !video.ended && window.__autoPlayAttempts < 4) {
                        window.__autoPlayAttempts++;
                        window.__ytPlay();
                    }
                };
                video.addEventListener('loadeddata', tryAutoStart);
                video.addEventListener('canplay', tryAutoStart);
                video.addEventListener('play', () => {
                    window.__stalledTicks = 0;
                    pushStateNow(video);
                });
                video.addEventListener('playing', () => {
                    window.__stalledTicks = 0;
                    pushStateNow(video);
                });
                video.addEventListener('pause', () => {
                    pushStateNow(video);
                    // Detect post-rotation MediaCodec start-stop-start-stop oscillation ONLY during resize grace window
                    const now = Date.now();
                    if (!window.__userPaused && !video.ended && now < window.__resizeGraceUntil) {
                        window.__oscillationPauses = window.__oscillationPauses.filter(t => now - t < 4500);
                        window.__oscillationPauses.push(now);
                        if (window.__oscillationPauses.length >= 2) {
                            window.__oscillationPauses = [];
                            window.__resizeGraceUntil = 0;
                            if (window.PlayerBridge && window.PlayerBridge.onDecoderOscillation && isFinite(video.currentTime)) {
                                window.PlayerBridge.onDecoderOscillation(video.currentTime);
                            }
                        }
                    }
                });
                video.addEventListener('ended', () => pushStateNow(video));
            }

            function syncTick() {
                const video = getVideo();
                if (!video) return;
                attachVideoListeners(video);

                const activeVid = getActiveVideoId();
                if (activeVid !== window.__lastAutoPlayVid) {
                    window.__lastAutoPlayVid = activeVid;
                    window.__userPaused = false;
                    window.__autoPlayAttempts = 0;
                    window.__stalledTicks = 0;
                    window.__oscillationPauses = [];
                    window.__lastProgressSec = -1;
                }

                if (video.paused && !window.__userPaused && !video.ended && video.readyState >= 2 && window.__autoPlayAttempts < 3) {
                    window.__autoPlayAttempts++;
                    window.__ytPlay();
                }

                // True freeze check after 6s with no progress while unpaused & buffered
                const cur = isFinite(video.currentTime) ? video.currentTime : 0;
                if (!video.paused && !video.ended && video.readyState >= 3) {
                    if (Math.abs(cur - window.__lastProgressSec) < 0.05) {
                        window.__stalledTicks++;
                        if (window.__stalledTicks >= 6) {
                            window.__stalledTicks = 0;
                            if (window.PlayerBridge && window.PlayerBridge.onDecoderOscillation) {
                                window.PlayerBridge.onDecoderOscillation(cur);
                            }
                        }
                    } else {
                        window.__stalledTicks = 0;
                    }
                } else {
                    window.__stalledTicks = 0;
                }
                window.__lastProgressSec = cur;

                pushStateNow(video);
            }

            if (window.__ytAdTimer) clearInterval(window.__ytAdTimer);
            if (window.__ytSyncTimer) clearInterval(window.__ytSyncTimer);
            window.__ytAdTimer = setInterval(neutralizeAds, 1200);
            window.__ytSyncTimer = setInterval(syncTick, 1000);
        })();
    """.trimIndent()

    inner class BrowseBridge {
        @JavascriptInterface
        fun onVideoClicked(videoId: String, title: String, artist: String) {
            runOnUiThread {
                val track = TrackItem(
                    videoId = videoId,
                    title = title.ifBlank { "Loading..." },
                    artist = artist.ifBlank { "YT Player" }
                )
                playTrack(track, addToSession = true, openOverlay = true, rebuildSmartMix = true)
            }
        }
    }

    inner class PlayerBridge {
        @JavascriptInterface
        fun onStateUpdate(
            activeVideoId: String,
            title: String,
            artist: String,
            currentSec: Double,
            durationSec: Double,
            playing: Boolean
        ) {
            runOnUiThread {
                val curTrack = currentTrack
                if (activeVideoId.length == 11 && curTrack != null && activeVideoId != curTrack.videoId) {
                    return@runOnUiThread
                }

                hasReceivedStateForCurrentTrack = true
                pendingWatchdogRunnable?.let { uiHandler.removeCallbacks(it) }
                if (playing || durationSec > 0) {
                    videoBufferingSpinner.visibility = View.GONE
                }

                isPlaying = playing
                currentPositionSec = currentSec
                currentDurationSec = durationSec

                if (title.isNotBlank() && title != "YouTube" && curTrack != null) {
                    val updatedArtist = if (artist.isNotBlank()) artist else curTrack.artist
                    if (curTrack.title != title || curTrack.artist != updatedArtist) {
                        val updated = curTrack.copy(title = title, artist = updatedArtist)
                        currentTrack = updated
                        updateTrackTexts(updated)
                        recordPlayHistory(updated)
                        if (lastSmartMixVideoId != updated.videoId && !title.equals("Loading...", true)) {
                            scheduleSmartPlaylistBuild(updated)
                        }
                    }
                }

                updatePlayPauseIcons(playing)

                val curSecInt = currentSec.toInt()
                val durSecInt = durationSec.toInt()
                if (!isUserSeeking && durationSec > 0 &&
                    (curSecInt != lastUiSecond || durSecInt != lastUiDurSecond)
                ) {
                    lastUiSecond = curSecInt
                    lastUiDurSecond = durSecInt
                    val progress = ((currentSec / durationSec) * 1000.0).toInt().coerceIn(0, 1000)
                    val curFmt = formatTime(curSecInt)
                    val totFmt = formatTime(durSecInt)
                    playerSeekBar.progress = progress
                    miniProgressBar.progress = progress
                    txtCurrentTime.text = curFmt
                    txtTotalTime.text = totFmt
                    fsSeekBar.progress = progress
                    fsCurrentTime.text = curFmt
                    fsTotalTime.text = totFmt
                }

                val nowMs = System.currentTimeMillis()
                if (currentTrack != null && durationSec > 30.0 && currentSec >= 15.0 && nowMs - lastProgressSaveMs > 6000L) {
                    lastProgressSaveMs = nowMs
                    updateContinueWatchingProgress(currentTrack!!, currentSec.toInt(), durationSec.toInt())
                }

                val notifTrack = currentTrack
                if (backgroundPlayEnabled && notifTrack != null && !isPlaybackDismissed &&
                    (notifTrack.title != lastNotifTitle || notifTrack.artist != lastNotifArtist || lastNotifPlaying != playing)
                ) {
                    uiHandler.removeCallbacks(pendingNotifRunnable)
                    if (playing || notifTrack.title != lastNotifTitle) {
                        lastNotifTitle = notifTrack.title
                        lastNotifArtist = notifTrack.artist
                        lastNotifPlaying = playing
                        updatePlaybackNotification(notifTrack.title, notifTrack.artist, playing)
                    } else {
                        uiHandler.postDelayed(pendingNotifRunnable, 2000L)
                    }
                }
            }
        }

        @JavascriptInterface
        fun onDecoderOscillation(positionSec: Double) {
            runOnUiThread {
                val now = System.currentTimeMillis()
                if (now - lastOscillationReloadMs < 12_000L) return@runOnUiThread
                lastOscillationReloadMs = now
                val track = currentTrack ?: return@runOnUiThread
                if (isPlaybackDismissed) return@runOnUiThread
                val sec = positionSec.toInt().coerceAtLeast(0)
                // Clean WebView decoder recycle at exact timestamp — permanently breaks start-stop loops
                recyclePlayerWebView()
                loadVideoUrlCleanly(track.videoId, sec)
            }
        }

        @JavascriptInterface
        fun onTrackEnded() {
            runOnUiThread {
                val vid = currentTrack?.videoId ?: return@runOnUiThread
                if (lastEndedVideoId == vid && !isRepeatOn) return@runOnUiThread
                lastEndedVideoId = vid
                if (!isRepeatOn) {
                    continueWatchingList.removeAll { it.videoId == vid }
                    persistList("continue_watching", continueWatchingList)
                    refreshListenAgainShelfIfHome()
                }
                if (isRepeatOn) {
                    evalPlayerJs("(function(){ const v=document.querySelector('video'); if(v){ v.currentTime=0; v.play(); } })();")
                } else {
                    playNextTrack()
                }
            }
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        bindViews()
        loadPersistedLists()
        requestNotificationPermissionIfNeeded()
        createAndAttachPlayerWebView()
        setupTopBarAndTabs()
        setupHomeChips()
        setupExploreChips()
        setupSearchTab()
        setupLibraryTab()
        setupMiniPlayerAndNowPlaying()
        setupNotificationBridge()
        setupBackNavigation()

        runIo {
            LocalRecommendationEngine.loadLocalCatalog(this)
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                if (!handleSharedIntent(intent)) {
                    switchMainTab(MainTab.HOME)
                    loadHomeCarousels(activeHomeChipKey, forceRefresh = false)
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleSharedIntent(intent)
    }

    override fun onDestroy() {
        uiHandler.removeCallbacks(hideFsControlsRunnable)
        uiHandler.removeCallbacks(pendingNotifRunnable)
        pendingResizeRecoverRunnable?.let { uiHandler.removeCallbacks(it) }
        pendingSmartMixRunnable?.let { uiHandler.removeCallbacks(it) }
        pendingTrackLoadRunnable?.let { uiHandler.removeCallbacks(it) }
        pendingWatchdogRunnable?.let { uiHandler.removeCallbacks(it) }
        destroyPlayerWebView()
        MediaPlaybackService.onControlAction = null
        stopService(Intent(this, MediaPlaybackService::class.java))
        getSystemService(NotificationManager::class.java)?.cancel(MediaPlaybackService.NOTIFICATION_ID)
        networkExecutor.shutdownNow()
        playerExecutor.shutdownNow()
        imageExecutor.shutdownNow()
        ioExecutor.shutdown()
        super.onDestroy()
    }

    private fun runIo(block: () -> Unit) {
        try {
            ioExecutor.execute(block)
        } catch (_: Exception) {
        }
    }

    private fun evalPlayerJs(script: String) {
        try {
            playerWebView?.evaluateJavascript(script, null)
        } catch (_: Exception) {
        }
    }

    // ==================== RECYCLABLE HARDWARE-SAFE PLAYER WEBVIEW ====================

    @SuppressLint("SetJavaScriptEnabled")
    private fun createAndAttachPlayerWebView() {
        destroyPlayerWebView()
        val wv = BackgroundWebView(this).apply {
            backgroundPlayEnabled = this@MainActivity.backgroundPlayEnabled
            setBackgroundColor(Color.BLACK)
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
            // IMPORTANT: Do NOT set LAYER_TYPE_HARDWARE on WebView! Window is already hardware-accelerated.
        }
        try {
            CookieManager.getInstance().setAcceptCookie(true)
            CookieManager.getInstance().setAcceptThirdPartyCookies(wv, true)
        } catch (_: Exception) {
        }
        wv.addJavascriptInterface(PlayerBridge(), "PlayerBridge")
        configureCommonWebSettings(wv.settings)

        wv.webViewClient = object : WebViewClient() {
            override fun shouldInterceptRequest(view: WebView?, request: WebResourceRequest?): WebResourceResponse? {
                val url = request?.url?.toString() ?: return null
                if (adUrlPatterns.any { url.contains(it, ignoreCase = true) }) {
                    return WebResourceResponse("text/plain", "utf-8", ByteArrayInputStream(ByteArray(0)))
                }
                return super.shouldInterceptRequest(view, request)
            }

            override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                val url = request?.url?.toString() ?: return false
                if (url.startsWith("intent://") || url.startsWith("vnd.youtube")) return true
                return false
            }

            override fun onPageFinished(view: WebView?, url: String?) {
                super.onPageFinished(view, url)
                if (url != null && url.contains("youtube.com/watch")) {
                    view?.evaluateJavascript(playerEnhancerScript, null)
                }
            }

            override fun onRenderProcessGone(view: WebView?, detail: RenderProcessGoneDetail?): Boolean {
                // Renderer process crashed or was OOM-killed: recover automatically without freezing the app!
                if (view != playerWebView) return true
                runOnUiThread {
                    val activeTrack = currentTrack
                    val resumeSec = currentPositionSec.toInt().coerceAtLeast(0)
                    recyclePlayerWebView()
                    if (activeTrack != null && !isPlaybackDismissed) {
                        loadVideoUrlCleanly(activeTrack.videoId, resumeSec)
                    }
                }
                return true
            }
        }

        wv.webChromeClient = object : WebChromeClient() {
            override fun onShowCustomView(view: View?, callback: CustomViewCallback?) {
                if (customView != null) {
                    callback?.onCustomViewHidden()
                    return
                }
                customView = view
                customViewCallback = callback
                window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                hideSystemBars()
                (window.decorView as FrameLayout).addView(
                    customView,
                    FrameLayout.LayoutParams(
                        FrameLayout.LayoutParams.MATCH_PARENT,
                        FrameLayout.LayoutParams.MATCH_PARENT
                    )
                )
            }

            override fun onHideCustomView() {
                if (customView == null) return
                (window.decorView as FrameLayout).removeView(customView)
                customView = null
                customViewCallback?.onCustomViewHidden()
                evalPlayerJs("(function(){ if(document.fullscreenElement){ document.exitFullscreen(); } const v=document.querySelector('video'); if(v && v.webkitExitFullscreen){ v.webkitExitFullscreen(); } })();")
                window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
                showSystemBars()
            }
        }

        webViewContainer.removeAllViews()
        webViewContainer.addView(wv)
        playerWebView = wv
        tracksPlayedOnCurrentWebView = 0
    }

    private fun destroyPlayerWebView() {
        val wv = playerWebView ?: return
        playerWebView = null
        try {
            wv.evaluateJavascript("if(window.__ytTeardown){ window.__ytTeardown(); }", null)
        } catch (_: Exception) {
        }
        try {
            wv.stopLoading()
            wv.loadUrl("about:blank")
            wv.clearHistory()
            wv.removeJavascriptInterface("PlayerBridge")
            (wv.parent as? ViewGroup)?.removeView(wv)
            wv.destroy()
        } catch (_: Exception) {
        }
    }

    private fun recyclePlayerWebView() {
        createAndAttachPlayerWebView()
    }

    private fun loadVideoUrlCleanly(videoId: String, startSec: Int) {
        val wv = playerWebView ?: run {
            createAndAttachPlayerWebView()
            playerWebView
        } ?: return

        hasReceivedStateForCurrentTrack = false
        videoBufferingSpinner.visibility = View.VISIBLE
        pendingTrackLoadRunnable?.let { uiHandler.removeCallbacks(it) }
        pendingWatchdogRunnable?.let { uiHandler.removeCallbacks(it) }

        val targetUrl = if (startSec > 0) {
            "https://m.youtube.com/watch?v=$videoId&t=${startSec}s"
        } else {
            "https://m.youtube.com/watch?v=$videoId"
        }

        // Release previous video element & timers before navigating so MediaCodec slots never leak
        try {
            wv.evaluateJavascript("if(window.__ytTeardown){ window.__ytTeardown(); }", null)
            wv.stopLoading()
            wv.clearHistory()
            wv.onResume()
            wv.resumeTimers()
        } catch (_: Exception) {
        }

        val loadTask = Runnable {
            if (isFinishing || isDestroyed || currentTrack?.videoId != videoId) return@Runnable
            playerWebView?.loadUrl(targetUrl)
        }
        pendingTrackLoadRunnable = loadTask
        uiHandler.postDelayed(loadTask, 80L)

        // 10-second Watchdog: if WebView fails to start playing this track, recycle WebView & retry once
        val watchdog = Runnable {
            if (isFinishing || isDestroyed || isPlaybackDismissed) return@Runnable
            val active = currentTrack ?: return@Runnable
            if (active.videoId == videoId && !hasReceivedStateForCurrentTrack && !hasRetriedCurrentTrack) {
                hasRetriedCurrentTrack = true
                recyclePlayerWebView()
                loadVideoUrlCleanly(videoId, startSec)
            }
        }
        pendingWatchdogRunnable = watchdog
        uiHandler.postDelayed(watchdog, 10_000L)
    }

    // ==================== VIEW BINDING ====================

    private fun bindViews() {
        headerTitleText = findViewById(R.id.headerTitleText)
        btnRefreshHome = findViewById(R.id.btnRefreshHome)
        btnOpenSearch = findViewById(R.id.btnOpenSearch)
        btnCloseApp = findViewById(R.id.btnCloseApp)
        loadingBar = findViewById(R.id.loadingBar)

        // Tab 0: YT Music Premium Home
        homeTabView = findViewById(R.id.homeTabView)
        homeSectionsRecycler = findViewById(R.id.homeSectionsRecycler)
        homeLoadingState = findViewById(R.id.homeLoadingState)
        homeErrorState = findViewById(R.id.homeErrorState)
        btnHomeRetry = findViewById(R.id.btnHomeRetry)

        // Tab 1: Explore
        exploreTabView = findViewById(R.id.exploreTabView)
        exploreFeedRecycler = findViewById(R.id.exploreFeedRecycler)
        exploreLoadingState = findViewById(R.id.exploreLoadingState)
        exploreErrorState = findViewById(R.id.exploreErrorState)
        btnExploreRetry = findViewById(R.id.btnExploreRetry)

        // Tab 2: Search
        searchTabView = findViewById(R.id.searchTabView)
        searchInput = findViewById(R.id.searchInput)
        btnClearSearchInput = findViewById(R.id.btnClearSearchInput)
        btnSearchModeToggle = findViewById(R.id.btnSearchModeToggle)
        recentSearchSection = findViewById(R.id.recentSearchSection)
        recentSearchChipsContainer = findViewById(R.id.recentSearchChipsContainer)
        btnClearRecentSearches = findViewById(R.id.btnClearRecentSearches)
        searchResultsRecycler = findViewById(R.id.searchResultsRecycler)
        browseWebView = findViewById(R.id.browseWebView)
        searchLoadingState = findViewById(R.id.searchLoadingState)
        searchEmptyState = findViewById(R.id.searchEmptyState)

        // Tab 3: Library
        libraryTabView = findViewById(R.id.libraryTabView)
        tabLibHistory = findViewById(R.id.tabLibHistory)
        tabLibSaved = findViewById(R.id.tabLibSaved)
        tabLibContinue = findViewById(R.id.tabLibContinue)
        btnClearHistory = findViewById(R.id.btnClearHistory)
        libraryEmptyText = findViewById(R.id.libraryEmptyText)
        libraryRecycler = findViewById(R.id.libraryRecycler)

        // Mini Player
        miniProgressBar = findViewById(R.id.miniProgressBar)
        miniPlayerBar = findViewById(R.id.miniPlayerBar)
        miniThumb = findViewById(R.id.miniThumb)
        miniTitle = findViewById(R.id.miniTitle)
        miniArtist = findViewById(R.id.miniArtist)
        miniPlayPause = findViewById(R.id.miniPlayPause)
        btnMiniClose = findViewById(R.id.btnMiniClose)

        // Bottom Nav
        navHome = findViewById(R.id.navHome)
        navExplore = findViewById(R.id.navExplore)
        navSearch = findViewById(R.id.navSearch)
        navLibrary = findViewById(R.id.navLibrary)
        iconHome = findViewById(R.id.iconHome)
        iconExplore = findViewById(R.id.iconExplore)
        iconSearch = findViewById(R.id.iconSearch)
        iconLibrary = findViewById(R.id.iconLibrary)
        labelHome = findViewById(R.id.labelHome)
        labelExplore = findViewById(R.id.labelExplore)
        labelSearch = findViewById(R.id.labelSearch)
        labelLibrary = findViewById(R.id.labelLibrary)

        // Hardware-Safe Video Stage Host + Sibling Popup Controls
        rootFrame = findViewById(R.id.rootFrame)
        floatingVideoPopup = findViewById(R.id.floatingVideoPopup)
        popupVideoSlot = findViewById(R.id.popupVideoSlot)
        webViewContainer = findViewById(R.id.webViewContainer)
        videoBufferingSpinner = findViewById(R.id.videoBufferingSpinner)
        normalVideoTouchOverlay = findViewById(R.id.normalVideoTouchOverlay)
        popupControlsHost = findViewById(R.id.popupControlsHost)
        popupDragOverlay = findViewById(R.id.popupDragOverlay)
        btnPopupClose = findViewById(R.id.btnPopupClose)
        btnPopupPlayPause = findViewById(R.id.btnPopupPlayPause)
        btnToggleFullscreen = findViewById(R.id.btnToggleFullscreen)
        fullscreenTouchCatcher = findViewById(R.id.fullscreenTouchCatcher)
        fullscreenControlsOverlay = findViewById(R.id.fullscreenControlsOverlay)
        fsTitle = findViewById(R.id.fsTitle)
        btnFsExit = findViewById(R.id.btnFsExit)
        btnFsPrev = findViewById(R.id.btnFsPrev)
        btnFsRewind = findViewById(R.id.btnFsRewind)
        btnFsPlayPause = findViewById(R.id.btnFsPlayPause)
        btnFsForward = findViewById(R.id.btnFsForward)
        btnFsNext = findViewById(R.id.btnFsNext)
        fsSeekBar = findViewById(R.id.fsSeekBar)
        fsCurrentTime = findViewById(R.id.fsCurrentTime)
        fsTotalTime = findViewById(R.id.fsTotalTime)

        // Now Playing Overlay
        nowPlayingOverlay = findViewById(R.id.nowPlayingOverlay)
        playerTopBar = findViewById(R.id.playerTopBar)
        mediaStageContainer = findViewById(R.id.mediaStageContainer)
        songArtContainer = findViewById(R.id.songArtContainer)
        playerAlbumArt = findViewById(R.id.playerAlbumArt)
        btnModeSong = findViewById(R.id.btnModeSong)
        btnModeVideo = findViewById(R.id.btnModeVideo)
        btnBgPlayToggle = findViewById(R.id.btnBgPlayToggle)

        playerUnifiedRecycler = findViewById(R.id.playerUnifiedRecycler)
        playerUnifiedRecycler.layoutManager = LinearLayoutManager(this)
        playerUnifiedRecycler.setItemViewCacheSize(10)
        playerUnifiedRecycler.itemAnimator = null

        playerHeaderView = layoutInflater.inflate(R.layout.item_player_header, playerUnifiedRecycler, false)
        playerSeekBar = playerHeaderView.findViewById(R.id.playerSeekBar)
        txtCurrentTime = playerHeaderView.findViewById(R.id.txtCurrentTime)
        txtTotalTime = playerHeaderView.findViewById(R.id.txtTotalTime)
        txtMixBadge = playerHeaderView.findViewById(R.id.txtMixBadge)
        playerTitle = playerHeaderView.findViewById(R.id.playerTitle)
        playerArtist = playerHeaderView.findViewById(R.id.playerArtist)
        btnShuffle = playerHeaderView.findViewById(R.id.btnShuffle)
        btnPrev = playerHeaderView.findViewById(R.id.btnPrev)
        btnPlayPauseCircle = playerHeaderView.findViewById(R.id.btnPlayPauseCircle)
        iconPlayPauseCircle = playerHeaderView.findViewById(R.id.iconPlayPauseCircle)
        btnNext = playerHeaderView.findViewById(R.id.btnNext)
        btnRepeat = playerHeaderView.findViewById(R.id.btnRepeat)
        btnLike = playerHeaderView.findViewById(R.id.btnLike)
        txtLikeLabel = playerHeaderView.findViewById(R.id.txtLikeLabel)
        btnDislike = playerHeaderView.findViewById(R.id.btnDislike)
        btnSaveTrack = playerHeaderView.findViewById(R.id.btnSaveTrack)
        txtSaveLabel = playerHeaderView.findViewById(R.id.txtSaveLabel)
        btnShareTrack = playerHeaderView.findViewById(R.id.btnShareTrack)
        btnFullscreenPill = playerHeaderView.findViewById(R.id.btnFullscreenPill)
        playerTabUpNext = playerHeaderView.findViewById(R.id.playerTabUpNext)
        playerTabRelated = playerHeaderView.findViewById(R.id.playerTabRelated)
        playerTabLyrics = playerHeaderView.findViewById(R.id.playerTabLyrics)
        relatedSubChipsScroll = playerHeaderView.findViewById(R.id.relatedSubChipsScroll)
        relChipAll = playerHeaderView.findViewById(R.id.relChipAll)
        relChipArtist = playerHeaderView.findViewById(R.id.relChipArtist)
        relChipMusic = playerHeaderView.findViewById(R.id.relChipMusic)
        relChipMovies = playerHeaderView.findViewById(R.id.relChipMovies)
        relChipNatoks = playerHeaderView.findViewById(R.id.relChipNatoks)
        relChipTrending = playerHeaderView.findViewById(R.id.relChipTrending)
        playerLyricsBox = playerHeaderView.findViewById(R.id.playerLyricsBox)
        txtPlayerLyrics = playerHeaderView.findViewById(R.id.txtPlayerLyrics)
        btnSearchLyrics = playerHeaderView.findViewById(R.id.btnSearchLyrics)
        playerFeedLoading = playerHeaderView.findViewById(R.id.playerFeedLoading)
        playerFeedError = playerHeaderView.findViewById(R.id.playerFeedError)
        txtPlayerFeedError = playerHeaderView.findViewById(R.id.txtPlayerFeedError)
        btnPlayerRetry = playerHeaderView.findViewById(R.id.btnPlayerRetry)

        btnBgPlayToggle.setColorFilter(Color.parseColor("#4CAF50"))

        val onTrackSelected: (TrackItem) -> Unit = { track ->
            val resumeSec = if (track.isPartiallyWatched) track.lastPositionSec else 0
            playTrack(track, addToSession = true, openOverlay = true, rebuildSmartMix = true, startSec = resumeSec)
        }

        homeSectionAdapter = HomeSectionAdapter(
            onLoadThumb = { url, img -> loadThumbnailInto(url, img) },
            formatTime = { sec -> formatTime(sec) },
            onTrackClick = onTrackSelected
        )
        homeSectionsRecycler.layoutManager = LinearLayoutManager(this)
        homeSectionsRecycler.setItemViewCacheSize(10)
        homeSectionsRecycler.itemAnimator = null
        homeSectionsRecycler.adapter = homeSectionAdapter

        exploreFeedAdapter = VerticalVideoAdapter(
            onLoadThumb = { url, img -> loadThumbnailInto(url, img) },
            formatTime = { sec -> formatTime(sec) },
            onTrackClick = onTrackSelected
        )
        exploreFeedRecycler.layoutManager = LinearLayoutManager(this)
        exploreFeedRecycler.setItemViewCacheSize(10)
        exploreFeedRecycler.itemAnimator = null
        exploreFeedRecycler.adapter = exploreFeedAdapter

        searchResultsAdapter = VerticalVideoAdapter(
            onLoadThumb = { url, img -> loadThumbnailInto(url, img) },
            formatTime = { sec -> formatTime(sec) },
            onTrackClick = onTrackSelected
        )
        searchResultsRecycler.layoutManager = LinearLayoutManager(this)
        searchResultsRecycler.setItemViewCacheSize(10)
        searchResultsRecycler.itemAnimator = null
        searchResultsRecycler.adapter = searchResultsAdapter

        libraryAdapter = LibraryTrackAdapter(
            onLoadThumb = { url, img -> loadThumbnailInto(url, img) },
            onTrackClick = onTrackSelected,
            onRemoveClick = { track -> removeFromActiveLibraryTab(track) }
        )
        libraryRecycler.layoutManager = LinearLayoutManager(this)
        libraryRecycler.setItemViewCacheSize(12)
        libraryRecycler.itemAnimator = null
        libraryRecycler.adapter = libraryAdapter

        playerFeedAdapter = PlayerFeedAdapter(
            headerView = playerHeaderView,
            onLoadThumb = { url, img -> loadThumbnailInto(url, img) },
            formatTime = { sec -> formatTime(sec) },
            onTrackClick = { track ->
                smartUpNextQueue.removeAll { it.videoId == track.videoId }
                playTrack(track, addToSession = true, openOverlay = true, rebuildSmartMix = true)
            }
        )
        playerUnifiedRecycler.adapter = playerFeedAdapter
    }

    // ==================== TAB NAVIGATION ====================

    private fun setupTopBarAndTabs() {
        btnCloseApp.setOnClickListener { closeAppCompletely() }
        btnOpenSearch.setOnClickListener {
            switchMainTab(MainTab.SEARCH)
            searchInput.requestFocus()
            val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
            imm?.showSoftInput(searchInput, InputMethodManager.SHOW_IMPLICIT)
        }
        btnRefreshHome.setOnClickListener { refreshActiveTab() }
        btnHomeRetry.setOnClickListener { loadHomeCarousels(activeHomeChipKey, forceRefresh = true) }
        btnExploreRetry.setOnClickListener { loadExploreFeed(activeExploreChipKey, forceRefresh = true) }

        navHome.setOnClickListener {
            if (activeMainTab == MainTab.HOME) {
                homeSectionsRecycler.smoothScrollToPosition(0)
            } else {
                switchMainTab(MainTab.HOME)
                if (homeSectionsMap.isEmpty()) {
                    loadHomeCarousels(activeHomeChipKey, forceRefresh = false)
                } else {
                    refreshListenAgainShelfIfHome()
                }
            }
        }
        navExplore.setOnClickListener {
            if (activeMainTab == MainTab.EXPLORE) {
                exploreFeedRecycler.smoothScrollToPosition(0)
            } else {
                switchMainTab(MainTab.EXPLORE)
                if (exploreVideos.isEmpty()) {
                    loadExploreFeed(activeExploreChipKey, forceRefresh = false)
                }
            }
        }
        navSearch.setOnClickListener {
            switchMainTab(MainTab.SEARCH)
            renderRecentSearchChips()
        }
        navLibrary.setOnClickListener {
            switchMainTab(MainTab.LIBRARY)
            refreshLibraryView()
        }
    }

    private fun switchMainTab(tab: MainTab) {
        activeMainTab = tab
        headerTitleText.text = tab.label

        homeTabView.visibility = if (tab == MainTab.HOME) View.VISIBLE else View.GONE
        exploreTabView.visibility = if (tab == MainTab.EXPLORE) View.VISIBLE else View.GONE
        searchTabView.visibility = if (tab == MainTab.SEARCH) View.VISIBLE else View.GONE
        libraryTabView.visibility = if (tab == MainTab.LIBRARY) View.VISIBLE else View.GONE

        btnRefreshHome.visibility = if (tab == MainTab.HOME || tab == MainTab.EXPLORE || (tab == MainTab.SEARCH && isWebSearchMode)) {
            View.VISIBLE
        } else {
            View.GONE
        }
        btnOpenSearch.visibility = if (tab == MainTab.SEARCH) View.GONE else View.VISIBLE

        if (browseWebInitialized) {
            if (tab == MainTab.SEARCH && isWebSearchMode) {
                browseWebView.onResume()
            } else {
                browseWebView.onPause()
            }
        }
        if (tab != MainTab.SEARCH) hideKeyboard()

        val icons = listOf(iconHome, iconExplore, iconSearch, iconLibrary)
        val labels = listOf(labelHome, labelExplore, labelSearch, labelLibrary)
        for (i in icons.indices) {
            val active = (i == tab.index)
            icons[i].alpha = if (active) 1.0f else 0.55f
            labels[i].setTextColor(if (active) Color.WHITE else Color.parseColor("#9E9E9E"))
        }
    }

    private fun refreshActiveTab() {
        when (activeMainTab) {
            MainTab.HOME -> {
                Toast.makeText(this, "Refreshing Home...", Toast.LENGTH_SHORT).show()
                LocalRecommendationEngine.clearCache()
                loadHomeCarousels(activeHomeChipKey, forceRefresh = true)
            }
            MainTab.EXPLORE -> {
                Toast.makeText(this, "Refreshing Explore...", Toast.LENGTH_SHORT).show()
                LocalRecommendationEngine.clearCache()
                loadExploreFeed(activeExploreChipKey, forceRefresh = true)
            }
            MainTab.SEARCH -> {
                if (isWebSearchMode && browseWebInitialized) {
                    browseWebView.reload()
                } else if (lastSearchQuery.isNotBlank()) {
                    executeSearch(lastSearchQuery)
                }
            }
            MainTab.LIBRARY -> refreshLibraryView()
        }
    }

    // ==================== TAB 0: YT MUSIC PREMIUM HOME ====================

    private fun homeChipPairs(): List<Pair<TextView, String>> = listOf(
        findViewById<TextView>(R.id.chipHomeAll) to "ALL",
        findViewById<TextView>(R.id.chipHomeRelax) to "RELAX",
        findViewById<TextView>(R.id.chipHomeEnergize) to "ENERGIZE",
        findViewById<TextView>(R.id.chipHomeWorkout) to "WORKOUT",
        findViewById<TextView>(R.id.chipHomeBengali) to "BENGALI",
        findViewById<TextView>(R.id.chipHomeHindi) to "HINDI",
        findViewById<TextView>(R.id.chipHomeEnglish) to "ENGLISH",
        findViewById<TextView>(R.id.chipHomePodcasts) to "PODCASTS",
        findViewById<TextView>(R.id.chipHomeDrama) to "DRAMA",
        findViewById<TextView>(R.id.chipHomeMovies) to "MOVIES"
    )

    private fun setupHomeChips() {
        val pairs = homeChipPairs()
        for ((chipView, key) in pairs) {
            chipView.setOnClickListener {
                for ((other, _) in pairs) {
                    other.setBackgroundResource(R.drawable.bg_chip_inactive)
                    other.setTextColor(Color.WHITE)
                }
                chipView.setBackgroundResource(R.drawable.bg_chip_active)
                chipView.setTextColor(Color.BLACK)
                val isRetap = (activeHomeChipKey == key)
                activeHomeChipKey = key
                loadHomeCarousels(key, forceRefresh = isRetap)
            }
        }
    }

    private fun refreshListenAgainShelfIfHome() {
        if (activeHomeChipKey != "ALL") return
        val cwTracks = continueWatchingList.filter { it.isPartiallyWatched }.sortedByDescending { it.lastPlayedAt }
        val listenAgain = (cwTracks + persistentHistory).distinctBy { it.videoId }.take(14)
        if (listenAgain.isNotEmpty()) {
            val section = HomeCarouselSection(
                HomeSectionType.CONTINUE_WATCHING,
                "Listen again",
                "JUMP BACK IN",
                listenAgain
            )
            homeSectionsMap[HomeSectionType.CONTINUE_WATCHING] = section
            homeSectionAdapter.upsertSection(section)
        }
    }

    private fun setHomeState(showCarousels: Boolean = false, loading: Boolean = false, error: Boolean = false) {
        homeSectionsRecycler.visibility = if (showCarousels) View.VISIBLE else View.GONE
        homeLoadingState.visibility = if (loading) View.VISIBLE else View.GONE
        homeErrorState.visibility = if (error) View.VISIBLE else View.GONE
    }

    private fun loadHomeCarousels(chipKey: String, forceRefresh: Boolean) {
        homeSectionsMap.clear()
        homeSectionAdapter.clearSections()
        setHomeState(loading = true)

        uiHandler.postDelayed({
            if (activeHomeChipKey == chipKey && homeSectionsMap.isEmpty() && homeLoadingState.visibility == View.VISIBLE) {
                setHomeState(error = true)
            }
        }, 10_000L)

        LocalRecommendationEngine.loadYtMusicPremiumHome(
            context = this,
            chipKey = chipKey,
            executor = networkExecutor,
            currentTrack = currentTrack,
            history = persistentHistory,
            favorites = savedTracks,
            continueWatching = continueWatchingList,
            forceRefresh = forceRefresh,
            onSectionReady = { section ->
                runOnUiThread {
                    if (activeHomeChipKey != chipKey) return@runOnUiThread
                    homeSectionsMap[section.type] = section
                    homeSectionAdapter.upsertSection(section)
                    setHomeState(showCarousels = true)
                }
            },
            onAllFailed = {
                runOnUiThread {
                    if (activeHomeChipKey != chipKey) return@runOnUiThread
                    if (homeSectionsMap.isEmpty()) setHomeState(error = true)
                }
            }
        )
    }

    // ==================== TAB 1: NATIVE EXPLORE FEED ====================

    private fun exploreChipPairs(): List<Pair<TextView, String>> = listOf(
        findViewById<TextView>(R.id.chipExploreTrending) to "ALL",
        findViewById<TextView>(R.id.chipExploreMovies) to "MOVIES",
        findViewById<TextView>(R.id.chipExploreDrama) to "DRAMA",
        findViewById<TextView>(R.id.chipExplorePodcasts) to "PODCASTS",
        findViewById<TextView>(R.id.chipExploreNews) to "NEWS",
        findViewById<TextView>(R.id.chipExploreBengali) to "BENGALI",
        findViewById<TextView>(R.id.chipExploreHindi) to "HINDI",
        findViewById<TextView>(R.id.chipExploreEnglish) to "ENGLISH"
    )

    private fun setupExploreChips() {
        val pairs = exploreChipPairs()
        for ((chipView, key) in pairs) {
            chipView.setOnClickListener {
                for ((other, _) in pairs) {
                    other.setBackgroundResource(R.drawable.bg_chip_inactive)
                    other.setTextColor(Color.WHITE)
                }
                chipView.setBackgroundResource(R.drawable.bg_chip_active)
                chipView.setTextColor(Color.BLACK)
                val isRetap = (activeExploreChipKey == key)
                activeExploreChipKey = key
                loadExploreFeed(key, forceRefresh = isRetap)
            }
        }
    }

    private fun setExploreState(showFeed: Boolean = false, loading: Boolean = false, error: Boolean = false) {
        exploreFeedRecycler.visibility = if (showFeed) View.VISIBLE else View.GONE
        exploreLoadingState.visibility = if (loading) View.VISIBLE else View.GONE
        exploreErrorState.visibility = if (error) View.VISIBLE else View.GONE
    }

    private fun loadExploreFeed(chipKey: String, forceRefresh: Boolean) {
        exploreVideos.clear()
        exploreFeedAdapter.submitList(emptyList())
        setExploreState(loading = true)

        uiHandler.postDelayed({
            if (activeExploreChipKey == chipKey && exploreVideos.isEmpty() && exploreLoadingState.visibility == View.VISIBLE) {
                setExploreState(error = true)
            }
        }, 10_000L)

        LocalRecommendationEngine.loadHomeVerticalFeed(
            context = this,
            chipKey = chipKey,
            executor = networkExecutor,
            currentTrack = currentTrack,
            history = persistentHistory,
            favorites = savedTracks,
            continueWatching = continueWatchingList,
            forceRefresh = forceRefresh,
            onItemsReady = { items, isInstantLocal ->
                runOnUiThread {
                    if (activeExploreChipKey != chipKey) return@runOnUiThread
                    if (isInstantLocal && exploreVideos.isNotEmpty()) return@runOnUiThread
                    exploreVideos.clear()
                    exploreVideos.addAll(items)
                    exploreFeedAdapter.submitList(exploreVideos.toList())
                    if (!isInstantLocal) exploreFeedRecycler.scrollToPosition(0)
                    setExploreState(showFeed = true)
                }
            },
            onError = {
                runOnUiThread {
                    if (activeExploreChipKey != chipKey) return@runOnUiThread
                    if (exploreVideos.isEmpty()) setExploreState(error = true)
                }
            }
        )
    }

    // ==================== TAB 2: FAST NATIVE SEARCH (+ OPTIONAL WEB) ====================

    private fun setupSearchTab() {
        btnClearSearchInput.setOnClickListener {
            searchInput.setText("")
            searchInput.requestFocus()
        }

        btnClearRecentSearches.setOnClickListener {
            LocalRecommendationEngine.clearRecentSearches(this)
            renderRecentSearchChips()
        }

        btnSearchModeToggle.setOnClickListener {
            isWebSearchMode = !isWebSearchMode
            updateSearchModeUi()
            if (lastSearchQuery.isNotBlank()) {
                executeSearch(lastSearchQuery)
            }
        }

        searchInput.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_SEARCH) {
                val query = searchInput.text.toString().trim()
                hideKeyboard()
                if (query.isNotEmpty()) {
                    executeSearch(query)
                }
                true
            } else {
                false
            }
        }
    }

    private fun updateSearchModeUi() {
        if (isWebSearchMode) {
            btnSearchModeToggle.setBackgroundResource(R.drawable.bg_chip_active)
            btnSearchModeToggle.setTextColor(Color.BLACK)
            btnSearchModeToggle.text = "Web"
            searchResultsRecycler.visibility = View.GONE
            searchLoadingState.visibility = View.GONE
            searchEmptyState.visibility = View.GONE
            ensureBrowseWebViewInitialized()
            browseWebView.visibility = View.VISIBLE
            browseWebView.onResume()
        } else {
            btnSearchModeToggle.setBackgroundResource(R.drawable.bg_chip_inactive)
            btnSearchModeToggle.setTextColor(Color.WHITE)
            btnSearchModeToggle.text = "Web"
            if (browseWebInitialized) {
                browseWebView.onPause()
                browseWebView.visibility = View.GONE
            }
            if (searchResultsAdapter.itemCount > 0) {
                searchResultsRecycler.visibility = View.VISIBLE
                searchEmptyState.visibility = View.GONE
            } else {
                searchResultsRecycler.visibility = View.GONE
                searchEmptyState.visibility = View.VISIBLE
            }
        }
    }

    private fun renderRecentSearchChips() {
        val recent = LocalRecommendationEngine.getRecentSearches(this).take(12)
        recentSearchChipsContainer.removeAllViews()
        if (recent.isEmpty()) {
            recentSearchSection.visibility = View.GONE
            return
        }
        recentSearchSection.visibility = View.VISIBLE
        for (q in recent) {
            val chip = TextView(this).apply {
                text = q
                setTextColor(Color.WHITE)
                textSize = 12f
                setBackgroundResource(R.drawable.bg_chip_inactive)
                setPadding(dpToPx(12), dpToPx(6), dpToPx(12), dpToPx(6))
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { marginEnd = dpToPx(8) }
                setOnClickListener {
                    searchInput.setText(q)
                    searchInput.setSelection(q.length)
                    hideKeyboard()
                    executeSearch(q)
                }
                setOnLongClickListener {
                    LocalRecommendationEngine.removeRecentSearch(this@MainActivity, q)
                    renderRecentSearchChips()
                    true
                }
            }
            recentSearchChipsContainer.addView(chip)
        }
    }

    private fun executeSearch(query: String) {
        val videoId = extractVideoId(query)
        if (videoId != null) {
            playTrack(TrackItem(videoId, "Loading...", "YT Player"), true, true, true)
            return
        }

        lastSearchQuery = query
        LocalRecommendationEngine.recordSearch(this, query)
        renderRecentSearchChips()

        if (isWebSearchMode) {
            ensureBrowseWebViewInitialized()
            browseWebView.visibility = View.VISIBLE
            searchResultsRecycler.visibility = View.GONE
            searchLoadingState.visibility = View.GONE
            searchEmptyState.visibility = View.GONE
            val encoded = URLEncoder.encode(query, "UTF-8")
            browseWebView.loadUrl("https://m.youtube.com/results?search_query=$encoded")
            return
        }

        val reqId = ++searchRequestGen
        searchResultsRecycler.visibility = View.GONE
        searchEmptyState.visibility = View.GONE
        searchLoadingState.visibility = View.VISIBLE

        networkExecutor.execute {
            val results = SmartPlaylistFetcher.searchYouTube(query, maxItems = 25)
            if (results.isNotEmpty()) {
                LocalRecommendationEngine.indexIntoLocalCatalog(this, results)
            }
            runOnUiThread {
                if (reqId != searchRequestGen) return@runOnUiThread
                searchLoadingState.visibility = View.GONE
                if (results.isNotEmpty()) {
                    searchResultsAdapter.submitList(results)
                    searchResultsRecycler.scrollToPosition(0)
                    searchResultsRecycler.visibility = View.VISIBLE
                    searchEmptyState.visibility = View.GONE
                } else {
                    searchResultsAdapter.submitList(emptyList())
                    searchResultsRecycler.visibility = View.GONE
                    searchEmptyState.text = "No results found for \"$query\".\nTap Web to try full YouTube search."
                    searchEmptyState.visibility = View.VISIBLE
                }
            }
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun ensureBrowseWebViewInitialized() {
        if (browseWebInitialized) return
        browseWebInitialized = true
        try {
            CookieManager.getInstance().setAcceptCookie(true)
            CookieManager.getInstance().setAcceptThirdPartyCookies(browseWebView, true)
        } catch (_: Exception) {
        }
        browseWebView.addJavascriptInterface(BrowseBridge(), "BrowseBridge")
        configureCommonWebSettings(browseWebView.settings)

        browseWebView.webViewClient = object : WebViewClient() {
            override fun shouldInterceptRequest(view: WebView?, request: WebResourceRequest?): WebResourceResponse? {
                val url = request?.url?.toString() ?: return null
                if (adUrlPatterns.any { url.contains(it, ignoreCase = true) }) {
                    return WebResourceResponse("text/plain", "utf-8", ByteArrayInputStream(ByteArray(0)))
                }
                return super.shouldInterceptRequest(view, request)
            }

            override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                val url = request?.url?.toString() ?: return false
                if (url.startsWith("intent://") || url.startsWith("vnd.youtube")) return true
                val videoId = extractVideoId(url)
                if (videoId != null) {
                    playTrack(TrackItem(videoId, "Loading...", "YT Player"), true, true, true)
                    return true
                }
                return false
            }

            override fun onPageFinished(view: WebView?, url: String?) {
                super.onPageFinished(view, url)
                view?.evaluateJavascript(browseEnhancerScript, null)
            }
        }

        browseWebView.webChromeClient = object : WebChromeClient() {
            override fun onProgressChanged(view: WebView?, newProgress: Int) {
                if (newProgress < 100) {
                    loadingBar.visibility = View.VISIBLE
                    loadingBar.progress = newProgress
                } else {
                    loadingBar.visibility = View.GONE
                }
            }
        }
    }

    // ==================== TAB 3: UNIFIED LIBRARY ====================

    private fun setupLibraryTab() {
        tabLibHistory.setOnClickListener {
            activeLibraryTab = LibraryTab.HISTORY
            refreshLibraryView()
        }
        tabLibSaved.setOnClickListener {
            activeLibraryTab = LibraryTab.SAVED
            refreshLibraryView()
        }
        tabLibContinue.setOnClickListener {
            activeLibraryTab = LibraryTab.CONTINUE
            refreshLibraryView()
        }
        btnClearHistory.setOnClickListener {
            when (activeLibraryTab) {
                LibraryTab.HISTORY -> {
                    persistentHistory.clear()
                    persistList("play_history", persistentHistory)
                    Toast.makeText(this, "Play history cleared", Toast.LENGTH_SHORT).show()
                }
                LibraryTab.SAVED -> {
                    savedTracks.clear()
                    persistList("saved_tracks", savedTracks)
                    updateSaveButtonState()
                    Toast.makeText(this, "Saved tracks cleared", Toast.LENGTH_SHORT).show()
                }
                LibraryTab.CONTINUE -> {
                    continueWatchingList.clear()
                    persistList("continue_watching", continueWatchingList)
                    refreshListenAgainShelfIfHome()
                    Toast.makeText(this, "Continue watching cleared", Toast.LENGTH_SHORT).show()
                }
            }
            refreshLibraryView()
        }
    }

    private fun removeFromActiveLibraryTab(track: TrackItem) {
        when (activeLibraryTab) {
            LibraryTab.HISTORY -> {
                persistentHistory.removeAll { it.videoId == track.videoId }
                persistList("play_history", persistentHistory)
            }
            LibraryTab.SAVED -> {
                savedTracks.removeAll { it.videoId == track.videoId }
                persistList("saved_tracks", savedTracks)
                updateSaveButtonState()
            }
            LibraryTab.CONTINUE -> {
                continueWatchingList.removeAll { it.videoId == track.videoId }
                persistList("continue_watching", continueWatchingList)
                refreshListenAgainShelfIfHome()
            }
        }
        refreshLibraryView()
    }

    private fun refreshLibraryView() {
        val tabs = listOf(
            tabLibHistory to LibraryTab.HISTORY,
            tabLibSaved to LibraryTab.SAVED,
            tabLibContinue to LibraryTab.CONTINUE
        )
        for ((tv, t) in tabs) {
            val active = (t == activeLibraryTab)
            tv.setBackgroundResource(if (active) R.drawable.bg_chip_active else R.drawable.bg_chip_inactive)
            tv.setTextColor(if (active) Color.BLACK else Color.WHITE)
        }

        val items = when (activeLibraryTab) {
            LibraryTab.HISTORY -> {
                libraryEmptyText.text = "No play history yet.\nSongs and videos you play will appear here."
                persistentHistory.toList()
            }
            LibraryTab.SAVED -> {
                libraryEmptyText.text = "No saved tracks yet.\nTap Save inside the player to add them here."
                savedTracks.toList()
            }
            LibraryTab.CONTINUE -> {
                libraryEmptyText.text = "Nothing to resume.\nPartially watched videos will appear here."
                continueWatchingList.filter { it.isPartiallyWatched }.sortedByDescending { it.lastPlayedAt }
            }
        }

        libraryAdapter.submitList(items)
        libraryEmptyText.visibility = if (items.isEmpty()) View.VISIBLE else View.GONE
        btnClearHistory.visibility = if (items.isEmpty()) View.GONE else View.VISIBLE
    }

    // ==================== WEB SETTINGS & GESTURES ====================

    @SuppressLint("SetJavaScriptEnabled")
    private fun configureCommonWebSettings(settings: WebSettings) {
        settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            databaseEnabled = true
            mediaPlaybackRequiresUserGesture = false
            loadWithOverviewMode = true
            useWideViewPort = true
            builtInZoomControls = false
            cacheMode = WebSettings.LOAD_DEFAULT
            mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
            userAgentString =
                "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36"
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun setupNormalVideoTapGestures() {
        val gestureDetector = GestureDetector(this, object : GestureDetector.SimpleOnGestureListener() {
            override fun onSingleTapConfirmed(e: MotionEvent): Boolean {
                togglePlayPause()
                return true
            }

            override fun onDoubleTap(e: MotionEvent): Boolean {
                val width = normalVideoTouchOverlay.width.coerceAtLeast(1)
                if (e.x < width / 2f) {
                    seekRelative(-10)
                    Toast.makeText(this@MainActivity, "-10s", Toast.LENGTH_SHORT).show()
                } else {
                    seekRelative(10)
                    Toast.makeText(this@MainActivity, "+10s", Toast.LENGTH_SHORT).show()
                }
                return true
            }
        })
        normalVideoTouchOverlay.setOnTouchListener { _, event ->
            gestureDetector.onTouchEvent(event)
            true
        }
    }

    private fun setupMiniPlayerAndNowPlaying() {
        miniPlayerBar.setOnClickListener {
            if (currentTrack != null) {
                expandFromFloatingPopup()
            } else {
                Toast.makeText(this, "Tap any song or video to start playing", Toast.LENGTH_SHORT).show()
            }
        }

        miniPlayPause.setOnClickListener { togglePlayPause() }
        btnMiniClose.setOnClickListener { stopPlaybackAndDismiss() }
        btnPlayPauseCircle.setOnClickListener { togglePlayPause() }
        findViewById<View>(R.id.btnMinimizePlayer).setOnClickListener { minimizeToFloatingPopup() }
        btnPopupClose.setOnClickListener { stopPlaybackAndDismiss() }
        btnPopupPlayPause.setOnClickListener { togglePlayPause() }
        setupFloatingPopupDragAndTap()
        setupNormalVideoTapGestures()

        btnBgPlayToggle.setOnClickListener {
            backgroundPlayEnabled = !backgroundPlayEnabled
            playerWebView?.backgroundPlayEnabled = backgroundPlayEnabled
            if (backgroundPlayEnabled) {
                btnBgPlayToggle.setColorFilter(Color.parseColor("#4CAF50"))
                Toast.makeText(this, "Background audio play ON", Toast.LENGTH_SHORT).show()
            } else {
                btnBgPlayToggle.setColorFilter(Color.parseColor("#888888"))
                stopService(Intent(this, MediaPlaybackService::class.java))
                Toast.makeText(this, "Background audio play OFF", Toast.LENGTH_SHORT).show()
            }
        }

        btnModeSong.setOnClickListener { setSongMode(true) }
        btnModeVideo.setOnClickListener { setSongMode(false) }

        btnToggleFullscreen.setOnClickListener {
            if (isVideoFullscreen) exitVideoFullscreen() else enterVideoFullscreen()
        }
        btnFullscreenPill.setOnClickListener { enterVideoFullscreen() }

        fullscreenTouchCatcher.setOnClickListener {
            if (isVideoFullscreen) showFsControlsTemporarily()
        }
        fullscreenControlsOverlay.setOnClickListener {
            uiHandler.removeCallbacks(hideFsControlsRunnable)
            fullscreenControlsOverlay.visibility = View.GONE
        }
        btnFsExit.setOnClickListener { exitVideoFullscreen() }
        btnFsPlayPause.setOnClickListener {
            togglePlayPause()
            showFsControlsTemporarily()
        }
        btnFsRewind.setOnClickListener {
            seekRelative(-10)
            showFsControlsTemporarily()
        }
        btnFsForward.setOnClickListener {
            seekRelative(10)
            showFsControlsTemporarily()
        }
        btnFsPrev.setOnClickListener {
            playPreviousTrack()
            showFsControlsTemporarily()
        }
        btnFsNext.setOnClickListener {
            playNextTrack()
            showFsControlsTemporarily()
        }

        fsSeekBar.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                if (fromUser && currentDurationSec > 0) {
                    val targetSec = (progress / 1000.0) * currentDurationSec
                    val fmt = formatTime(targetSec.toInt())
                    fsCurrentTime.text = fmt
                    txtCurrentTime.text = fmt
                }
            }

            override fun onStartTrackingTouch(seekBar: SeekBar?) {
                isUserSeeking = true
                uiHandler.removeCallbacks(hideFsControlsRunnable)
            }

            override fun onStopTrackingTouch(seekBar: SeekBar?) {
                isUserSeeking = false
                if (currentDurationSec > 0 && seekBar != null) {
                    val targetSec = (seekBar.progress / 1000.0) * currentDurationSec
                    playerSeekBar.progress = seekBar.progress
                    miniProgressBar.progress = seekBar.progress
                    seekToSeconds(targetSec)
                }
                showFsControlsTemporarily()
            }
        })

        playerSeekBar.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                if (fromUser && currentDurationSec > 0) {
                    val targetSec = (progress / 1000.0) * currentDurationSec
                    txtCurrentTime.text = formatTime(targetSec.toInt())
                }
            }

            override fun onStartTrackingTouch(seekBar: SeekBar?) {
                isUserSeeking = true
            }

            override fun onStopTrackingTouch(seekBar: SeekBar?) {
                isUserSeeking = false
                if (currentDurationSec > 0 && seekBar != null) {
                    val targetSec = (seekBar.progress / 1000.0) * currentDurationSec
                    miniProgressBar.progress = seekBar.progress
                    seekToSeconds(targetSec)
                }
            }
        })

        btnLike.setOnClickListener {
            isLiked = !isLiked
            if (isLiked) {
                btnLike.setColorFilter(Color.parseColor("#FF4081"))
                txtLikeLabel.text = "Liked"
                currentTrack?.let {
                    saveTrackToLibrary(it, silent = true)
                    LocalRecommendationEngine.recordLike(this, it)
                }
            } else {
                btnLike.clearColorFilter()
                txtLikeLabel.text = "Like"
            }
        }
        btnDislike.setOnClickListener {
            currentTrack?.let { LocalRecommendationEngine.recordDislike(this, it) }
            isLiked = false
            btnLike.clearColorFilter()
            txtLikeLabel.text = "Like"
            playNextTrack()
        }

        btnSaveTrack.setOnClickListener {
            val track = currentTrack ?: return@setOnClickListener
            val exists = savedTracks.any { it.videoId == track.videoId }
            if (exists) {
                savedTracks.removeAll { it.videoId == track.videoId }
                persistList("saved_tracks", savedTracks)
                updateSaveButtonState()
                refreshLibraryView()
                Toast.makeText(this, "Removed from Library", Toast.LENGTH_SHORT).show()
            } else {
                saveTrackToLibrary(track, silent = false)
            }
        }

        btnShareTrack.setOnClickListener {
            val track = currentTrack ?: return@setOnClickListener
            val shareIntent = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_SUBJECT, track.title)
                putExtra(Intent.EXTRA_TEXT, "${track.title} - https://youtu.be/${track.videoId}")
            }
            startActivity(Intent.createChooser(shareIntent, "Share via YT Player"))
        }

        btnPrev.setOnClickListener { playPreviousTrack() }
        btnNext.setOnClickListener { playNextTrack() }

        btnShuffle.setOnClickListener {
            isShuffleOn = !isShuffleOn
            btnShuffle.alpha = if (isShuffleOn) 1.0f else 0.55f
            if (isShuffleOn) btnShuffle.setColorFilter(Color.parseColor("#EB1030"))
            else btnShuffle.clearColorFilter()
            Toast.makeText(this, if (isShuffleOn) "Shuffle ON" else "Shuffle OFF", Toast.LENGTH_SHORT).show()
        }

        btnRepeat.setOnClickListener {
            isRepeatOn = !isRepeatOn
            btnRepeat.alpha = if (isRepeatOn) 1.0f else 0.55f
            if (isRepeatOn) btnRepeat.setColorFilter(Color.parseColor("#EB1030"))
            else btnRepeat.clearColorFilter()
            Toast.makeText(this, if (isRepeatOn) "Repeat track ON" else "Repeat OFF", Toast.LENGTH_SHORT).show()
        }

        playerTabUpNext.setOnClickListener { selectPlayerTab(PlayerTab.UP_NEXT) }
        playerTabRelated.setOnClickListener { selectPlayerTab(PlayerTab.RELATED) }
        playerTabLyrics.setOnClickListener { selectPlayerTab(PlayerTab.LYRICS) }

        for ((tv, type) in relatedChipPairs()) {
            tv.setOnClickListener {
                activeRelatedFilter = type
                highlightRelatedSubChip(type)
                loadRelatedSection(type)
            }
        }

        btnPlayerRetry.setOnClickListener {
            when (activePlayerTab) {
                PlayerTab.UP_NEXT -> currentTrack?.let { triggerSmartPlaylistBuild(it) }
                PlayerTab.RELATED -> loadRelatedSection(activeRelatedFilter)
                PlayerTab.LYRICS -> Unit
            }
        }

        btnSearchLyrics.setOnClickListener {
            val t = currentTrack ?: return@setOnClickListener
            minimizeToFloatingPopup()
            switchMainTab(MainTab.SEARCH)
            isWebSearchMode = false
            updateSearchModeUi()
            val q = "${t.title} ${t.artist} lyrics"
            searchInput.setText(q)
            executeSearch(q)
        }
    }

    private fun relatedChipPairs(): List<Pair<TextView, PlayerSectionType>> = listOf(
        relChipAll to PlayerSectionType.RECOMMENDED_FOR_YOU,
        relChipArtist to PlayerSectionType.MORE_FROM_THIS_ARTIST,
        relChipMusic to PlayerSectionType.RELATED_MUSIC,
        relChipMovies to PlayerSectionType.SIMILAR_MOVIES,
        relChipNatoks to PlayerSectionType.SIMILAR_NATOKS,
        relChipTrending to PlayerSectionType.TRENDING_NOW
    )

    private fun highlightRelatedSubChip(type: PlayerSectionType) {
        for ((tv, t) in relatedChipPairs()) {
            val active = (t == type)
            tv.setBackgroundResource(if (active) R.drawable.bg_chip_active else R.drawable.bg_chip_inactive)
            tv.setTextColor(if (active) Color.BLACK else Color.WHITE)
        }
    }

    private fun selectPlayerTab(tab: PlayerTab) {
        activePlayerTab = tab
        val tabs = listOf(
            playerTabUpNext to PlayerTab.UP_NEXT,
            playerTabRelated to PlayerTab.RELATED,
            playerTabLyrics to PlayerTab.LYRICS
        )
        for ((tv, t) in tabs) {
            val active = (t == tab)
            tv.setBackgroundResource(if (active) R.drawable.bg_chip_active else R.drawable.bg_chip_inactive)
            tv.setTextColor(if (active) Color.BLACK else Color.WHITE)
        }

        relatedSubChipsScroll.visibility = if (tab == PlayerTab.RELATED) View.VISIBLE else View.GONE
        playerLyricsBox.visibility = if (tab == PlayerTab.LYRICS) View.VISIBLE else View.GONE

        when (tab) {
            PlayerTab.UP_NEXT -> {
                if (smartUpNextQueue.isNotEmpty()) {
                    setPlayerFeedState(loading = false, errorMsg = null)
                    playerFeedAdapter.submitList(smartUpNextQueue.toList())
                } else {
                    setPlayerFeedState(loading = true, errorMsg = null)
                    playerFeedAdapter.submitList(emptyList())
                    currentTrack?.let { triggerSmartPlaylistBuild(it) }
                }
            }
            PlayerTab.RELATED -> {
                highlightRelatedSubChip(activeRelatedFilter)
                loadRelatedSection(activeRelatedFilter)
            }
            PlayerTab.LYRICS -> {
                setPlayerFeedState(loading = false, errorMsg = null)
                playerFeedAdapter.submitList(emptyList())
                val t = currentTrack
                txtPlayerLyrics.text = if (t != null) {
                    "Now Playing:\n${t.title}\n${t.artist}\n\nTap below to search lyrics videos and full lyrics."
                } else {
                    "Play a song to search lyrics."
                }
            }
        }
    }

    private fun setPlayerFeedState(loading: Boolean, errorMsg: String?) {
        playerFeedLoading.visibility = if (loading) View.VISIBLE else View.GONE
        if (errorMsg != null) {
            txtPlayerFeedError.text = errorMsg
            playerFeedError.visibility = View.VISIBLE
        } else {
            playerFeedError.visibility = View.GONE
        }
    }

    private fun loadRelatedSection(type: PlayerSectionType) {
        val anchor = currentTrack
        setPlayerFeedState(loading = true, errorMsg = null)
        playerFeedAdapter.submitList(emptyList())
        playerExecutor.execute {
            val tracks = LocalRecommendationEngine.fetchPlayerSection(
                context = this,
                type = type,
                anchorRaw = anchor,
                history = persistentHistory,
                favorites = savedTracks,
                continueWatching = continueWatchingList,
                scrapedRelated = relatedQueue
            )
            runOnUiThread {
                if (activePlayerTab != PlayerTab.RELATED || activeRelatedFilter != type) return@runOnUiThread
                if (tracks.isNotEmpty()) {
                    setPlayerFeedState(loading = false, errorMsg = null)
                    playerFeedAdapter.submitList(tracks)
                } else {
                    setPlayerFeedState(loading = false, errorMsg = "No videos found for ${type.title}.")
                }
            }
        }
    }

    private fun playTrack(
        track: TrackItem,
        addToSession: Boolean,
        openOverlay: Boolean,
        rebuildSmartMix: Boolean,
        startSec: Int = 0
    ) {
        isPlaybackDismissed = false
        isPlaying = false
        hasRetriedCurrentTrack = false
        currentPositionSec = startSec.toDouble()
        currentDurationSec = 0.0
        lastNotifPlaying = null
        lastUiSecond = -1
        lastUiDurSecond = -1
        pendingResizeRecoverRunnable?.let { uiHandler.removeCallbacks(it) }
        pendingSmartMixRunnable?.let { uiHandler.removeCallbacks(it) }
        uiHandler.removeCallbacks(pendingNotifRunnable)

        miniPlayerBar.visibility = View.VISIBLE
        currentTrack = track
        lastEndedVideoId = null
        isLiked = false
        btnLike.clearColorFilter()
        txtLikeLabel.text = "Like"

        if (addToSession) {
            if (sessionIndex < sessionBackStack.size - 1) {
                sessionBackStack.subList(sessionIndex + 1, sessionBackStack.size).clear()
            }
            sessionBackStack.add(track)
            sessionIndex = sessionBackStack.size - 1
        }

        if (!track.title.equals("Loading...", ignoreCase = true)) {
            recordPlayHistory(track)
        }

        updateTrackTexts(track)
        updateSaveButtonState()
        updatePlayPauseIcons(false)
        loadThumbnailInto(track.thumbnailUrl, miniThumb)
        loadThumbnailInto(track.highResThumbUrl, playerAlbumArt)

        playerSeekBar.progress = 0
        miniProgressBar.progress = 0
        fsSeekBar.progress = 0
        txtCurrentTime.text = "0:00"
        txtTotalTime.text = "0:00"
        fsCurrentTime.text = "0:00"
        fsTotalTime.text = "0:00"

        if (browseWebInitialized) browseWebView.onPause()

        if (openOverlay) {
            isInFloatingPopup = false
            nowPlayingOverlay.visibility = View.VISIBLE
        }
        applyVideoStageMode()
        playerUnifiedRecycler.scrollToPosition(0)
        activePlayerTab = PlayerTab.UP_NEXT
        selectPlayerTabUiOnly(PlayerTab.UP_NEXT)

        // Preventive WebView recycling every 6 tracks prevents Chromium MediaCodec & heap exhaustion!
        tracksPlayedOnCurrentWebView++
        if (playerWebView == null || tracksPlayedOnCurrentWebView >= 6) {
            recyclePlayerWebView()
            tracksPlayedOnCurrentWebView = 1
        }

        loadVideoUrlCleanly(track.videoId, startSec)

        if (rebuildSmartMix) {
            scheduleSmartPlaylistBuild(track)
        } else if (smartUpNextQueue.isNotEmpty()) {
            setPlayerFeedState(loading = false, errorMsg = null)
            playerFeedAdapter.submitList(smartUpNextQueue.toList())
        }
    }

    private fun selectPlayerTabUiOnly(tab: PlayerTab) {
        val tabs = listOf(
            playerTabUpNext to PlayerTab.UP_NEXT,
            playerTabRelated to PlayerTab.RELATED,
            playerTabLyrics to PlayerTab.LYRICS
        )
        for ((tv, t) in tabs) {
            val active = (t == tab)
            tv.setBackgroundResource(if (active) R.drawable.bg_chip_active else R.drawable.bg_chip_inactive)
            tv.setTextColor(if (active) Color.BLACK else Color.WHITE)
        }
        relatedSubChipsScroll.visibility = View.GONE
        playerLyricsBox.visibility = View.GONE
    }

    private fun scheduleSmartPlaylistBuild(track: TrackItem) {
        pendingSmartMixRunnable?.let { uiHandler.removeCallbacks(it) }
        txtMixBadge.text = "Loading Up Next..."
        setPlayerFeedState(loading = true, errorMsg = null)
        playerFeedAdapter.submitList(emptyList())

        val task = Runnable {
            if (!isFinishing && !isDestroyed && currentTrack?.videoId == track.videoId) {
                triggerSmartPlaylistBuild(track)
            }
        }
        pendingSmartMixRunnable = task
        uiHandler.postDelayed(task, 1600L)
    }

    private fun triggerSmartPlaylistBuild(track: TrackItem) {
        lastSmartMixVideoId = track.videoId
        txtMixBadge.text = "Loading Up Next..."
        if (activePlayerTab == PlayerTab.UP_NEXT) {
            setPlayerFeedState(loading = true, errorMsg = null)
        }

        playerExecutor.execute {
            val rawResult = SmartPlaylistFetcher.fetchPlaylist(track.videoId, track.title, track.artist)
            val topicFallback = if (rawResult.tracks.size < 8) {
                val enriched = SmartPlaylistFetcher.enrichTrack(track)
                val q = SmartPlaylistFetcher.buildSmartQuery(enriched.title, enriched.artist).second
                val isMusic = enriched.category == SmartPlaylistFetcher.ContentCategory.MUSIC.name
                SmartPlaylistFetcher.searchYouTube(q, setOf(track.videoId), 14, singleTrackOnly = isMusic)
            } else emptyList()
            val merged = SmartPlaylistFetcher.filterDuplicateSongTitles(
                track.title,
                (rawResult.tracks + topicFallback).distinctBy { it.videoId }.filter { it.videoId != track.videoId }
            ).take(24)
            val result = rawResult.copy(tracks = merged)
            if (result.tracks.isNotEmpty()) {
                LocalRecommendationEngine.indexIntoLocalCatalog(this, result.tracks)
            }
            runOnUiThread {
                if (currentTrack?.videoId != track.videoId) return@runOnUiThread

                if (result.detectedChannel.isNotBlank() &&
                    (currentTrack?.artist.isNullOrBlank() ||
                        currentTrack?.artist.equals("YT Player", true) ||
                        currentTrack?.artist.equals("YouTube", true))
                ) {
                    val updated = currentTrack!!.copy(artist = result.detectedChannel)
                    currentTrack = updated
                    updateTrackTexts(updated)
                    recordPlayHistory(updated)
                }

                if (result.tracks.isNotEmpty()) {
                    currentMixLabel = result.label
                    smartUpNextQueue.clear()
                    smartUpNextQueue.addAll(result.tracks)
                    txtMixBadge.text = "${result.label} (${result.tracks.size})"
                    if (activePlayerTab == PlayerTab.UP_NEXT) {
                        setPlayerFeedState(loading = false, errorMsg = null)
                        playerFeedAdapter.submitList(result.tracks)
                    }
                } else {
                    txtMixBadge.text = result.label
                    if (activePlayerTab == PlayerTab.UP_NEXT) {
                        setPlayerFeedState(loading = false, errorMsg = "Couldn't load suggestions. Tap Retry.")
                    }
                }
            }
        }
    }

    // ==================== HARDWARE-SAFE VIDEO STAGE (GPU-SCALED POPUP, ZERO bringToFront) ====================

    private fun setMediaStageHeight(heightPx: Int, weight: Float) {
        val lp = mediaStageContainer.layoutParams as LinearLayout.LayoutParams
        if (lp.height != heightPx || lp.weight != weight) {
            lp.height = heightPx
            lp.weight = weight
            mediaStageContainer.layoutParams = lp
        }
    }

    private fun updateStageLayoutSizeIfChanged(targetWidth: Int, targetHeight: Int) {
        if (lastStageLpWidth == targetWidth && lastStageLpHeight == targetHeight) return
        lastStageLpWidth = targetWidth
        lastStageLpHeight = targetHeight
        val lp = floatingVideoPopup.layoutParams as FrameLayout.LayoutParams
        lp.width = targetWidth
        lp.height = targetHeight
        lp.setMargins(0, 0, 0, 0)
        floatingVideoPopup.layoutParams = lp
    }

    private fun computePopupScaleAndBounds(): Triple<Float, Int, Int> {
        val fullW = if (rootFrame.width > 0) rootFrame.width else resources.displayMetrics.widthPixels
        val fullH = dpToPx(228)
        val scale = 0.50f
        val scaledW = (fullW * scale).toInt().coerceAtLeast(dpToPx(168))
        val scaledH = (fullH * scale).toInt().coerceAtLeast(dpToPx(104))
        return Triple(scale, scaledW, scaledH)
    }

    private fun applyVideoStageMode() {
        val hasTrack = currentTrack != null && !isPlaybackDismissed
        if (!hasTrack) {
            floatingVideoPopup.visibility = View.GONE
            popupControlsHost.visibility = View.GONE
            return
        }

        val normalH = dpToPx(228)

        when {
            isVideoFullscreen -> {
                updateStageLayoutSizeIfChanged(
                    FrameLayout.LayoutParams.MATCH_PARENT,
                    FrameLayout.LayoutParams.MATCH_PARENT
                )
                floatingVideoPopup.pivotX = 0f
                floatingVideoPopup.pivotY = 0f
                floatingVideoPopup.scaleX = 1f
                floatingVideoPopup.scaleY = 1f
                floatingVideoPopup.translationX = 0f
                floatingVideoPopup.translationY = 0f
                floatingVideoPopup.visibility = View.VISIBLE

                popupControlsHost.visibility = View.GONE
                normalVideoTouchOverlay.visibility = View.GONE
                btnToggleFullscreen.visibility = View.GONE
                fullscreenTouchCatcher.visibility = View.VISIBLE
            }

            isInFloatingPopup -> {
                // Keep exact MATCH_PARENT x 228dp layout size and GPU-scale down to 50%!
                // Zero WebView resize, zero MediaCodec reallocation, zero white box, zero pause!
                updateStageLayoutSizeIfChanged(FrameLayout.LayoutParams.MATCH_PARENT, normalH)
                val (scale, scaledW, scaledH) = computePopupScaleAndBounds()

                val rootW = if (rootFrame.width > 0) rootFrame.width else resources.displayMetrics.widthPixels
                val rootH = if (rootFrame.height > 0) rootFrame.height else resources.displayMetrics.heightPixels
                val maxX = (rootW - scaledW - dpToPx(10)).coerceAtLeast(dpToPx(8)).toFloat()
                val maxY = (rootH - scaledH - dpToPx(128)).coerceAtLeast(dpToPx(60)).toFloat()
                if (savedPopupX < 0f || savedPopupY < 0f) {
                    savedPopupX = maxX
                    savedPopupY = maxY
                }
                val px = savedPopupX.coerceIn(dpToPx(6).toFloat(), maxX)
                val py = savedPopupY.coerceIn(dpToPx(56).toFloat(), maxY)

                floatingVideoPopup.pivotX = 0f
                floatingVideoPopup.pivotY = 0f
                floatingVideoPopup.scaleX = scale
                floatingVideoPopup.scaleY = scale
                floatingVideoPopup.translationX = px
                floatingVideoPopup.translationY = py
                floatingVideoPopup.visibility = View.VISIBLE

                // Position crisp 1:1 native popupControlsHost directly on top of the GPU-scaled video
                val clp = popupControlsHost.layoutParams as FrameLayout.LayoutParams
                if (clp.width != scaledW || clp.height != scaledH) {
                    clp.width = scaledW
                    clp.height = scaledH
                    popupControlsHost.layoutParams = clp
                }
                popupControlsHost.translationX = px
                popupControlsHost.translationY = py
                popupControlsHost.visibility = View.VISIBLE

                normalVideoTouchOverlay.visibility = View.GONE
                btnToggleFullscreen.visibility = View.GONE
                fullscreenTouchCatcher.visibility = View.GONE
                fullscreenControlsOverlay.visibility = View.GONE
            }

            nowPlayingOverlay.visibility == View.VISIBLE && isSongMode -> {
                // Keep full 228dp hardware surface attached offscreen (translationX = -10000f) — ZERO resize or bringToFront!
                updateStageLayoutSizeIfChanged(FrameLayout.LayoutParams.MATCH_PARENT, normalH)
                floatingVideoPopup.pivotX = 0f
                floatingVideoPopup.pivotY = 0f
                floatingVideoPopup.scaleX = 1f
                floatingVideoPopup.scaleY = 1f
                floatingVideoPopup.translationX = -10000f
                floatingVideoPopup.translationY = 0f
                floatingVideoPopup.visibility = View.VISIBLE

                popupControlsHost.visibility = View.GONE
                normalVideoTouchOverlay.visibility = View.GONE
                btnToggleFullscreen.visibility = View.GONE
                fullscreenTouchCatcher.visibility = View.GONE
                fullscreenControlsOverlay.visibility = View.GONE
            }

            nowPlayingOverlay.visibility == View.VISIBLE -> {
                val topOffset = if (playerTopBar.height > 0) playerTopBar.height else dpToPx(48)
                updateStageLayoutSizeIfChanged(FrameLayout.LayoutParams.MATCH_PARENT, normalH)
                floatingVideoPopup.pivotX = 0f
                floatingVideoPopup.pivotY = 0f
                floatingVideoPopup.scaleX = 1f
                floatingVideoPopup.scaleY = 1f
                floatingVideoPopup.translationX = 0f
                floatingVideoPopup.translationY = topOffset.toFloat()
                floatingVideoPopup.visibility = View.VISIBLE

                popupControlsHost.visibility = View.GONE
                fullscreenTouchCatcher.visibility = View.GONE
                fullscreenControlsOverlay.visibility = View.GONE
                normalVideoTouchOverlay.visibility = View.VISIBLE
                btnToggleFullscreen.setImageResource(R.drawable.ic_fullscreen)
                btnToggleFullscreen.visibility = View.VISIBLE
            }

            else -> {
                floatingVideoPopup.visibility = View.GONE
                popupControlsHost.visibility = View.GONE
            }
        }
    }

    private fun setSongMode(songMode: Boolean) {
        isSongMode = songMode
        if (songMode) {
            if (isVideoFullscreen) exitVideoFullscreen()
            btnModeSong.setBackgroundResource(R.drawable.bg_toggle_selected)
            btnModeSong.setTextColor(Color.WHITE)
            btnModeVideo.background = null
            btnModeVideo.setTextColor(Color.parseColor("#BBBBBB"))
            songArtContainer.visibility = View.VISIBLE
            setMediaStageHeight(dpToPx(228), 0f)
        } else {
            btnModeVideo.setBackgroundResource(R.drawable.bg_toggle_selected)
            btnModeVideo.setTextColor(Color.WHITE)
            btnModeSong.background = null
            btnModeSong.setTextColor(Color.parseColor("#BBBBBB"))
            songArtContainer.visibility = View.GONE
            if (!isVideoFullscreen) {
                setMediaStageHeight(dpToPx(228), 0f)
            }
        }
        applyVideoStageMode()
    }

    private fun enterVideoFullscreen() {
        if (isVideoFullscreen) return
        pendingFullscreenWasPlaying = isPlaying
        if (isSongMode) setSongMode(false)
        isInFloatingPopup = false
        isVideoFullscreen = true
        nowPlayingOverlay.visibility = View.VISIBLE
        playerTopBar.visibility = View.GONE
        playerUnifiedRecycler.visibility = View.GONE
        setMediaStageHeight(0, 1f)

        applyVideoStageMode()
        showFsControlsTemporarily()

        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        hideSystemBars()
        scheduleResizeRecovery(resumePlayback = pendingFullscreenWasPlaying)
    }

    private fun exitVideoFullscreen() {
        if (!isVideoFullscreen) return
        pendingFullscreenWasPlaying = isPlaying
        isVideoFullscreen = false
        uiHandler.removeCallbacks(hideFsControlsRunnable)
        fullscreenTouchCatcher.visibility = View.GONE
        fullscreenControlsOverlay.visibility = View.GONE

        playerTopBar.visibility = View.VISIBLE
        playerUnifiedRecycler.visibility = View.VISIBLE
        setMediaStageHeight(dpToPx(228), 0f)

        window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
        showSystemBars()
        applyVideoStageMode()
        scheduleResizeRecovery(resumePlayback = pendingFullscreenWasPlaying)
    }

    private fun showFsControlsTemporarily() {
        fullscreenControlsOverlay.visibility = View.VISIBLE
        uiHandler.removeCallbacks(hideFsControlsRunnable)
        uiHandler.postDelayed(hideFsControlsRunnable, 3500)
    }

    private fun seekToSeconds(sec: Double) {
        evalPlayerJs("(function(){ if(window.__ytSeek){ window.__ytSeek($sec); } else { const v=document.querySelector('video'); if(v){ v.currentTime=$sec; } } })();")
    }

    private fun seekRelative(deltaSeconds: Int) {
        val target = (currentPositionSec + deltaSeconds).coerceAtLeast(0.0)
        val clamped = if (currentDurationSec > 0) target.coerceAtMost(currentDurationSec) else target
        currentPositionSec = clamped
        seekToSeconds(clamped)
    }

    private fun scheduleResizeRecovery(resumePlayback: Boolean) {
        pendingResizeRecoverRunnable?.let { uiHandler.removeCallbacks(it) }
        val run = Runnable {
            if (isFinishing || isDestroyed || currentTrack == null || isPlaybackDismissed) return@Runnable
            applyVideoStageMode()
            val shouldPlay = if (resumePlayback) "true" else "false"
            evalPlayerJs("if(window.__ytRecoverAfterResize){ window.__ytRecoverAfterResize($shouldPlay); }")
        }
        pendingResizeRecoverRunnable = run
        uiHandler.postDelayed(run, 520L)
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        applyVideoStageMode()
        scheduleResizeRecovery(resumePlayback = pendingFullscreenWasPlaying || isPlaying)
    }

    private fun playNextTrack() {
        if (sessionIndex < sessionBackStack.size - 1) {
            sessionIndex++
            playTrack(sessionBackStack[sessionIndex], addToSession = false, openOverlay = false, rebuildSmartMix = false)
            return
        }
        val source = if (smartUpNextQueue.isNotEmpty()) smartUpNextQueue else relatedQueue
        if (source.isNotEmpty()) {
            val next = if (isShuffleOn) {
                source.removeAt((0 until source.size).random())
            } else {
                source.removeAt(0)
            }
            val shouldRebuild = smartUpNextQueue.size <= 2
            playTrack(next, addToSession = true, openOverlay = false, rebuildSmartMix = shouldRebuild)
        } else {
            Toast.makeText(this, "Loading next playlist tracks...", Toast.LENGTH_SHORT).show()
            currentTrack?.let { triggerSmartPlaylistBuild(it) }
        }
    }

    private fun playPreviousTrack() {
        if (sessionIndex > 0) {
            sessionIndex--
            playTrack(sessionBackStack[sessionIndex], addToSession = false, openOverlay = false, rebuildSmartMix = false)
        } else {
            seekToSeconds(0.0)
        }
    }

    private fun togglePlayPause() {
        if (currentTrack == null) return
        evalPlayerJs("(function(){ if(window.__ytTogglePlayPause){ window.__ytTogglePlayPause(); } else { const v=document.querySelector('video'); if(v){ if(v.paused){ v.play(); } else { v.pause(); } } } })();")
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun setupFloatingPopupDragAndTap() {
        var downRawX = 0f
        var downRawY = 0f
        var dX = 0f
        var dY = 0f
        var isDragging = false
        val touchSlop = dpToPx(8).toFloat()

        popupDragOverlay.setOnTouchListener { _, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downRawX = event.rawX
                    downRawY = event.rawY
                    dX = popupControlsHost.translationX - event.rawX
                    dY = popupControlsHost.translationY - event.rawY
                    isDragging = false
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val movedX = kotlin.math.abs(event.rawX - downRawX)
                    val movedY = kotlin.math.abs(event.rawY - downRawY)
                    if (movedX > touchSlop || movedY > touchSlop) isDragging = true
                    if (isDragging) {
                        val maxX = (rootFrame.width - popupControlsHost.width).coerceAtLeast(0).toFloat()
                        val maxY = (rootFrame.height - popupControlsHost.height - dpToPx(64)).coerceAtLeast(0).toFloat()
                        val newX = (event.rawX + dX).coerceIn(0f, maxX)
                        val newY = (event.rawY + dY).coerceIn(dpToPx(48).toFloat(), maxY)
                        popupControlsHost.translationX = newX
                        popupControlsHost.translationY = newY
                        floatingVideoPopup.translationX = newX
                        floatingVideoPopup.translationY = newY
                        savedPopupX = newX
                        savedPopupY = newY
                    }
                    true
                }
                MotionEvent.ACTION_UP -> {
                    if (!isDragging) expandFromFloatingPopup()
                    true
                }
                else -> false
            }
        }
    }

    private fun minimizeToFloatingPopup() {
        if (currentTrack == null) {
            nowPlayingOverlay.visibility = View.GONE
            floatingVideoPopup.visibility = View.GONE
            popupControlsHost.visibility = View.GONE
            return
        }
        val wasPlaying = isPlaying
        if (isVideoFullscreen) exitVideoFullscreen()
        nowPlayingOverlay.visibility = View.GONE
        isInFloatingPopup = true
        applyVideoStageMode()
        // Keep audio/video smoothly playing with zero interruption
        if (wasPlaying) {
            uiHandler.postDelayed({
                if (isInFloatingPopup && !isPlaybackDismissed) {
                    evalPlayerJs("if(window.__ytRecoverAfterResize){ window.__ytRecoverAfterResize(true); }")
                }
            }, 180L)
        }
    }

    private fun expandFromFloatingPopup() {
        if (currentTrack == null) return
        val wasPlaying = isPlaying
        isInFloatingPopup = false
        nowPlayingOverlay.visibility = View.VISIBLE
        applyVideoStageMode()
        if (wasPlaying) {
            uiHandler.postDelayed({
                if (!isInFloatingPopup && !isPlaybackDismissed) {
                    evalPlayerJs("if(window.__ytRecoverAfterResize){ window.__ytRecoverAfterResize(true); }")
                }
            }, 180L)
        }
    }

    private fun stopPlaybackAndDismiss() {
        isPlaybackDismissed = true
        lastNotifPlaying = null
        isPlaying = false
        isInFloatingPopup = false
        pendingResizeRecoverRunnable?.let { uiHandler.removeCallbacks(it) }
        pendingSmartMixRunnable?.let { uiHandler.removeCallbacks(it) }
        pendingTrackLoadRunnable?.let { uiHandler.removeCallbacks(it) }
        pendingWatchdogRunnable?.let { uiHandler.removeCallbacks(it) }
        uiHandler.removeCallbacks(pendingNotifRunnable)
        if (isVideoFullscreen) exitVideoFullscreen()

        evalPlayerJs("if(window.__ytTeardown){ window.__ytTeardown(); }")
        try {
            playerWebView?.stopLoading()
            playerWebView?.loadUrl("about:blank")
        } catch (_: Exception) {
        }

        currentTrack = null
        videoBufferingSpinner.visibility = View.GONE
        floatingVideoPopup.visibility = View.GONE
        popupControlsHost.visibility = View.GONE
        nowPlayingOverlay.visibility = View.GONE
        miniProgressBar.progress = 0
        miniTitle.text = "Nothing is playing"
        miniArtist.text = "Tap any song or video to play"
        updatePlayPauseIcons(false)

        val stopIntent = Intent(this, MediaPlaybackService::class.java).apply {
            action = MediaPlaybackService.ACTION_STOP
        }
        try {
            startService(stopIntent)
        } catch (_: Exception) {
            stopService(Intent(this, MediaPlaybackService::class.java))
        }
        getSystemService(NotificationManager::class.java)?.cancel(MediaPlaybackService.NOTIFICATION_ID)
    }

    private fun closeAppCompletely() {
        stopPlaybackAndDismiss()
        stopService(Intent(this, MediaPlaybackService::class.java))
        finishAndRemoveTask()
    }

    // ==================== NOTIFICATION ====================

    private fun updatePlaybackNotification(title: String, artist: String, playing: Boolean) {
        val intent = Intent(this, MediaPlaybackService::class.java).apply {
            action = MediaPlaybackService.ACTION_UPDATE
            putExtra(MediaPlaybackService.EXTRA_TITLE, title)
            putExtra(MediaPlaybackService.EXTRA_ARTIST, artist)
            putExtra(MediaPlaybackService.EXTRA_IS_PLAYING, playing)
        }
        try {
            if (playing && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                intent.putExtra(MediaPlaybackService.EXTRA_FROM_FGS, true)
                ContextCompat.startForegroundService(this, intent)
            } else {
                intent.putExtra(MediaPlaybackService.EXTRA_FROM_FGS, false)
                startService(intent)
            }
        } catch (_: Exception) {
        }
    }

    private fun setupNotificationBridge() {
        MediaPlaybackService.onControlAction = { action ->
            runOnUiThread {
                when (action) {
                    MediaPlaybackService.ACTION_PLAY_PAUSE -> togglePlayPause()
                    MediaPlaybackService.ACTION_NEXT -> playNextTrack()
                    MediaPlaybackService.ACTION_PREV -> playPreviousTrack()
                    MediaPlaybackService.ACTION_STOP -> stopPlaybackAndDismiss()
                }
            }
        }
    }

    private fun requestNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED
            ) {
                ActivityCompat.requestPermissions(
                    this,
                    arrayOf(Manifest.permission.POST_NOTIFICATIONS),
                    2001
                )
            }
        }
    }

    // ==================== PERSISTENCE & SHARED INTENT ====================

    private fun recordPlayHistory(track: TrackItem) {
        persistentHistory.removeAll { it.videoId == track.videoId }
        persistentHistory.add(0, track)
        if (persistentHistory.size > 100) {
            persistentHistory.subList(100, persistentHistory.size).clear()
        }
        persistList("play_history", persistentHistory)
        runIo { LocalRecommendationEngine.indexIntoLocalCatalog(this, listOf(track)) }
        if (activeMainTab == MainTab.LIBRARY && activeLibraryTab == LibraryTab.HISTORY) {
            refreshLibraryView()
        }
    }

    private fun updateTrackTexts(track: TrackItem) {
        miniTitle.text = track.title
        miniArtist.text = track.artist
        playerTitle.text = track.title
        playerArtist.text = track.artist
        fsTitle.text = track.title
    }

    private fun updatePlayPauseIcons(playing: Boolean) {
        if (lastIconPlaying == playing) return
        lastIconPlaying = playing
        iconPlayPauseCircle.setImageResource(if (playing) R.drawable.ic_pause else R.drawable.ic_play)
        miniPlayPause.setImageResource(if (playing) R.drawable.ic_pause_white else R.drawable.ic_play_white)
        btnFsPlayPause.setImageResource(if (playing) R.drawable.ic_pause_white else R.drawable.ic_play_white)
        btnPopupPlayPause.setImageResource(if (playing) R.drawable.ic_pause_white else R.drawable.ic_play_white)
    }

    private fun updateSaveButtonState() {
        val saved = currentTrack != null && savedTracks.any { it.videoId == currentTrack!!.videoId }
        txtSaveLabel.text = if (saved) "Saved" else "Save"
    }

    private fun saveTrackToLibrary(track: TrackItem, silent: Boolean) {
        if (savedTracks.none { it.videoId == track.videoId }) {
            savedTracks.add(0, track)
            persistList("saved_tracks", savedTracks)
            runIo { LocalRecommendationEngine.indexIntoLocalCatalog(this, listOf(track)) }
            if (activeMainTab == MainTab.LIBRARY) refreshLibraryView()
            updateSaveButtonState()
            if (!silent) Toast.makeText(this, "Saved to Library", Toast.LENGTH_SHORT).show()
        }
    }

    private fun persistList(key: String, list: List<TrackItem>) {
        val snapshot = list.toList()
        runIo {
            val arr = JSONArray()
            for (t in snapshot) {
                val obj = JSONObject()
                obj.put("id", t.videoId)
                obj.put("title", t.title)
                obj.put("artist", t.artist)
                obj.put("pos", t.lastPositionSec)
                obj.put("dur", t.durationSec)
                obj.put("ts", t.lastPlayedAt)
                arr.put(obj)
            }
            getSharedPreferences("yt_player_prefs", Context.MODE_PRIVATE)
                .edit()
                .putString(key, arr.toString())
                .apply()
        }
    }

    private fun loadPersistedLists() {
        loadListInto("saved_tracks", savedTracks)
        loadListInto("play_history", persistentHistory)
        loadListInto("continue_watching", continueWatchingList)
    }

    private fun loadListInto(key: String, target: MutableList<TrackItem>) {
        val raw = getSharedPreferences("yt_player_prefs", Context.MODE_PRIVATE)
            .getString(key, null) ?: return
        try {
            val arr = JSONArray(raw)
            target.clear()
            for (i in 0 until arr.length()) {
                val obj = arr.getJSONObject(i)
                target.add(
                    TrackItem(
                        videoId = obj.getString("id"),
                        title = obj.getString("title"),
                        artist = obj.getString("artist"),
                        lastPositionSec = obj.optInt("pos", 0),
                        durationSec = obj.optInt("dur", 0),
                        lastPlayedAt = obj.optLong("ts", 0L)
                    )
                )
            }
        } catch (_: Exception) {
        }
    }

    private fun updateContinueWatchingProgress(track: TrackItem, posSec: Int, durSec: Int) {
        val pct = ((posSec.toDouble() / durSec.toDouble()) * 100.0).toInt()
        continueWatchingList.removeAll { it.videoId == track.videoId }
        if (pct in 3..91) {
            continueWatchingList.add(
                0,
                track.copy(
                    lastPositionSec = posSec,
                    durationSec = durSec,
                    lastPlayedAt = System.currentTimeMillis()
                )
            )
            if (continueWatchingList.size > 20) {
                continueWatchingList.subList(20, continueWatchingList.size).clear()
            }
        }
        persistList("continue_watching", continueWatchingList)
    }

    private fun handleSharedIntent(intent: Intent?): Boolean {
        if (intent?.action == Intent.ACTION_SEND && intent.type == "text/plain") {
            val sharedText = intent.getStringExtra(Intent.EXTRA_TEXT)?.trim()
            if (!sharedText.isNullOrBlank()) {
                val videoId = extractVideoId(sharedText)
                if (videoId != null) {
                    playTrack(TrackItem(videoId, "Loading...", "YT Player"), true, true, true)
                } else {
                    switchMainTab(MainTab.SEARCH)
                    searchInput.setText(sharedText)
                    executeSearch(sharedText)
                }
                return true
            }
        }
        return false
    }

    private fun setupBackNavigation() {
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                when {
                    customView != null -> playerWebView?.webChromeClient?.onHideCustomView()
                    isVideoFullscreen -> exitVideoFullscreen()
                    nowPlayingOverlay.visibility == View.VISIBLE -> minimizeToFloatingPopup()
                    activeMainTab == MainTab.SEARCH && isWebSearchMode && browseWebInitialized && browseWebView.canGoBack() -> {
                        browseWebView.goBack()
                    }
                    activeMainTab != MainTab.HOME -> switchMainTab(MainTab.HOME)
                    else -> {
                        isEnabled = false
                        onBackPressedDispatcher.onBackPressed()
                    }
                }
            }
        })
    }

    // ==================== OPTIMIZED THUMBNAIL LOADER ====================

    private fun loadThumbnailInto(urlStr: String, target: ImageView) {
        target.tag = urlStr
        imageCache.get(urlStr)?.let {
            target.setImageBitmap(it)
            return
        }
        val waiting = pendingThumbs[urlStr]
        if (waiting != null) {
            waiting.add(target)
            return
        }
        val targets = CopyOnWriteArrayList<ImageView>().apply { add(target) }
        pendingThumbs[urlStr] = targets
        try {
            imageExecutor.execute {
                val bmp = fetchThumbBitmap(urlStr, targets)
                runOnUiThread {
                    pendingThumbs.remove(urlStr)
                    if (bmp != null) {
                        imageCache.put(urlStr, bmp)
                        for (t in targets) {
                            if (t.tag == urlStr) t.setImageBitmap(bmp)
                        }
                    }
                }
            }
        } catch (_: Exception) {
            pendingThumbs.remove(urlStr)
        }
    }

    private fun thumbFile(urlStr: String): java.io.File {
        val digest = java.security.MessageDigest.getInstance("MD5").digest(urlStr.toByteArray())
        val name = digest.joinToString("") { "%02x".format(it) }
        return java.io.File(thumbDiskDir, name)
    }

    private fun decodeSampledBitmap(bytes: ByteArray, reqW: Int = 480, reqH: Int = 270): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        var sample = 1
        while (bounds.outWidth / (sample * 2) >= reqW && bounds.outHeight / (sample * 2) >= reqH) {
            sample *= 2
        }
        val opts = BitmapFactory.Options().apply {
            inSampleSize = sample
            inPreferredConfig = Bitmap.Config.RGB_565
        }
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
    }

    private fun trimThumbDiskCacheIfNeeded() {
        if (++thumbWritesSinceTrim < 25) return
        thumbWritesSinceTrim = 0
        try {
            val files = thumbDiskDir.listFiles() ?: return
            if (files.size <= 150) return
            files.sortBy { it.lastModified() }
            val toDelete = files.size - 120
            for (i in 0 until toDelete) {
                files[i].delete()
            }
        } catch (_: Exception) {
        }
    }

    private fun fetchThumbBitmap(urlStr: String, targets: List<ImageView>): Bitmap? {
        val file = thumbFile(urlStr)
        try {
            if (file.exists() && file.length() > 0) {
                val cachedBytes = file.readBytes()
                decodeSampledBitmap(cachedBytes)?.let { return it }
                file.delete()
            }
        } catch (_: Exception) {
        }
        if (targets.none { it.tag == urlStr }) return null
        var conn: HttpURLConnection? = null
        return try {
            conn = URL(urlStr).openConnection() as HttpURLConnection
            conn.connectTimeout = 5000
            conn.readTimeout = 5000
            val bytes = conn.inputStream.use { it.readBytes() }
            try {
                file.writeBytes(bytes)
                trimThumbDiskCacheIfNeeded()
            } catch (_: Exception) {
            }
            decodeSampledBitmap(bytes)
        } catch (_: Exception) {
            null
        } finally {
            conn?.disconnect()
        }
    }

    // ==================== UTILITIES ====================

    private fun dpToPx(dp: Int): Int = (dp * resources.displayMetrics.density).toInt()

    private fun formatTime(totalSeconds: Int): String {
        val mins = totalSeconds / 60
        val secs = totalSeconds % 60
        return String.format("%d:%02d", mins, secs)
    }

    private fun hideSystemBars() {
        val controller = WindowCompat.getInsetsController(window, window.decorView)
        controller.systemBarsBehavior =
            WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        controller.hide(WindowInsetsCompat.Type.systemBars())
    }

    private fun showSystemBars() {
        val controller = WindowCompat.getInsetsController(window, window.decorView)
        controller.show(WindowInsetsCompat.Type.systemBars())
    }

    private fun hideKeyboard() {
        try {
            val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager ?: return
            val token = currentFocus?.windowToken ?: searchInput.windowToken ?: window.decorView.windowToken
            if (token != null) {
                imm.hideSoftInputFromWindow(token, 0)
            }
        } catch (_: Exception) {
        }
    }

    private fun extractVideoId(input: String): String? {
        val pattern = Pattern.compile(
            "(?:youtube\\.com/(?:watch\\?v=|embed/|shorts/)|youtu\\.be/)([a-zA-Z0-9_-]{11})"
        )
        val matcher = pattern.matcher(input)
        return if (matcher.find()) matcher.group(1) else null
    }
}
