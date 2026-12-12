package com.victorlanes.dynamicisland

import android.content.Context
import android.content.SharedPreferences

object Prefs {
    private const val FILE = "island"

    const val ENABLED = "enabled"
    const val WIDTH = "pill_w"          // dp
    const val HEIGHT = "pill_h"         // dp
    const val OFF_X = "off_x"           // dp (deslocamento a partir do centro)
    const val OFF_Y = "off_y"           // dp (a partir do topo da tela)
    const val DURATION = "duration"     // s expandida
    const val COMPACT = "compact"       // s com ícone ao lado da câmera
    const val ALWAYS = "always"         // pílula sempre visível
    const val SHOW_CONTENT = "content"  // mostrar texto
    const val HIDE_LOCKED = "hide_locked"
    const val IGNORE_ONGOING = "ongoing"
    const val IGNORE_SILENT = "silent"
    const val CHARGING = "charging"
    const val HAPTIC = "haptic"
    const val EXCLUDED = "excluded"
    const val CALIBRATING = "calibrating"

    const val DEF_W = 110
    const val DEF_H = 32
    const val DEF_X = 0
    const val DEF_Y = 10
    const val DEF_DURATION = 5
    const val DEF_COMPACT = 5

    fun get(ctx: Context): SharedPreferences =
        ctx.getSharedPreferences(FILE, Context.MODE_PRIVATE)
}
