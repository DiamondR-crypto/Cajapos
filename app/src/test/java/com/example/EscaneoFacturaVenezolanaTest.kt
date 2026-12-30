package com.example

import com.example.utils.PurchaseInvoiceOcrParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Casos tomados de la factura real de DISTRIBUIDORA GADUCA, C.A. del 28/12/2026, que fue la
 * que se leyo mal: el total en bolivares salio 242.43 en vez de 242.430,80, el RIF que se
 * tomo fue el del cliente y la tasa que se uso no era la de la factura.
 */
class EscaneoFacturaVenezolanaTest {

    private val formato = PurchaseInvoiceOcrParser.FormatoNumerico.VENEZOLANO

    @Test
    fun `lee los montos impresos a la venezolana`() {
        assertEquals(242430.80, PurchaseInvoiceOcrParser.parseImporte("242.430,80", formato)!!, 0.001)
        assertEquals(255150.30, PurchaseInvoiceOcrParser.parseImporte("255.150,30", formato)!!, 0.001)
        assertEquals(12719.50, PurchaseInvoiceOcrParser.parseImporte("12.719,50", formato)!!, 0.001)
        assertEquals(949.22, PurchaseInvoiceOcrParser.parseImporte("949,22", formato)!!, 0.001)
        assertEquals(255.40, PurchaseInvoiceOcrParser.parseImporte("255,40", formato)!!, 0.001)
        assertEquals(0.26, PurchaseInvoiceOcrParser.parseImporte("0,26", formato)!!, 0.001)
        assertEquals(25515.03, PurchaseInvoiceOcrParser.parseImporte("25.515,03", formato)!!, 0.001)
    }

    @Test
    fun `un solo punto de miles no se toma como decimal`() {
        assertEquals(242430.0, PurchaseInvoiceOcrParser.parseImporte("242.430", formato)!!, 0.001)
        assertEquals(1000.0, PurchaseInvoiceOcrParser.parseImporte("1.000", formato)!!, 0.001)
    }

    @Test
    fun `tambien entiende el formato en dolares`() {
        val ingles = PurchaseInvoiceOcrParser.FormatoNumerico.INGLES
        assertEquals(1234.56, PurchaseInvoiceOcrParser.parseImporte("1,234.56", ingles)!!, 0.001)
        assertEquals(242.43, PurchaseInvoiceOcrParser.parseImporte("242.43", ingles)!!, 0.001)
        assertEquals(1234.0, PurchaseInvoiceOcrParser.parseImporte("1,234", ingles)!!, 0.001)
    }

    @Test
    fun `detecta el formato por los montos del documento`() {
        val texto = "Sub-Total 255.150,30 Exento 242.430,80 Descuento 12.719,50"
        assertEquals(
            PurchaseInvoiceOcrParser.FormatoNumerico.VENEZOLANO,
            PurchaseInvoiceOcrParser.detectarFormatoNumerico(texto)
        )
        assertEquals(
            PurchaseInvoiceOcrParser.FormatoNumerico.INGLES,
            PurchaseInvoiceOcrParser.detectarFormatoNumerico("Total 1,234.56 y subtotal 1,000.00")
        )
    }

    private val textoCabecera = """
        GADUCA  DISTRIBUIDORA GADUCA, C.A.
        RIF.: J-29693692-7   Direccion Fiscal: Carrera Nacional
        Sucursal: San Jose  Telefono: 04143850000
        RIF: J-508683158
        Razon Social: AMAZON HIPERMARKET, C.A.
        Fecha: 28/12/2026
        Equivalente a la tasa BCV: 949,22
    """.trimIndent()

    @Test
    fun `toma el RIF del emisor y no el del cliente`() {
        val rif = PurchaseInvoiceOcrParser.extractRifEmisor(textoCabecera, "DISTRIBUIDORA GADUCA, C.A.")
        assertEquals("J-29693692-7", rif)
    }

    @Test
    fun `si la IA devuelve el RIF del cliente se descarta`() {
        val json = """
            {
              "supplierName": "DISTRIBUIDORA GADUCA, C.A.",
              "supplierRif": "J-508683158",
              "customerRif": "J-508683158",
              "invoiceNumber": "J-000158339",
              "currency": "VES",
              "items": [{"code":"9000657","name":"PREPARADO DE MAYONESA DONA TITA 12X 460Gr.","quantity":10,"unitCostUsd":25515.03,"lineTotalUsd":255150.30}]
            }
        """.trimIndent()
        val parsed = PurchaseInvoiceOcrParser.parseFromGeminiJson(
            jsonText = json,
            rawOcrText = textoCabecera,
            existingProducts = emptyList(),
            existingSuppliers = emptyList()
        )
        assertNotNull(parsed)
        assertEquals("J-29693692-7", parsed!!.supplierRif)
    }

    @Test
    fun `la factura completa sale con sus montos y su tasa`() {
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
              "items": [
                {"code":"9000657","name":"PREPARADO DE MAYONESA DONA TITA 12X 460Gr.","quantity":10,"unitCostUsd":25515.03,"lineTotalUsd":255150.30,"isTaxExempt":true}
              ],
              "dudas": []
            }
        """.trimIndent()
        val parsed = PurchaseInvoiceOcrParser.parseFromGeminiJson(
            jsonText = json,
            rawOcrText = textoCabecera,
            existingProducts = emptyList(),
            existingSuppliers = emptyList()
        )
        assertNotNull(parsed)
        parsed!!
        assertEquals(242430.80, parsed.totalAmountUsd, 0.01)
        assertEquals(949.22, parsed.detectedExchangeRate, 0.001)
        assertEquals("J-29693692-7", parsed.supplierRif)
        assertEquals("J-000158339", parsed.invoiceNumber)
        assertEquals(255150.30, parsed.detectedSubtotalAmount, 0.01)
        assertTrue(parsed.doubts.isEmpty())
    }

    @Test
    fun `si el total viene mil veces mas chico se corrige y se avisa`() {
        val json = """
            {
              "supplierName": "DISTRIBUIDORA GADUCA, C.A.",
              "invoiceNumber": "J-000158339",
              "currency": "VES",
              "subtotalAmount": 255150.30,
              "totalAmountUsd": 242.43,
              "items": [
                {"code":"9000657","name":"PREPARADO DE MAYONESA DONA TITA 12X 460Gr.","quantity":10,"unitCostUsd":25515.03,"lineTotalUsd":255150.30}
              ]
            }
        """.trimIndent()
        val parsed = PurchaseInvoiceOcrParser.parseFromGeminiJson(
            jsonText = json,
            rawOcrText = "",
            existingProducts = emptyList(),
            existingSuppliers = emptyList()
        )
        assertNotNull(parsed)
        assertEquals(242430.0, parsed!!.totalAmountUsd, 0.01)
        assertTrue(parsed.doubts.any { it.contains("punto de miles") })
    }

    // Respuesta real de la funcion de Supabase ya desplegada, con la foto de la factura de
    // GADUCA del 28/12/2026. Es la prueba de punta a punta del 29/12.
    @Test
    fun `la respuesta real de la nube queda bien en la app`() {
        val json = """
{
  "supplierName": "DISTRIBUIDORA GADUCA, C.A.",
  "invoiceNumber": "J-000158339",
  "currency": "VES",
  "items": [
    {
      "name": "PREPARADO DE MAYONESA DOÑA TITA 12X 460Grs.",
      "quantity": 10.0,
      "unitCostUsd": 25515.03,
      "lineTotalUsd": 242430.8,
      "code": "9000697",
      "isTaxExempt": true
    }
  ],
  "customerRif": "J-508683196",
  "dudas": [
    "El precio unitario impreso de 25.515,03 multiplicado por la cantidad de 10 da 255.150,30, pero el renglon muestra lineTotalUsd de 242.430,80 debido al descuento aplicado de 12.719,50."
  ],
  "exchangeRatePrinted": "949,22",
  "hasIva": true,
  "ivaAmount": 0.0,
  "ivaPercentage": 16.0,
  "subtotalAmount": 255150.3,
  "subtotalAmountPrinted": "255.150,30",
  "supplierRif": "J-29693692-7",
  "totalAmountPrinted": "242.430,80",
  "totalAmountUsd": 242430.8
}
        """.trimIndent()
        val parsed = PurchaseInvoiceOcrParser.parseFromGeminiJson(
            jsonText = json,
            rawOcrText = "",
            existingProducts = emptyList(),
            existingSuppliers = emptyList()
        )
        assertNotNull(parsed)
        parsed!!
        assertEquals(242430.80, parsed.totalAmountUsd, 0.01)
        assertEquals(255150.30, parsed.detectedSubtotalAmount, 0.01)
        assertEquals(949.22, parsed.detectedExchangeRate, 0.001)
        assertEquals("J-29693692-7", parsed.supplierRif)
        assertEquals("J-000158339", parsed.invoiceNumber)
        // La factura es exenta: el IVA impreso es 0 y no se suma nada.
        assertFalse(parsed.hasDetectedIva)
        assertEquals(0.0, parsed.detectedIvaAmount, 0.001)
        assertEquals(com.example.utils.NivelConfianza.ALTA, parsed.confianza[com.example.utils.CamposFactura.TOTAL]?.nivel)
        assertEquals(com.example.utils.NivelConfianza.ALTA, parsed.confianza[com.example.utils.CamposFactura.TASA]?.nivel)
        assertEquals(com.example.utils.NivelConfianza.ALTA, parsed.confianza[com.example.utils.CamposFactura.RIF]?.nivel)
        assertTrue(parsed.doubts.any { it.contains("IVA") })
    }
}
