package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.PreferencesManager
import com.example.data.local.Sale
import com.example.data.local.SaleItem
import com.example.data.repository.ImprentaDigitalRepository
import com.example.data.repository.ReservaNumeroControl
import com.example.data.repository.numeroControlConAncho
import com.example.data.repository.numeroReservadoComoDocumento
import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.net.InetSocketAddress
import java.util.Collections
import java.util.concurrent.atomic.AtomicInteger

/**
 * El numero de control compartido: la app lo pide a la nube antes de emitir, lo confirma cuando
 * la imprenta acepta el documento y lo suelta si la emision falla por algo que no es duplicado.
 * Si la nube no contesta, la emision sigue por el camino local sin quedarse colgada.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ReservaNumeroControlTest {

    private lateinit var context: Context
    private lateinit var prefs: PreferencesManager
    private var servidor: HttpServer? = null

    /** Contador en memoria con la misma garantia que la funcion SQL: reserva atomica. */
    private class ReservaFalsa(
        private var ultimo: Long = 0,
        private val falla: Boolean = false
    ) : ReservaNumeroControl {
        private val candado = Mutex()
        val reservados = Collections.synchronizedList(mutableListOf<Long>())
        val confirmados = Collections.synchronizedList(mutableListOf<Long>())
        val devueltos = Collections.synchronizedList(mutableListOf<Long>())
        val pedidosDesde = Collections.synchronizedList(mutableListOf<Long>())

        override suspend fun reservar(
            serie: String,
            sucursal: String,
            tipoDocumento: String,
            desde: Long
        ): Result<Long> {
            pedidosDesde.add(desde)
            if (falla) return Result.failure(IllegalStateException("sin nube"))
            val numero = candado.withLock {
                if (desde > ultimo) ultimo = desde
                ultimo += 1
                ultimo
            }
            reservados.add(numero)
            return Result.success(numero)
        }

        override suspend fun confirmar(numero: Long, serie: String, sucursal: String, tipoDocumento: String) {
            confirmados.add(numero)
        }

        override suspend fun devolver(numero: Long, serie: String, sucursal: String, tipoDocumento: String) {
            devueltos.add(numero)
        }

        override suspend fun reiniciar(
            numero: Long,
            serie: String,
            sucursal: String,
            tipoDocumento: String
        ): Result<Long> {
            candado.withLock { ultimo = numero - 1 }
            return Result.success(numero - 1)
        }
    }

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        prefs = PreferencesManager(context, CifradorDePrueba()).apply {
            isImprentaDigitalEnabled = true
            imprentaDigitalToken = "test-token"
            fiscalNextNumber = 1
            imprentaNumeroDesde = ""
            imprentaSucursal = "0001"
        }
    }

    @After
    fun tearDown() {
        servidor?.stop(0)
    }

    private fun venta(numero: String) = Sale(
        id = 3,
        customerName = "Empresa Demo",
        customerDocument = "j-12345678-9",
        timestamp = 1700000004000L,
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
        SaleItem(saleId = 3, productId = 1, productName = "Producto", quantity = 1.0, priceUsd = 11.6, isTaxExempt = false)
    )

    /** Servidor de la imprenta que anota los numeros pedidos y contesta lo que diga [respuesta]. */
    private fun servidorImprenta(
        numerosPedidos: MutableList<String>,
        respuesta: (numero: String, intento: Int) -> String
    ) {
        val llamadas = AtomicInteger(0)
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/Emision") { exchange ->
            val pedido = exchange.requestBody.bufferedReader().readText()
            val numero = JSONObject(pedido)
                .getJSONObject("documentoElectronico")
                .getJSONObject("encabezado")
                .getJSONObject("identificacionDocumento")
                .getString("NumeroDocumento")
            synchronized(numerosPedidos) { numerosPedidos.add(numero) }
            val cuerpo = respuesta(numero, llamadas.incrementAndGet())
            val bytes = cuerpo.toByteArray()
            exchange.responseHeaders.add("Content-Type", "application/json")
            exchange.sendResponseHeaders(200, bytes.size.toLong())
            exchange.responseBody.use { it.write(bytes) }
        }
        server.start()
        servidor = server
        prefs.imprentaDigitalBaseUrl = "http://127.0.0.1:${server.address.port}"
    }

    private fun aceptado(numero: String) =
        """{"resultado":{"numeroDocumento":"$numero","numeroControl":"00-$numero"},"codigo":"200"}"""

    @Test
    fun `emite con el numero que reservo en la nube y lo confirma`() = runBlocking {
        val numerosPedidos = Collections.synchronizedList(mutableListOf<String>())
        servidorImprenta(numerosPedidos) { numero, _ -> aceptado(numero) }
        val reserva = ReservaFalsa(ultimo = 41)
        val repo = ImprentaDigitalRepository(prefs, reserva)

        val resultado = repo.emitirFacturaFiscal(venta("00000001"), items)

        assertTrue("deberia emitir: ${resultado.exceptionOrNull()?.message}", resultado.isSuccess)
        assertEquals(listOf("00000042"), numerosPedidos.toList())
        assertEquals(listOf(42L), reserva.confirmados.toList())
        assertTrue(reserva.devueltos.isEmpty())
        // El contador local tambien queda arriba del numero usado.
        assertEquals(43, prefs.fiscalNextNumber)
    }

    @Test
    fun `si la nube no responde emite con el camino local sin colgarse`() = runBlocking {
        val numerosPedidos = Collections.synchronizedList(mutableListOf<String>())
        servidorImprenta(numerosPedidos) { numero, _ -> aceptado(numero) }
        val reserva = ReservaFalsa(ultimo = 500, falla = true)
        val repo = ImprentaDigitalRepository(prefs, reserva)

        val resultado = repo.emitirFacturaFiscal(venta("00000001"), items)

        assertTrue("deberia emitir igual: ${resultado.exceptionOrNull()?.message}", resultado.isSuccess)
        // Sin reserva se usa el numero de la venta, que es el camino de siempre.
        assertEquals(listOf("00000001"), numerosPedidos.toList())
        assertTrue("no se confirma un numero que la nube nunca dio", reserva.confirmados.isEmpty())
    }

    @Test
    fun `si la imprenta rechaza sin ser duplicado suelta el numero reservado`() = runBlocking {
        val numerosPedidos = Collections.synchronizedList(mutableListOf<String>())
        servidorImprenta(numerosPedidos) { _, _ ->
            """{"codigo":"203","mensaje":"Documento no procesado","validaciones":["Falta el RIF"]}"""
        }
        val reserva = ReservaFalsa(ultimo = 41)
        val repo = ImprentaDigitalRepository(prefs, reserva)

        val resultado = repo.emitirFacturaFiscal(venta("00000001"), items)

        assertTrue(resultado.isFailure)
        assertEquals(listOf(42L), reserva.reservados.toList())
        assertEquals("el numero reservado no se emitio: se devuelve", listOf(42L), reserva.devueltos.toList())
        assertTrue(reserva.confirmados.isEmpty())
    }

    @Test
    fun `si el numero ya existe pide otro a la nube en vez de sumar a mano`() = runBlocking {
        val numerosPedidos = Collections.synchronizedList(mutableListOf<String>())
        servidorImprenta(numerosPedidos) { numero, intento ->
            if (intento == 1) """{"codigo":"201","mensaje":"Documento duplicado"}""" else aceptado(numero)
        }
        val reserva = ReservaFalsa(ultimo = 41)
        val repo = ImprentaDigitalRepository(prefs, reserva)

        val resultado = repo.emitirFacturaFiscal(venta("00000001"), items)

        assertTrue("deberia emitir: ${resultado.exceptionOrNull()?.message}", resultado.isSuccess)
        assertEquals(listOf("00000042", "00000043"), numerosPedidos.toList())
        assertEquals(listOf(42L, 43L), reserva.reservados.toList())
        assertEquals("se confirma el que se uso", listOf(43L), reserva.confirmados.toList())
    }

    @Test
    fun `dos cajas pidiendo a la vez no repiten numero`() = runBlocking {
        val reserva = ReservaFalsa(ultimo = 0)
        val pedidos = (1..20).map {
            async { reserva.reservar("", "0001", "01", 0).getOrThrow() }
        }.awaitAll()

        assertEquals("ningun numero repetido", pedidos.size, pedidos.distinct().size)
        assertEquals((1L..20L).toList(), pedidos.sorted())
    }

    @Test
    fun `el numero reservado se escribe con las cifras del documento`() {
        assertEquals("00000042", numeroReservadoComoDocumento(42, "00000001"))
        // Sin numero de ejemplo se usa el ancho de siempre: 8 cifras.
        assertEquals("00000042", numeroReservadoComoDocumento(42, ""))
        assertEquals("00000000042", numeroReservadoComoDocumento(42, "00000000001"))
    }

    @Test
    fun `el numero reservado respeta el arranque configurado`() = runBlocking {
        val reserva = ReservaFalsa(ultimo = 0)
        val numero = reserva.reservar("", "0001", "01", desde = 100).getOrThrow()
        assertEquals(101L, numero)
        assertFalse(reserva.reservados.isEmpty())
    }

    @Test
    fun `el numero de control va con el mismo ancho que el documento`() {
        // Lo que devolvio la imprenta para el documento 00000021 fue 00-0000021.
        assertEquals("00-00000021", numeroControlConAncho("00-0000021", "00000021"))
        // Si ya viene completo, no se toca.
        assertEquals("00-00000021", numeroControlConAncho("00-00000021", "00000021"))
        assertEquals("", numeroControlConAncho("", "00000021"))
        // Sin prefijo tambien se completa.
        assertEquals("00000021", numeroControlConAncho("21", "00000021"))
    }
}
