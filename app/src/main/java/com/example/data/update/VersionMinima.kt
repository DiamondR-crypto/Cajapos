package com.example.data.update

/**
 * Regla de version minima que fija el panel de licencias.
 *
 * Bloquea solo cuando se cumplen las tres cosas juntas:
 *  1. la app sabe la version minima (la leyo de una licencia que respondio bien),
 *  2. la version instalada esta por debajo de ese minimo,
 *  3. el minimo lleva al menos [MARGEN_DIAS] dias publicado.
 *
 * Si el chequeo fallo, o si el minimo es nuevo, no bloquea: avisa y deja trabajar. Un dia sin
 * internet no puede dejar una tienda sin poder vender.
 */
object VersionMinima {

    /** Dias de margen desde que la app vio por primera vez el minimo. */
    const val MARGEN_DIAS = 3

    /**
     * Nombre del campo en `user_licenses` que fija el panel de licencias.
     * Pendiente de confirmar con el panel: cambiarlo aca alcanza.
     */
    const val CAMPO_LICENCIA = "minAppVersion"

    /** Acepta "2.1.0", "v2.1.0" o un versionCode entero ("20100"). */
    fun codigoDeVersion(valor: String?): Int? {
        val limpio = valor?.trim()?.removePrefix("v")?.removePrefix("V")?.trim().orEmpty()
        if (limpio.isBlank()) return null
        if (!limpio.contains('.')) return limpio.toIntOrNull()
        val partes = limpio.split('.', '-', '+').filter { it.isNotEmpty() }
        if (partes.size < 2) return null
        val mayor = partes.getOrNull(0)?.toIntOrNull() ?: return null
        val menor = partes.getOrNull(1)?.toIntOrNull() ?: return null
        val parche = partes.getOrNull(2)?.takeWhile { it.isDigit() }?.toIntOrNull() ?: 0
        return mayor * 10000 + menor * 100 + parche
    }

    data class Decision(
        val bloquear: Boolean,
        /** La version instalada esta por debajo del minimo (con o sin margen cumplido). */
        val desactualizada: Boolean = false,
        val minimo: Int? = null,
        val motivo: String = ""
    )

    fun decidir(
        versionInstalada: String?,
        versionMinima: String?,
        primeraVezVistoMs: Long?,
        ahoraMs: Long = System.currentTimeMillis(),
        margenDias: Int = MARGEN_DIAS
    ): Decision {
        val minimo = codigoDeVersion(versionMinima)
            ?: return Decision(false, false, null, "La licencia no fija una version minima.")
        val instalada = codigoDeVersion(versionInstalada)
            ?: return Decision(false, false, minimo, "No se pudo leer la version instalada.")
        if (instalada >= minimo) {
            return Decision(false, false, minimo, "La version instalada alcanza el minimo.")
        }
        val desde = primeraVezVistoMs
            ?: return Decision(false, true, minimo, "El minimo es nuevo: todavia no corresponde bloquear.")
        val dias = (ahoraMs - desde) / (24L * 60L * 60L * 1000L)
        return if (dias >= margenDias) {
            Decision(true, true, minimo, "Hay que actualizar la app para seguir.")
        } else {
            Decision(false, true, minimo, "El minimo lleva $dias dia(s): se avisa, no se bloquea.")
        }
    }
}
