package com.example.adfreeyt

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.support.v4.media.MediaMetadataCompat
import android.support.v4.media.session.MediaSessionCompat
import android.support.v4.media.session.PlaybackStateCompat
import androidx.core.app.NotificationCompat
import androidx.media.app.NotificationCompat as MediaNotificationCompat

class MediaPlaybackService : Service() {

    companion object {
        const val CHANNEL_ID = "yt_player_music_channel"
        const val NOTIFICATION_ID = 1001

        const val ACTION_UPDATE = "com.example.adfreeyt.ACTION_UPDATE"
        const val ACTION_PREV = "com.example.adfreeyt.ACTION_PREV"
        const val ACTION_PLAY_PAUSE = "com.example.adfreeyt.ACTION_PLAY_PAUSE"
        const val ACTION_NEXT = "com.example.adfreeyt.ACTION_NEXT"
        const val ACTION_STOP = "com.example.adfreeyt.ACTION_STOP"

        const val EXTRA_TITLE = "extra_title"
        const val EXTRA_ARTIST = "extra_artist"
        const val EXTRA_IS_PLAYING = "extra_is_playing"
        const val EXTRA_FROM_FGS = "extra_from_fgs"

        var onControlAction: ((String) -> Unit)? = null
    }

    private var currentTitle = "YT Player"
    private var currentArtist = "Playing in background"
    private var isPlaying = false
    private var isForegroundActive = false
    private var mediaSession: MediaSessionCompat? = null

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
        mediaSession = MediaSessionCompat(this, "YTPlayerSession").apply {
            setCallback(object : MediaSessionCompat.Callback() {
                override fun onPlay() {
                    if (!isPlaying) onControlAction?.invoke(ACTION_PLAY_PAUSE)
                }

                override fun onPause() {
                    if (isPlaying) onControlAction?.invoke(ACTION_PLAY_PAUSE)
                }

                override fun onSkipToNext() {
                    onControlAction?.invoke(ACTION_NEXT)
                }

                override fun onSkipToPrevious() {
                    onControlAction?.invoke(ACTION_PREV)
                }

                override fun onStop() {
                    onControlAction?.invoke(ACTION_STOP)
                    dismissServiceAndNotification()
                }
            })
            isActive = true
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val startedViaFgs = intent?.getBooleanExtra(EXTRA_FROM_FGS, false) == true
        when (intent?.action) {
            ACTION_PREV -> {
                if (startedViaFgs) promoteForegroundSafe(buildNotification())
                onControlAction?.invoke(ACTION_PREV)
            }
            ACTION_PLAY_PAUSE -> {
                isPlaying = !isPlaying
                onControlAction?.invoke(ACTION_PLAY_PAUSE)
                updateNotificationState(forceForegroundFirst = startedViaFgs)
            }
            ACTION_NEXT -> {
                if (startedViaFgs) promoteForegroundSafe(buildNotification())
                onControlAction?.invoke(ACTION_NEXT)
            }
            ACTION_STOP -> {
                if (startedViaFgs) promoteForegroundSafe(buildNotification())
                onControlAction?.invoke(ACTION_STOP)
                dismissServiceAndNotification()
                return START_NOT_STICKY
            }
            else -> {
                intent?.getStringExtra(EXTRA_TITLE)?.takeIf { it.isNotBlank() }?.let {
                    currentTitle = it
                }
                intent?.getStringExtra(EXTRA_ARTIST)?.takeIf { it.isNotBlank() }?.let {
                    currentArtist = it
                }
                if (intent?.hasExtra(EXTRA_IS_PLAYING) == true) {
                    isPlaying = intent.getBooleanExtra(EXTRA_IS_PLAYING, true)
                }
                updateNotificationState(forceForegroundFirst = startedViaFgs)
            }
        }
        return START_NOT_STICKY
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        onControlAction?.invoke(ACTION_STOP)
        dismissServiceAndNotification()
        super.onTaskRemoved(rootIntent)
    }

    override fun onDestroy() {
        try {
            mediaSession?.isActive = false
            mediaSession?.release()
            mediaSession = null
        } catch (_: Exception) {
        }
        super.onDestroy()
    }

    private fun promoteForegroundSafe(notification: Notification) {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startForeground(
                    NOTIFICATION_ID,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
                )
            } else {
                startForeground(NOTIFICATION_ID, notification)
            }
            isForegroundActive = true
        } catch (_: Exception) {
        }
    }

    private fun dismissServiceAndNotification() {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                stopForeground(STOP_FOREGROUND_REMOVE)
            } else {
                @Suppress("DEPRECATION")
                stopForeground(true)
            }
        } catch (_: Exception) {
        }
        isForegroundActive = false
        getSystemService(NotificationManager::class.java)?.cancel(NOTIFICATION_ID)
        stopSelf()
    }

    private fun updateMediaSessionMetadata() {
        val session = mediaSession ?: return
        try {
            session.setMetadata(
                MediaMetadataCompat.Builder()
                    .putString(MediaMetadataCompat.METADATA_KEY_TITLE, currentTitle)
                    .putString(MediaMetadataCompat.METADATA_KEY_ARTIST, currentArtist)
                    .build()
            )
            val state = if (isPlaying) {
                PlaybackStateCompat.STATE_PLAYING
            } else {
                PlaybackStateCompat.STATE_PAUSED
            }
            val actions = PlaybackStateCompat.ACTION_PLAY or
                PlaybackStateCompat.ACTION_PAUSE or
                PlaybackStateCompat.ACTION_PLAY_PAUSE or
                PlaybackStateCompat.ACTION_SKIP_TO_NEXT or
                PlaybackStateCompat.ACTION_SKIP_TO_PREVIOUS or
                PlaybackStateCompat.ACTION_STOP
            session.setPlaybackState(
                PlaybackStateCompat.Builder()
                    .setActions(actions)
                    .setState(state, PlaybackStateCompat.PLAYBACK_POSITION_UNKNOWN, if (isPlaying) 1f else 0f)
                    .build()
            )
        } catch (_: Exception) {
        }
    }

    private fun updateNotificationState(forceForegroundFirst: Boolean = false) {
        updateMediaSessionMetadata()
        val notification = buildNotification()
        if (isPlaying) {
            promoteForegroundSafe(notification)
        } else {
            if (forceForegroundFirst && !isForegroundActive) {
                promoteForegroundSafe(notification)
            }
            if (isForegroundActive) {
                try {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                        stopForeground(STOP_FOREGROUND_DETACH)
                    } else {
                        @Suppress("DEPRECATION")
                        stopForeground(false)
                    }
                } catch (_: Exception) {
                }
                isForegroundActive = false
            }
            try {
                getSystemService(NotificationManager::class.java)?.notify(NOTIFICATION_ID, notification)
            } catch (_: Exception) {
            }
        }
    }

    private fun buildNotification(): Notification {
        val openAppIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val contentPendingIntent = PendingIntent.getActivity(
            this,
            0,
            openAppIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val prevPending = servicePendingIntent(ACTION_PREV, 1)
        val playPausePending = servicePendingIntent(ACTION_PLAY_PAUSE, 2)
        val nextPending = servicePendingIntent(ACTION_NEXT, 3)
        val stopPending = servicePendingIntent(ACTION_STOP, 4)

        val playPauseIcon = if (isPlaying) {
            android.R.drawable.ic_media_pause
        } else {
            android.R.drawable.ic_media_play
        }
        val playPauseLabel = if (isPlaying) "Pause" else "Play"

        val mediaStyle = MediaNotificationCompat.MediaStyle()
            .setShowActionsInCompactView(0, 1, 2)
            .setShowCancelButton(true)
            .setCancelButtonIntent(stopPending)
        mediaSession?.sessionToken?.let { mediaStyle.setMediaSession(it) }

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_media_play)
            .setContentTitle(currentTitle)
            .setContentText(currentArtist)
            .setContentIntent(contentPendingIntent)
            .setDeleteIntent(stopPending)
            .setOngoing(isPlaying)
            .setOnlyAlertOnce(true)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .addAction(android.R.drawable.ic_media_previous, "Previous", prevPending)
            .addAction(playPauseIcon, playPauseLabel, playPausePending)
            .addAction(android.R.drawable.ic_media_next, "Next", nextPending)
            .addAction(android.R.drawable.ic_menu_close_clear_cancel, "Close", stopPending)
            .setStyle(mediaStyle)
            .build()
    }

    private fun servicePendingIntent(action: String, requestCode: Int): PendingIntent {
        val intent = Intent(this, MediaPlaybackService::class.java).apply {
            this.action = action
        }
        return PendingIntent.getService(
            this,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "YT Player Playback",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Controls for background playback"
                setShowBadge(false)
            }
            val manager = getSystemService(NotificationManager::class.java)
            manager?.createNotificationChannel(channel)
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
