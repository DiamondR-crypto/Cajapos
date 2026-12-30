package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.PreferencesManager
import com.example.data.local.Sale
import com.example.data.local.SaleItem
import com.example.ui.components.TicketUtils
import com.example.utils.Garantia
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.io.FileOutputStream
import java.util.Calendar

/**
 * Dibuja el ticket de venta termico y lo guarda como imagen, para revisar a ojo que diga Ticket y
 * no Factura, que la hora lleve segundos, que la cantidad no salga como 1.0x y que la garantia
 * salga con su duracion y su fecha de vencimiento.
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

    /** 23/12/2026 14:22:00 en hora local, como la venta que imprimio el usuario. */
    private fun momentoVenta(): Long = Calendar.getInstance().apply {
        clear()
        set(2026, Calendar.DECEMBER, 23, 14, 22, 0)
    }.timeInMillis

    private fun venta(): Sale = Sale(
        id = 17,
        customerName = "Mariana Trejo",
        customerDocument = "V-32399577",
        timestamp = momentoVenta(),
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

    private fun item(conGarantia: Boolean): SaleItem {
        val venta = momentoVenta()
        return SaleItem(
            saleId = 17,
            productId = 1,
            productName = "soporte para laptop",
            quantity = 1.0,
            priceUsd = 12.0,
            isTaxExempt = false,
            garantiaValor = if (conGarantia) 3 else 0,
            garantiaUnidad = if (conGarantia) Garantia.UNIDAD_MESES else "",
            garantiaVencimiento = if (conGarantia) {
                Garantia.vencimientoDesde(venta, 3, Garantia.UNIDAD_MESES)
            } else {
                0L
            }
        )
    }

    private fun guardar(bitmap: android.graphics.Bitmap, nombre: String) {
        val carpeta = File("build/reports/tests/testDebugUnitTest/capturas")
        carpeta.mkdirs()
        FileOutputStream(File(carpeta, nombre)).use { salida ->
            bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, salida)
        }
    }

    @Test
    fun `el ticket de venta se dibuja con los datos nuevos`() {
        val bitmap = TicketUtils.generateTicketBitmap(contexto, prefs(), venta(), listOf(item(false)))
        assertTrue("el ticket tiene que tener alto", bitmap.height > 400)
        guardar(bitmap, "ticket-venta-termico.png")
    }

    @Test
    fun `la garantia agrega su renglon al ticket`() {
        val sinGarantia = TicketUtils.generateTicketBitmap(contexto, prefs(), venta(), listOf(item(false)))
        val conGarantia = TicketUtils.generateTicketBitmap(contexto, prefs(), venta(), listOf(item(true)))
        assertTrue(
            "el ticket con garantia tiene que ser mas alto: ${conGarantia.height} vs ${sinGarantia.height}",
            conGarantia.height > sinGarantia.height
        )
        guardar(conGarantia, "ticket-venta-con-garantia.png")
    }
}
