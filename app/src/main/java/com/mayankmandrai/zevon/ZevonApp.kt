package com.mayankmandrai.zevon

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.os.Build

class ZevonApp : Application() {

    companion object {
        const val CHANNEL_SYNC = "zevon_sync_channel"
        const val CHANNEL_ALERTS = "zevon_alerts_channel"
        const val OWNER_NAME = "Mayank Mandrai"
        const val ASSISTANT_NAME = "ZEVON"
    }

    override fun onCreate() {
        super.onCreate()
        createNotificationChannels()
    }

    private fun createNotificationChannels() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(NotificationManager::class.java)
            val syncChannel = NotificationChannel(
                CHANNEL_SYNC,
                getString(R.string.notif_channel_sync),
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Keeps ZEVON dual-phone LAN sync active"
                setShowBadge(false)
            }
            val alertChannel = NotificationChannel(
                CHANNEL_ALERTS,
                getString(R.string.notif_channel_alerts),
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Find My Phone ring and ZEVON alerts"
            }
            nm.createNotificationChannel(syncChannel)
            nm.createNotificationChannel(alertChannel)
        }
    }
}
