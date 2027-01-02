package com.example

import com.example.fiscal.EmisorFiscal
import com.example.fiscal.ProtocoloHka
import com.example.fiscal.ProtocoloHka.Alicuota
import com.example.fiscal.ProtocoloHka.DatosEmision
import com.example.fiscal.ProtocoloHka.FormaPagoFiscal
import com.example.fiscal.ProtocoloHka.ItemFiscal
import com.example.fiscal.TransporteFiscal
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * La impresora fiscal simulada: contesta lo mismo que la de verdad (ACK por comando, estado con
 * ENQ, y la respuesta del cierre con el numero de control) y ademas valida la secuencia.
 *
 * Existe para poder probar la emision completa sin el equipo.
 */
class ImpresoraFiscalSimulada(
    private val numeroControl: String? = "00-00001234",
    private val numeroDocumento: String = "00001234",
    private val respondeAck: Boolean = true,
    private val esperaSecuencia: List<String>? = null
) : TransporteFiscal {

    val comandosRecibidos = mutableListOf<String>()
    private val pendiente = ArrayDeque<Byte>()

    override fun abrir(): Boolean = true
    override fun cerrar() {}

    override fun escribir(bytes: ByteArray): Boolean {
        if (bytes.size == 1 && (bytes[0].toInt() and 0xFF) == ProtocoloHka.ENQ) {
            // Estado OK: status 0, error 0, cerrado con el XOR que pide el protocolo.
            pendiente.addAll(byteArrayOf(0x02, 0x00, 0x00, 0x03, (0x00 xor 0x00 xor 0x03).toByte()).toList())
            return true
        }
        val texto = String(bytes, Charsets.ISO_8859_1)
        // STX ... ETX LRC
        require((bytes[0].toInt() and 0xFF) == ProtocoloHka.STX) { "falta STX" }
        val cuerpo = texto.substring(1, texto.length - 1)
        val lrc = bytes.last().toInt() and 0xFF
        require(ProtocoloHka.lrc(cuerpo) == lrc) { "LRC invalido" }
        val comando = cuerpo.dropLast(1)
        comandosRecibidos.add(comando)

        if (!respondeAck) {
            pendiente.add(ProtocoloHka.NAK.toByte())
            return true
        }
        pendiente.add(ProtocoloHka.ACK.toByte())
        if (comando == "101" || comando == "199") {
            val respuesta = "\u0002$numeroDocumento ${numeroControl ?: ""}\u0003"
            respuesta.toByteArray(Charsets.ISO_8859_1).forEach { pendiente.add(it) }
        }
        return true
    }

    override fun leer(cantidad: Int, esperaMs: Long): ByteArray {
        val salida = mutableListOf<Byte>()
        while (salida.size < cantidad && pendiente.isNotEmpty()) {
            salida.add(pendiente.removeFirst())
        }
        return salida.toByteArray()
    }
}

class ProtocoloHkaTest {

    private fun venta16() = DatosEmision(
        rifEmisor = "J-29520165-5",
        razonSocial = "C.C.C. ALTA VISTA 1",
        direccion = "C.C. ALTA VISTA 1, PB, PUERTA 4",
        direccion2 = "PUERTO ORDAZ",
        cajero = "00001",
        items = listOf(
            ItemFiscal(nombre = "cargador iPhone 14 Pro Max", precioBs = 42680.87, cantidad = 1.0, alicuota = Alicuota.GENERAL)
        ),
        formasPago = listOf(
            FormaPagoFiscal(nombre = "Pago Móvil", montoBs = 4268.09, codigoHka = "207"),
            FormaPagoFiscal(nombre = "Cashea", montoBs = 38412.78, codigoHka = "213")
        )
    )

    @Test
    fun `la trama lleva STX comando ETX y el XOR`() {
        val trama = ProtocoloHka.trama("3")
        assertEquals(ProtocoloHka.STX, trama[0].toInt() and 0xFF)
        assertEquals('3'.code, trama[1].toInt() and 0xFF)
        assertEquals(ProtocoloHka.ETX, trama[2].toInt() and 0xFF)
        assertEquals(('3'.code xor ProtocoloHka.ETX), trama[3].toInt() and 0xFF)
        assertEquals(4, trama.size)
    }

    @Test
    fun `el renglon reproduce el ejemplo del fabricante`() {
        // FACT.txt: " 000000001000001000Producto 1" con monto 0,10 Bs y cantidad 1.
        val linea = ProtocoloHka.lineaItem(ItemFiscal("Producto 1", precioBs = 0.10, cantidad = 1.0, alicuota = Alicuota.EXENTO))
        assertEquals(" 000000001000001000Producto 1", linea)
    }

    @Test
    fun `el renglon con alicuota general empieza con exclamacion`() {
        val linea = ProtocoloHka.lineaItem(ItemFiscal("Producto 2", precioBs = 0.10, cantidad = 1.0, alicuota = Alicuota.GENERAL))
        assertTrue(linea.startsWith("!000000001000001000"))
    }

    @Test
    fun `la secuencia de la venta 16 va en el orden del protocolo`() {
        val plan = ProtocoloHka.secuencia(venta16())
        assertTrue(plan.sePuedeEmitir)
        val esperado = listOf(
            "iR*J-29520165-5",
            "iS*C.C.C. ALTA VISTA 1",
            "i00C.C. ALTA VISTA 1, PB, PUERTA 4",
            "i01PUERTO ORDAZ",
            "i02CAJERO: 00001",
            "!000426808700001000cargador iPhone 14 Pro Max",
            "3",
            "207000000426809",
            "213000003841278",
            "199"
        )
        assertEquals(esperado, plan.comandos)
    }

    @Test
    fun `con una sola forma de pago se totaliza con 101`() {
        val datos = venta16().copy(
            items = listOf(ItemFiscal("Harina PAN 1kg", precioBs = 10.0, cantidad = 1.0)),
            formasPago = listOf(FormaPagoFiscal("Efectivo", montoBs = 10.0, codigoHka = "101"))
        )
        val plan = ProtocoloHka.secuencia(datos)
        assertEquals("101", plan.comandos.last())
        assertFalse(plan.comandos.any { it == "199" })
    }

    @Test
    fun `una forma de pago sin codigo confirmado no emite`() {
        val datos = venta16().copy(
            formasPago = listOf(FormaPagoFiscal("Biopago", montoBs = 100.0, codigoHka = null))
        )
        val plan = ProtocoloHka.secuencia(datos)
        assertFalse(plan.sePuedeEmitir)
        assertTrue(plan.comandos.isEmpty())
        assertTrue(plan.motivoPendiente!!.contains("Biopago"))
    }

    @Test
    fun `la impresora simulada acepta la secuencia y devuelve el numero de control`() {
        val impresora = ImpresoraFiscalSimulada()
        val resultado = EmisorFiscal(impresora).emitir(venta16())
        assertTrue("deberia emitir: $resultado", resultado is EmisorFiscal.Resultado.Emitida)
        val emitida = resultado as EmisorFiscal.Resultado.Emitida
        assertEquals("00-00001234", emitida.numeroControl)
        assertEquals("00001234", emitida.numeroDocumento)
        // Se mando todo, en orden, y el cierre fue el ultimo.
        assertEquals(10, impresora.comandosRecibidos.size)
        assertEquals("199", impresora.comandosRecibidos.last())
    }

    @Test
    fun `si la impresora rechaza un comando no hay factura`() {
        val impresora = ImpresoraFiscalSimulada(respondeAck = false)
        val resultado = EmisorFiscal(impresora).emitir(venta16())
        assertTrue(resultado is EmisorFiscal.Resultado.Pendiente)
        assertTrue((resultado as EmisorFiscal.Resultado.Pendiente).motivo.contains("rechazó"))
    }

    @Test
    fun `si no viene el numero de control la venta queda pendiente`() {
        val impresora = ImpresoraFiscalSimulada(numeroControl = null)
        val resultado = EmisorFiscal(impresora).emitir(venta16())
        assertTrue(resultado is EmisorFiscal.Resultado.Pendiente)
        assertTrue((resultado as EmisorFiscal.Resultado.Pendiente).motivo.contains("no devolvió el número de control"))
    }

    @Test
    fun `el estado se lee solo si la trama cierra`() {
        val valido = byteArrayOf(0x02, 0x00, 0x00, 0x03, 0x03)
        assertNotNull(ProtocoloHka.leerEstado(valido))
        assertTrue(ProtocoloHka.leerEstado(valido)!!.ok)
        val roto = byteArrayOf(0x02, 0x00, 0x05, 0x03, 0x03)
        assertNull(ProtocoloHka.leerEstado(roto))
    }
}
