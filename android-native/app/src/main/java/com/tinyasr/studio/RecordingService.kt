package com.tinyasr.studio

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder

/**
 * Keeps microphone recording alive when the user locks the screen or switches apps.
 * Notification includes a quick Stop action that broadcasts ACTION_STOP_RECORDING.
 */
class RecordingService : Service() {

    companion object {
        const val CHANNEL_ID = "tinyasr_recording_channel"
        const val NOTIF_ID = 4001
        const val ACTION_START = "com.tinyasr.studio.REC_START"
        const val ACTION_PAUSE = "com.tinyasr.studio.REC_PAUSE"
        const val ACTION_STOP = "com.tinyasr.studio.REC_STOP"
        const val BROADCAST_STOP = "com.tinyasr.studio.BROADCAST_STOP"
        const val BROADCAST_PAUSE = "com.tinyasr.studio.BROADCAST_PAUSE"
        const val EXTRA_STATUS = "status_text"
    }

    private var isPausedState = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_PAUSE -> {
                isPausedState = true
                ensureChannel()
                updateNotification("Recording paused — tap Resume or open")
            }
            else -> {
                isPausedState = false
                ensureChannel()
                val text = intent?.getStringExtra(EXTRA_STATUS) ?: "Recording offline (HI/EN)…"
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    startForeground(NOTIF_ID, buildNotification(text), ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE)
                } else {
                    startForeground(NOTIF_ID, buildNotification(text))
                }
            }
        }
        return START_NOT_STICKY
    }

    private fun ensureChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val ch = NotificationChannel(CHANNEL_ID, "TinyASR Live Recording", NotificationManager.IMPORTANCE_LOW).apply {
                description = "Shows active on-device speech recording status"
                setShowBadge(false)
            }
            (getSystemService(NOTIFICATION_SERVICE) as NotificationManager).createNotificationChannel(ch)
        }
    }

    private fun updateNotification(text: String) {
        val nm = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
        nm.notify(NOTIF_ID, buildNotification(text))
    }

    private fun buildNotification(text: String): Notification {
        val openIntent = PendingIntent.getActivity(
            this, 0,
            Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val stopBroadcast = PendingIntent.getBroadcast(
            this, 1,
            Intent(BROADCAST_STOP).setPackage(packageName),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val pauseBroadcast = PendingIntent.getBroadcast(
            this, 2,
            Intent(BROADCAST_PAUSE).setPackage(packageName),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(this, CHANNEL_ID)
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(this)
        }
        return builder
            .setSmallIcon(android.R.drawable.ic_btn_speak_now)
            .setContentTitle("TinyASR Studio")
            .setContentText(text)
            .setContentIntent(openIntent)
            .setOngoing(true)
            .addAction(Notification.Action.Builder(null, if (isPausedState) "Resume" else "Pause", pauseBroadcast).build())
            .addAction(Notification.Action.Builder(null, "Stop", stopBroadcast).build())
            .build()
    }
}
