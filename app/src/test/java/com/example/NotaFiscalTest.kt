package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.PreferencesManager
import com.example.data.local.Sale
import com.example.data.local.SaleItem
import com.example.data.repository.ImprentaDigitalRepository
import com.example.data.repository.TIPO_NOTA_CREDITO
import com.example.data.repository.TIPO_NOTA_DEBITO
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
 * Notas de credito y de debito: van por el mismo endpoint de emision, con TipoDocumento 02 o 03
 * y los cinco campos del documento afectado que pide el swagger (regla 0108).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class NotaFiscalTest {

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
            imprentaSucursal = "0001"
        }
    }

    @After
    fun tearDown() {
        servidor?.stop(0)
    }

    private fun servidorEmision(cuerpo: AtomicReference<String>, respuesta: String) {
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/Emision") { exchange ->
            cuerpo.set(exchange.requestBody.bufferedReader().readText())
            val bytes = respuesta.toByteArray()
            exchange.responseHeaders.add("Content-Type", "application/json")
            exchange.sendResponseHeaders(200, bytes.size.toLong())
            exchange.responseBody.use { it.write(bytes) }
        }
        server.start()
        servidor = server
        prefs.imprentaDigitalBaseUrl = "http://127.0.0.1:${server.address.port}"
    }

    private fun facturaEmitida(numero: String = "00000021", control: String = "00-00000021") = Sale(
        id = 21,
        customerName = "Diana Ramirez",
        customerDocument = "V-30275628",
        timestamp = 1700000007000L,
        rateBcv = 100.0,
        baseTaxableUsd = 100.0 / 1.16,
        baseExemptUsd = 0.0,
        ivaUsd = 100.0 - 100.0 / 1.16,
        totalUsd = 100.0,
        totalBs = 10000.0,
        paymentCashUsd = 100.0,
        paymentMobileBs = 0.0,
        paymentCardBs = 0.0,
        fiscalDocNumber = numero,
        fiscalControlNumber = control,
        fiscalStatus = "EMITIDA",
        fiscalAssignedAt = "30/12/2026 03:10:00 am"
    )

    private val items = listOf(
        SaleItem(saleId = 21, productId = 1, productName = "Producto", quantity = 1.0, priceUsd = 100.0, isTaxExempt = false)
    )

    private fun identificacion(json: JSONObject): JSONObject =
        json.getJSONObject("documentoElectronico")
            .getJSONObject("encabezado")
            .getJSONObject("identificacionDocumento")

    @Test
    fun `la nota de credito sale con tipo 02 y los campos del documento afectado`() = runBlocking {
        val cuerpo = AtomicReference("")
        servidorEmision(cuerpo, """{"codigo":"200","resultado":{"numeroDocumento":"00000001","numeroControl":"00-00000001"}}""")
        val repo = ImprentaDigitalRepository(prefs)

        val resultado = repo.emitirNotaFiscal(
            sale = facturaEmitida(),
            items = items,
            tipo = TIPO_NOTA_CREDITO,
            motivo = "Devolucion de mercancia"
        )

        assertTrue("deberia emitir: ${resultado.exceptionOrNull()?.message}", resultado.isSuccess)
        val ident = identificacion(JSONObject(cuerpo.get()))
        assertEquals("02", ident.getString("TipoDocumento"))
        assertEquals("00-00000021", ident.getString("NumeroFacturaAfectada"))
        assertEquals("30/12/2026", ident.getString("FechaFacturaAfectada"))
        assertEquals("10000.00", ident.getString("MontoFacturaAfectada"))
        assertEquals("Devolucion de mercancia", ident.getString("ComentarioFacturaAfectada"))
        // El numero del documento es el de la nota, no el de la factura.
        assertEquals("00000001", ident.getString("NumeroDocumento"))
    }

    @Test
    fun `la nota de debito sale con tipo 03`() = runBlocking {
        val cuerpo = AtomicReference("")
        servidorEmision(cuerpo, """{"codigo":"200","resultado":{"numeroDocumento":"00000002","numeroControl":"00-00000002"}}""")
        val repo = ImprentaDigitalRepository(prefs)

        val resultado = repo.emitirNotaFiscal(
            sale = facturaEmitida(),
            items = items,
            tipo = TIPO_NOTA_DEBITO,
            motivo = "Intereses por mora"
        )

        assertTrue(resultado.isSuccess)
        assertEquals("03", identificacion(JSONObject(cuerpo.get())).getString("TipoDocumento"))
    }

    @Test
    fun `sin numero de control no se emite la nota`() = runBlocking {
        val cuerpo = AtomicReference("")
        servidorEmision(cuerpo, """{"codigo":"200"}""")
        val repo = ImprentaDigitalRepository(prefs)

        val resultado = repo.emitirNotaFiscal(
            sale = facturaEmitida(control = ""),
            items = items,
            tipo = TIPO_NOTA_CREDITO,
            motivo = "Devolucion"
        )

        assertTrue(resultado.isFailure)
        assertTrue(cuerpo.get().isEmpty())
        assertTrue(resultado.exceptionOrNull()?.message.orEmpty().contains("número de control"))
    }

    @Test
    fun `sin motivo no se emite la nota`() = runBlocking {
        val cuerpo = AtomicReference("")
        servidorEmision(cuerpo, """{"codigo":"200"}""")
        val repo = ImprentaDigitalRepository(prefs)

        val resultado = repo.emitirNotaFiscal(
            sale = facturaEmitida(),
            items = items,
            tipo = TIPO_NOTA_CREDITO,
            motivo = "  "
        )

        assertTrue(resultado.isFailure)
        assertTrue(cuerpo.get().isEmpty())
    }
}
