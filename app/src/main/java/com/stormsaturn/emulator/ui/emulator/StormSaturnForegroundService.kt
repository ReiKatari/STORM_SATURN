package com.stormsaturn.emulator.ui.emulator

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import com.stormsaturn.emulator.R

class StormSaturnForegroundService : Service() {

    companion object {
        private const val CHANNEL_ID = "stormsaturn_emulation_fgs"
        private const val NOTIFICATION_ID = 4401

        const val ACTION_START = "com.stormsaturn.emulator.action.FGS_START"
        const val ACTION_UPDATE = "com.stormsaturn.emulator.action.FGS_UPDATE"
        const val ACTION_STOP = "com.stormsaturn.emulator.action.FGS_STOP"
        const val EXTRA_TITLE = "extra_title"
        const val EXTRA_PAUSED = "extra_paused"

        fun start(context: Context, title: String) {
            val intent = Intent(context, StormSaturnForegroundService::class.java).apply {
                action = ACTION_START
                putExtra(EXTRA_TITLE, title)
                putExtra(EXTRA_PAUSED, false)
            }
            runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    context.startForegroundService(intent)
                } else {
                    context.startService(intent)
                }
            }
        }

        fun update(context: Context, title: String, paused: Boolean) {
            val intent = Intent(context, StormSaturnForegroundService::class.java).apply {
                action = ACTION_UPDATE
                putExtra(EXTRA_TITLE, title)
                putExtra(EXTRA_PAUSED, paused)
            }
            runCatching { context.startService(intent) }
        }

        fun stop(context: Context) {
            runCatching { context.stopService(Intent(context, StormSaturnForegroundService::class.java)) }
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
                return START_NOT_STICKY
            }
            else -> {
                val title = intent?.getStringExtra(EXTRA_TITLE)?.ifBlank { "Sega Saturn" } ?: "Sega Saturn"
                val paused = intent?.getBooleanExtra(EXTRA_PAUSED, false) ?: false
                ensureChannel()
                val notification = buildNotification(title, paused)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                    startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
                } else {
                    startForeground(NOTIFICATION_ID, notification)
                }
            }
        }
        return START_NOT_STICKY
    }

    private fun ensureChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = getSystemService(NotificationManager::class.java)
            if (manager.getNotificationChannel(CHANNEL_ID) == null) {
                val channel = NotificationChannel(
                    CHANNEL_ID,
                    getString(R.string.stormsaturn_fgs_channel_name),
                    NotificationManager.IMPORTANCE_LOW,
                )
                manager.createNotificationChannel(channel)
            }
        }
    }

    private fun buildNotification(gameTitle: String, paused: Boolean): Notification {
        val openIntent = Intent(this, EmulatorActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val contentPending = PendingIntent.getActivity(
            this,
            0,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val statusText = if (paused) {
            getString(R.string.stormsaturn_fgs_paused)
        } else {
            getString(R.string.stormsaturn_fgs_running)
        }
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_melon_small)
            .setContentTitle(gameTitle)
            .setContentText(statusText)
            .setContentIntent(contentPending)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .build()
    }
}
