package com.example.utils

import android.content.Context
import com.example.data.local.PreferencesManager

object ExportGate {
    fun isTrialExpired(context: Context): Boolean {
        val prefs = PreferencesManager(context.applicationContext)
        if (prefs.isLicensed) return false
        if (prefs.firstLaunchAt == 0L) return false
        return System.currentTimeMillis() - prefs.firstLaunchAt > 15L * 24L * 60L * 60L * 1000L
    }

    const val MESSAGE = "El período de prueba de 15 días terminó. Registra una clave de licencia para exportar."
}
