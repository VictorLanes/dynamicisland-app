package com.victorlanes.dynamicisland

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.content.res.Configuration
import android.os.Build
import android.os.IBinder
import android.provider.Settings
import android.view.WindowManager

/** Modo alternativo (sem acessibilidade): sobreposição comum. */
class OverlayService : Service() {

    private var controller: IslandController? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        goForeground()
        if (IslandBus.accessibilityRunning || !Settings.canDrawOverlays(this)) {
            stopSelf()
            return
        }
        IslandBus.overlayRunning = true
        controller = IslandController(
            this,
            getSystemService(WINDOW_SERVICE) as WindowManager,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
        )
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (IslandBus.accessibilityRunning) stopSelf()
        return START_STICKY
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        controller?.onConfigChanged()
    }

    override fun onDestroy() {
        controller?.destroy()
        controller = null
        IslandBus.overlayRunning = false
        super.onDestroy()
    }

    private fun goForeground() {
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL, "Ilha Dinâmica ativa", NotificationManager.IMPORTANCE_MIN).apply {
                setShowBadge(false)
            }
        )
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val notif: Notification = Notification.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_island)
            .setContentTitle("Ilha Dinâmica ativa")
            .setContentText("Modo sobreposição. Ative a acessibilidade para ficar sobre a barra de status.")
            .setContentIntent(open)
            .setOngoing(true)
            .build()
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(1, notif, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(1, notif)
        }
    }

    companion object {
        private const val CHANNEL = "island_service"

        fun start(ctx: Context) {
            if (IslandBus.accessibilityRunning) return
            if (!Settings.canDrawOverlays(ctx)) return
            if (!Prefs.get(ctx).getBoolean(Prefs.ENABLED, true)) return
            try {
                ctx.startForegroundService(Intent(ctx, OverlayService::class.java))
            } catch (_: Exception) {
            }
        }

        fun stop(ctx: Context) {
            ctx.stopService(Intent(ctx, OverlayService::class.java))
        }
    }
}
