package com.example.service

import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import com.example.MainActivity
import com.example.R
import com.example.UrtApplication
import com.example.core.UrtLogger

/**
 * Foreground service hosting the URT Control Channel lifecycle (TCP 0.0.0.0:8765)
 * with WakeLock management and guaranteed clean teardown on stop/destroy.
 */
class UrtControlService : Service() {

    private var wakeLock: PowerManager.WakeLock? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            releaseAll()
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
            return START_NOT_STICKY
        }

        acquireWakeLock()

        val openIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val stopIntent = PendingIntent.getService(
            this,
            2,
            Intent(this, UrtControlService::class.java).apply { action = ACTION_STOP },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val notification = NotificationCompat.Builder(this, UrtApplication.CHANNEL_STREAMING)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("URT Control Service (:8765)")
            .setContentText("Control 8765 • Cam 4747 • Mic 8123/8124")
            .setContentIntent(openIntent)
            .addAction(0, "Stop All", stopIntent)
            .setOngoing(true)
            .build()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
        UrtLogger.info("UrtControlService", "Foreground control service started (WakeLock held)")
        return START_STICKY
    }

    override fun onDestroy() {
        releaseAll()
        super.onDestroy()
    }

    private fun acquireWakeLock() {
        if (wakeLock?.isHeld == true) return
        val pm = getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return
        wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "URT::ControlWakeLock").apply {
            setReferenceCounted(false)
            runCatching { acquire(4 * 60 * 60 * 1000L) }
        }
    }

    private fun releaseAll() {
        runCatching {
            if (wakeLock?.isHeld == true) wakeLock?.release()
        }
        wakeLock = null
        onTeardownRequested?.invoke()
        UrtLogger.info("UrtControlService", "Released WakeLock and triggered teardown")
    }

    companion object {
        const val NOTIFICATION_ID = 4402
        const val ACTION_STOP = "com.example.action.STOP_CONTROL"
        @Volatile var onTeardownRequested: (() -> Unit)? = null

        fun start(context: Context) {
            val intent = Intent(context, UrtControlService::class.java)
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
                context.stopService(Intent(context, UrtControlService::class.java))
            }
        }
    }
}
