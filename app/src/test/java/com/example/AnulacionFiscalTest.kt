package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.PreferencesManager
import com.example.data.local.Sale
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
 * Anulacion fiscal: POST /api/Anular con serie, tipo, numero de documento, motivo, fecha y hora
 * como los pide el instructivo. Es el segundo paso; el primero es la nota de credito.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AnulacionFiscalTest {

    private lateinit var context: Context
    private lateinit var prefs: PreferencesManager
    private var servidor: HttpServer? = null

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        prefs = PreferencesManager(context, CifradorDePrueba()).apply {
            isImprentaDigitalEnabled = true
            imprentaDigitalToken = "test-token"
            imprentaSucursal = "0001"
        }
    }

    @After
    fun tearDown() {
        servidor?.stop(0)
    }

    private fun servidorAnular(cuerpo: AtomicReference<String>, respuesta: String) {
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/Anular") { exchange ->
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

    private fun facturaEmitida() = Sale(
        id = 23,
        customerName = "Diana Ramirez",
        customerDocument = "V-30275628",
        timestamp = 1700000008000L,
        rateBcv = 100.0,
        baseTaxableUsd = 100.0 / 1.16,
        baseExemptUsd = 0.0,
        ivaUsd = 100.0 - 100.0 / 1.16,
        totalUsd = 100.0,
        totalBs = 10000.0,
        paymentCashUsd = 100.0,
        paymentMobileBs = 0.0,
        paymentCardBs = 0.0,
        fiscalDocNumber = "00000023",
        fiscalControlNumber = "00-00000023",
        fiscalStatus = "EMITIDA",
        fiscalAssignedAt = "30/12/2026 03:10:00 am"
    )

    @Test
    fun `la anulacion manda los campos del instructivo`() = runBlocking {
        val cuerpo = AtomicReference("")
        servidorAnular(cuerpo, """{"codigo":"200","mensaje":"Documento anulado"}""")
        val repo = ImprentaDigitalRepository(prefs)

        val resultado = repo.anularDocumentoFiscal(facturaEmitida(), "Devolucion total")

        assertTrue("deberia anular: ${resultado.exceptionOrNull()?.message}", resultado.isSuccess)
        val json = JSONObject(cuerpo.get())
        assertEquals("01", json.getString("tipoDocumento"))
        assertEquals("00000023", json.getString("numeroDocumento"))
        assertEquals("Devolucion total", json.getString("motivoAnulacion"))
        assertTrue("fecha dd/MM/yyyy: ${json.getString("fechaAnulacion")}", json.getString("fechaAnulacion").matches(Regex("^\\d{2}/\\d{2}/\\d{4}$")))
        assertTrue("hora hh:mm:ss am|pm: ${json.getString("horaAnulacion")}", json.getString("horaAnulacion").matches(Regex("^\\d{2}:\\d{2}:\\d{2} (am|pm)$")))
    }

    @Test
    fun `si la imprenta no confirma la anulacion queda como falla`() = runBlocking {
        val cuerpo = AtomicReference("")
        servidorAnular(cuerpo, """{"codigo":"203","mensaje":"No se pudo anular","validaciones":["Documento no encontrado"]}""")
        val repo = ImprentaDigitalRepository(prefs)

        val resultado = repo.anularDocumentoFiscal(facturaEmitida(), "Devolucion total")

        assertTrue(resultado.isFailure)
        assertTrue(resultado.exceptionOrNull()?.message.orEmpty().contains("203"))
    }

    @Test
    fun `sin numero de documento no se llama a la imprenta`() = runBlocking {
        val cuerpo = AtomicReference("")
        servidorAnular(cuerpo, """{"codigo":"200"}""")
        val repo = ImprentaDigitalRepository(prefs)

        val resultado = repo.anularDocumentoFiscal(facturaEmitida().copy(fiscalDocNumber = ""), "Devolucion")

        assertTrue(resultado.isFailure)
        assertTrue(cuerpo.get().isEmpty())
    }

    @Test
    fun `sin motivo no se llama a la imprenta`() = runBlocking {
        val cuerpo = AtomicReference("")
        servidorAnular(cuerpo, """{"codigo":"200"}""")
        val repo = ImprentaDigitalRepository(prefs)

        val resultado = repo.anularDocumentoFiscal(facturaEmitida(), "   ")

        assertTrue(resultado.isFailure)
        assertTrue(cuerpo.get().isEmpty())
    }
}
