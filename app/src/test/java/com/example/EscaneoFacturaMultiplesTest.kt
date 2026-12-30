package com.example

import com.example.utils.CamposFactura
import com.example.utils.NivelConfianza
import com.example.utils.ParsedInvoiceOcrResult
import com.example.utils.PurchaseInvoiceOcrParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Varias facturas distintas para comprobar que la lectura acierta los campos y que lo dudoso
 * queda marcado en vez de rellenarse con un valor inventado.
 *
 * Cada caso trae el JSON como lo devuelve la IA y, cuando hace falta, el texto OCR de la
 * cabecera para el RIF.
 */
class EscaneoFacturaMultiplesTest {

    private fun leer(json: String, textoOcr: String = ""): ParsedInvoiceOcrResult {
        val parsed = PurchaseInvoiceOcrParser.parseFromGeminiJson(
            jsonText = json,
            rawOcrText = textoOcr,
            existingProducts = emptyList(),
            existingSuppliers = emptyList()
        )
        assertNotNull("La factura no se pudo leer", parsed)
        return parsed!!
    }

    private fun nivel(parsed: ParsedInvoiceOcrResult, campo: String) =
        parsed.confianza[campo]?.nivel

    // 1) Factura venezolana exenta, con descuento y tasa impresa (la de GADUCA del 28/12/2026).
    @Test
    fun `factura venezolana exenta con descuento`() {
        val json = """
            {
              "supplierName": "DISTRIBUIDORA GADUCA, C.A.",
              "supplierRif": "J-29693692-7",
              "customerRif": "J-508683158",
              "invoiceNumber": "J-000158339",
              "currency": "VES",
              "subtotalAmount": 255150.30,
              "subtotalAmountPrinted": "255.150,30",
              "totalAmountUsd": 242430.80,
              "totalAmountPrinted": "242.430,80",
              "exchangeRatePrinted": "949,22",
              "hasIva": false,
              "items": [{"code":"9000657","name":"PREPARADO DE MAYONESA DONA TITA 12X 460Gr.","quantity":10,"unitCostUsd":25515.03,"lineTotalUsd":242430.80,"isTaxExempt":true}],
              "dudas": []
            }
        """.trimIndent()
        val p = leer(json)
        assertEquals(242430.80, p.totalAmountUsd, 0.01)
        assertEquals(949.22, p.detectedExchangeRate, 0.001)
        assertEquals("J-29693692-7", p.supplierRif)
        assertEquals(NivelConfianza.ALTA, nivel(p, CamposFactura.PROVEEDOR))
        assertEquals(NivelConfianza.ALTA, nivel(p, CamposFactura.RIF))
        assertEquals(NivelConfianza.ALTA, nivel(p, CamposFactura.NUMERO))
        assertEquals(NivelConfianza.ALTA, nivel(p, CamposFactura.TASA))
        assertEquals(NivelConfianza.ALTA, nivel(p, CamposFactura.RENGLONES))
        assertEquals(NivelConfianza.ALTA, nivel(p, CamposFactura.TOTAL))
    }

    // 2) Factura venezolana con IVA del 16 por ciento y tasa impresa.
    @Test
    fun `factura venezolana con IVA`() {
        val json = """
            {
              "supplierName": "COMERCIAL LA CIMA, C.A.",
              "supplierRif": "J-40123456-9",
              "customerRif": "V-12345678",
              "invoiceNumber": "00001234",
              "currency": "VES",
              "subtotalAmount": 100000.00,
              "subtotalAmountPrinted": "100.000,00",
              "ivaAmount": 16000.00,
              "ivaPercentage": 16,
              "hasIva": true,
              "totalAmountUsd": 116000.00,
              "totalAmountPrinted": "116.000,00",
              "exchangeRatePrinted": "36,50",
              "items": [{"code":"A1","name":"CAJA DE CARTON","quantity":100,"unitCostUsd":1000.00,"lineTotalUsd":100000.00}]
            }
        """.trimIndent()
        val p = leer(json)
        assertEquals(116000.00, p.totalAmountUsd, 0.01)
        assertEquals(36.50, p.detectedExchangeRate, 0.001)
        assertEquals(NivelConfianza.ALTA, nivel(p, CamposFactura.TOTAL))
        assertEquals(NivelConfianza.ALTA, nivel(p, CamposFactura.RIF))
    }

    // 3) Factura en dolares, con el formato de numeros en ingles.
    @Test
    fun `factura en dolares con formato en ingles`() {
        val json = """
            {
              "supplierName": "IMPORT SUPPLIES LLC",
              "supplierRif": "",
              "customerRif": "",
              "invoiceNumber": "INV-90210",
              "currency": "USD",
              "subtotalAmount": 1060.00,
              "subtotalAmountPrinted": "1,060.00",
              "ivaAmount": 174.56,
              "ivaPercentage": 16,
              "hasIva": true,
              "totalAmountUsd": 1234.56,
              "totalAmountPrinted": "1,234.56",
              "items": [{"code":"X-1","name":"TONER HP 26A","quantity":10,"unitCostUsd":106.00,"lineTotalUsd":1060.00}]
            }
        """.trimIndent()
        val p = leer(json)
        assertEquals(1234.56, p.totalAmountUsd, 0.01)
        assertEquals(1060.00, p.detectedSubtotalAmount, 0.01)
        assertEquals(NivelConfianza.ALTA, nivel(p, CamposFactura.TOTAL))
        // Sin RIF en el papel: el campo queda vacio y marcado, no se inventa uno.
        assertEquals("", p.supplierRif)
        assertEquals(NivelConfianza.BAJA, nivel(p, CamposFactura.RIF))
    }

    // 4) Factura sin tasa impresa: la tasa queda marcada para que la confirme la persona.
    @Test
    fun `factura sin tasa impresa queda marcada`() {
        val json = """
            {
              "supplierName": "FERRETERIA EL TORNILLO",
              "supplierRif": "J-31456789-2",
              "invoiceNumber": "F-000221",
              "currency": "VES",
              "subtotalAmount": 5000.00,
              "subtotalAmountPrinted": "5.000,00",
              "totalAmountUsd": 5000.00,
              "totalAmountPrinted": "5.000,00",
              "items": [{"code":"T1","name":"TORNILLO 3/8","quantity":100,"unitCostUsd":50.00,"lineTotalUsd":5000.00}]
            }
        """.trimIndent()
        val p = leer(json)
        assertEquals(5000.00, p.totalAmountUsd, 0.01)
        assertEquals(0.0, p.detectedExchangeRate, 0.001)
        assertEquals(NivelConfianza.BAJA, nivel(p, CamposFactura.TASA))
        assertTrue(p.confianza[CamposFactura.TASA]?.motivo.orEmpty().contains("tasa"))
    }

    // 5) Solo se ve el RIF del cliente: no se toma como proveedor, se deja vacio y marcado.
    @Test
    fun `solo hay RIF del cliente`() {
        val texto = """
            FERRETERIA EL TORNILLO
            RIF: J-508683158
            Razon Social: AMAZON HIPERMARKET, C.A.
            Total a pagar 5.000,00
        """.trimIndent()
        val json = """
            {
              "supplierName": "FERRETERIA EL TORNILLO",
              "supplierRif": "J-508683158",
              "customerRif": "J-508683158",
              "invoiceNumber": "F-000222",
              "currency": "VES",
              "totalAmountPrinted": "5.000,00",
              "totalAmountUsd": 5000.00,
              "items": [{"code":"T1","name":"TORNILLO 3/8","quantity":100,"unitCostUsd":50.00,"lineTotalUsd":5000.00}]
            }
        """.trimIndent()
        val p = leer(json, texto)
        assertEquals(NivelConfianza.BAJA, nivel(p, CamposFactura.RIF))
        assertEquals("", p.supplierRif)
    }

    // 6) El total impreso no cuadra con los renglones: se avisa, no se corrige a ciegas.
    @Test
    fun `total que no cuadra con los renglones`() {
        val json = """
            {
              "supplierName": "ABASTOS DEL SUR",
              "supplierRif": "J-29876543-1",
              "invoiceNumber": "A-0009",
              "currency": "VES",
              "totalAmountPrinted": "12.000,00",
              "totalAmountUsd": 12000.00,
              "items": [{"code":"A1","name":"HARINA PAN 1KG","quantity":10,"unitCostUsd":1000.00,"lineTotalUsd":10000.00}]
            }
        """.trimIndent()
        val p = leer(json)
        assertEquals(12000.00, p.totalAmountUsd, 0.01)
        assertEquals(NivelConfianza.MEDIA, nivel(p, CamposFactura.TOTAL))
        assertTrue(p.confianza[CamposFactura.TOTAL]?.motivo.orEmpty().contains("renglones"))
    }
}
