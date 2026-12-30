package com.example.utils

import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/**
 * Garantia que se ofrece por un producto: cuanto dura y hasta cuando vale.
 *
 * Se guarda por renglon de la venta. El vencimiento se calcula desde el momento de la venta, no
 * desde que se imprime el ticket, asi el papel y el sistema dicen siempre lo mismo.
 */
object Garantia {
    const val UNIDAD_DIAS = "DIAS"
    const val UNIDAD_MESES = "MESES"

    /** Duraciones que se ofrecen con un toque en el cobro. */
    val ATAJOS: List<Pair<Int, String>> = listOf(
        7 to UNIDAD_DIAS,
        30 to UNIDAD_DIAS,
        3 to UNIDAD_MESES,
        6 to UNIDAD_MESES,
        12 to UNIDAD_MESES
    )

    /** "7 días", "3 meses", "1 año". Vacio si no hay garantia. */
    fun textoDuracion(valor: Int, unidad: String): String {
        if (valor <= 0) return ""
        return when (unidad) {
            UNIDAD_MESES -> when (valor) {
                1 -> "1 mes"
                12 -> "1 año"
                else -> "$valor meses"
            }
            else -> if (valor == 1) "1 día" else "$valor días"
        }
    }

    /**
     * Fecha de vencimiento. Los meses se suman como meses de calendario (3 meses desde el 29/12 es
     * el 29/03), no como 90 dias, que es lo que el cliente espera cuando le dicen "3 meses".
     */
    fun vencimientoDesde(desde: Long, valor: Int, unidad: String): Long {
        if (valor <= 0 || desde <= 0L) return 0L
        val calendario = Calendar.getInstance().apply { timeInMillis = desde }
        if (unidad == UNIDAD_MESES) {
            calendario.add(Calendar.MONTH, valor)
        } else {
            calendario.add(Calendar.DAY_OF_YEAR, valor)
        }
        return calendario.timeInMillis
    }

    fun fechaVencimiento(ts: Long): String =
        if (ts <= 0L) "" else SimpleDateFormat("dd/MM/yyyy", Locale.getDefault()).format(Date(ts))

    /** Lo que sale impreso: "Garantía: 3 meses, hasta 29/03/2027". Nulo si el renglon no tiene. */
    fun textoImpreso(valor: Int, unidad: String, vencimiento: Long): String? {
        if (valor <= 0) return null
        val duracion = textoDuracion(valor, unidad)
        if (duracion.isBlank()) return null
        val fecha = fechaVencimiento(vencimiento)
        return if (fecha.isBlank()) "Garantía: $duracion" else "Garantía: $duracion, hasta $fecha"
    }
}
