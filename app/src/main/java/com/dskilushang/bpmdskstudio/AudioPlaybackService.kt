package com.dskilushang.bpmdskstudio

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.os.Build
import android.os.IBinder
import com.dskilushang.bpmdskstudio.audio.AudioBridge
import com.dskilushang.bpmdskstudio.diagnostics.DiagnosticJournal

/**
 * Keeps Android's mediaPlayback foreground-service contract active while
 * either JUCE deck is playing, including when the Activity is not visible.
 */
class AudioPlaybackService : Service() {
    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
        DiagnosticJournal.write("INFO", "AudioPlaybackService créé.")
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                DiagnosticJournal.write("INFO", "Arrêt demandé pour AudioPlaybackService.")
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
                return START_NOT_STICKY
            }
            else -> {
                startForeground(NOTIFICATION_ID, buildNotification())
                DiagnosticJournal.write("INFO", "Service mediaPlayback au premier plan.")
                return START_STICKY
            }
        }
    }

    override fun onDestroy() {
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
                description = "Maintient la lecture des Decks audio en arrière-plan."
                setShowBadge(false)
            }
            getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }
    }

    private fun buildNotification(): Notification {
        val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(this, CHANNEL_ID)
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(this)
        }
        return builder
            .setSmallIcon(android.R.drawable.ic_media_play)
            .setContentTitle("BPM-DSK Studio Pro")
            .setContentText("Lecture audio des Decks en cours")
            .setCategory(Notification.CATEGORY_TRANSPORT)
            .setOngoing(true)
            .build()
    }

    companion object {
        const val ACTION_START = "com.dskilushang.bpmdskstudio.action.START_AUDIO"
        const val ACTION_STOP = "com.dskilushang.bpmdskstudio.action.STOP_AUDIO"
        private const val CHANNEL_ID = "bpm_dsk_audio_playback"
        private const val NOTIFICATION_ID = 4201
    }
}
