package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.PreferencesManager
import com.example.data.local.Sale
import com.example.data.local.SaleItem
import com.example.ui.components.TicketUtils
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.io.FileOutputStream

/**
 * Dibuja el ticket de venta termico con una venta de ejemplo y lo guarda como imagen, para
 * revisar a ojo que diga Ticket y no Factura, que la hora lleve segundos y que la cantidad no
 * salga como 1.0x.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class TicketVentaTermicoTest {

    private val contexto: Context = ApplicationProvider.getApplicationContext()

    private fun prefs(): PreferencesManager = PreferencesManager(contexto, CifradorDePrueba()).apply {
        storeName = "OLIVTECH LEONEL CANO F.P."
        storeRif = "V-29520165-3"
        storeAddress = "C.C.C. ALTA VISTA 1, PB, PUERTA 4 GALERIA KATTEG"
        storePhone = "04249512007"
        isFiscalPrinter = false
        printerPaperWidth = "58mm"
        cashRegisterNumber = "01"
    }

    private fun venta() = Sale(
        id = 17,
        customerName = "Mariana Trejo",
        customerDocument = "V-32399577",
        timestamp = 1766511720000L, // 23/12/2026 14:22:00
        rateBcv = 947.40,
        totalUsd = 12.0,
        totalBs = 11368.80,
        paymentCashUsd = 0.0,
        paymentMobileBs = 11368.80,
        paymentCardBs = 0.0,
        baseTaxableUsd = 10.34,
        baseExemptUsd = 0.0,
        ivaUsd = 1.66,
        cashierName = "admin",
        cashRegisterNumber = "01"
    )

    private fun item() = SaleItem(
        saleId = 17,
        productId = 1,
        productName = "soporte para laptop",
        quantity = 1.0,
        priceUsd = 12.0,
        isTaxExempt = false
    )

    @Test
    fun `el ticket de venta se dibuja con los datos nuevos`() {
        val bitmap = TicketUtils.generateTicketBitmap(contexto, prefs(), venta(), listOf(item()))
        assertTrue("el ticket tiene que tener alto", bitmap.height > 400)

        val carpeta = File("build/reports/tests/testDebugUnitTest/capturas")
        carpeta.mkdirs()
        FileOutputStream(File(carpeta, "ticket-venta-termico.png")).use { salida ->
            bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, salida)
        }
    }
}
