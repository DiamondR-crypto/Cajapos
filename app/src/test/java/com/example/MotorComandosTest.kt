package com.example

import com.example.lite.comandos.Comando
import com.example.lite.comandos.MotorComandos
import com.example.lite.comandos.TipoComando
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * El motor de comandos, probado con frases escritas: sin microfono, sin Vosk y sin telefono.
 *
 * Cada caso es una frase como la diria un usuario, con el comando que tiene que salir.
 */
class MotorComandosTest {

    private val productos = listOf(
        "Cargador iPhone 14 Pro Max 25W",
        "Cargador USB C 20W",
        "AirPods Pro 2 con estuche MagSafe",
        "Harina PAN 1kg",
        "Coca Cola 2L"
    )

    private val clientes = listOf(
        "Diana Ramirez",
        "Carlos Perez",
        "Diana Torres"
    )

    private fun interpretar(frase: String): Comando = MotorComandos.interpretar(frase, productos, clientes)

    @Test
    fun `cargar inventario se reconoce de varias formas`() {
        listOf(
            "cargar inventario",
            "quiero cargar un producto",
            "agregar producto",
            "nuevo producto",
            "dale de alta un producto"
        ).forEach { frase ->
            assertEquals(frase, TipoComando.CARGAR_INVENTARIO, interpretar(frase).tipo)
        }
    }

    @Test
    fun `consultar stock de un producto por nombre`() {
        val c = interpretar("cuanto hay de harina pan")
        assertEquals(TipoComando.CONSULTAR_STOCK, c.tipo)
        assertEquals("Harina PAN 1kg", c.nombre)
    }

    @Test
    fun `consultar stock con el nombre solo tambien funciona`() {
        val c = interpretar("harina pan")
        assertEquals(TipoComando.CONSULTAR_STOCK, c.tipo)
        assertEquals("Harina PAN 1kg", c.nombre)
    }

    @Test
    fun `un nombre parecido a dos productos pide repreguntar`() {
        val c = interpretar("stock de cargador")
        assertEquals(TipoComando.CONSULTAR_STOCK, c.tipo)
        assertTrue("tiene que quedar ambiguo", c.esAmbiguo)
        assertNull(c.nombre)
        assertTrue("tiene que ofrecer opciones", c.candidatos.size in 2..MotorComandos.MAXIMO_CANDIDATOS)
        assertTrue(c.candidatos.all { it.startsWith("Cargador") })
    }

    @Test
    fun `tolera una letra cambiada por el reconocimiento`() {
        val c = interpretar("cuanto hay de harina pam")
        assertEquals(TipoComando.CONSULTAR_STOCK, c.tipo)
        assertEquals("Harina PAN 1kg", c.nombre)
    }

    @Test
    fun `inventario bajo y agotados`() {
        assertEquals(TipoComando.INVENTARIO_BAJO, interpretar("que esta en inventario bajo").tipo)
        assertEquals(TipoComando.INVENTARIO_BAJO, interpretar("mostrame el stock bajo").tipo)
        assertEquals(TipoComando.AGOTADOS, interpretar("que esta agotado").tipo)
        assertEquals(TipoComando.AGOTADOS, interpretar("productos sin stock").tipo)
    }

    @Test
    fun `ventas del dia la semana y el mes`() {
        assertEquals(TipoComando.VENTAS_DIA, interpretar("cuanto vendi hoy").tipo)
        assertEquals(TipoComando.VENTAS_DIA, interpretar("ventas del dia").tipo)
        assertEquals(TipoComando.VENTAS_SEMANA, interpretar("cuanto vendi esta semana").tipo)
        assertEquals(TipoComando.VENTAS_MES, interpretar("ventas del mes").tipo)
    }

    @Test
    fun `cliente por nombre y su deuda`() {
        val datos = interpretar("datos de carlos perez")
        assertEquals(TipoComando.CLIENTE, datos.tipo)
        assertEquals("Carlos Perez", datos.nombre)

        val deuda = interpretar("cuanto debe carlos perez")
        assertEquals(TipoComando.DEUDA_CLIENTE, deuda.tipo)
        assertEquals("Carlos Perez", deuda.nombre)
    }

    @Test
    fun `dos clientes con el mismo nombre piden repreguntar`() {
        val c = interpretar("deuda de diana")
        assertEquals(TipoComando.DEUDA_CLIENTE, c.tipo)
        assertTrue(c.esAmbiguo)
        assertEquals(2, c.candidatos.size)
    }

    @Test
    fun `compras de un cliente`() {
        val c = interpretar("que compro diana ramirez")
        assertEquals(TipoComando.COMPRAS_CLIENTE, c.tipo)
        assertEquals("Diana Ramirez", c.nombre)
    }

    @Test
    fun `ultima factura emitida`() {
        assertEquals(TipoComando.ULTIMA_FACTURA, interpretar("cual fue la ultima factura").tipo)
    }

    @Test
    fun `repetir cancelar y ayuda`() {
        assertEquals(TipoComando.REPETIR, interpretar("repetir").tipo)
        assertEquals(TipoComando.REPETIR, interpretar("otra vez").tipo)
        assertEquals(TipoComando.CANCELAR, interpretar("cancelar").tipo)
        assertEquals(TipoComando.CANCELAR, interpretar("salir").tipo)
        assertEquals(TipoComando.AYUDA, interpretar("que puedo decir").tipo)
    }

    @Test
    fun `lo que no entiende queda como desconocido`() {
        assertEquals(TipoComando.DESCONOCIDO, interpretar("ponme musica").tipo)
        assertEquals(TipoComando.DESCONOCIDO, interpretar("").tipo)
    }

    @Test
    fun `un producto que no esta en el inventario vuelve tal cual se dijo`() {
        val c = interpretar("cuanto hay de teclado mecanico")
        assertEquals(TipoComando.CONSULTAR_STOCK, c.tipo)
        assertEquals("teclado mecanico", c.nombre)
        assertTrue(c.candidatos.isEmpty())
    }

    @Test
    fun `normaliza acentos y mayusculas`() {
        assertEquals("harina pan 1kg", MotorComandos.normalizar("Harina PAN 1Kg"))
        assertEquals("cargador iphone", MotorComandos.normalizar("Cargador iPhone"))
    }
}
