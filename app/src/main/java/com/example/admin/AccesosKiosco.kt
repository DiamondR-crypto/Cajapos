package com.example.admin

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings

/**
 * Los cuatro accesos del modo kiosco: WhatsApp, calculadora, llamadas y wifi.
 *
 * No es un lanzador completo: solo estos atajos. Cada uno se resuelve contra el telefono, y si
 * la app no esta instalada el boton sale deshabilitado en vez de fallar.
 *
 * Los paquetes que se resuelven se agregan a la lista permitida de la tarea bloqueada, para que
 * se puedan abrir sin salir del kiosco.
 */
object AccesosKiosco {

    const val PAQUETE_WHATSAPP = "com.whatsapp"

    data class Acceso(
        val id: String,
        val etiqueta: String,
        val detalle: String,
        val paquete: String?,
        val intent: Intent?,
        val disponible: Boolean
    )

    fun resolver(context: Context): List<Acceso> {
        val pm = context.packageManager
        return listOf(
            accesoWhatsApp(context, pm),
            accesoCalculadora(context, pm),
            accesoLlamadas(context, pm),
            accesoWifi(context, pm)
        )
    }

    private fun accesoWhatsApp(context: Context, pm: PackageManager): Acceso {
        val intent = try {
            pm.getLaunchIntentForPackage(PAQUETE_WHATSAPP)
        } catch (_: Exception) {
            null
        }
        return Acceso(
            id = "whatsapp",
            etiqueta = "WhatsApp",
            detalle = if (intent != null) "Abrir WhatsApp" else "No está instalado",
            paquete = if (intent != null) PAQUETE_WHATSAPP else null,
            intent = intent,
            disponible = intent != null
        )
    }

    private fun accesoCalculadora(context: Context, pm: PackageManager): Acceso {
        val intent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_APP_CALCULATOR)
        } else {
            Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
                .setPackage("com.android.calculator2")
        }
        val paquete = try {
            pm.resolveActivity(intent, PackageManager.MATCH_DEFAULT_ONLY)?.activityInfo?.packageName
        } catch (_: Exception) {
            null
        }
        return Acceso(
            id = "calculadora",
            etiqueta = "Calculadora",
            detalle = if (paquete != null) "Abrir calculadora" else "No está instalada",
            paquete = paquete,
            intent = if (paquete != null) intent else null,
            disponible = paquete != null
        )
    }

    private fun accesoLlamadas(context: Context, pm: PackageManager): Acceso {
        val intent = Intent(Intent.ACTION_DIAL, Uri.parse("tel:"))
        val paquete = try {
            pm.resolveActivity(intent, PackageManager.MATCH_DEFAULT_ONLY)?.activityInfo?.packageName
        } catch (_: Exception) {
            null
        }
        return Acceso(
            id = "llamadas",
            etiqueta = "Llamadas",
            detalle = if (paquete != null) "Abrir el marcador" else "No hay marcador",
            paquete = paquete,
            intent = if (paquete != null) intent else null,
            disponible = paquete != null
        )
    }

    private fun accesoWifi(context: Context, pm: PackageManager): Acceso {
        // Android 10 y mas: panel flotante de redes. Si no esta, la pantalla de ajustes de wifi.
        val panel = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q
        val intent = if (panel) {
            Intent(Settings.Panel.ACTION_WIFI)
        } else {
            Intent(Settings.ACTION_WIFI_SETTINGS)
        }
        val paquete = try {
            pm.resolveActivity(intent, PackageManager.MATCH_DEFAULT_ONLY)?.activityInfo?.packageName
        } catch (_: Exception) {
            null
        }
        val paqueteFinal = paquete ?: "com.android.settings"
        return Acceso(
            id = "wifi",
            etiqueta = "Wi-Fi",
            detalle = if (panel) "Panel de redes" else "Ajustes de Wi-Fi",
            paquete = paqueteFinal,
            intent = if (paquete != null) intent else Intent(Settings.ACTION_WIFI_SETTINGS),
            disponible = paquete != null || Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q
        )
    }

    /** Paquetes que hay que permitir en la tarea bloqueada para que estos accesos abran. */
    fun paquetesPermitidos(context: Context): Array<String> {
        val base = mutableListOf(context.packageName)
        resolver(context).forEach { acceso ->
            val p = acceso.paquete?.trim().orEmpty()
            if (p.isNotBlank() && !base.contains(p)) base.add(p)
        }
        // El panel de wifi es del sistema; si hay que caer a Ajustes, tiene que estar permitido.
        if (!base.contains("com.android.settings")) base.add("com.android.settings")
        return base.toTypedArray()
    }

    /** Abre el acceso. Devuelve false si no se pudo. */
    fun abrir(context: Context, acceso: Acceso): Boolean {
        val intent = acceso.intent ?: return false
        return try {
            val paraAbrir = Intent(intent).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(paraAbrir)
            true
        } catch (_: Exception) {
            false
        }
    }
}
