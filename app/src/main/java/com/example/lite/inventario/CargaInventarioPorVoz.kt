package com.example.lite.inventario

import com.example.lite.comandos.MotorComandos

/**
 * Carga de un producto al inventario preguntando un dato por vez y esperando la respuesta.
 *
 * Es Kotlin puro: no habla ni guarda nada. Devuelve en que paso esta y que hay que preguntar, y
 * quien lo usa decide si lo dice en voz alta, lo muestra en pantalla y cuando guarda. Asi se puede
 * probar con respuestas escritas, sin microfono y sin telefono.
 *
 * Se puede cancelar en cualquier paso, y si al final dice que no, se descarta lo cargado.
 */
enum class Paso {
    NOMBRE,
    PRECIO,
    STOCK,
    CATEGORIA,
    IVA,
    CONFIRMAR,
    TERMINADO,
    CANCELADO
}

data class ProductoBorrador(
    val nombre: String = "",
    val precioUsd: Double? = null,
    val stock: Double? = null,
    val categoria: String = "",
    val llevaIva: Boolean? = null
)

class CargaInventarioPorVoz {

    var paso: Paso = Paso.NOMBRE
        private set

    var borrador: ProductoBorrador = ProductoBorrador()
        private set

    var ultimoError: String? = null
        private set

    /** Lo que hay que preguntar en el paso actual, para decirlo y mostrarlo. */
    val pregunta: String
        get() = when (paso) {
            Paso.NOMBRE -> "¿Cómo se llama el producto?"
            Paso.PRECIO -> "¿Cuál es el precio en dólares de ${borrador.nombre}?"
            Paso.STOCK -> "¿Cuántas unidades hay de ${borrador.nombre}?"
            Paso.CATEGORIA -> "¿En qué categoría va ${borrador.nombre}?"
            Paso.IVA -> "¿${borrador.nombre} lleva IVA?"
            Paso.CONFIRMAR -> resumen()
            Paso.TERMINADO -> "Listo, guardé ${borrador.nombre}."
            Paso.CANCELADO -> "Cancelado, no guardé nada."
        }

    /** Resumen que se lee antes de guardar: se repite todo lo entendido. */
    fun resumen(): String {
        val iva = if (borrador.llevaIva == true) "con IVA" else "sin IVA"
        val precio = borrador.precioUsd?.let { formatear(it) } ?: "sin precio"
        val stock = borrador.stock?.let { formatear(it) } ?: "sin stock"
        val categoria = borrador.categoria.ifBlank { "sin categoría" }
        return "Voy a guardar ${borrador.nombre}, precio $precio dólares, $stock unidades, " +
            "categoría $categoria, $iva. ¿Está bien?"
    }

    fun iniciar() {
        paso = Paso.NOMBRE
        borrador = ProductoBorrador()
        ultimoError = null
    }

    /**
     * Toma lo que dijo el usuario en el paso actual y avanza.
     *
     * Si la respuesta no sirve (por ejemplo un precio que no es un número), se queda en el mismo
     * paso y deja [ultimoError] para que la pantalla lo muestre y se vuelva a preguntar.
     */
    fun responder(texto: String): Paso {
        ultimoError = null
        val limpio = MotorComandos.normalizar(texto)

        if (limpio == "cancelar" || limpio == "cancela" || limpio == "salir") {
            paso = Paso.CANCELADO
            return paso
        }

        when (paso) {
            Paso.NOMBRE -> {
                if (limpio.isBlank()) {
                    ultimoError = "No escuché el nombre."
                    return paso
                }
                borrador = borrador.copy(nombre = texto.trim())
                paso = Paso.PRECIO
            }

            Paso.PRECIO -> {
                val valor = Numeros.parsear(limpio)
                if (valor == null || valor < 0.0) {
                    ultimoError = "No entendí el precio. Decí un número, por ejemplo 12 con 50."
                    return paso
                }
                borrador = borrador.copy(precioUsd = valor)
                paso = Paso.STOCK
            }

            Paso.STOCK -> {
                val valor = Numeros.parsear(limpio)
                if (valor == null || valor < 0.0) {
                    ultimoError = "No entendí la cantidad. Decí un número."
                    return paso
                }
                borrador = borrador.copy(stock = valor)
                paso = Paso.CATEGORIA
            }

            Paso.CATEGORIA -> {
                if (limpio.isBlank()) {
                    ultimoError = "No escuché la categoría."
                    return paso
                }
                borrador = borrador.copy(categoria = texto.trim())
                paso = Paso.IVA
            }

            Paso.IVA -> {
                val respuesta = Numeros.siNo(limpio)
                if (respuesta == null) {
                    ultimoError = "Decí sí o no: ¿lleva IVA?"
                    return paso
                }
                borrador = borrador.copy(llevaIva = respuesta)
                paso = Paso.CONFIRMAR
            }

            Paso.CONFIRMAR -> {
                when (Numeros.siNo(limpio)) {
                    true -> paso = Paso.TERMINADO
                    false -> {
                        borrador = ProductoBorrador()
                        paso = Paso.NOMBRE
                        ultimoError = "Listo, lo descarté. Empecemos de nuevo."
                    }
                    null -> ultimoError = "Decí sí para guardar, o no para descartarlo."
                }
            }

            Paso.TERMINADO, Paso.CANCELADO -> Unit
        }
        return paso
    }

    private fun formatear(valor: Double): String =
        if (kotlin.math.abs(valor - valor.toLong()) < 0.001) valor.toLong().toString()
        else String.format(java.util.Locale.US, "%.2f", valor)
}

/** Números y sí/no como los dice la gente al hablar. */
object Numeros {

    private val palabras = mapOf(
        "cero" to 0.0, "uno" to 1.0, "una" to 1.0, "dos" to 2.0, "tres" to 3.0,
        "cuatro" to 4.0, "cinco" to 5.0, "seis" to 6.0, "siete" to 7.0, "ocho" to 8.0,
        "nueve" to 9.0, "diez" to 10.0, "once" to 11.0, "doce" to 12.0, "trece" to 13.0,
        "catorce" to 14.0, "quince" to 15.0, "dieciseis" to 16.0, "diecisiete" to 17.0,
        "dieciocho" to 18.0, "diecinueve" to 19.0, "veinte" to 20.0, "treinta" to 30.0,
        "cuarenta" to 40.0, "cincuenta" to 50.0, "sesenta" to 60.0, "setenta" to 70.0,
        "ochenta" to 80.0, "noventa" to 90.0, "cien" to 100.0, "ciento" to 100.0,
        "mil" to 1000.0, "medio" to 0.5
    )

    /**
     * Convierte lo que se dijo en un número. Acepta "12", "12,50", "12.50", "doce",
     * "doce con cincuenta" y "veinte y cinco".
     */
    fun parsear(texto: String): Double? {
        val limpio = texto.trim()
        if (limpio.isEmpty()) return null

        // "12 con 50" son doce con cincuenta centavos: la parte entera y los centavos van dichos
        // por separado, y no es lo mismo que "12".
        val enteroYCentavos = Regex("(\\d+)\\s+con\\s+(\\d+)").find(limpio)
        if (enteroYCentavos != null) {
            val entero = enteroYCentavos.groupValues[1].toDoubleOrNull() ?: return null
            val centavos = enteroYCentavos.groupValues[2].toDoubleOrNull() ?: return null
            return entero + centavos / 100.0
        }

        val conDigitos = Regex("(\\d+)(?:[.,](\\d+))?").find(limpio)
        if (conDigitos != null) {
            val entero = conDigitos.groupValues[1].toDoubleOrNull() ?: return null
            val decimales = conDigitos.groupValues[2]
            if (decimales.isEmpty()) return entero
            val fraccion = decimales.toDouble() / Math.pow(10.0, decimales.length.toDouble())
            return entero + fraccion
        }

        val partes = MotorComandos.normalizar(limpio)
            .replace(" y ", " ")
            .split(' ')
            .filter { it.isNotBlank() }

        var total: Double? = null
        var fraccion: Double? = null
        var despuesDeCon = false
        for (parte in partes) {
            if (parte == "con") {
                despuesDeCon = true
                continue
            }
            val valor = palabras[parte] ?: return null
            if (despuesDeCon) {
                fraccion = (fraccion ?: 0.0) + valor
            } else {
                total = (total ?: 0.0) + valor
            }
        }
        val base = total ?: return null
        val centavos = fraccion?.let { if (it >= 1.0) it / 100.0 else it } ?: 0.0
        return base + centavos
    }

    /** Interpreta sí o no como se dice hablando. Devuelve null si no se entendió. */
    fun siNo(texto: String): Boolean? {
        val limpio = MotorComandos.normalizar(texto)
        return when (limpio) {
            "si", "claro", "dale", "correcto", "esta bien", "asi es", "confirmo" -> true
            "no", "nada", "negativo", "incorrecto", "esta mal", "corregir" -> false
            else -> null
        }
    }
}
