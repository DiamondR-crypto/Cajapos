package com.example.ui.navigation

/**
 * El mapa de la app que recibe Oli.
 *
 * Se arma solo, de dos fuentes que ya existen en el codigo: [Screen.allSubModules] (las pantallas,
 * con su ruta) y [AccionesApp.todas] (las acciones de cada pantalla). No es un texto escrito a
 * mano, asi que no puede quedar viejo: si alguien agrega una pantalla o una accion y no la registra,
 * `MapaAppTest` falla la compilacion.
 *
 * Tambien dice lo que la app NO hace. Es la parte que evita que Oli invente caminos: si le
 * preguntan por algo que no esta en el mapa, la respuesta es que no esta y que hay parecido.
 */
object MapaApp {

    /** La regla que va pegada al mapa, para que Oli no invente ni niegue lo que si existe. */
    const val REGLA: String =
        "MAPA DE LA APP: esta lista esta sacada del codigo y es todo lo que la app tiene. " +
            "Si algo no figura aca, no existe: deci que no lo encontras y ofrece lo mas parecido que si este en la lista. " +
            "Nunca inventes un camino, y nunca mandes al navegador, al menu de Android ni a otro sistema: es una app Android instalada."

    /**
     * Lo que la app no tiene, comprobado en el codigo: no hay envio de correo, ni impresion por el
     * servicio del sistema, ni planillas de Excel.
     */
    val loQueNoHace: List<String> = listOf(
        "No tiene version web ni se usa desde el navegador: es una app Android instalada en el equipo.",
        "No manda correos ni facturas por email.",
        "No imprime con el servicio de impresion de Android: imprime en la impresora termica configurada en Ajustes.",
        "No exporta a Excel ni a Google Sheets: el inventario sale en CSV y los reportes en PDF.",
        "No tiene facturacion electronica en linea con el SENIAT: la numeracion y el comprobante son locales.",
        "No hace llamadas ni videollamadas.",
        "No tiene una version de escritorio."
    )

    private fun marca(tipo: TipoAccion): String = when (tipo) {
        TipoAccion.NAVEGAR -> "abrir"
        TipoAccion.CONSULTAR -> "consultar"
        TipoAccion.EJECUTAR -> "puedo hacerlo"
        TipoAccion.INFORMATIVA -> "solo explicar"
    }

    /**
     * El texto completo del mapa, listo para el prompt.
     *
     * Se recorre [Screen.allSubModules] en su orden, asi el texto es siempre el mismo entre turnos
     * (sirve para el cache de prefijo del modelo) y una pantalla nueva aparece sola.
     */
    fun texto(): String = buildString {
        appendLine(REGLA)
        appendLine("PANTALLAS Y ACCIONES:")
        val inicio = AccionesApp.dePantalla(Screen.Home)
        if (inicio.isNotEmpty()) {
            appendLine("- ${Screen.Home.title} (${Screen.Home.route}): " + inicio.joinToString("; ") { "${it.titulo} [${marca(it.tipo)}]" })
        }
        Screen.allSubModules.forEach { pantalla ->
            val acciones = AccionesApp.dePantalla(pantalla)
            if (acciones.isEmpty()) return@forEach
            appendLine("- ${pantalla.title} (${pantalla.route}): " + acciones.joinToString("; ") { "${it.titulo} [${marca(it.tipo)}]" })
        }
        appendLine("LO QUE LA APP NO HACE:")
        loQueNoHace.forEach { appendLine("- $it") }
    }.trimEnd()

    /** Las rutas de todas las pantallas, para navegar sin listas escritas a mano. */
    fun rutas(): List<String> = Screen.allSubModules.map { it.route }
}
