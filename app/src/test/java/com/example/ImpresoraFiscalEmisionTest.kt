package com.example

import com.example.data.local.Sale
import com.example.data.local.SaleItem
import com.example.utils.FiscalPrinterHelper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Lo que la app manda de verdad a una impresora fiscal cuando emite una factura.
 *
 * Esta prueba fija la trama real, tal como sale de [FiscalPrinterHelper.buildFiscalInvoiceCommands],
 * para que se vea qué viaja y qué no. La venta es la #16: Bs. 42.680,87 a tasa 948,46, pagada con
 * Bs. 4.268,09 por pago movil y Bs. 38.412,78 por Cashea, la misma que la imprenta digital acepto.
 */
class ImpresoraFiscalEmisionTest {

    private val tasa = 948.46
    private val totalBs = 42680.87
    private val totalUsd = totalBs / tasa

    private val venta16 = Sale(
        id = 16,
        customerName = "María López",
        customerDocument = "V-11111111",
        timestamp = 1_767_000_000_000L,
        rateBcv = tasa,
        totalUsd = totalUsd,
        totalBs = totalBs,
        paymentCashUsd = 0.0,
        paymentMobileBs = 4268.09,
        paymentCardBs = 0.0,
        paymentCasheaUsd = 38412.78 / tasa
    )

    private val items16 = listOf(
        SaleItem(
            id = 1,
            saleId = 16,
            productId = 1,
            productName = "cargador iPhone 14 Pro Max",
            quantity = 1.0,
            priceUsd = totalUsd,
            isTaxExempt = false
        )
    )

    private fun trama(): String = String(
        FiscalPrinterHelper.buildFiscalInvoiceCommands(venta16, items16, "The Factory HKA"),
        Charsets.ISO_8859_1
    )

    @Test
    fun `la trama de la venta 16 es exactamente esta`() {
        val esperada = "i01CLIENTE: María López\r\n" +
            "i02RIF/CI: V-11111111\r\n" +
            "i03FACTURA POS N: 16\r\n" +
            "!0426808701000cargador iPhone 14 Pro Max\r\n" +
            "101\r\n"
        assertEquals(esperada, trama())
        assertEquals(117, trama().toByteArray(Charsets.ISO_8859_1).size)
    }

    @Test
    fun `la trama no lleva IGTF ni las formas de pago reales`() {
        val t = trama()
        // El IGTF del 3% no viaja: la impresora no tiene de donde sacarlo.
        assertFalse("el IGTF no esta en la trama", t.contains("IGTF", ignoreCase = true))
        // Cashea y el pago movil tampoco: se cierra siempre con 101 (efectivo).
        assertFalse(t.contains("Cashea", ignoreCase = true))
        assertFalse(t.contains("movil", ignoreCase = true))
        assertTrue("cierra siempre como efectivo", t.trimEnd().endsWith("101"))
    }

    @Test
    fun `la trama no lleva numero de control ni totales ni leyenda`() {
        val t = trama()
        assertFalse(t.contains("control", ignoreCase = true))
        assertFalse(t.contains("total", ignoreCase = true))
        assertFalse(t.contains("SENIAT", ignoreCase = true))
        assertFalse(t.contains("RIF del emisor", ignoreCase = true))
    }

    @Test
    fun `el precio que viaja es el total con IVA, no la base imponible`() {
        // La imprenta digital manda como base 36.793,85 Bs (total / 1,16) y el IVA aparte.
        val baseDigital = totalBs / 1.16
        val precioEnviado = 42680.87
        assertEquals(36793.85, baseDigital, 0.01)
        assertEquals(42680.87, precioEnviado, 0.01)
        // Si la impresora toma ese precio como base de un item con IVA, el total sale 16% mas alto.
        assertEquals(49509.81, precioEnviado * 1.16, 0.01)
    }
}
