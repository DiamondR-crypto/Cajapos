package com.example.data.update

/**
 * Regla de version minima que fija el panel de licencias (tabla `app_config`).
 *
 * Bloquea solo cuando se cumplen las cuatro cosas juntas:
 *  1. hay una version minima publicada,
 *  2. la version de la app es menor, comparando numero por numero ("2.1" = "2.1.0"),
 *  3. ya paso la fecha de publicacion mas los dias de gracia,
 *  4. la app tiene el dato de una lectura que respondio bien.
 *
 * Si la consulta falla, no bloquea: avisa y deja trabajar. Un dia sin internet no puede dejar una
 * tienda sin poder vender.
 */
object VersionMinima {

    /** Dias de gracia por defecto si la tabla no trae el dato. */
    const val DIAS_GRACIA_POR_DEFECTO = 7

    /** Separa "2.1.0" en numeros. Devuelve null si no es una version valida. */
    fun partes(valor: String?): List<Int>? {
        val limpio = valor?.trim()?.removePrefix("v")?.removePrefix("V")?.trim().orEmpty()
        if (limpio.isBlank()) return null
        val trozos = limpio.split('.').map { it.trim() }
        if (trozos.size > 3) return null
        val numeros = trozos.map { trozo -> trozo.takeWhile { it.isDigit() }.toIntOrNull() ?: return null }
        if (numeros.isEmpty()) return null
        return numeros
    }

    /** Compara numero por numero, tomando las partes que faltan como cero. */
    fun comparar(a: List<Int>, b: List<Int>): Int {
        val largo = maxOf(a.size, b.size)
        for (i in 0 until largo) {
            val izq = a.getOrElse(i) { 0 }
            val der = b.getOrElse(i) { 0 }
            if (izq != der) return if (izq < der) -1 else 1
        }
        return 0
    }

    /** true si [versionInstalada] es menor que [versionMinima]. */
    fun esMenor(versionInstalada: String?, versionMinima: String?): Boolean {
        val instalada = partes(versionInstalada) ?: return false
        val minima = partes(versionMinima) ?: return false
        return comparar(instalada, minima) < 0
    }

    data class Decision(
        val bloquear: Boolean,
        /** La version instalada esta por debajo del minimo (con o sin margen cumplido). */
        val desactualizada: Boolean = false,
        val versionMinima: String? = null,
        val motivo: String = ""
    )

    fun decidir(
        versionInstalada: String?,
        versionMinima: String?,
        publicadaEnMs: Long?,
        diasGracia: Int = DIAS_GRACIA_POR_DEFECTO,
        ahoraMs: Long = System.currentTimeMillis()
    ): Decision {
        val minima = versionMinima?.trim().orEmpty()
        if (minima.isBlank()) {
            return Decision(false, false, null, "La licencia no fija una version minima.")
        }
        if (partes(minima) == null) {
            return Decision(false, false, minima, "La version minima publicada no se entiende: no se bloquea.")
        }
        if (!esMenor(versionInstalada, minima)) {
            return Decision(false, false, minima, "La version instalada alcanza el minimo.")
        }
        val desde = publicadaEnMs
            ?: return Decision(false, true, minima, "Falta la fecha de publicacion del minimo: se avisa, no se bloquea.")
        val gracia = diasGracia.coerceIn(0, 90)
        val habilitadoDesde = desde + gracia * 24L * 60L * 60L * 1000L
        return if (ahoraMs >= habilitadoDesde) {
            Decision(true, true, minima, "Hay que actualizar la app para seguir.")
        } else {
            val faltan = ((habilitadoDesde - ahoraMs) / (24L * 60L * 60L * 1000L)) + 1
            Decision(false, true, minima, "Todavia estas en los $gracia dias de gracia: se avisa, no se bloquea (faltan $faltan dia(s)).")
        }
    }
}
