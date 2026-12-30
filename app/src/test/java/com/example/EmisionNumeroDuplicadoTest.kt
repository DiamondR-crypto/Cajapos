package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.PreferencesManager
import com.example.data.local.Sale
import com.example.data.local.SaleItem
import com.example.data.repository.ImprentaDigitalRepository
import com.example.data.repository.leerControlDeRespuesta
import com.example.data.repository.leerNumeroDeRespuesta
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
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference

/**
 * El caso real: la imprenta contesta "codigo 201 - Documento duplicado" cuando el numero ya
 * existe. La emision tiene que avanzar al numero siguiente en la misma corrida y emitir, sin que
 * el usuario vuelva a tocar nada.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class EmisionNumeroDuplicadoTest {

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

    private fun venta(numero: String) = Sale(
        id = 2,
        customerName = "Empresa Demo",
        customerDocument = "j-12345678-9",
        timestamp = 1700000003000L,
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
        SaleItem(saleId = 2, productId = 1, productName = "Producto", quantity = 1.0, priceUsd = 11.6, isTaxExempt = false)
    )

    @Test
    fun `con documento duplicado avanza al siguiente numero y emite`() = runBlocking {
        val numerosPedidos = mutableListOf<String>()
        val llamadas = AtomicInteger(0)
        val cuerpo = AtomicReference("")
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/Emision") { exchange ->
            val pedido = exchange.requestBody.bufferedReader().readText()
            cuerpo.set(pedido)
            val numero = JSONObject(pedido)
                .getJSONObject("documentoElectronico")
                .getJSONObject("encabezado")
                .getJSONObject("identificacionDocumento")
                .getString("NumeroDocumento")
            synchronized(numerosPedidos) { numerosPedidos.add(numero) }
            val intento = llamadas.incrementAndGet()
            // Los dos primeros numeros ya existen en la imprenta.
            val (codigoHttp, respuesta) = if (intento <= 2) {
                200 to """{"codigo":"201","mensaje":"Documento duplicado"}"""
            } else {
                200 to """{"resultado":{"numeroDocumento":"$numero","numeroControl":"00-$numero"},"codigo":"200"}"""
            }
            val bytes = respuesta.toByteArray()
            exchange.responseHeaders.add("Content-Type", "application/json")
            exchange.sendResponseHeaders(codigoHttp, bytes.size.toLong())
            exchange.responseBody.use { it.write(bytes) }
        }
        server.start()
        servidor = server

        prefs.imprentaDigitalBaseUrl = "http://127.0.0.1:${server.address.port}"
        val repo = ImprentaDigitalRepository(prefs)

        val resultado = repo.emitirFacturaFiscal(venta("00000001"), items)

        assertTrue("deberia emitir: ${resultado.exceptionOrNull()?.message}", resultado.isSuccess)
        assertEquals(listOf("00000001", "00000002", "00000003"), numerosPedidos)
        val resp = resultado.getOrThrow()
        assertEquals("00000003", resp["numeroDocumentoUsado"])
        assertEquals("00-00000003", leerControlDeRespuesta(resp))
        assertEquals("00000003", leerNumeroDeRespuesta(resp))
        // El contador local queda arriba del numero usado, para no volver a chocar.
        assertEquals(4, prefs.fiscalNextNumber)
    }

    @Test
    fun `si todos los numeros estan usados queda pendiente con la lista`() = runBlocking {
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/Emision") { exchange ->
            exchange.requestBody.bufferedReader().readText()
            val bytes = """{"codigo":"201","mensaje":"Documento duplicado"}""".toByteArray()
            exchange.responseHeaders.add("Content-Type", "application/json")
            exchange.sendResponseHeaders(200, bytes.size.toLong())
            exchange.responseBody.use { it.write(bytes) }
        }
        server.start()
        servidor = server

        prefs.imprentaDigitalBaseUrl = "http://127.0.0.1:${server.address.port}"
        val repo = ImprentaDigitalRepository(prefs)

        val resultado = repo.emitirFacturaFiscal(venta("00000001"), items)

        assertTrue(resultado.isFailure)
        val motivo = resultado.exceptionOrNull()?.message.orEmpty()
        assertTrue("el motivo tiene que listar los numeros probados: $motivo", motivo.contains("00000001"))
        assertTrue("no puede marcarse como emitida", resultado.getOrNull() == null)
    }
}
