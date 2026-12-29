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

    fun sameCode(a: String, b: String): Boolean {
        val na = normalize(a)
        val nb = normalize(b)
        return na.isNotBlank() && na == nb
    }
}
