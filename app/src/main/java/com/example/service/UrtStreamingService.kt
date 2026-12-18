package com.example.service

import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import com.example.MainActivity
import com.example.R
import com.example.UrtApplication
import com.example.core.UrtLogger

class UrtStreamingService : Service() {

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            onCleanStop?.invoke()
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
            return START_NOT_STICKY
        }

        val summary = intent?.getStringExtra(EXTRA_SUMMARY) ?: "URT media & remote session active"
        val openIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val stopIntent = PendingIntent.getService(
            this,
            1,
            Intent(this, UrtStreamingService::class.java).apply { action = ACTION_STOP },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val notification = NotificationCompat.Builder(this, UrtApplication.CHANNEL_STREAMING)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("URT Phone Tools")
            .setContentText(summary)
            .setContentIntent(openIntent)
            .addAction(0, "Stop", stopIntent)
            .setOngoing(true)
            .build()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val fgsTypes = ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
            startForeground(NOTIFICATION_ID, notification, fgsTypes)
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
        UrtLogger.info("Service", "Foreground service active: $summary")
        return START_STICKY
    }

    override fun onDestroy() {
        onCleanStop?.invoke()
        super.onDestroy()
    }

    companion object {
        const val NOTIFICATION_ID = 4401
        const val ACTION_STOP = "com.example.action.STOP_STREAMING"
        const val EXTRA_SUMMARY = "summary"
        @Volatile var onCleanStop: (() -> Unit)? = null

        fun start(context: Context, summary: String) {
            val intent = Intent(context, UrtStreamingService::class.java).apply {
                putExtra(EXTRA_SUMMARY, summary)
            }
            runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    context.startForegroundService(intent)
                } else {
                    context.startService(intent)
                }
            }
        }

        fun stop(context: Context) {
            runCatching {
                context.stopService(Intent(context, UrtStreamingService::class.java))
            }
        }
    }
}

class BootCompletedReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Intent.ACTION_BOOT_COMPLETED) {
            UrtLogger.info("Boot", "Device boot completed; URT background check scheduled")
        }
    }
}
