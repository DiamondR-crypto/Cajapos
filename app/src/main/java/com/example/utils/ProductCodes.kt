package com.example.utils

/**
 * Los codigos de los productos se comparan sin mayusculas y sin espacios, para que un lector
 * que agrega un espacio o cambia el tamaño de la letra igual encuentre el producto.
 */
object ProductCodes {

    /** Como se guarda un codigo leido o escrito: sin espacios al borde ni adentro. */
    fun clean(raw: String): String = raw.trim().replace(Regex("\\s+"), "")

    /** Forma de comparar: sin mayusculas y sin espacios. */
    fun normalize(raw: String): String = clean(raw).lowercase()

    /**
     * Siguiente codigo interno de la serie P-00001. Se usa cuando el producto se guarda sin
     * codigo, para que todo producto tenga un SKU con el que buscarlo.
     */
    fun nextInternalCode(existing: List<String>, prefijo: String = "P-"): String {
        val mayor = existing.mapNotNull { codigo ->
            if (!codigo.startsWith(prefijo, ignoreCase = true)) return@mapNotNull null
            val numero = codigo.substring(prefijo.length)
            if (numero.isNotEmpty() && numero.all { it.isDigit() }) numero.toIntOrNull() else null
        }.maxOrNull() ?: 0
        return prefijo + String.format(java.util.Locale.US, "%05d", mayor + 1)
    }

    fun sameCode(a: String, b: String): Boolean {
        val na = normalize(a)
        val nb = normalize(b)
        return na.isNotBlank() && na == nb
    }
}
