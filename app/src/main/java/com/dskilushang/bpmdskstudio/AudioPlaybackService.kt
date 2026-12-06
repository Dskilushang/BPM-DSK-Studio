package com.dskilushang.bpmdskstudio

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.media.MediaMetadata
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import com.dskilushang.bpmdskstudio.audio.AudioBridge
import com.dskilushang.bpmdskstudio.diagnostics.DiagnosticJournal

/**
 * Owns the Android media session while JUCE performs all decoding and mixing.
 * The session exposes the active deck to lock-screen and notification controls.
 */
class AudioPlaybackService : Service() {
    private var mediaSession: MediaSession? = null
    private var sessionActivityIntent: PendingIntent? = null
    private var activeDeck = 0
    private var activeTitle = "BPM-DSK Studio Pro"
    private val handler = Handler(Looper.getMainLooper())

    private val refreshTask = object : Runnable {
        override fun run() {
            refreshPlaybackState()
            updateNotification()
            handler.postDelayed(this, 1000)
        }
    }

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
        createMediaSession()
        handler.post(refreshTask)
        DiagnosticJournal.write("INFO", "AudioPlaybackService créé avec MediaSession.")
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                DiagnosticJournal.write("INFO", "Arrêt demandé pour AudioPlaybackService.")
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_MEDIA_PLAY_PAUSE -> {
                if (AudioBridge.nativeIsDeckPlaying(activeDeck)) pauseActiveDeck() else playActiveDeck()
            }
            ACTION_MEDIA_STOP -> {
                AudioBridge.nativeStopDeck(activeDeck)
                refreshPlaybackState()
                updateNotification()
            }
            else -> {
                activeDeck = intent?.getIntExtra(EXTRA_DECK_INDEX, activeDeck)?.coerceIn(0, 1) ?: activeDeck
                activeTitle = intent?.getStringExtra(EXTRA_TRACK_TITLE)?.takeIf { it.isNotBlank() } ?: activeTitle
                publishMetadata()
                startForeground(NOTIFICATION_ID, buildNotification())
                refreshPlaybackState()
                DiagnosticJournal.write("INFO", "Service mediaPlayback au premier plan avec session média · Deck ${if (activeDeck == 0) "A" else "B"}.")
            }
        }
        return START_STICKY
    }

    private fun createMediaSession() {
        val session = MediaSession(this, "BPM-DSK Studio Pro")
        session.setFlags(MediaSession.FLAG_HANDLES_MEDIA_BUTTONS or MediaSession.FLAG_HANDLES_TRANSPORT_CONTROLS)
        session.setCallback(object : MediaSession.Callback() {
            override fun onPlay() = playActiveDeck()
            override fun onPause() = pauseActiveDeck()
            override fun onStop() {
                AudioBridge.nativeStopDeck(activeDeck)
                refreshPlaybackState()
                updateNotification()
            }
            override fun onSeekTo(pos: Long) {
                AudioBridge.nativeSeekDeck(activeDeck, pos.coerceAtLeast(0L) / 1000.0)
                refreshPlaybackState()
            }
        })
        val launchIntent = packageManager.getLaunchIntentForPackage(packageName)
        if (launchIntent != null) {
            val contentIntent = PendingIntent.getActivity(
                this, 0, launchIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            session.setSessionActivity(contentIntent)
            sessionActivityIntent = contentIntent
        }
        mediaSession = session
        publishMetadata()
        session.isActive = true
    }

    private fun publishMetadata() {
        mediaSession?.setMetadata(
            MediaMetadata.Builder()
                .putString(MediaMetadata.METADATA_KEY_TITLE, activeTitle)
                .putString(MediaMetadata.METADATA_KEY_ARTIST, "BPM-DSK Studio Pro · Deck ${if (activeDeck == 0) "A" else "B"}")
                .putLong(MediaMetadata.METADATA_KEY_DURATION, (AudioBridge.nativeGetDeckDurationSeconds(activeDeck) * 1000.0).toLong())
                .build()
        )
    }

    private fun playActiveDeck() {
        val error = AudioBridge.nativePlayDeck(activeDeck)
        if (error.isNotBlank()) DiagnosticJournal.write("ERROR", "MediaSession PLAY : $error")
        refreshPlaybackState()
        updateNotification()
    }

    private fun pauseActiveDeck() {
        AudioBridge.nativePauseDeck(activeDeck)
        refreshPlaybackState()
        updateNotification()
    }

    private fun refreshPlaybackState() {
        val playing = AudioBridge.nativeIsDeckPlaying(activeDeck)
        val position = (AudioBridge.nativeGetDeckPositionSeconds(activeDeck) * 1000.0).toLong()
        val actions = PlaybackState.ACTION_PLAY or PlaybackState.ACTION_PAUSE or
            PlaybackState.ACTION_PLAY_PAUSE or PlaybackState.ACTION_STOP or PlaybackState.ACTION_SEEK_TO
        val state = if (playing) PlaybackState.STATE_PLAYING else PlaybackState.STATE_PAUSED
        mediaSession?.setPlaybackState(
            PlaybackState.Builder()
                .setActions(actions)
                .setState(state, position, 1.0f)
                .build()
        )
    }

    private fun updateNotification() {
        val manager = getSystemService(NotificationManager::class.java)
        manager.notify(NOTIFICATION_ID, buildNotification())
    }

    private fun mediaActionIntent(action: String, requestCode: Int): PendingIntent {
        val intent = Intent(this, AudioPlaybackService::class.java).setAction(action)
        return PendingIntent.getService(
            this, requestCode, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun buildNotification(): Notification {
        val playing = runCatching { AudioBridge.nativeIsDeckPlaying(activeDeck) }.getOrDefault(false)
        val toggleTitle = if (playing) "Pause" else "Lecture"
        val toggleIcon = if (playing) android.R.drawable.ic_media_pause else android.R.drawable.ic_media_play
        val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(this, CHANNEL_ID)
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(this)
        }
        return builder
            .setSmallIcon(android.R.drawable.ic_media_play)
            .setContentTitle(activeTitle)
            .setContentText("BPM-DSK Studio Pro · Deck ${if (activeDeck == 0) "A" else "B"}")
            .setCategory(Notification.CATEGORY_TRANSPORT)
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .setOngoing(true)
            .setContentIntent(sessionActivityIntent)
            .addAction(Notification.Action.Builder(toggleIcon, toggleTitle, mediaActionIntent(ACTION_MEDIA_PLAY_PAUSE, 1)).build())
            .addAction(Notification.Action.Builder(android.R.drawable.ic_menu_close_clear_cancel, "Arrêter", mediaActionIntent(ACTION_MEDIA_STOP, 2)).build())
            .setStyle(
                Notification.MediaStyle()
                    .setMediaSession(mediaSession?.sessionToken)
                    .setShowActionsInCompactView(0, 1)
            )
            .build()
    }

    override fun onDestroy() {
        handler.removeCallbacks(refreshTask)
        mediaSession?.isActive = false
        mediaSession?.release()
        mediaSession = null
        runCatching { AudioBridge.nativeShutdown() }
            .onSuccess { DiagnosticJournal.write("INFO", "Moteur JUCE arrêté à la fermeture du service.") }
            .onFailure { DiagnosticJournal.write("ERROR", "Échec arrêt JUCE depuis service : ${it.message}") }
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Lecture audio BPM-DSK",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Commandes multimédias et état de lecture des Decks."
                setShowBadge(false)
                lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            }
            getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }
    }

    companion object {
        const val ACTION_START = "com.dskilushang.bpmdskstudio.action.START_AUDIO"
        const val ACTION_STOP = "com.dskilushang.bpmdskstudio.action.STOP_AUDIO"
        const val ACTION_MEDIA_PLAY_PAUSE = "com.dskilushang.bpmdskstudio.action.MEDIA_PLAY_PAUSE"
        const val ACTION_MEDIA_STOP = "com.dskilushang.bpmdskstudio.action.MEDIA_STOP"
        const val EXTRA_DECK_INDEX = "deck_index"
        const val EXTRA_TRACK_TITLE = "track_title"
        private const val CHANNEL_ID = "bpm_dsk_audio_playback"
        private const val NOTIFICATION_ID = 4201
    }
}
