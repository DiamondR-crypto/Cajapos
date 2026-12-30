package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.PreferencesManager
import com.example.data.local.Sale
import com.example.data.local.SaleItem
import com.example.data.repository.ImprentaDigitalRepository
import com.example.data.repository.ImprentaRechazadaFiscal
import com.example.data.repository.ImprentaSinConfirmar
import com.example.data.repository.ResultadoImprenta
import com.example.data.repository.clasificarCodigoImprenta
import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.net.InetSocketAddress

/**
 * Tabla de codigos de la imprenta. El instructivo IT-21-01-01 de HKA es la unica fuente que
 * lista los codigos; el swagger del demo solo documenta el 200, el 201 y algunos usos sueltos
 * del 205, el 206 y el 500. Solo un rechazo definitivo del documento deja la factura FALLIDA:
 * el 202 y el 204 se reintentan.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ClasificacionCodigosImprentaTest {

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

    @Test
    fun `los codigos de exito se toman como emitidos`() {
        listOf("", "0", "00", "200").forEach {
            assertEquals("codigo '$it'", ResultadoImprenta.EMITIDO, clasificarCodigoImprenta(it))
        }
    }

    @Test
    fun `el documento repetido avanza al siguiente numero`() {
        assertEquals(ResultadoImprenta.DUPLICADO, clasificarCodigoImprenta("201"))
        assertEquals(ResultadoImprenta.DUPLICADO, clasificarCodigoImprenta("99"))
        assertEquals(ResultadoImprenta.DUPLICADO, clasificarCodigoImprenta("7", "Documento duplicado"))
    }

    @Test
    fun `el 202 y el 204 quedan pendientes y no como rechazo definitivo`() {
        assertEquals(ResultadoImprenta.REINTENTABLE, clasificarCodigoImprenta("202"))
        assertEquals(ResultadoImprenta.REINTENTABLE, clasificarCodigoImprenta("204"))
        assertEquals(ResultadoImprenta.REINTENTABLE, clasificarCodigoImprenta("100"))
        assertEquals(ResultadoImprenta.REINTENTABLE, clasificarCodigoImprenta("500"))
        assertEquals(ResultadoImprenta.REINTENTABLE, clasificarCodigoImprenta("401"))
    }

    @Test
    fun `los rechazos por validacion son definitivos`() {
        assertEquals(ResultadoImprenta.RECHAZADO, clasificarCodigoImprenta("203"))
        assertEquals(ResultadoImprenta.RECHAZADO, clasificarCodigoImprenta("205"))
        assertEquals(ResultadoImprenta.RECHAZADO, clasificarCodigoImprenta("400"))
    }

    @Test
    fun `un codigo desconocido no alcanza para dar la factura por rechazada`() {
        assertEquals(ResultadoImprenta.REINTENTABLE, clasificarCodigoImprenta("777"))
    }

    private fun venta(numero: String) = Sale(
        id = 4,
        customerName = "Empresa Demo",
        customerDocument = "j-12345678-9",
        timestamp = 1700000005000L,
        rateBcv = 1.0,
        baseTaxableUsd = 10.0,
        baseExemptUsd = 0.0,
        ivaUsd = 1.6,
        totalUsd = 11.6,
        totalBs = 11.6,
        paymentCashUsd = 11.6,
        paymentMobileBs = 0.0,
        paymentCardBs = 0.0,
        fiscalDocNumber = numero,
        fiscalStatus = "PENDIENTE"
    )

    private val items = listOf(
        SaleItem(saleId = 4, productId = 1, productName = "Producto", quantity = 1.0, priceUsd = 11.6, isTaxExempt = false)
    )

    private fun servidorQueResponde(cuerpo: String) {
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/Emision") { exchange ->
            exchange.requestBody.bufferedReader().readText()
            val bytes = cuerpo.toByteArray()
            exchange.responseHeaders.add("Content-Type", "application/json")
            exchange.sendResponseHeaders(200, bytes.size.toLong())
            exchange.responseBody.use { it.write(bytes) }
        }
        server.start()
        servidor = server
        prefs.imprentaDigitalBaseUrl = "http://127.0.0.1:${server.address.port}"
    }

    @Test
    fun `con codigo 204 la factura queda sin confirmar, no rechazada`() = runBlocking {
        servidorQueResponde("""{"codigo":"204","mensaje":"Error al generar numero de control"}""")
        val repo = ImprentaDigitalRepository(prefs)

        val resultado = repo.emitirFacturaFiscal(venta("00000001"), items)

        assertTrue(resultado.isFailure)
        val error = resultado.exceptionOrNull()
        assertTrue("tiene que quedar pendiente: ${error?.message}", error is ImprentaSinConfirmar)
    }

    @Test
    fun `con codigo 203 la factura se rechaza`() = runBlocking {
        servidorQueResponde("""{"codigo":"203","mensaje":"Documento no procesado","validaciones":["Falta el RIF"]}""")
        val repo = ImprentaDigitalRepository(prefs)

        val resultado = repo.emitirFacturaFiscal(venta("00000001"), items)

        assertTrue(resultado.isFailure)
        val error = resultado.exceptionOrNull()
        assertTrue("tiene que ser rechazo definitivo: ${error?.message}", error is ImprentaRechazadaFiscal)
    }
}
