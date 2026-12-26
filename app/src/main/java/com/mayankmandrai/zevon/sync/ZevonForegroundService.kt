package com.mayankmandrai.zevon.sync

import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.os.IBinder
import androidx.core.app.NotificationCompat
import com.mayankmandrai.zevon.R
import com.mayankmandrai.zevon.ZevonApp
import com.mayankmandrai.zevon.core.PhoneTools
import com.mayankmandrai.zevon.core.ZevonPrefs
import com.mayankmandrai.zevon.ui.MainActivity

class ZevonForegroundService : Service() {

    private var syncServer: PeerSyncServer? = null

    override fun onCreate() {
        super.onCreate()
        syncServer = PeerSyncServer(applicationContext).also { it.start() }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val prefs = ZevonPrefs(this)
        val ip = PhoneTools(this).getLocalIpAddress()

        val openIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val notif = NotificationCompat.Builder(this, ZevonApp.CHANNEL_SYNC)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("ZEVON Active · ${prefs.deviceName}")
            .setContentText("Sync IP: $ip:${prefs.syncPort} · By Mayank Mandrai")
            .setOngoing(true)
            .setContentIntent(openIntent)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()

        startForeground(101, notif)
        return START_STICKY
    }

    override fun onDestroy() {
        syncServer?.stop()
        syncServer = null
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
