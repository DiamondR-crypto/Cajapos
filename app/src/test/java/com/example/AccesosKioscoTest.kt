package com.example

import android.content.Context
import android.provider.Settings
import androidx.test.core.app.ApplicationProvider
import com.example.admin.AccesosKiosco
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Accesos del kiosco: que WhatsApp resuelva y que la ventana flotante se decida por el ajuste
 * del equipo, no al azar.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AccesosKioscoTest {

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        Settings.Global.putInt(context.contentResolver, "enable_freeform_support", 0)
    }

    @Test
    fun sinAjusteNiSistemaNoHayVentanaFlotante() {
        assertFalse(AccesosKiosco.soportaVentanaFlotante(context))
    }

    @Test
    fun conAjusteGlobalPrendidoHayVentanaFlotante() {
        Settings.Global.putInt(context.contentResolver, "enable_freeform_support", 1)
        assertTrue(AccesosKiosco.soportaVentanaFlotante(context))
    }

    @Test
    fun sinWhatsAppInstaladoElAccesoQuedaApagado() {
        val whatsapp = AccesosKiosco.resolver(context).first { it.id == AccesosKiosco.ID_WHATSAPP }
        assertFalse(whatsapp.disponible)
        assertNull(whatsapp.intent)
        assertEquals("No está instalado", whatsapp.detalle)
    }

    @Test
    fun abrirSinIntentDevuelveFalse() {
        val acceso = AccesosKiosco.Acceso(
            id = "llamadas",
            etiqueta = "Llamadas",
            detalle = "No hay marcador",
            paquete = null,
            intent = null,
            disponible = false
        )
        assertFalse(AccesosKiosco.abrir(context, acceso))
    }

    @Test
    fun sinSoporteElPanelNoPrometeVentanaFlotante() {
        val accesos = AccesosKiosco.resolver(context, ventanaFlotante = true)
        assertTrue(accesos.none { it.detalle.contains("ventana flotante") })
    }

    @Test
    fun elDetalleDeWhatsAppDiceComoVaAAbrir() {
        Settings.Global.putInt(context.contentResolver, "enable_freeform_support", 1)
        val whatsapp = AccesosKiosco.resolver(context).first { it.id == AccesosKiosco.ID_WHATSAPP }
        // Sin la app instalada el detalle es el motivo, no el modo de ventana.
        assertEquals("No está instalado", whatsapp.detalle)
    }
}
