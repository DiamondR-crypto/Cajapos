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
            // El precio va sin IVA: 42.680,87 / 1,16. La impresora le suma el 16% y da el total cobrado.
            ItemFiscal(nombre = "cargador iPhone 14 Pro Max", precioBs = 36793.85, cantidad = 1.0, alicuota = Alicuota.GENERAL)
        ),
        formasPago = listOf(
            FormaPagoFiscal(nombre = "Pago Móvil", montoBs = 4268.09, medio = "03"),
            FormaPagoFiscal(nombre = "Cashea", montoBs = 38412.78, medio = "06")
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
            "!000367938500001000cargador iPhone 14 Pro Max",
            "3",
            "203000000426809",
            "206000003841278",
            "199"
        )
        assertEquals(esperado, plan.comandos)
    }

    @Test
    fun `con una sola forma de pago va el pago directo al medio`() {
        val datos = venta16().copy(
            items = listOf(ItemFiscal("Harina PAN 1kg", precioBs = 10.0, cantidad = 1.0, alicuota = Alicuota.EXENTO)),
            formasPago = listOf(FormaPagoFiscal("Efectivo Bs", montoBs = 10.0, medio = "01"))
        )
        val plan = ProtocoloHka.secuencia(datos)
        assertTrue(plan.sePuedeEmitir)
        assertEquals("101", plan.comandos.last())
        assertFalse(plan.comandos.any { it == ProtocoloHka.CIERRE_MIXTO })
    }

    @Test
    fun `si los medios no suman el total con IVA no emite`() {
        val datos = venta16().copy(
            formasPago = listOf(FormaPagoFiscal("Pago Móvil", montoBs = 100.0, medio = "03"))
        )
        val plan = ProtocoloHka.secuencia(datos)
        assertFalse(plan.sePuedeEmitir)
        assertTrue(plan.comandos.isEmpty())
        assertTrue(plan.motivoPendiente!!.contains("no cierra"))
    }

    @Test
    fun `con IGTF la suma de medios tiene que incluir el IGTF`() {
        val datos = venta16().copy(igtfBs = 1280.43)
        // Los medios de la venta 16 suman el total sin IGTF: con IGTF ya no cierran.
        assertFalse(ProtocoloHka.secuencia(datos).sePuedeEmitir)
        val conIgtf = datos.copy(
            formasPago = listOf(
                FormaPagoFiscal("Pago Móvil", montoBs = 4268.09, medio = "03"),
                FormaPagoFiscal("Cashea", montoBs = 38412.78, medio = "06"),
                FormaPagoFiscal("Efectivo USD", montoBs = 1280.43, medio = "02")
            )
        )
        val plan = ProtocoloHka.secuencia(conIgtf)
        assertTrue(plan.sePuedeEmitir)
        assertTrue(plan.comandos.contains("120"))
    }

    @Test
    fun `un medio de pago con formato invalido no emite`() {
        val datos = venta16().copy(
            formasPago = listOf(FormaPagoFiscal("Pago Móvil", montoBs = 42680.87, medio = "x"))
        )
        val plan = ProtocoloHka.secuencia(datos)
        assertFalse(plan.sePuedeEmitir)
        assertTrue(plan.motivoPendiente!!.contains("número de medio"))
    }

    @Test
    fun `la venta 16 armada desde la venta cierra y va con pagos parciales`() {
        val tasa = 948.46
        val totalUsd = 42680.87 / tasa
        val venta = com.example.data.local.Sale(
            id = 16,
            customerName = "María López",
            customerDocument = "V-11111111",
            timestamp = 1_767_000_000_000L,
            rateBcv = tasa,
            totalUsd = totalUsd,
            totalBs = 42680.87,
            paymentCashUsd = 0.0,
            paymentMobileBs = 4268.09,
            paymentCardBs = 0.0,
            paymentCasheaUsd = 38412.78 / tasa
        )
        val items = listOf(
            com.example.data.local.SaleItem(
                id = 1, saleId = 16, productId = 1,
                productName = "cargador iPhone 14 Pro Max",
                quantity = 1.0, priceUsd = totalUsd, isTaxExempt = false
            )
        )
        val datos = com.example.fiscal.EmisionFiscalVenta.datos(
            rifEmisor = "J-29520165-5",
            razonSocial = "C.C.C. ALTA VISTA 1",
            direccion = "C.C. ALTA VISTA 1",
            telefono = "04249512007",
            cajero = "00001",
            sale = venta,
            items = items
        )
        val plan = ProtocoloHka.secuencia(datos)
        assertTrue("deberia poder emitir: ${plan.motivoPendiente}", plan.sePuedeEmitir)
        // Pago mixto: pago movil (medio 03) y Cashea (medio 06), y cierre.
        assertTrue(plan.comandos.any { it.startsWith("203") })
        assertTrue(plan.comandos.any { it.startsWith("206") })
        assertEquals(ProtocoloHka.CIERRE_MIXTO, plan.comandos.last())
        // El renglon va sin IVA: 36.793,85 Bs.
        assertTrue(plan.comandos.any { it.startsWith("!0003679385") })
    }

    @Test
    fun `los medios por defecto son los de fabrica y se pueden cambiar`() {
        val porDefecto = com.example.fiscal.MediosPagoHka.desde("")
        assertEquals("03", porDefecto[com.example.fiscal.MediosPagoHka.PAGO_MOVIL])
        val cambiados = com.example.fiscal.MediosPagoHka.desde("07,08,09,10,11,12,13,14,15")
        assertEquals("09", cambiados[com.example.fiscal.MediosPagoHka.PAGO_MOVIL])
        assertEquals("07", cambiados[com.example.fiscal.MediosPagoHka.EFECTIVO_BS])
        // Un valor roto cae en el de fabrica en vez de romper la venta.
        assertEquals("01", com.example.fiscal.MediosPagoHka.desde("xx")[com.example.fiscal.MediosPagoHka.EFECTIVO_BS])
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
