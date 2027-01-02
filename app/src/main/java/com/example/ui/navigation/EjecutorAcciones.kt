package com.example.ui.navigation

/**
 * Lo que la app hace cuando Oli decide ejecutar una accion del catalogo.
 *
 * No ejecuta nada por si mismo: devuelve una [OrdenApp] que la pantalla principal cumple. Asi el
 * motor de comandos y el chat pueden probarse sin telefono, y una accion que no tiene manejador no
 * se puede inventar (la prueba del mapa lo exige).
 */
sealed class OrdenApp {
    /** Abrir una pantalla. */
    data class Navegar(val ruta: String, val mensaje: String) : OrdenApp()

    /** Abrir una pantalla con el buscador ya cargado. */
    data class Filtrar(val ruta: String, val texto: String, val mensaje: String) : OrdenApp()

    /** Abrir una pantalla en una pestana concreta. */
    data class AbrirPestana(val ruta: String, val pestana: String, val mensaje: String) : OrdenApp()

    /** Generar y compartir un PDF. */
    data class ExportarPdf(val reporte: ReporteApp, val mensaje: String) : OrdenApp()
}

/** Los reportes que ya existen como funcion y que se pueden generar sin abrir la pantalla. */
enum class ReporteApp(val accion: String, val titulo: String, val donde: String) {
    DASHBOARD("exportar_dashboard_pdf", "reporte gerencial del Dashboard", "ui/dashboard/DashboardScreen.kt:601"),
    RESUMEN("exportar_resumen_pdf", "resumen de ventas", "ui/summary/SummaryScreen.kt:314"),
    // Inventario, puntos de venta y el reporte de ventas todavia se disparan solo desde su pantalla:
    // por eso sus acciones quedan como informativas hasta conectarlas.
    INVENTARIO("exportar_inventario_pdf", "inventario", "ui/inventory/InventoryScreen.kt:700"),
    PUNTOS_DE_VENTA("exportar_puntos_venta_pdf", "registros de puntos de venta", "ui/posterminal/PosTerminalExportDialog.kt:357"),
    VENTAS("reporte_ventas_pdf", "reporte de ventas del periodo", "ui/invoices/InvoicesScreen.kt:1262")
}

object EjecutorAcciones {

    /**
     * Los manejadores. Las pantallas se resuelven solas con su ruta; las acciones que generan un
     * PDF o abren una pestana se listan aparte.
     */
    val manejadores: Map<String, (Map<String, Any>) -> OrdenApp?> = buildMap {
        AccionesApp.todas.filter { it.tipo == TipoAccion.NAVEGAR }.forEach { accion ->
            put(accion.id) { _ ->
                OrdenApp.Navegar(accion.pantalla.route, "Abriendo ${accion.pantalla.title}.")
            }
        }

        put("buscar_factura") { args ->
            val texto = (args["texto"] as? String).orEmpty().trim()
            if (texto.isBlank()) {
                OrdenApp.Navegar(Screen.Invoices.route, "Abriendo Facturas. Decime el cliente o el numero.")
            } else {
                OrdenApp.Filtrar(Screen.Invoices.route, texto, "Buscando \"$texto\" en Facturas.")
            }
        }

        put("filtro_imprenta") { _ ->
            OrdenApp.AbrirPestana(Screen.Invoices.route, "imprenta", "Abriendo Facturas en la pestana Imprenta.")
        }

        ReporteApp.entries.forEach { reporte ->
            put(reporte.accion) { _ ->
                OrdenApp.ExportarPdf(reporte, "Preparando el PDF de ${reporte.titulo}.")
            }
        }
    }

    /**
     * Si Oli puede ejecutar esta accion sin ayuda de la persona: navegar siempre que tenga su
     * manejador, ejecutar si tiene manejador o una funcion de Oli que ya lo hace. Las consultas y
     * las informativas no se disparan desde aca.
     */
    fun puedeEjecutar(accion: AccionApp): Boolean = when (accion.tipo) {
        TipoAccion.NAVEGAR -> manejadores.containsKey(accion.id)
        TipoAccion.EJECUTAR -> manejadores.containsKey(accion.id) || accion.funcion != null
        TipoAccion.CONSULTAR, TipoAccion.INFORMATIVA -> false
    }

    /** Resuelve una accion por id. Devuelve null si no se puede ejecutar o no existe. */
    fun ejecutar(id: String, args: Map<String, Any> = emptyMap()): OrdenApp? {
        val accion = AccionesApp.porId(id) ?: return null
        if (!puedeEjecutar(accion)) return null
        return manejadores[id]?.invoke(args)
    }

    /**
     * La accion que corresponde a una frase dicha, si alguna coincide.
     *
     * Gana la frase mas larga: "exportar el dashboard" tiene que poder mas que "dashboard", que es
     * solo abrir la pantalla.
     */
    fun porFrase(frase: String): AccionApp? {
        val limpio = frase.trim().lowercase()
        if (limpio.isBlank()) return null
        return AccionesApp.todas
            // Solo las acciones que la app puede disparar sola. Navegar ya tiene su propio camino
            // (navigateToModule) y colarlo aca haria que "resumen de facturas de hoy" abriera la
            // pantalla de Resumen en vez de contestar.
            .filter { it.tipo == TipoAccion.EJECUTAR && puedeEjecutar(it) }
            .flatMap { accion -> accion.frases.map { it.lowercase() to accion } }
            .filter { (texto, _) -> limpio.contains(texto) }
            .maxByOrNull { (texto, _) -> texto.length }
            ?.second
    }
}
