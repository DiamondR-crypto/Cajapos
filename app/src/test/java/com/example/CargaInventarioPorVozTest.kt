package com.example

import com.example.lite.inventario.CargaInventarioPorVoz
import com.example.lite.inventario.Numeros
import com.example.lite.inventario.Paso
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * La carga de un producto preguntando dato por dato, con respuestas escritas.
 *
 * Es el mismo camino que hace la pantalla de voz: pregunta, espera, valida y confirma.
 */
class CargaInventarioPorVozTest {

    private fun cargaCompleta(): CargaInventarioPorVoz {
        val carga = CargaInventarioPorVoz().apply { iniciar() }
        assertEquals(Paso.NOMBRE, carga.paso)
        assertEquals(Paso.PRECIO, carga.responder("cargador iphone 14"))
        assertEquals(Paso.STOCK, carga.responder("12 con 50"))
        assertEquals(Paso.CATEGORIA, carga.responder("diez"))
        assertEquals(Paso.IVA, carga.responder("Accesorios"))
        assertEquals(Paso.CONFIRMAR, carga.responder("sí"))
        return carga
    }

    @Test
    fun `carga completa de un producto`() {
        val carga = cargaCompleta()
        assertEquals("cargador iphone 14", carga.borrador.nombre)
        assertEquals(12.5, carga.borrador.precioUsd!!, 0.001)
        assertEquals(10.0, carga.borrador.stock!!, 0.001)
        assertEquals("Accesorios", carga.borrador.categoria)
        assertEquals(true, carga.borrador.llevaIva)

        // El resumen repite todo antes de guardar.
        assertTrue(carga.pregunta.contains("cargador iphone 14"))
        assertTrue(carga.pregunta.contains("12.50"))

        assertEquals(Paso.TERMINADO, carga.responder("sí"))
    }

    @Test
    fun `si al final dice que no, se descarta y empieza de nuevo`() {
        val carga = cargaCompleta()
        assertEquals(Paso.NOMBRE, carga.responder("no"))
        assertEquals("", carga.borrador.nombre)
        assertNull(carga.borrador.precioUsd)
    }

    @Test
    fun `un precio que no es numero repregunta sin avanzar`() {
        val carga = CargaInventarioPorVoz().apply { iniciar() }
        carga.responder("harina pan")
        assertEquals(Paso.PRECIO, carga.paso)
        assertEquals(Paso.PRECIO, carga.responder("no sé"))
        assertTrue(carga.ultimoError!!.contains("precio"))
        assertEquals(Paso.STOCK, carga.responder("3"))
    }

    @Test
    fun `se puede cancelar en cualquier paso`() {
        val carga = CargaInventarioPorVoz().apply { iniciar() }
        carga.responder("harina pan")
        assertEquals(Paso.CANCELADO, carga.responder("cancelar"))
        assertNull(carga.borrador.precioUsd)
    }

    @Test
    fun `una respuesta rara en el iva repregunta`() {
        val carga = CargaInventarioPorVoz().apply { iniciar() }
        carga.responder("harina pan")
        carga.responder("1")
        carga.responder("40")
        carga.responder("Víveres")
        assertEquals(Paso.IVA, carga.paso)
        assertEquals(Paso.IVA, carga.responder("más o menos"))
        assertEquals(Paso.CONFIRMAR, carga.responder("no"))
    }

    @Test
    fun `numeros dichos con palabras`() {
        assertEquals(12.0, Numeros.parsear("doce")!!, 0.001)
        assertEquals(12.5, Numeros.parsear("doce con cincuenta")!!, 0.001)
        assertEquals(25.0, Numeros.parsear("veinte y cinco")!!, 0.001)
        assertEquals(12.5, Numeros.parsear("12,50")!!, 0.001)
        assertEquals(12.5, Numeros.parsear("12.50")!!, 0.001)
        assertNull(Numeros.parsear("no sé"))
    }

    @Test
    fun `si y no como se dicen hablando`() {
        assertEquals(true, Numeros.siNo("sí"))
        assertEquals(true, Numeros.siNo("claro"))
        assertEquals(false, Numeros.siNo("no"))
        assertNull(Numeros.siNo("tal vez"))
    }
}
