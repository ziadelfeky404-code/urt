package com.example

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.os.Build

class UrtApplication : Application() {

    override fun onCreate() {
        super.onCreate()
        createNotificationChannels()
    }

    private fun createNotificationChannels() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = getSystemService(NotificationManager::class.java) ?: return
            val streaming = NotificationChannel(
                CHANNEL_STREAMING,
                "URT Active Streams",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Ongoing camera, microphone, and remote control streams"
            }
            val transfers = NotificationChannel(
                CHANNEL_TRANSFERS,
                "URT File Transfers",
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = "LAN file transfer progress notifications"
            }
            manager.createNotificationChannel(streaming)
            manager.createNotificationChannel(transfers)
        }
    }

    companion object {
        const val CHANNEL_STREAMING = "urt_streaming"
        const val CHANNEL_TRANSFERS = "urt_transfers"
    }
}
