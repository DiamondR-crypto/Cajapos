package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.PreferencesManager
import com.example.data.local.Sale
import com.example.data.local.SaleItem
import com.example.data.repository.ImprentaDigitalRepository
import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.net.InetSocketAddress
import java.util.concurrent.atomic.AtomicReference

/**
 * El rechazo real de la imprenta: codigo 203, "La sumatoria de montos en Formas de Pago debe
 * coincidir con el monto Total a Pagar" (regla 1016).
 *
 * Cashea no se estaba mandando como forma de pago, asi que la suma quedaba corta justo por ese
 * monto. Estos casos reproducen la venta #16 (pago movil + Cashea) y comprueban que la suma de
 * FormasPago coincide con TotalAPagar al centavo, tambien cuando hay IGTF.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class FormasPagoTotalTest {

    private lateinit var context: Context
    private lateinit var prefs: PreferencesManager
    private var servidor: HttpServer? = null

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        prefs = PreferencesManager(context, CifradorDePrueba()).apply {
            isImprentaDigitalEnabled = true
            imprentaDigitalToken = "test-token"
            fiscalNextNumber = 1
        }
    }

    @After
    fun tearDown() {
        servidor?.stop(0)
    }

    /** Levanta un servidor de la imprenta que guarda el cuerpo enviado y contesta emitido. */
    private fun capturarPayload(cuerpo: AtomicReference<String>) {
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/Emision") { exchange ->
            cuerpo.set(exchange.requestBody.bufferedReader().readText())
            val bytes = """{"codigo":"200","resultado":{"numeroDocumento":"00000001","numeroControl":"00-00000001"}}""".toByteArray()
            exchange.responseHeaders.add("Content-Type", "application/json")
            exchange.sendResponseHeaders(200, bytes.size.toLong())
            exchange.responseBody.use { it.write(bytes) }
        }
        server.start()
        servidor = server
        prefs.imprentaDigitalBaseUrl = "http://127.0.0.1:${server.address.port}"
    }

    private fun sale(
        id: Int,
        totalUsd: Double,
        rate: Double,
        cashea: Double,
        pagoMovil: Double,
        igtf: Double = 0.0
    ) = Sale(
        id = id,
        customerName = "Diana Ramirez",
        customerDocument = "V-30275628",
        timestamp = 1700000006000L,
        rateBcv = rate,
        baseTaxableUsd = totalUsd / 1.16,
        baseExemptUsd = 0.0,
        ivaUsd = totalUsd - totalUsd / 1.16,
        totalUsd = totalUsd,
        totalBs = totalUsd * rate + igtf,
        paymentCashUsd = 0.0,
        paymentMobileBs = pagoMovil,
        paymentCardBs = 0.0,
        paymentCasheaUsd = cashea,
        igtfBs = igtf,
        fiscalDocNumber = "00000001",
        fiscalStatus = "PENDIENTE"
    )

    private fun items(totalUsd: Double) = listOf(
        SaleItem(
            saleId = 16,
            productId = 1,
            productName = "cargador iPhone 14 Pro Max",
            quantity = 1.0,
            priceUsd = totalUsd,
            isTaxExempt = false
        )
    )

    private fun formasPago(json: JSONObject): List<JSONObject> {
        val lista = json.getJSONObject("documentoElectronico")
            .getJSONObject("encabezado")
            .getJSONObject("totales")
            .getJSONArray("formasPago")
        return (0 until lista.length()).map { lista.getJSONObject(it) }
    }

    private fun totalAPagar(json: JSONObject): String =
        json.getJSONObject("documentoElectronico")
            .getJSONObject("encabezado")
            .getJSONObject("totales")
            .getString("TotalAPagar")

    @Test
    fun `cashea entra en las formas de pago y la suma coincide con el total`() = runBlocking {
        val cuerpo = AtomicReference("")
        capturarPayload(cuerpo)
        val repo = ImprentaDigitalRepository(prefs)
        // La venta #16: total Bs. 42.680,87 con pago movil Bs. 4.268,09 y Cashea Bs. 38.412,78.
        val tasa = 948.46
        val totalUsd = 42680.87 / tasa
        val venta = sale(
            id = 16,
            totalUsd = totalUsd,
            rate = tasa,
            cashea = 38412.78 / tasa,
            pagoMovil = 4268.09
        )

        val resultado = repo.emitirFacturaFiscal(venta, items(totalUsd))
        assertTrue("deberia emitir: ${resultado.exceptionOrNull()?.message}", resultado.isSuccess)

        val json = JSONObject(cuerpo.get())
        val formas = formasPago(json)
        val montos = formas.map { it.getString("Monto") }
        val suma = montos.sumOf { it.toDouble() }
        val total = totalAPagar(json)

        println("FormasPago: " + formas.joinToString { "${it.getString("Descripcion")}=${it.getString("Monto")}" })
        println("suma=$suma TotalAPagar=$total")

        assertEquals("Cashea tiene que viajar como forma de pago", 2, formas.size)
        assertTrue("falta Cashea", formas.any { it.getString("Descripcion") == "Cashea" })
        assertEquals("la suma de formas de pago tiene que dar el total", total, String.format(java.util.Locale.US, "%.2f", suma))
    }

    @Test
    fun `con IGTF la suma tambien cierra`() = runBlocking {
        val cuerpo = AtomicReference("")
        capturarPayload(cuerpo)
        val repo = ImprentaDigitalRepository(prefs)
        val tasa = 100.0
        val totalUsd = 100.0
        val igtf = 3.0
        // El cliente paga con divisa el total mas el IGTF; a la factura se le aplica solo el total.
        val venta = sale(
            id = 17,
            totalUsd = totalUsd,
            rate = tasa,
            cashea = 0.0,
            pagoMovil = 0.0,
            igtf = igtf
        ).copy(paymentCashUsd = (totalUsd * tasa + igtf) / tasa)

        val resultado = repo.emitirFacturaFiscal(venta, items(totalUsd))
        assertTrue("deberia emitir: ${resultado.exceptionOrNull()?.message}", resultado.isSuccess)

        val json = JSONObject(cuerpo.get())
        val suma = formasPago(json).map { it.getString("Monto").toDouble() }.sumOf { it }
        val total = totalAPagar(json)
        println("IGTF: suma=$suma TotalAPagar=$total")
        assertEquals(total, String.format(java.util.Locale.US, "%.2f", suma))
    }
}
