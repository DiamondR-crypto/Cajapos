package com.example

import com.example.data.local.Sale
import com.example.data.repository.construirFormasPagoFiscal
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * La imprenta rechaza el documento (1016) cuando la suma de FormasPago no da el total a pagar.
 * Estas pruebas fijan esa regla: con IGTF, con pago mixto, con redondeo y cuando falta plata.
 */
class CierreFormasPagoTest {

    private val tasa = 948.46

    private fun venta(
        totalFiscalBs: Double,
        igtfBs: Double = 0.0,
        cashUsd: Double = 0.0,
        mobileBs: Double = 0.0,
        casheaUsd: Double = 0.0,
        divisasElectronicasUsd: Double = 0.0,
        cardBs: Double = 0.0
    ) = Sale(
        customerName = "Cliente de prueba",
        customerDocument = "V-12345678",
        timestamp = 1767225600000L,
        rateBcv = tasa,
        totalUsd = (totalFiscalBs + igtfBs) / tasa,
        totalBs = totalFiscalBs + igtfBs,
        paymentCashUsd = cashUsd,
        paymentMobileBs = mobileBs,
        paymentCardBs = cardBs,
        paymentCasheaUsd = casheaUsd,
        paymentDivisasElectronicasUsd = divisasElectronicasUsd,
        igtfUsd = igtfBs / tasa,
        igtfBs = igtfBs
    )

    private fun sumaDe(formas: List<Map<String, Any>>): Double =
        formas.sumOf { (it["Monto"] as String).toDouble() }

    @Test
    fun `con IGTF y pago mixto la suma da el total al centimo`() {
        val totalFiscal = 46095.16
        val igtf = 1200.0
        // El cliente entrega 10 USD en efectivo, 25 USD por Cashea y el resto por Pago Movil.
        // Lo que se registra por cada metodo no lleva el IGTF: el IGTF se suma aparte al renglon.
        val pagosEnBolivares = 10.0 * tasa + 25.0 * tasa
        val venta = venta(
            totalFiscalBs = totalFiscal,
            igtfBs = igtf,
            cashUsd = 10.0,
            casheaUsd = 25.0,
            mobileBs = totalFiscal - pagosEnBolivares
        )

        val armado = construirFormasPagoFiscal(venta, "01/01/2026", totalFiscal)
        assertTrue("tiene que armar las formas de pago", armado.isSuccess)

        val (formas, total) = armado.getOrThrow()
        val suma = sumaDe(formas)
        assertEquals("la suma de FormasPago tiene que dar el total a pagar", totalFiscal + igtf, suma, 0.004)
        assertEquals("el total devuelto es el que se manda a la imprenta", suma, total, 0.0)
    }

    @Test
    fun `el IGTF viaja en el renglon de la forma de pago en divisas`() {
        val totalFiscal = 10000.0
        val igtf = 300.0
        val venta = venta(
            totalFiscalBs = totalFiscal,
            igtfBs = igtf,
            cashUsd = 10.0,
            mobileBs = totalFiscal - 10.0 * tasa
        )

        val (formas, _) = construirFormasPagoFiscal(venta, "01/01/2026", totalFiscal).getOrThrow()
        val efectivo = formas.first { it["Descripcion"] == "Efectivo Divisas" }
        val montoEfectivo = (efectivo["Monto"] as String).toDouble()
        assertEquals("el efectivo en divisas lleva su IGTF sumado", 10.0 * tasa + igtf, montoEfectivo, 0.004)
        assertEquals(totalFiscal + igtf, sumaDe(formas), 0.004)
    }

    @Test
    fun `una diferencia de centavos la absorbe el ultimo renglon`() {
        val totalFiscal = 1000.0
        val venta = venta(totalFiscalBs = totalFiscal, mobileBs = 999.99)

        val (formas, _) = construirFormasPagoFiscal(venta, "01/01/2026", totalFiscal).getOrThrow()
        assertEquals("un centavo de redondeo no puede romper el documento", 1000.0, sumaDe(formas), 0.004)
    }

    @Test
    fun `si falta mas de un bolivar no se emite`() {
        val totalFiscal = 1000.0
        val venta = venta(totalFiscalBs = totalFiscal, mobileBs = 900.0)

        val armado = construirFormasPagoFiscal(venta, "01/01/2026", totalFiscal)
        assertTrue("con 100 bolivares de menos no se puede emitir", armado.isFailure)
        assertTrue(
            "el aviso tiene que decir cuanto falta",
            armado.exceptionOrNull()?.message?.contains("faltan Bs. 100") == true
        )
    }
}
