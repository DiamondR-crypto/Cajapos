package com.example.admin

import android.app.ActivityOptions
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Rect
import android.net.Uri
import android.os.Build
import android.os.Bundle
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

    const val ID_WHATSAPP = "whatsapp"

    const val PAQUETE_WHATSAPP = "com.whatsapp"
    const val PAQUETE_WHATSAPP_BUSINESS = "com.whatsapp.w4b"

    /** El de la tienda (Business) primero; si solo esta el comun, ese. */
    private val PAQUETES_WHATSAPP = listOf(PAQUETE_WHATSAPP_BUSINESS, PAQUETE_WHATSAPP)

    /** ActivityOptions.WINDOWING_MODE_FREEFORM: la constante no esta en el SDK publico. */
    private const val MODO_VENTANA_FLOTANTE = 5

    /** Ajuste global que habilita las ventanas flotantes en la mayoria de los equipos. */
    private const val AJUSTE_FREEFORM = "enable_freeform_support"

    /** Tamano de la ventana flotante, fijado aca y no por el telefono. */
    private const val ANCHO_FLOTANTE = 0.72f
    private const val ALTO_FLOTANTE = 0.62f
    private const val MARGEN_FLOTANTE_DP = 8f

    const val ID_WIFI = "wifi"

    data class Acceso(
        val id: String,
        val etiqueta: String,
        val detalle: String,
        val paquete: String?,
        val intent: Intent?,
        val disponible: Boolean
    )

    /**
     * Los accesos disponibles en este telefono.
     *
     * [ventanaFlotante] lo pone quien muestra el panel: en kiosco los accesos se abren en ventana
     * flotante encima de la caja. El panel de Wi-Fi no entra: es un panel del sistema, no una app.
     */
    fun resolver(context: Context, ventanaFlotante: Boolean = false): List<Acceso> {
        val pm = context.packageManager
        val flotante = ventanaFlotante && soportaVentanaFlotante(context)
        return listOf(
            accesoWhatsApp(context, pm),
            accesoCalculadora(context, pm),
            accesoLlamadas(context, pm),
            accesoWifi(context, pm)
        ).map { acceso ->
            when {
                !acceso.disponible -> acceso
                acceso.id == ID_WIFI -> acceso
                flotante -> acceso.copy(detalle = "${acceso.detalle} · ventana flotante")
                ventanaFlotante -> acceso.copy(detalle = "${acceso.detalle} · pantalla completa")
                else -> acceso
            }
        }
    }

    private fun accesoWhatsApp(context: Context, pm: PackageManager): Acceso {
        // Primero WhatsApp Business (el de la tienda) y despues el comun. La pantalla principal
        // la resuelve el telefono; si no la expone, se resuelve el intent de lanzar el paquete.
        var intent: Intent? = null
        var paquete: String? = null
        PAQUETES_WHATSAPP.forEach { candidato ->
            if (paquete != null) return@forEach
            val deLanzamiento = try {
                pm.getLaunchIntentForPackage(candidato)
            } catch (_: Exception) {
                null
            } ?: Intent(Intent.ACTION_MAIN).apply {
                addCategory(Intent.CATEGORY_LAUNCHER)
                setPackage(candidato)
            }
            val resuelto = try {
                pm.resolveActivity(deLanzamiento, PackageManager.MATCH_DEFAULT_ONLY)?.activityInfo?.packageName
            } catch (_: Exception) {
                null
            }
            if (resuelto != null) {
                intent = deLanzamiento
                paquete = resuelto
            }
        }
        return Acceso(
            id = ID_WHATSAPP,
            etiqueta = "WhatsApp",
            detalle = if (paquete != null) "Abrir WhatsApp" else "No está instalado",
            paquete = paquete,
            intent = if (paquete != null) intent else null,
            disponible = paquete != null
        )
    }

    /**
     * Si el equipo puede abrir una app en ventana flotante. Depende del equipo: el sistema solo
     * acepta el pedido si el telefono declara soporte de ventanas flotantes (ajuste global
     * enable_freeform_support o la caracteristica del sistema). Un dueno de dispositivo no puede
     * prenderlo por si solo; hace falta el ajuste una vez por USB.
     */
    fun soportaVentanaFlotante(context: Context): Boolean {
        val porSistema = try {
            context.packageManager.hasSystemFeature(PackageManager.FEATURE_FREEFORM_WINDOW_MANAGEMENT)
        } catch (_: Exception) {
            false
        }
        val porAjuste = try {
            Settings.Global.getInt(context.contentResolver, AJUSTE_FREEFORM, 0) == 1
        } catch (_: Exception) {
            false
        }
        return porSistema || porAjuste
    }

    /** Tamano de la ventana flotante: chica, pegada arriba, para ver la caja detras. */
    private fun rectanguloFlotante(context: Context): Rect {
        val metricas = context.resources.displayMetrics
        val margen = (metricas.density * MARGEN_FLOTANTE_DP).toInt()
        val ancho = (metricas.widthPixels * ANCHO_FLOTANTE).toInt()
        val alto = (metricas.heightPixels * ALTO_FLOTANTE).toInt()
        return Rect(margen, margen, margen + ancho, margen + alto)
    }

    /**
     * Opciones para abrir en ventana flotante. La constante y el metodo de windowing mode no
     * estan en el SDK publico, por eso van por reflexion; si el telefono no los acepta, se
     * devuelve null y se abre normal. Los limites de la ventana si son publicos y alcanzan para
     * que el sistema la trate como flotante cuando soporta el modo.
     */
    private fun opcionesFlotantes(context: Context): Bundle? {
        return try {
            val opciones = ActivityOptions.makeBasic()
            try {
                val metodo = ActivityOptions::class.java
                    .getMethod("setLaunchWindowingMode", Int::class.javaPrimitiveType!!)
                metodo.invoke(opciones, MODO_VENTANA_FLOTANTE)
            } catch (_: Exception) {
                // Sin el metodo igual sirve: los limites alcanzan.
            }
            opciones.setLaunchBounds(rectanguloFlotante(context))
            opciones.toBundle()
        } catch (_: Exception) {
            null
        }
    }

    /** Paquetes de calculadora conocidos, como respaldo si el telefono no expone la categoria. */
    private val PAQUETES_CALCULADORA = listOf(
        "com.google.android.calculator",
        "com.android.calculator2",
        "com.android.calculator",
        "com.miui.calculator",
        "com.sec.android.app.popupcalculator",
        "com.coloros.calculator",
        "com.transsion.calculator",
        "com.oneplus.calculator"
    )

    private fun accesoCalculadora(context: Context, pm: PackageManager): Acceso {
        // 1) Por categoria (lo correcto, sin nombres fijos). 2) Si no resuelve, por variantes
        // conocidas. Lo que decide es resolveActivity: si el intent resuelve, el boton sirve.
        val intentos = mutableListOf<Intent>()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            intentos.add(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_APP_CALCULATOR))
        }
        PAQUETES_CALCULADORA.forEach { paquete ->
            try {
                pm.getLaunchIntentForPackage(paquete)?.let { intentos.add(it) }
            } catch (_: Exception) {
            }
        }
        intentos.forEach { intent ->
            val paquete = try {
                pm.resolveActivity(intent, PackageManager.MATCH_DEFAULT_ONLY)?.activityInfo?.packageName
            } catch (_: Exception) {
                null
            }
            if (paquete != null) {
                return Acceso(
                    id = "calculadora",
                    etiqueta = "Calculadora",
                    detalle = "Abrir calculadora",
                    paquete = paquete,
                    intent = intent,
                    disponible = true
                )
            }
        }
        return Acceso(
            id = "calculadora",
            etiqueta = "Calculadora",
            detalle = "No está disponible",
            paquete = null,
            intent = null,
            disponible = false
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

    /**
     * Abre el acceso. Devuelve false si no se pudo.
     *
     * En kiosco los accesos se piden en ventana flotante, con el tamano que fija esta clase, para
     * que el que cobra los vea encima de la caja. Si el telefono no la soporta, abren a pantalla
     * completa: el resultado es el mismo en cada toque, nunca una vez de cada forma.
     */
    fun abrir(context: Context, acceso: Acceso, ventanaFlotante: Boolean = false): Boolean {
        val intent = acceso.intent ?: return false
        val paraAbrir = Intent(intent).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val enFlotante = ventanaFlotante &&
            acceso.id != ID_WIFI &&
            soportaVentanaFlotante(context)
        if (enFlotante) {
            opcionesFlotantes(context)?.let { opciones ->
                try {
                    context.startActivity(paraAbrir, opciones)
                    return true
                } catch (_: Exception) {
                    // Se reintenta abajo, a pantalla completa.
                }
            }
        }
        return try {
            context.startActivity(paraAbrir)
            true
        } catch (_: Exception) {
            false
        }
    }
}
