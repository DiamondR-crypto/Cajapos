package com.example.data.update

/**
 * Decide cuando se revisa si hay version nueva y cuando se avisa por notificacion.
 *
 * Separado de la consulta y de la notificacion para poder probarlo sin red ni telefono.
 */
object AvisoActualizacion {

    /** No se consulta mas de una vez por dia: abrir la app diez veces no son diez consultas. */
    const val INTERVALO_MINIMO_MS = 24L * 60L * 60L * 1000L

    /** Toca consultar si nunca se consulto o si paso el intervalo desde la ultima vez. */
    fun tocaConsultar(ahoraMs: Long, ultimaConsultaMs: Long): Boolean {
        if (ultimaConsultaMs <= 0L) return true
        if (ahoraMs < ultimaConsultaMs) return true
        return ahoraMs - ultimaConsultaMs >= INTERVALO_MINIMO_MS
    }

    /**
     * Toca avisar solo si la consulta salio bien, hay version nueva y esa publicacion todavia no
     * se aviso. Si la consulta fallo, silencio: no se molesta por algo que no se pudo confirmar.
     */
    fun tocaAvisar(estado: Actualizaciones.Estado, fechaAvisadaMs: Long): Boolean {
        if (!estado.consultado || !estado.hayNueva) return false
        val publicada = estado.fechaPublicadaMs ?: return false
        return publicada != fechaAvisadaMs
    }
}
