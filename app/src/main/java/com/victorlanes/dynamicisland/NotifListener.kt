package com.victorlanes.dynamicisland

import android.app.Notification
import android.app.NotificationManager
import android.content.ComponentName
import android.content.pm.PackageManager
import android.graphics.drawable.Drawable
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification

class NotifListener : NotificationListenerService() {

    private val lastSignature = HashMap<String, String>()

    override fun onListenerConnected() {
        instance = this
    }

    override fun onListenerDisconnected() {
        instance = null
        try {
            NotificationListenerService.requestRebind(ComponentName(this, NotifListener::class.java))
        } catch (_: Exception) {
        }
    }

    override fun onDestroy() {
        if (instance === this) instance = null
        super.onDestroy()
    }

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        val p = Prefs.get(this)
        if (!p.getBoolean(Prefs.ENABLED, true)) return
        if (sbn.packageName == packageName) return

        val n = sbn.notification
        if (n.flags and Notification.FLAG_GROUP_SUMMARY != 0) return
        if (p.getBoolean(Prefs.IGNORE_ONGOING, true) &&
            (sbn.isOngoing || n.flags and Notification.FLAG_FOREGROUND_SERVICE != 0)
        ) return
        val excluded = p.getStringSet(Prefs.EXCLUDED, emptySet()) ?: emptySet()
        if (sbn.packageName in excluded) return

        if (p.getBoolean(Prefs.IGNORE_SILENT, true)) {
            try {
                val rm = currentRanking
                val r = Ranking()
                if (rm != null && rm.getRanking(sbn.key, r) &&
                    r.importance in 1 until NotificationManager.IMPORTANCE_DEFAULT
                ) return
            } catch (_: Exception) {
            }
        }

        val ex = n.extras
        val title = ex.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.trim().orEmpty()
        val text = (ex.getCharSequence(Notification.EXTRA_BIG_TEXT)
            ?: ex.getCharSequence(Notification.EXTRA_TEXT))?.toString()?.trim().orEmpty()
        if (title.isEmpty() && text.isEmpty()) return

        // Evita repetir a mesma notificação quando o app só atualiza
        val sig = "$title|$text"
        if (lastSignature[sbn.key] == sig) return
        lastSignature[sbn.key] = sig
        if (lastSignature.size > 300) lastSignature.clear()

        val pm = packageManager
        var appName = sbn.packageName
        var appIcon: Drawable? = null
        try {
            val ai = pm.getApplicationInfo(sbn.packageName, 0)
            appName = pm.getApplicationLabel(ai).toString()
            appIcon = pm.getApplicationIcon(ai)
        } catch (_: PackageManager.NameNotFoundException) {
        }
        val large: Drawable? = try {
            n.getLargeIcon()?.loadDrawable(this)
        } catch (_: Exception) {
            null
        }

        val actions = n.actions.orEmpty()
            .filter { it.actionIntent != null && it.title != null && it.remoteInputs.isNullOrEmpty() }
            .take(3)
            .map { IslandAction(it.title.toString(), it.actionIntent) }

        val event = IslandEvent(
            type = IslandEvent.Type.NOTIFICATION,
            key = sbn.key,
            pkg = sbn.packageName,
            appName = appName,
            appIcon = appIcon,
            largeIcon = large,
            title = title,
            text = text,
            time = sbn.postTime,
            contentIntent = n.contentIntent,
            actions = actions,
            accent = n.color,
            autoCancel = n.flags and Notification.FLAG_AUTO_CANCEL != 0,
        )
        IslandBus.post(event)
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification) {
        lastSignature.remove(sbn.key)
        IslandBus.post(IslandEvent(IslandEvent.Type.REMOVED, sbn.key))
    }

    companion object {
        @Volatile var instance: NotifListener? = null

        fun dismiss(key: String) {
            try {
                instance?.cancelNotification(key)
            } catch (_: Exception) {
            }
        }

    }
}
