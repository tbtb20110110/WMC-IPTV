package com.wmc.iptv.server

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.os.Build
import android.os.IBinder

class ServerService : Service() {
    private var server: IptvHttpServer? = null

    override fun onCreate() {
        super.onCreate()
        val manager = getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= 26) {
            manager.createNotificationChannel(NotificationChannel(CHANNEL, "IPTV Server", NotificationManager.IMPORTANCE_LOW))
        }
        val notification: Notification = if (Build.VERSION.SDK_INT >= 26) {
            Notification.Builder(this, CHANNEL).setContentTitle("WMC IPTV Server")
                .setContentText("直播服务正在运行").setSmallIcon(android.R.drawable.stat_sys_upload_done)
                .setOngoing(true).build()
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(this).setContentTitle("WMC IPTV Server")
                .setContentText("直播服务正在运行").setSmallIcon(android.R.drawable.stat_sys_upload_done)
                .setOngoing(true).build()
        }
        startForeground(8096, notification)
        startServer()
    }

    private fun startServer() {
        runCatching {
            server?.stop()
            server = IptvHttpServer(this, ServerConfig.port(this)).also { it.start() }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (server == null || server?.isAlive != true) startServer()
        return START_STICKY
    }

    override fun onDestroy() {
        server?.stop()
        server = null
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object { private const val CHANNEL = "wmc_iptv_server" }
}