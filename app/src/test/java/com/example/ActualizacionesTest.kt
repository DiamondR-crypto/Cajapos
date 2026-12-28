package com.example

import com.example.data.update.VersionMinima
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Reglas de la version minima: bloquea solo cuando la app sabe que quedo por debajo y el minimo
 * ya lleva unos dias. Sin dato, sin bloqueo: un dia sin internet no puede parar una tienda.
 */
class ActualizacionesTest {

    private val dia = 24L * 60L * 60L * 1000L

    @Test
    fun codigoDeVersionAceptaNombreYNumero() {
        assertEquals(20100, VersionMinima.codigoDeVersion("2.1.0"))
        assertEquals(20000, VersionMinima.codigoDeVersion("v2.0.0"))
        assertEquals(20001, VersionMinima.codigoDeVersion("2.0.1"))
        assertEquals(20100, VersionMinima.codigoDeVersion("20100"))
        assertEquals(20000, VersionMinima.codigoDeVersion("2.0"))
        assertNull(VersionMinima.codigoDeVersion(""))
        assertNull(VersionMinima.codigoDeVersion(null))
        assertNull(VersionMinima.codigoDeVersion("beta"))
    }

    @Test
    fun sinMinimoNoBloquea() {
        val decision = VersionMinima.decidir("2.0.0", null, null, margenDias = 3)
        assertFalse(decision.bloquear)
        assertFalse(decision.desactualizada)
    }

    @Test
    fun siLaInstaladaAlcanzaNoBloqueaNiAvisa() {
        val decision = VersionMinima.decidir("2.1.0", "2.1.0", 0L, margenDias = 3)
        assertFalse(decision.bloquear)
        assertFalse(decision.desactualizada)
    }

    @Test
    fun porDebajoDelMinimoConMargenCumplidoBloquea() {
        val visto = 1_000_000_000_000L
        val ahora = visto + 4 * dia
        val decision = VersionMinima.decidir("2.0.0", "2.1.0", visto, ahora, margenDias = 3)
        assertTrue(decision.bloquear)
        assertTrue(decision.desactualizada)
        assertEquals(20100, decision.minimo)
    }

    @Test
    fun porDebajoDelMinimoDentroDelMargenAvisaPeroNoBloquea() {
        val visto = 1_000_000_000_000L
        val ahora = visto + 1 * dia
        val decision = VersionMinima.decidir("2.0.0", "2.1.0", visto, ahora, margenDias = 3)
        assertFalse(decision.bloquear)
        assertTrue(decision.desactualizada)
    }

    @Test
    fun minimoNuevoSinFechaConocidaNoBloquea() {
        val decision = VersionMinima.decidir("2.0.0", "2.1.0", null, margenDias = 3)
        assertFalse(decision.bloquear)
        assertTrue(decision.desactualizada)
    }

    @Test
    fun versionInstaladaIlegibleNoBloquea() {
        val decision = VersionMinima.decidir("", "2.1.0", 1L, margenDias = 3)
        assertFalse(decision.bloquear)
    }
}
