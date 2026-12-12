package com.victorlanes.dynamicisland

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        // Se a acessibilidade subir depois, ela mesma encerra a sobreposição.
        if (!MainActivity.isAccessibilityEnabled(context)) OverlayService.start(context)
    }
}
