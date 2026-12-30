package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.DeliveryNote
import com.example.data.local.DeliveryNoteItem
import com.example.data.local.Expense
import com.example.data.local.PreferencesManager
import com.example.data.local.Product
import com.example.data.local.Quote
import com.example.data.local.QuoteItem
import com.example.data.local.Sale
import com.example.data.local.SaleItem
import com.example.utils.PdfExportManager
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/**
 * Genera los cuatro documentos con datos realistas y los deja como PDF para revisarlos a ojo.
 *
 * No comprueba el dibujo: existe para que se puedan abrir los archivos y mirarlos. Los PDF quedan
 * en build/test-results/testDebugUnitTest/documentos, que es lo que sube el workflow.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class RenderDocumentosTest {

    private val contexto: Context = ApplicationProvider.getApplicationContext()

    private fun carpetaSalida(): File {
        val dir = File("build/test-results/testDebugUnitTest/documentos")
        dir.mkdirs()
        return dir
    }

    private fun prefs(): PreferencesManager = PreferencesManager(contexto, CifradorDePrueba()).apply {
        storeName = "C.C.C. ALTA VISTA 1"
        storeRif = "J-29520165-5"
        storeAddress = "C.C. ALTA VISTA 1, PB, PUERTA 4 GALERIA KATTEGAT"
        storePhone = "04249512007"
        isImprentaDigitalEnabled = true
        imprentaSucursal = "0001"
    }

    private val tasa = 948.46

    private fun items(): List<SaleItem> = listOf(
        SaleItem(
            saleId = 16, productId = 1, productName = "Cargador iPhone 14 Pro Max 25W",
            quantity = 1.0, priceUsd = 20.0, isTaxExempt = false,
            garantiaValor = 30, garantiaUnidad = "DIAS", garantiaVencimiento = 1767225600000L
        ),
        SaleItem(
            saleId = 16, productId = 2, productName = "AirPods Pro 2 con estuche de carga MagSafe",
            quantity = 2.0, priceUsd = 12.5, isTaxExempt = false,
            garantiaValor = 6, garantiaUnidad = "MESES", garantiaVencimiento = 1780000000000L
        ),
        SaleItem(
            saleId = 16, productId = 3, productName = "Harina PAN 1kg",
            quantity = 3.0, priceUsd = 1.2, isTaxExempt = true
        )
    )

    private fun venta(): Sale {
        val totalUsd = items().sumOf { it.priceUsd * it.quantity }
        return Sale(
            id = 16,
            customerName = "Diana Ramirez",
            customerDocument = "V-30275628",
            customerEmail = "diana@example.com",
            timestamp = 1767225600000L,
            rateBcv = tasa,
            baseTaxableUsd = 45.0 / 1.16,
            baseExemptUsd = 3.6,
            ivaUsd = 45.0 - 45.0 / 1.16,
            totalUsd = (totalUsd * tasa + 1200.0) / tasa,
            totalBs = totalUsd * tasa + 1200.0,
            igtfUsd = 1.27,
            igtfBs = 1200.0,
            paymentCashUsd = 0.0,
            paymentMobileBs = 9674.30,
            paymentCardBs = 0.0,
            paymentCasheaUsd = 38.4,
            cashierName = "admin",
            cashRegisterNumber = "01",
            fiscalStatus = "EMITIDA",
            fiscalDocNumber = "00000021",
            fiscalControlNumber = "00-00000021",
            fiscalAssignedAt = "30/12/2026 03:10:00 am",
            fiscalConsultUrl = "https://demoemisionv2.thefactoryhka.com.ve/consulta/21",
            retencionIvaComprobante = "2026-0001234",
            retencionIvaFecha = "30/12/2026",
            retencionIvaBase = 45.0 * tasa,
            retencionIvaTotal = 7.2 * tasa,
            retencionIvaRetenido = 7.2 * tasa,
            retencionIslrComprobante = "ISLR-2026-778",
            retencionIslrFecha = "30/12/2026",
            retencionIslrRetenido = 450.0,
            retencionIslrRifAgente = "J-30119846-7",
            retencionIslrPorcentaje = 5.0,
            retencionIslrCodigoOperacion = "P001"
        )
    }

    /** Logo de mentira para comprobar que el documento lo dibuja cuando existe. */
    private fun logoDePrueba(): String {
        val bitmap = android.graphics.Bitmap.createBitmap(160, 100, android.graphics.Bitmap.Config.ARGB_8888)
        val canvas = android.graphics.Canvas(bitmap)
        canvas.drawColor(android.graphics.Color.WHITE)
        val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
        paint.color = android.graphics.Color.parseColor("#6B21A8")
        paint.textSize = 26f
        paint.typeface = android.graphics.Typeface.create(android.graphics.Typeface.DEFAULT, android.graphics.Typeface.BOLD)
        canvas.drawText("OlivTech", 8f, 45f, paint)
        paint.textSize = 12f
        paint.color = android.graphics.Color.parseColor("#334155")
        canvas.drawText("TECNOLOGIA A SU SERVICIO", 8f, 66f, paint)
        val archivo = File(contexto.cacheDir, "logo-prueba.png")
        java.io.FileOutputStream(archivo).use { salida ->
            bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, salida)
        }
        return archivo.absolutePath
    }

    @Test
    fun `genera los cuatro documentos para revisarlos`() {
        val dir = carpetaSalida()
        val prefs = prefs()
        prefs.storeLogoPath = logoDePrueba()
        val venta = venta()

        val factura = PdfExportManager.generateSaleInvoicePdf(
            contexto, prefs, venta, items(),
            customerPhone = "0414-1234567",
            customerAddress = "Av. Principal de Alta Vista, Casa 12, Puerto Ordaz",
            paraImagen = true
        )
        assertNotNull("la factura tiene que generarse", factura)
        copiar(factura!!, File(dir, "01-factura.png"))

        // La misma factura sin emision fiscal: el documento no puede presentarse como factura.
        val sinFiscal = PdfExportManager.generateSaleInvoicePdf(
            contexto, prefs,
            venta.copy(
                fiscalStatus = "PENDIENTE",
                fiscalDocNumber = "",
                fiscalControlNumber = "",
                fiscalAssignedAt = ""
            ),
            items(),
            customerPhone = "0414-1234567",
            customerAddress = "Av. Principal de Alta Vista, Casa 12, Puerto Ordaz",
            paraImagen = true
        )
        assertNotNull("la factura sin emision fiscal tiene que generarse", sinFiscal)
        copiar(sinFiscal!!, File(dir, "05-factura-sin-emision.png"))

        val presupuesto = PdfExportManager.generateQuotePdf(
            contexto, prefs,
            Quote(
                id = 7, quoteNumber = "PRE-00007",
                customerName = "Ferretería El Tornillo, C.A.", customerDocument = "J-40123456-7",
                customerPhone = "0286-5551234",
                timestamp = 1767225600000L, validityDays = 15,
                validUntil = 1767225600000L + 15L * 86_400_000L,
                rateBcv = tasa,
                baseTaxableUsd = 77.5 / 1.16, baseExemptUsd = 7.2,
                ivaUsd = 77.5 - 77.5 / 1.16,
                discountUsd = 0.0, totalUsd = 84.7, totalBs = 84.7 * tasa,
                notesOrConditions = "Precios sujetos a cambio sin previo aviso. Entrega en 48 horas.",
                cashierName = "admin", cashRegisterNumber = "01"
            ),
            listOf(
                QuoteItem(quoteId = 7, productId = 1, productName = "Cargador iPhone 14 Pro Max 25W", quantity = 2.0, priceUsd = 20.0),
                QuoteItem(quoteId = 7, productId = 2, productName = "AirPods Pro 2 con estuche de carga MagSafe", quantity = 3.0, priceUsd = 12.5),
                QuoteItem(quoteId = 7, productId = 3, productName = "Harina PAN 1kg", quantity = 6.0, priceUsd = 1.2, isTaxExempt = true)
            ),
            paraImagen = true
        )
        assertNotNull("el presupuesto tiene que generarse", presupuesto)
        copiar(presupuesto!!, File(dir, "02-presupuesto.png"))

        val nota = PdfExportManager.generateDeliveryNotePdf(
            contexto, prefs,
            DeliveryNote(
                id = 4, noteNumber = "NE-00004",
                customerName = "Diana Ramirez", customerDocument = "V-30275628",
                recipientName = "Luis Perez",
                reasonOrObservation = "Despacho de mercancía sin factura fiscal, retira el cliente",
                timestamp = 1767225600000L,
                totalEstimatedUsd = 45.0, totalEstimatedBs = 45.0 * tasa,
                rateBcv = tasa, cashierName = "admin", cashRegisterNumber = "01"
            ),
            listOf(
                DeliveryNoteItem(deliveryNoteId = 4, productId = 1, productName = "Cargador iPhone 14 Pro Max 25W", quantity = 1.0, priceUsd = 20.0),
                DeliveryNoteItem(deliveryNoteId = 4, productId = 2, productName = "AirPods Pro 2 con estuche de carga MagSafe", quantity = 2.0, priceUsd = 12.5)
            ),
            paraImagen = true
        )
        assertNotNull("la nota de entrega tiene que generarse", nota)
        copiar(nota!!, File(dir, "03-nota-entrega.png"))

        val reporte = PdfExportManager.generateSalesReportPdf(
            contexto, prefs,
            periodLabel = "Diciembre 2026",
            generatedBy = "admin",
            effectiveRate = tasa,
            sales = listOf(
                venta,
                venta.copy(
                    id = 17, fiscalDocNumber = "00000022", fiscalControlNumber = "00-00000022",
                    totalUsd = 88.0, totalBs = 88.0 * tasa,
                    igtfUsd = 0.0, igtfBs = 0.0,
                    paymentMobileBs = 88.0 * tasa - 38.4 * tasa
                )
            ),
            saleItems = items() + items().map { it.copy(saleId = 17) },
            expenses = listOf(
                Expense(category = "Renta / Alquiler", amountUsd = 150.0, description = "Alquiler del local", timestamp = 1767225600000L),
                Expense(category = "Internet / Telecomunicaciones", amountUsd = 35.0, description = "Internet del mes", timestamp = 1767225600000L)
            ),
            products = listOf(
                Product(id = 1, code = "P-00001", name = "Cargador iPhone 14 Pro Max 25W", category = "Accesorios", priceUsd = 20.0, stock = 12.0),
                Product(id = 2, code = "P-00002", name = "AirPods Pro 2", category = "Accesorios", priceUsd = 12.5, stock = 5.0)
            ),
            includeAccountingSections = true,
            paraImagen = true
        )
        assertNotNull("el reporte tiene que generarse", reporte)
        copiar(reporte!!, File(dir, "04-reporte.png"))

        val generados = dir.listFiles()?.filter { it.extension == "png" } ?: emptyList()
        assertTrue("tienen que quedar las cuatro imágenes: ${generados.map { it.name }}", generados.size >= 4)
    }

    private fun copiar(origen: File, destino: File) {
        destino.parentFile?.mkdirs()
        origen.copyTo(destino, overwrite = true)
    }
}
