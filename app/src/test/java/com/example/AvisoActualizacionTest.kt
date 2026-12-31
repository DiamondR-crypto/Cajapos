package com.example

import com.example.data.update.Actualizaciones
import com.example.data.update.AvisoActualizacion
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Reglas del aviso de version nueva: una consulta por dia, una notificacion por publicacion, y
 * silencio cuando la consulta no se pudo confirmar.
 */
class AvisoActualizacionTest {

    private val dia = AvisoActualizacion.INTERVALO_MINIMO_MS

    @Test
    fun `consulta si nunca se consulto`() {
        assertTrue(AvisoActualizacion.tocaConsultar(ahoraMs = 1_000_000L, ultimaConsultaMs = 0L))
    }

    @Test
    fun `no consulta dos veces el mismo dia`() {
        val ahora = 10 * dia
        assertFalse(AvisoActualizacion.tocaConsultar(ahora, ahora - 60_000L))
        assertFalse(AvisoActualizacion.tocaConsultar(ahora, ahora - dia + 60_000L))
    }

    @Test
    fun `consulta cuando paso el dia`() {
        val ahora = 10 * dia
        assertTrue(AvisoActualizacion.tocaConsultar(ahora, ahora - dia))
    }

    @Test
    fun `no avisa si la consulta fallo`() {
        val estado = Actualizaciones.Estado(consultado = false, hayNueva = false, detalle = "sin red")
        assertFalse(AvisoActualizacion.tocaAvisar(estado, fechaAvisadaMs = 0L))
    }

    @Test
    fun `no avisa si esta al dia`() {
        val estado = Actualizaciones.Estado(consultado = true, hayNueva = false, fechaPublicadaMs = 500L)
        assertFalse(AvisoActualizacion.tocaAvisar(estado, fechaAvisadaMs = 0L))
    }

    @Test
    fun `avisa una version nueva que no se aviso`() {
        val estado = Actualizaciones.Estado(consultado = true, hayNueva = true, fechaPublicadaMs = 500L)
        assertTrue(AvisoActualizacion.tocaAvisar(estado, fechaAvisadaMs = 0L))
        assertTrue(AvisoActualizacion.tocaAvisar(estado, fechaAvisadaMs = 400L))
    }

    @Test
    fun `no avisa dos veces la misma publicacion`() {
        val estado = Actualizaciones.Estado(consultado = true, hayNueva = true, fechaPublicadaMs = 500L)
        assertFalse(AvisoActualizacion.tocaAvisar(estado, fechaAvisadaMs = 500L))
    }
}
