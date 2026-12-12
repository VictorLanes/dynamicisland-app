package com.victorlanes.dynamicisland

import android.app.PendingIntent
import android.graphics.drawable.Drawable
import java.util.concurrent.CopyOnWriteArrayList

class IslandAction(val title: String, val intent: PendingIntent)

class IslandEvent(
    val type: Type,
    val key: String,
    val pkg: String = "",
    val appName: String = "",
    val appIcon: Drawable? = null,
    val largeIcon: Drawable? = null,
    val title: String = "",
    val text: String = "",
    val time: Long = System.currentTimeMillis(),
    val contentIntent: PendingIntent? = null,
    val actions: List<IslandAction> = emptyList(),
    val accent: Int = 0,
    val autoCancel: Boolean = false,
    val battery: Int = -1,
) {
    enum class Type { NOTIFICATION, REMOVED, CHARGING }
}

/** Canal simples (mesmo processo) entre o leitor de notificações e a ilha. */
object IslandBus {
    fun interface Listener {
        fun onIslandEvent(e: IslandEvent)
    }

    private val listeners = CopyOnWriteArrayList<Listener>()

    @Volatile var accessibilityRunning = false
    @Volatile var overlayRunning = false

    val islandRunning: Boolean get() = accessibilityRunning || overlayRunning

    fun register(l: Listener) { listeners.add(l) }
    fun unregister(l: Listener) { listeners.remove(l) }
    fun post(e: IslandEvent) { listeners.forEach { it.onIslandEvent(e) } }
}
