package com.victorlanes.dynamicisland

import android.app.Activity
import android.app.AlertDialog
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.BatteryManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import kotlin.math.max
import kotlin.math.roundToInt

class MainActivity : Activity() {

    private lateinit var p: SharedPreferences
    private val refreshers = mutableListOf<() -> Unit>()
    private val handler = Handler(Looper.getMainLooper())

    private val colorBg = 0xFF000000.toInt()
    private val colorCard = 0xFF1C1C1E.toInt()
    private val colorGray = 0xFF9A9AA0.toInt()
    private val colorBlue = 0xFF0A84FF.toInt()
    private val colorGreen = 0xFF30D158.toInt()
    private val colorRed = 0xFFFF453A.toInt()

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density + 0.5f).toInt()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        p = Prefs.get(this)
        window.statusBarColor = colorBg
        window.navigationBarColor = colorBg
        setContentView(buildUi())
    }

    override fun onResume() {
        super.onResume()
        p.edit().putBoolean(Prefs.CALIBRATING, true).apply()
        if (!isAccessibilityEnabled(this)) OverlayService.start(this)
        refreshAll()
        // os serviços podem demorar um pouco para subir
        handler.postDelayed({ refreshAll() }, 800)
    }

    override fun onPause() {
        p.edit().putBoolean(Prefs.CALIBRATING, false).apply()
        super.onPause()
    }

    private fun refreshAll() = refreshers.forEach { it() }

    // ------------------------------------------------------------ UI

    private fun buildUi(): View {
        val root = LinearLayout(this)
        root.orientation = LinearLayout.VERTICAL
        root.setPadding(dp(16), dp(56), dp(16), dp(32))

        root.addView(text("Ilha Dinâmica", 30f, Color.WHITE, bold = true))
        root.addView(text("Suas notificações saindo da câmera, como no iPhone.", 14f, colorGray).apply {
            setPadding(0, dp(4), 0, dp(12))
        })

        // ---------- permissões
        root.addView(section("PERMISSÕES"))
        val perms = card()
        perms.addView(permRow(
            "Acesso às notificações",
            "Necessário para a ilha ler e mostrar as notificações.",
            { isNotificationAccessEnabled(this) },
            "Abrir",
        ) { open(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) })
        perms.addView(divider())
        perms.addView(permRow(
            "Acessibilidade (recomendado)",
            "Deixa a ilha por cima da barra de status, exatamente na câmera. " +
                "No Android 13+, se aparecer \"configuração restrita\", toque em \"Liberar configurações restritas\", " +
                "depois no menu ⋮ → \"Permitir configurações restritas\" e volte aqui.",
            { isAccessibilityEnabled(this) },
            "Abrir",
        ) { open(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) })
        perms.addView(smallButton("Liberar configurações restritas") {
            open(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))
        })
        perms.addView(divider())
        perms.addView(permRow(
            "Sobreposição (modo alternativo)",
            "Use se não quiser ativar a acessibilidade. A ilha fica logo abaixo dos ícones da barra de status.",
            { Settings.canDrawOverlays(this) },
            "Abrir",
        ) {
            open(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
        })
        perms.addView(divider())
        perms.addView(permRow(
            "Sem restrição de bateria",
            "Evita que o sistema feche a ilha em segundo plano.",
            { getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(packageName) },
            "Permitir",
        ) {
            open(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:$packageName")))
        })
        root.addView(perms)

        val status = text("", 13f, colorGray).apply { setPadding(dp(4), dp(8), dp(4), 0) }
        refreshers.add {
            status.text = when {
                IslandBus.accessibilityRunning -> "● Ilha ativa (modo acessibilidade)"
                IslandBus.overlayRunning -> "● Ilha ativa (modo sobreposição)"
                else -> "○ Ilha parada — ative a acessibilidade ou a sobreposição"
            }
            status.setTextColor(if (IslandBus.islandRunning) colorGreen else colorRed)
        }
        root.addView(status)

        // ---------- geral
        root.addView(section("GERAL"))
        val general = card()
        general.addView(switchRow("Ativar ilha", Prefs.ENABLED, true))
        general.addView(switchRow("Pílula sempre visível na câmera", Prefs.ALWAYS, true))
        general.addView(switchRow("Mostrar conteúdo das mensagens", Prefs.SHOW_CONTENT, true))
        general.addView(switchRow("Ocultar conteúdo com a tela bloqueada", Prefs.HIDE_LOCKED, true))
        general.addView(switchRow("Ignorar notificações persistentes", Prefs.IGNORE_ONGOING, true))
        general.addView(switchRow("Ignorar notificações silenciosas", Prefs.IGNORE_SILENT, true))
        general.addView(switchRow("Animação ao conectar o carregador", Prefs.CHARGING, true))
        general.addView(switchRow("Vibrar ao expandir", Prefs.HAPTIC, true))
        root.addView(general)

        // ---------- posição
        root.addView(section("POSIÇÃO NA CÂMERA"))
        val pos = card()
        pos.addView(text(
            "Com o app aberto, a ilha aparece com contorno vermelho. Ajuste até cobrir a câmera.",
            13f, colorGray,
        ).apply { setPadding(0, 0, 0, dp(8)) })
        pos.addView(button("Detectar câmera automaticamente") { detectCamera() })
        pos.addView(slider("Largura", Prefs.WIDTH, 40, 260, Prefs.DEF_W, "dp"))
        pos.addView(slider("Altura", Prefs.HEIGHT, 16, 60, Prefs.DEF_H, "dp"))
        pos.addView(slider("Horizontal", Prefs.OFF_X, -200, 200, Prefs.DEF_X, "dp"))
        pos.addView(slider("Vertical", Prefs.OFF_Y, -20, 80, Prefs.DEF_Y, "dp"))
        pos.addView(smallButton("Restaurar padrão") {
            p.edit()
                .putInt(Prefs.WIDTH, Prefs.DEF_W).putInt(Prefs.HEIGHT, Prefs.DEF_H)
                .putInt(Prefs.OFF_X, Prefs.DEF_X).putInt(Prefs.OFF_Y, Prefs.DEF_Y)
                .apply()
            refreshAll()
        })
        root.addView(pos)

        // ---------- tempo
        root.addView(section("TEMPO"))
        val time = card()
        time.addView(slider("Tempo expandida", Prefs.DURATION, 2, 15, Prefs.DEF_DURATION, "s"))
        time.addView(slider("Ícone ao lado da câmera depois", Prefs.COMPACT, 0, 30, Prefs.DEF_COMPACT, "s"))
        root.addView(time)

        // ---------- apps
        root.addView(section("APPS"))
        val apps = card()
        val excludedInfo = text("", 13f, colorGray)
        refreshers.add {
            val n = p.getStringSet(Prefs.EXCLUDED, emptySet())?.size ?: 0
            excludedInfo.text = if (n == 0) "Todos os apps aparecem na ilha." else "$n app(s) ignorado(s)."
        }
        apps.addView(excludedInfo)
        apps.addView(button("Escolher apps ignorados") { pickExcluded() })
        root.addView(apps)

        // ---------- testes
        root.addView(section("TESTAR"))
        val test = card()
        test.addView(button("Testar notificação") { testNotification(0) })
        test.addView(button("Testar em 5 s (vá para a tela inicial)") { testNotification(5000) })
        test.addView(button("Testar carregamento") {
            if (checkRunning()) {
                val lvl = getSystemService(BatteryManager::class.java)
                    .getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
                IslandBus.post(IslandEvent(IslandEvent.Type.CHARGING, "charging", battery = lvl))
            }
        })
        root.addView(test)

        root.addView(text(
            "Dicas: toque na ilha para abrir a notificação • deslize para cima para dispensar • " +
                "segure para fixar • toque na pílula para rever a última notificação.",
            12f, colorGray,
        ).apply { setPadding(dp(4), dp(16), dp(4), 0) })

        val scroll = ScrollView(this)
        scroll.setBackgroundColor(colorBg)
        scroll.addView(root)
        return scroll
    }

    private fun text(s: String, size: Float, color: Int, bold: Boolean = false) = TextView(this).apply {
        text = s
        textSize = size
        setTextColor(color)
        if (bold) typeface = Typeface.DEFAULT_BOLD
    }

    private fun section(title: String) = text(title, 12f, colorGray, bold = true).apply {
        setPadding(dp(4), dp(22), 0, dp(8))
        letterSpacing = 0.05f
    }

    private fun card() = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(16), dp(14), dp(16), dp(14))
        background = GradientDrawable().apply { cornerRadius = dp(18).toFloat(); setColor(colorCard) }
    }

    private fun divider() = View(this).apply {
        setBackgroundColor(0xFF2C2C2E.toInt())
        layoutParams = LinearLayout.LayoutParams(-1, 1).apply { topMargin = dp(12); bottomMargin = dp(12) }
    }

    private fun button(label: String, onClick: () -> Unit) = TextView(this).apply {
        text = label
        textSize = 15f
        setTextColor(Color.WHITE)
        typeface = Typeface.DEFAULT_BOLD
        gravity = Gravity.CENTER
        setPadding(dp(12), dp(12), dp(12), dp(12))
        background = GradientDrawable().apply { cornerRadius = dp(14).toFloat(); setColor(colorBlue) }
        layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) }
        setOnClickListener { onClick() }
    }

    private fun smallButton(label: String, onClick: () -> Unit) = TextView(this).apply {
        text = label
        textSize = 14f
        setTextColor(colorBlue)
        setPadding(0, dp(10), 0, dp(2))
        setOnClickListener { onClick() }
    }

    private fun permRow(
        title: String, desc: String, ok: () -> Boolean, action: String, onClick: () -> Unit,
    ): View {
        val box = LinearLayout(this)
        box.orientation = LinearLayout.VERTICAL
        val row = LinearLayout(this)
        row.orientation = LinearLayout.HORIZONTAL
        row.gravity = Gravity.CENTER_VERTICAL
        val col = LinearLayout(this)
        col.orientation = LinearLayout.VERTICAL
        val st = text("", 13f, colorGray)
        col.addView(text(title, 16f, Color.WHITE, bold = true))
        col.addView(st)
        row.addView(col, LinearLayout.LayoutParams(0, -2, 1f))
        val b = TextView(this).apply {
            text = action
            textSize = 14f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.WHITE)
            setPadding(dp(16), dp(8), dp(16), dp(8))
            setOnClickListener { onClick() }
        }
        row.addView(b)
        box.addView(row)
        box.addView(text(desc, 12f, colorGray).apply { setPadding(0, dp(4), 0, 0) })
        refreshers.add {
            val good = try { ok() } catch (_: Exception) { false }
            st.text = if (good) "✓ Ativado" else "✗ Desativado"
            st.setTextColor(if (good) colorGreen else colorRed)
            b.background = GradientDrawable().apply {
                cornerRadius = dp(16).toFloat(); setColor(if (good) 0xFF2C2C2E.toInt() else colorBlue)
            }
        }
        return box
    }

    @Suppress("UseSwitchCompatOrMaterialCode")
    private fun switchRow(label: String, key: String, def: Boolean): View {
        val s = Switch(this)
        s.text = label
        s.textSize = 15f
        s.setTextColor(Color.WHITE)
        s.setPadding(0, dp(6), 0, dp(6))
        refreshers.add {
            s.setOnCheckedChangeListener(null)
            s.isChecked = p.getBoolean(key, def)
            s.setOnCheckedChangeListener { _, checked -> p.edit().putBoolean(key, checked).apply() }
        }
        return s
    }

    private fun slider(label: String, key: String, min: Int, max: Int, def: Int, unit: String): View {
        val box = LinearLayout(this)
        box.orientation = LinearLayout.VERTICAL
        box.setPadding(0, dp(10), 0, 0)
        val l = text("", 14f, Color.WHITE)
        val sb = SeekBar(this)
        sb.min = min
        sb.max = max
        var dragging = false
        sb.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(bar: SeekBar, v: Int, user: Boolean) {
                l.text = "$label: $v $unit"
                if (user) p.edit().putInt(key, v).apply()
            }
            override fun onStartTrackingTouch(bar: SeekBar) { dragging = true }
            override fun onStopTrackingTouch(bar: SeekBar) { dragging = false }
        })
        box.addView(l)
        box.addView(sb, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(4) })
        refreshers.add {
            if (!dragging) {
                val v = p.getInt(key, def)
                sb.progress = v
                l.text = "$label: $v $unit"
            }
        }
        return box
    }

    // ------------------------------------------------------------ ações

    private fun open(i: Intent) {
        try {
            startActivity(i)
        } catch (_: Exception) {
            try {
                startActivity(Intent(Settings.ACTION_SETTINGS))
            } catch (_: Exception) {
            }
        }
    }

    private fun checkRunning(): Boolean {
        if (!IslandBus.islandRunning) {
            Toast.makeText(this, "Ative a acessibilidade ou a sobreposição primeiro.", Toast.LENGTH_LONG).show()
            return false
        }
        return true
    }

    private fun testNotification(delay: Long) {
        if (!checkRunning()) return
        val e = IslandEvent(
            type = IslandEvent.Type.NOTIFICATION,
            key = "test_${System.currentTimeMillis()}",
            pkg = packageName,
            appName = "Ilha Dinâmica",
            appIcon = applicationInfo.loadIcon(packageManager),
            title = "Notificação de teste",
            text = "É assim que suas notificações vão aparecer, saindo da câmera do celular.",
        )
        if (delay > 0) {
            Toast.makeText(this, "Saia do app, a notificação chega em 5 s", Toast.LENGTH_SHORT).show()
            handler.postDelayed({ IslandBus.post(e) }, delay)
        } else {
            IslandBus.post(e)
        }
    }

    private fun detectCamera() {
        if (Build.VERSION.SDK_INT < 28) {
            Toast.makeText(this, "Seu Android não informa a posição da câmera. Ajuste manualmente.", Toast.LENGTH_LONG).show()
            return
        }
        val decor = window.decorView
        val rects = decor.rootWindowInsets?.displayCutout?.boundingRects.orEmpty()
        val r = rects.minByOrNull { it.top }
        if (r == null || r.isEmpty) {
            Toast.makeText(this, "Nenhuma câmera no recorte da tela foi encontrada. Ajuste manualmente.", Toast.LENGTH_LONG).show()
            return
        }
        val loc = IntArray(2)
        decor.getLocationOnScreen(loc)
        val d = resources.displayMetrics.density
        val screenW = resources.displayMetrics.widthPixels
        val cx = r.centerX() + loc[0]
        val cy = r.centerY() + loc[1]
        val camW = r.width() / d
        val camH = r.height() / d

        val h = (camH + 6).roundToInt().coerceIn(24, 40)
        val w = max((h * 3.4f).roundToInt(), (camW + 40).roundToInt()).coerceIn(80, 220)
        val y = (cy / d - h / 2f).roundToInt().coerceIn(-20, 80)
        val x = ((cx - screenW / 2f) / d).roundToInt().coerceIn(-200, 200)
        p.edit()
            .putInt(Prefs.WIDTH, w).putInt(Prefs.HEIGHT, h)
            .putInt(Prefs.OFF_X, x).putInt(Prefs.OFF_Y, y)
            .apply()
        refreshAll()
        Toast.makeText(this, "Posição ajustada. Faça o ajuste fino nos controles.", Toast.LENGTH_SHORT).show()
    }

    private fun pickExcluded() {
        val pm = packageManager
        val launcher = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val apps = pm.queryIntentActivities(launcher, 0)
            .map { it.activityInfo.packageName to it.loadLabel(pm).toString() }
            .distinctBy { it.first }
            .filter { it.first != packageName }
            .sortedBy { it.second.lowercase() }
        val excluded = HashSet(p.getStringSet(Prefs.EXCLUDED, emptySet()) ?: emptySet())
        val labels = apps.map { it.second }.toTypedArray()
        val checked = apps.map { it.first in excluded }.toBooleanArray()
        AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle("Apps ignorados")
            .setMultiChoiceItems(labels, checked) { _, i, c ->
                if (c) excluded.add(apps[i].first) else excluded.remove(apps[i].first)
            }
            .setPositiveButton("Salvar") { _, _ ->
                p.edit().putStringSet(Prefs.EXCLUDED, HashSet(excluded)).apply()
                refreshAll()
            }
            .setNegativeButton("Cancelar", null)
            .show()
    }

    companion object {
        fun isNotificationAccessEnabled(ctx: Context): Boolean {
            val flat = Settings.Secure.getString(ctx.contentResolver, "enabled_notification_listeners") ?: return false
            val cn = ComponentName(ctx, NotifListener::class.java)
            return flat.contains(cn.flattenToString()) || flat.contains(cn.flattenToShortString())
        }

        fun isAccessibilityEnabled(ctx: Context): Boolean {
            if (IslandBus.accessibilityRunning) return true
            val flat = Settings.Secure.getString(
                ctx.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES,
            ) ?: return false
            val cn = ComponentName(ctx, IslandAccessibilityService::class.java)
            return flat.contains(cn.flattenToString()) || flat.contains(cn.flattenToShortString())
        }
    }
}
