package com.example

import com.example.utils.ReglasFiscales
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Reglas de la emision fiscal antes de compartir el ticket.
 * No tocan Android ni la red: solo el criterio.
 */
class ReglasFiscalesTest {

    @Test
    fun `sin url avisa que falta la url`() {
        val falta = ReglasFiscales.faltaConfiguracion("", "usuario", "clave")
        assertNotNull(falta)
        assertTrue(falta!!.contains("URL"))
    }

    @Test
    fun `url sin http avisa del formato`() {
        val falta = ReglasFiscales.faltaConfiguracion("demoemisionv2.thefactoryhka.com.ve/api", "u", "c")
        assertNotNull(falta)
        assertTrue(falta!!.contains("http"))
    }

    @Test
    fun `sin usuario o sin clave avisa cual falta`() {
        assertTrue(ReglasFiscales.faltaConfiguracion("https://x/api", "", "c")!!.contains("usuario"))
        assertTrue(ReglasFiscales.faltaConfiguracion("https://x/api", "u", "")!!.contains("clave"))
    }

    @Test
    fun `configuracion completa no devuelve nada`() {
        assertNull(ReglasFiscales.faltaConfiguracion("https://x/api", "u", "c"))
    }

    @Test
    fun `la url se guarda sin barra final`() {
        assertEquals("https://x/api", ReglasFiscales.normalizarUrl("https://x/api/"))
        assertEquals("https://x/api", ReglasFiscales.normalizarUrl("  https://x/api  "))
    }

    @Test
    fun `avisa cuando la url no termina en api`() {
        assertNull(ReglasFiscales.avisoDeUrl("https://demo/api"))
        assertNull(ReglasFiscales.avisoDeUrl("https://demo/api/"))
        assertNotNull(ReglasFiscales.avisoDeUrl("https://demo"))
    }

    @Test
    fun `emitida con control no hay que emitir de nuevo`() {
        assertTrue(ReglasFiscales.yaEmitida("EMITIDA", "00-00000001"))
        assertFalse(ReglasFiscales.yaEmitida("EMITIDA", ""))
        assertFalse(ReglasFiscales.yaEmitida("PENDIENTE", "00-00000001"))
    }

    @Test
    fun `con la imprenta activa se asegura la emision antes de compartir`() {
        assertTrue(ReglasFiscales.hayQueAsegurarAntesDeCompartir(true, "PENDIENTE", ""))
        assertTrue(ReglasFiscales.hayQueAsegurarAntesDeCompartir(true, "FALLIDA", ""))
        assertFalse(ReglasFiscales.hayQueAsegurarAntesDeCompartir(true, "EMITIDA", "00-00000001"))
        assertFalse(ReglasFiscales.hayQueAsegurarAntesDeCompartir(false, "NO_APLICA", ""))
    }

    @Test
    fun `si la emision falla el ticket se puede compartir pero marcado`() {
        assertTrue(ReglasFiscales.puedeCompartirSinNumeroFiscal(true, "PENDIENTE", ""))
        assertTrue(ReglasFiscales.puedeCompartirSinNumeroFiscal(true, "FALLIDA", ""))
        assertFalse(ReglasFiscales.puedeCompartirSinNumeroFiscal(true, "EMITIDA", "00-00000001"))
        assertTrue(ReglasFiscales.leyendaSinNumeroFiscal("").contains("SIN numero fiscal"))
    }
}
