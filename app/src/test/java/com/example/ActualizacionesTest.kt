package com.example

import com.example.data.update.VersionMinima
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Reglas de la version minima (tabla app_config): se compara numero por numero y se bloquea solo
 * cuando ya paso la fecha de publicacion mas los dias de gracia. Sin dato, sin bloqueo.
 */
class ActualizacionesTest {

    private val dia = 24L * 60L * 60L * 1000L
    private val publicado = 1_000_000_000_000L

    @Test
    fun partesAceptaUnoDosTresNumeros() {
        assertEquals(listOf(2, 1, 0), VersionMinima.partes("2.1.0"))
        assertEquals(listOf(2, 1), VersionMinima.partes("2.1"))
        assertEquals(listOf(3), VersionMinima.partes("3"))
        assertEquals(listOf(2, 1, 0), VersionMinima.partes("v2.1.0"))
        assertNull(VersionMinima.partes(""))
        assertNull(VersionMinima.partes(null))
        assertNull(VersionMinima.partes("beta"))
        assertNull(VersionMinima.partes("1.2.3.4"))
    }

    @Test
    fun comparaNumeroPorNumeroConCerosALaDerecha() {
        assertEquals(0, VersionMinima.comparar(listOf(2, 1), listOf(2, 1, 0)))
        assertEquals(-1, VersionMinima.comparar(listOf(2, 0, 0), listOf(2, 1, 0)))
        assertEquals(1, VersionMinima.comparar(listOf(2, 10, 0), listOf(2, 9, 9)))
        assertFalse(VersionMinima.esMenor("2.1.0", "2.1"))
        assertTrue(VersionMinima.esMenor("2.1", "2.1.1"))
        assertTrue(VersionMinima.esMenor("2.0.9", "2.1"))
        assertFalse(VersionMinima.esMenor("3.0.0", "2.9.9"))
    }

    @Test
    fun sinMinimoNoBloquea() {
        val decision = VersionMinima.decidir("2.0.0", null, publicado, 7, ahoraMs = publicado + 30 * dia)
        assertFalse(decision.bloquear)
        assertFalse(decision.desactualizada)
    }

    @Test
    fun minimoVacioNoBloquea() {
        val decision = VersionMinima.decidir("2.0.0", "  ", publicado, 7, ahoraMs = publicado + 30 * dia)
        assertFalse(decision.bloquear)
    }

    @Test
    fun siLaInstaladaAlcanzaNoBloqueaNiAvisa() {
        val decision = VersionMinima.decidir("2.1.0", "2.1.0", publicado, 7, ahoraMs = publicado + 30 * dia)
        assertFalse(decision.bloquear)
        assertFalse(decision.desactualizada)
    }

    @Test
    fun porDebajoDelMinimoPasadaLaGraciaBloquea() {
        val decision = VersionMinima.decidir("2.0.0", "2.1.0", publicado, 7, ahoraMs = publicado + 8 * dia)
        assertTrue(decision.bloquear)
        assertTrue(decision.desactualizada)
        assertEquals("2.1.0", decision.versionMinima)
    }

    @Test
    fun porDebajoDelMinimoDentroDeLaGraciaAvisaPeroNoBloquea() {
        val decision = VersionMinima.decidir("2.0.0", "2.1.0", publicado, 7, ahoraMs = publicado + 3 * dia)
        assertFalse(decision.bloquear)
        assertTrue(decision.desactualizada)
    }

    @Test
    fun sinFechaDePublicacionNoBloquea() {
        val decision = VersionMinima.decidir("2.0.0", "2.1.0", null, 7, ahoraMs = publicado + 30 * dia)
        assertFalse(decision.bloquear)
        assertTrue(decision.desactualizada)
    }

    @Test
    fun graciaCeroBloqueaElMismoDiaDeLaPublicacion() {
        val decision = VersionMinima.decidir("2.0.0", "2.1.0", publicado, 0, ahoraMs = publicado + 1000L)
        assertTrue(decision.bloquear)
    }

    @Test
    fun versionInstaladaIlegibleNoBloquea() {
        val decision = VersionMinima.decidir("", "2.1.0", publicado, 7, ahoraMs = publicado + 30 * dia)
        assertFalse(decision.bloquear)
    }

    @Test
    fun minimoConFormatoRaroNoBloquea() {
        val decision = VersionMinima.decidir("2.0.0", "beta", publicado, 7, ahoraMs = publicado + 30 * dia)
        assertFalse(decision.bloquear)
    }
}
