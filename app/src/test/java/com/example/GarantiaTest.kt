package com.example

import com.example.utils.Garantia
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.util.Calendar

/**
 * La garantia se imprime con su duracion y su fecha de vencimiento. Los meses se cuentan como
 * meses de calendario, no como 30 dias: si no, "3 meses" vence antes de lo que el cliente espera.
 */
class GarantiaTest {

    private fun fecha(anio: Int, mes: Int, dia: Int, hora: Int = 12): Long =
        Calendar.getInstance().apply {
            clear()
            set(anio, mes - 1, dia, hora, 0, 0)
        }.timeInMillis

    @Test
    fun `la duracion se escribe como se lee en un ticket`() {
        assertEquals("7 días", Garantia.textoDuracion(7, Garantia.UNIDAD_DIAS))
        assertEquals("1 día", Garantia.textoDuracion(1, Garantia.UNIDAD_DIAS))
        assertEquals("3 meses", Garantia.textoDuracion(3, Garantia.UNIDAD_MESES))
        assertEquals("1 mes", Garantia.textoDuracion(1, Garantia.UNIDAD_MESES))
        assertEquals("1 año", Garantia.textoDuracion(12, Garantia.UNIDAD_MESES))
        assertEquals("", Garantia.textoDuracion(0, Garantia.UNIDAD_MESES))
    }

    @Test
    fun `tres meses desde diciembre vencen en marzo`() {
        val venta = fecha(2026, 12, 29)
        val vencimiento = Garantia.vencimientoDesde(venta, 3, Garantia.UNIDAD_MESES)
        assertEquals("29/03/2027", Garantia.fechaVencimiento(vencimiento))
    }

    @Test
    fun `un año desde diciembre vence en diciembre del año siguiente`() {
        val venta = fecha(2026, 12, 29)
        val vencimiento = Garantia.vencimientoDesde(venta, 12, Garantia.UNIDAD_MESES)
        assertEquals("29/12/2027", Garantia.fechaVencimiento(vencimiento))
    }

    @Test
    fun `los dias se cuentan corridos`() {
        val venta = fecha(2026, 12, 29)
        assertEquals(
            "05/01/2027",
            Garantia.fechaVencimiento(Garantia.vencimientoDesde(venta, 7, Garantia.UNIDAD_DIAS))
        )
        assertEquals(
            "28/01/2027",
            Garantia.fechaVencimiento(Garantia.vencimientoDesde(venta, 30, Garantia.UNIDAD_DIAS))
        )
    }

    @Test
    fun `el texto impreso lleva la duracion y hasta cuando vale`() {
        val venta = fecha(2026, 12, 29)
        val vencimiento = Garantia.vencimientoDesde(venta, 3, Garantia.UNIDAD_MESES)
        assertEquals(
            "Garantía: 3 meses, hasta 29/03/2027",
            Garantia.textoImpreso(3, Garantia.UNIDAD_MESES, vencimiento)
        )
    }

    @Test
    fun `sin garantia no se imprime nada`() {
        assertNull(Garantia.textoImpreso(0, "", 0L))
        assertNull(Garantia.textoImpreso(0, Garantia.UNIDAD_MESES, 0L))
        assertEquals(0L, Garantia.vencimientoDesde(fecha(2026, 12, 29), 0, Garantia.UNIDAD_MESES))
    }
}
