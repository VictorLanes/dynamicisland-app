package com.victorlanes.dynamicisland

import android.animation.ValueAnimator
import android.app.ActivityOptions
import android.app.KeyguardManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.SharedPreferences
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.PixelFormat
import android.os.BatteryManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.VibrationEffect
import android.os.Vibrator
import android.view.GestureDetector
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.view.animation.OvershootInterpolator
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * Controla a janela da ilha: estados (ociosa, compacta, expandida), animações,
 * fila de notificações e gestos.
 */
class IslandController(
    private val ctx: Context,
    private val wm: WindowManager,
    windowType: Int,
) : IslandBus.Listener {

    private enum class State { IDLE, COMPACT, EXPANDED }

    private class Geo(val w: Int, val h: Int, val x: Int)

    private val prefs = Prefs.get(ctx)
    private val handler = Handler(Looper.getMainLooper())
    private val density = ctx.resources.displayMetrics.density
    private fun dp(v: Int): Int = (v * density + 0.5f).toInt()

    private val island = IslandView(ctx)
    private val lp = WindowManager.LayoutParams(
        dp(Prefs.DEF_W), dp(Prefs.DEF_H),
        windowType,
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
            WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
            WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH or
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
            WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
            WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED,
        PixelFormat.TRANSLUCENT,
    )

    private var state = State.IDLE
    private var animator: ValueAnimator? = null
    private val queue = ArrayDeque<IslandEvent>()
    private var current: IslandEvent? = null
    private var lastNotification: IslandEvent? = null
    private var attached = false
    private var pinned = false

    private val collapseRunnable = Runnable { afterExpanded() }
    private val idleRunnable = Runnable { animateTo(State.IDLE) }

    private val prefListener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ ->
        handler.post { onPrefsChanged() }
    }

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) {
            when (i.action) {
                Intent.ACTION_SCREEN_OFF -> {
                    handler.removeCallbacks(collapseRunnable)
                    handler.removeCallbacks(idleRunnable)
                    queue.clear()
                    jumpTo(State.IDLE)
                }
                Intent.ACTION_POWER_CONNECTED -> {
                    if (prefs.getBoolean(Prefs.CHARGING, true)) {
                        handle(IslandEvent(IslandEvent.Type.CHARGING, "charging", battery = batteryLevel()))
                    }
                }
            }
        }
    }

    private val gestures = GestureDetector(ctx, object : GestureDetector.SimpleOnGestureListener() {
        override fun onDown(e: MotionEvent): Boolean = true

        override fun onSingleTapUp(e: MotionEvent): Boolean {
            onTap(); return true
        }

        override fun onLongPress(e: MotionEvent) {
            if (state == State.EXPANDED) {
                pinned = true
                handler.removeCallbacks(collapseRunnable)
                vibrate()
            } else if (state != State.EXPANDED) {
                lastNotification?.let { show(it, haptic = true) }
            }
        }

        override fun onFling(e1: MotionEvent?, e2: MotionEvent, vx: Float, vy: Float): Boolean {
            if (abs(vy) < abs(vx)) return false
            if (vy < 0) {
                // deslizar para cima: dispensa
                pinned = false
                handler.removeCallbacks(collapseRunnable)
                handler.removeCallbacks(idleRunnable)
                if (queue.isNotEmpty()) afterExpanded() else animateTo(State.IDLE)
            } else if (state != State.EXPANDED) {
                // deslizar para baixo: abre a última
                lastNotification?.let { show(it, haptic = false) }
            }
            return true
        }
    })

    init {
        lp.gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
        lp.title = "DynamicIsland"
        if (Build.VERSION.SDK_INT >= 30) {
            lp.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
        } else if (Build.VERSION.SDK_INT >= 28) {
            lp.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        }
        island.onActionClick = { a ->
            fire(a.intent)
            current?.let { if (it.type == IslandEvent.Type.NOTIFICATION) NotifListener.dismiss(it.key) }
            pinned = false
            handler.removeCallbacks(collapseRunnable)
            afterExpanded()
        }
        island.setOnTouchListener { _, ev ->
            if (ev.actionMasked == MotionEvent.ACTION_OUTSIDE) {
                if (state == State.EXPANDED && !pinned) {
                    handler.removeCallbacks(collapseRunnable)
                    afterExpanded()
                } else if (state == State.EXPANDED && pinned) {
                    pinned = false
                    handler.removeCallbacks(collapseRunnable)
                    afterExpanded()
                }
                return@setOnTouchListener false
            }
            gestures.onTouchEvent(ev)
            true
        }

        applyGeometry(geoFor(State.IDLE))
        lp.y = dp(prefs.getInt(Prefs.OFF_Y, Prefs.DEF_Y))
        try {
            wm.addView(island, lp)
            attached = true
        } catch (_: Exception) {
            attached = false
        }
        IslandBus.register(this)
        prefs.registerOnSharedPreferenceChangeListener(prefListener)
        val f = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_POWER_CONNECTED)
        }
        if (Build.VERSION.SDK_INT >= 33) {
            ctx.registerReceiver(receiver, f, Context.RECEIVER_NOT_EXPORTED)
        } else {
            ctx.registerReceiver(receiver, f)
        }
        onPrefsChanged()
    }

    fun destroy() {
        IslandBus.unregister(this)
        prefs.unregisterOnSharedPreferenceChangeListener(prefListener)
        try { ctx.unregisterReceiver(receiver) } catch (_: Exception) {}
        animator?.cancel()
        handler.removeCallbacksAndMessages(null)
        if (attached) {
            try { wm.removeViewImmediate(island) } catch (_: Exception) {}
            attached = false
        }
    }

    fun onConfigChanged() {
        handler.post {
            updateVisibility()
            jumpTo(state)
        }
    }

    override fun onIslandEvent(e: IslandEvent) {
        handler.post { handle(e) }
    }

    // ------------------------------------------------------------ lógica

    private val enabled get() = prefs.getBoolean(Prefs.ENABLED, true)
    private val calibrating get() = prefs.getBoolean(Prefs.CALIBRATING, false)
    private val alwaysVisible get() = prefs.getBoolean(Prefs.ALWAYS, true)

    private fun landscape(): Boolean =
        ctx.resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE

    private fun handle(e: IslandEvent) {
        if (!enabled || !attached) return
        when (e.type) {
            IslandEvent.Type.REMOVED -> {
                queue.removeAll { it.key == e.key }
                if (lastNotification?.key == e.key) lastNotification = null
                if (current?.key == e.key && state != State.IDLE && !pinned) {
                    handler.removeCallbacks(collapseRunnable)
                    handler.removeCallbacks(idleRunnable)
                    current = null
                    if (queue.isNotEmpty()) afterExpanded() else animateTo(State.IDLE)
                }
            }
            else -> {
                if (landscape()) return
                if (state == State.EXPANDED && current?.key == e.key) {
                    // atualização da mesma notificação: troca o conteúdo
                    current = e
                    lastNotification = e
                    island.bindExpanded(e, hideContent())
                    animateTo(State.EXPANDED, 260)
                    restartCollapseTimer()
                    return
                }
                if (state == State.EXPANDED) {
                    queue.removeAll { it.key == e.key }
                    queue.addLast(e)
                    while (queue.size > 5) queue.removeFirst()
                    return
                }
                show(e, haptic = true)
            }
        }
    }

    private fun show(e: IslandEvent, haptic: Boolean) {
        handler.removeCallbacks(collapseRunnable)
        handler.removeCallbacks(idleRunnable)
        pinned = false
        current = e
        if (e.type == IslandEvent.Type.CHARGING) {
            val green = 0xFF30D158.toInt()
            island.bindCompact(null, "⚡ Carregando", green, if (e.battery >= 0) "${e.battery}%" else null, green, null)
            animateTo(State.COMPACT)
            if (haptic) vibrate()
            handler.postDelayed(idleRunnable, 3500)
            return
        }
        lastNotification = e
        island.bindExpanded(e, hideContent())
        island.bindCompact(e.largeIcon ?: e.appIcon, null, Color.WHITE, null, Color.WHITE, accentColor(e))
        animateTo(State.EXPANDED)
        if (haptic) vibrate()
        restartCollapseTimer()
    }

    private fun restartCollapseTimer() {
        handler.removeCallbacks(collapseRunnable)
        if (pinned) return
        val s = prefs.getInt(Prefs.DURATION, Prefs.DEF_DURATION).coerceAtLeast(1)
        handler.postDelayed(collapseRunnable, s * 1000L)
    }

    private fun afterExpanded() {
        pinned = false
        handler.removeCallbacks(idleRunnable)
        if (queue.isNotEmpty()) {
            val next = queue.removeFirst()
            animateTo(State.COMPACT, 260)
            handler.postDelayed({ show(next, haptic = true) }, 280)
            return
        }
        val compactSecs = prefs.getInt(Prefs.COMPACT, Prefs.DEF_COMPACT)
        val c = current
        if (compactSecs > 0 && c != null && c.type == IslandEvent.Type.NOTIFICATION) {
            animateTo(State.COMPACT)
            handler.postDelayed(idleRunnable, compactSecs * 1000L)
        } else {
            animateTo(State.IDLE)
        }
    }

    private fun onTap() {
        when (state) {
            State.EXPANDED -> {
                val c = current
                if (c != null && c.type == IslandEvent.Type.NOTIFICATION) {
                    fire(c.contentIntent)
                    if (c.autoCancel) NotifListener.dismiss(c.key)
                }
                pinned = false
                handler.removeCallbacks(collapseRunnable)
                queue.clear()
                current = null
                animateTo(State.IDLE)
            }
            State.COMPACT, State.IDLE -> {
                val l = lastNotification
                if (l != null) show(l, haptic = false) else bounce()
            }
        }
    }

    private fun hideContent(): Boolean {
        if (!prefs.getBoolean(Prefs.SHOW_CONTENT, true)) return true
        if (prefs.getBoolean(Prefs.HIDE_LOCKED, true)) {
            val km = ctx.getSystemService(KeyguardManager::class.java)
            if (km != null && km.isKeyguardLocked) return true
        }
        return false
    }

    private fun accentColor(e: IslandEvent): Int {
        val c = e.accent
        if (c == 0 || Color.alpha(c) < 40) return 0xFF30D158.toInt()
        // cores muito escuras não aparecem no fundo preto
        val lum = 0.299 * Color.red(c) + 0.587 * Color.green(c) + 0.114 * Color.blue(c)
        return if (lum < 60) 0xFF0A84FF.toInt() else (c or 0xFF000000.toInt())
    }

    private fun fire(pi: PendingIntent?) {
        if (pi == null) return
        try {
            if (Build.VERSION.SDK_INT >= 34) {
                val opts = ActivityOptions.makeBasic()
                    .setPendingIntentBackgroundActivityStartMode(ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED)
                    .toBundle()
                pi.send(ctx, 0, null, null, null, null, opts)
            } else {
                pi.send()
            }
        } catch (_: Exception) {
        }
    }

    @Suppress("DEPRECATION")
    private fun vibrate() {
        if (!prefs.getBoolean(Prefs.HAPTIC, true)) return
        try {
            val v = ctx.getSystemService(Vibrator::class.java) ?: return
            if (Build.VERSION.SDK_INT >= 29) {
                v.vibrate(VibrationEffect.createPredefined(VibrationEffect.EFFECT_CLICK))
            } else {
                v.vibrate(VibrationEffect.createOneShot(18, VibrationEffect.DEFAULT_AMPLITUDE))
            }
        } catch (_: Exception) {
        }
    }

    private fun batteryLevel(): Int = try {
        ctx.getSystemService(BatteryManager::class.java)
            ?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY) ?: -1
    } catch (_: Exception) {
        -1
    }

    // ------------------------------------------------------------ geometria

    private fun screenW(): Int {
        return if (Build.VERSION.SDK_INT >= 30) {
            wm.currentWindowMetrics.bounds.width()
        } else {
            ctx.resources.displayMetrics.widthPixels
        }
    }

    private fun pillW() = dp(prefs.getInt(Prefs.WIDTH, Prefs.DEF_W))
    private fun pillH() = dp(prefs.getInt(Prefs.HEIGHT, Prefs.DEF_H))
    private fun offX() = dp(prefs.getInt(Prefs.OFF_X, Prefs.DEF_X))

    private fun compactW(): Int = min(pillW() + 2 * dp(78), screenW() - 2 * dp(8))
    private fun compactH(): Int = max(pillH(), dp(30))
    private fun expandedW(): Int = min(screenW() - 2 * dp(10), dp(520))

    /** Converte uma largura em deslocamento X, mantendo-a dentro da tela. */
    private fun clampedX(w: Int): Int {
        val sw = screenW()
        val m = dp(6)
        val center = sw / 2 + offX()
        var left = center - w / 2
        left = left.coerceIn(m, max(m, sw - m - w))
        return left + w / 2 - sw / 2
    }

    private fun geoFor(s: State): Geo {
        island.setLayerSizes(compactW(), compactH(), expandedW())
        return when (s) {
            State.IDLE -> Geo(pillW(), pillH(), offX())
            State.COMPACT -> compactW().let { Geo(it, compactH(), clampedX(it)) }
            State.EXPANDED -> {
                val w = expandedW()
                Geo(w, max(island.measureExpanded(w), pillH()), clampedX(w))
            }
        }
    }

    private fun applyGeometry(g: Geo) {
        lp.width = max(1, g.w)
        lp.height = max(1, g.h)
        lp.x = g.x
    }

    private fun update() {
        if (!attached) return
        try { wm.updateViewLayout(island, lp) } catch (_: Exception) {}
    }

    private fun idleAlpha(): Float = if (alwaysVisible || calibrating) 1f else 0f

    private fun jumpTo(s: State) {
        animator?.cancel()
        state = s
        applyGeometry(geoFor(s))
        lp.y = dp(prefs.getInt(Prefs.OFF_Y, Prefs.DEF_Y))
        island.compact.alpha = if (s == State.COMPACT) 1f else 0f
        island.expanded.alpha = if (s == State.EXPANDED) 1f else 0f
        island.alpha = if (s == State.IDLE) idleAlpha() else 1f
        updateTouchable()
        update()
    }

    private fun animateTo(target: State, duration: Long = -1) {
        if (!attached) return
        animator?.cancel()
        val from = Geo(lp.width, lp.height, lp.x)
        val to = geoFor(target)
        state = target
        lp.y = dp(prefs.getInt(Prefs.OFF_Y, Prefs.DEF_Y))
        updateTouchable()

        val sC = island.compact.alpha
        val sE = island.expanded.alpha
        val sV = island.alpha
        val tC = if (target == State.COMPACT) 1f else 0f
        val tE = if (target == State.EXPANDED) 1f else 0f
        val tV = if (target == State.IDLE) idleAlpha() else 1f

        val dur = if (duration > 0) duration else when (target) {
            State.EXPANDED -> 480L
            State.COMPACT -> 380L
            State.IDLE -> 420L
        }
        animator = ValueAnimator.ofFloat(0f, 1f).apply {
            this.duration = dur
            interpolator = OvershootInterpolator(if (target == State.EXPANDED) 1.15f else 0.9f)
            addUpdateListener { a ->
                val v = a.animatedValue as Float
                val f = a.animatedFraction
                lp.width = max(1, lerp(from.w, to.w, v))
                lp.height = max(1, lerp(from.h, to.h, v))
                lp.x = lerp(from.x, to.x, v)
                update()
                island.compact.alpha = fade(sC, tC, f)
                island.expanded.alpha = fade(sE, tE, f)
                island.alpha = if (tV < sV) {
                    sV + (tV - sV) * clamp((f - 0.6f) / 0.4f)
                } else {
                    sV + (tV - sV) * clamp(f / 0.2f)
                }
            }
            start()
        }
    }

    private fun bounce() {
        if (state != State.IDLE || !attached) return
        val base = geoFor(State.IDLE)
        animator?.cancel()
        animator = ValueAnimator.ofFloat(0f, 1f, 0f).apply {
            duration = 320
            addUpdateListener { a ->
                val v = a.animatedValue as Float
                lp.width = base.w + (dp(14) * v).toInt()
                lp.height = base.h + (dp(3) * v).toInt()
                update()
            }
            start()
        }
        vibrate()
    }

    private fun updateTouchable() {
        val hidden = !enabled || landscape()
        val notTouch = hidden || (state == State.IDLE && !alwaysVisible && !calibrating)
        val old = lp.flags
        lp.flags = if (notTouch) {
            lp.flags or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
        } else {
            lp.flags and WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE.inv()
        }
        if (old != lp.flags) update()
    }

    private fun updateVisibility() {
        island.visibility = if (!enabled || landscape()) View.GONE else View.VISIBLE
        updateTouchable()
    }

    private fun onPrefsChanged() {
        island.setCalibration(calibrating)
        updateVisibility()
        if (!enabled) {
            queue.clear()
            handler.removeCallbacks(collapseRunnable)
            handler.removeCallbacks(idleRunnable)
        }
        if (animator?.isRunning != true) jumpTo(if (enabled) state else State.IDLE)
    }

    private fun lerp(a: Int, b: Int, t: Float): Int = (a + (b - a) * t).toInt()
    private fun clamp(v: Float): Float = v.coerceIn(0f, 1f)
    private fun fade(s: Float, t: Float, f: Float): Float =
        if (t > s) s + (t - s) * clamp((f - 0.35f) / 0.65f) else s + (t - s) * clamp(f / 0.3f)
}
