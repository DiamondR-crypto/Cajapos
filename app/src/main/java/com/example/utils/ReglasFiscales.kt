package com.example.utils

/**
 * Reglas de la emision fiscal que no dependen de Android ni de la red.
 *
 * Viven aca para poder probarlas sin levantar la app y para que la pantalla de
 * Ajustes, la emision automatica y el ticket usen exactamente el mismo criterio.
 */
object ReglasFiscales {

    /** Que falta configurar para poder emitir, o null si esta todo. */
    fun faltaConfiguracion(baseUrl: String, usuario: String, clave: String): String? {
        val url = baseUrl.trim()
        return when {
            url.isEmpty() ->
                "Falta la URL Base API en Ajustes > Imprenta Digital."
            !url.startsWith("http://", ignoreCase = true) && !url.startsWith("https://", ignoreCase = true) ->
                "La URL Base API tiene que empezar con http:// o https://."
            usuario.isBlank() ->
                "Falta el usuario de la API en Ajustes > Imprenta Digital."
            clave.isBlank() ->
                "Falta la clave de la API en Ajustes > Imprenta Digital."
            else -> null
        }
    }

    /** La URL sin barra final, que es como la esperan /Autenticacion y /Emision. */
    fun normalizarUrl(baseUrl: String): String = baseUrl.trim().trimEnd('/')

    /** Aviso cuando la URL no termina en /api, que es lo que publica la imprenta. */
    fun avisoDeUrl(baseUrl: String): String? {
        val url = normalizarUrl(baseUrl)
        if (url.isEmpty()) return null
        return if (url.endsWith("/api", ignoreCase = true)) null
        else "La URL no termina en /api. La imprenta publica sus metodos como {URL}/api/Autenticacion."
    }

    /** La factura ya tiene numero de control: no hay que emitir de nuevo. */
    fun yaEmitida(estadoFiscal: String, control: String): Boolean =
        estadoFiscal.equals("EMITIDA", ignoreCase = true) && control.isNotBlank()

    /**
     * Con la imprenta digital activa, el ticket no se comparte sin intentar la
     * emision primero: se consulta el estado y se emite si falta.
     */
    fun hayQueAsegurarAntesDeCompartir(imprentaActiva: Boolean, estadoFiscal: String, control: String): Boolean =
        imprentaActiva && !yaEmitida(estadoFiscal, control)

    /**
     * Si la emision no se pudo confirmar, el ticket se puede compartir igual pero
     * marcado como "sin numero fiscal": un dia que la imprenta este caida el
     * cliente tiene que poder recibir su ticket.
     */
    fun puedeCompartirSinNumeroFiscal(imprentaActiva: Boolean, estadoFiscal: String, control: String): Boolean =
        !yaEmitida(estadoFiscal, control) && estadoFiscal.isNotBlank()

    /** Texto que se le muestra al cajero cuando la factura quedo sin numero. */
    fun leyendaSinNumeroFiscal(motivo: String): String {
        val limpio = motivo.trim().ifEmpty { "la imprenta no respondio" }
        return "Ticket SIN numero fiscal: $limpio"
    }
}
