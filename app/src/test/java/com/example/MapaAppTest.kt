package com.example

import com.example.ui.navigation.AccionesApp
import com.example.ui.navigation.EjecutorAcciones
import com.example.ui.navigation.MapaApp
import com.example.ui.navigation.OrdenApp
import com.example.ui.navigation.ReporteApp
import com.example.ui.navigation.Screen
import com.example.ui.navigation.TipoAccion
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * El mapa que recibe Oli tiene que estar pegado al codigo.
 *
 * Estas pruebas son el candado: si alguien agrega una pantalla o una accion ejecutable y no la
 * registra, o si un manejador apunta a una accion que ya no existe, falla la compilacion en vez de
 * quedar Oli inventando o negando funciones.
 */
class MapaAppTest {

    private val pantallas = listOf(Screen.Home) + Screen.allSubModules

    @Test
    fun `todas las pantallas aparecen en el mapa con su ruta`() {
        val texto = MapaApp.texto()
        pantallas.forEach { pantalla ->
            assertTrue("Falta la pantalla ${pantalla.title} (${pantalla.route}) en el mapa", texto.contains("(${pantalla.route})"))
        }
    }

    @Test
    fun `cada pantalla tiene al menos una accion registrada`() {
        pantallas.forEach { pantalla ->
            assertTrue(
                "La pantalla ${pantalla.title} (${pantalla.route}) no tiene acciones en AccionesApp",
                AccionesApp.dePantalla(pantalla).isNotEmpty()
            )
        }
    }

    @Test
    fun `no hay ids de accion repetidos`() {
        val ids = AccionesApp.todas.map { it.id }
        assertEquals("Hay ids repetidos en AccionesApp", ids.size, ids.distinct().size)
    }

    @Test
    fun `toda accion ejecutable tiene manejador o funcion de Oli`() {
        AccionesApp.ejecutables().forEach { accion ->
            assertTrue(
                "La accion ${accion.id} se declara ejecutable pero no tiene manejador ni funcion",
                EjecutorAcciones.puedeEjecutar(accion)
            )
        }
    }

    @Test
    fun `ningun manejador apunta a una accion que no existe`() {
        EjecutorAcciones.manejadores.keys.forEach { id ->
            assertNotNull("El manejador $id no corresponde a ninguna accion del catalogo", AccionesApp.porId(id))
        }
    }

    @Test
    fun `navegar devuelve la ruta real de la pantalla`() {
        val orden = EjecutorAcciones.ejecutar("abrir_dashboard")
        assertTrue("Abrir el Dashboard deberia devolver una orden de navegacion", orden is OrdenApp.Navegar)
        val navegar = orden as OrdenApp.Navegar
        assertEquals(Screen.Dashboard.route, navegar.ruta)
        assertTrue("La ruta tiene que estar entre las pantallas de la app", navegar.ruta in MapaApp.rutas())
    }

    @Test
    fun `exportar el dashboard devuelve el reporte que existe`() {
        val orden = EjecutorAcciones.ejecutar("exportar_dashboard_pdf")
        assertTrue(orden is OrdenApp.ExportarPdf)
        assertEquals(ReporteApp.DASHBOARD, (orden as OrdenApp.ExportarPdf).reporte)
        assertEquals("exportar_dashboard_pdf", ReporteApp.DASHBOARD.accion)
    }

    @Test
    fun `buscar factura lleva el texto al buscador`() {
        val orden = EjecutorAcciones.ejecutar("buscar_factura", mapOf("texto" to "Maria Perez"))
        assertTrue(orden is OrdenApp.Filtrar)
        val filtrar = orden as OrdenApp.Filtrar
        assertEquals(Screen.Invoices.route, filtrar.ruta)
        assertEquals("Maria Perez", filtrar.texto)
    }

    @Test
    fun `buscar factura sin texto abre la pantalla y no inventa un filtro`() {
        val orden = EjecutorAcciones.ejecutar("buscar_factura", emptyMap())
        assertTrue(orden is OrdenApp.Navegar)
        assertEquals(Screen.Invoices.route, (orden as OrdenApp.Navegar).ruta)
    }

    @Test
    fun `la pestana de imprenta abre facturas en esa pestana`() {
        val orden = EjecutorAcciones.ejecutar("filtro_imprenta")
        assertTrue(orden is OrdenApp.AbrirPestana)
        val pestana = orden as OrdenApp.AbrirPestana
        assertEquals(Screen.Invoices.route, pestana.ruta)
        assertEquals("imprenta", pestana.pestana)
    }

    @Test
    fun `las acciones informativas no se ejecutan`() {
        listOf("anular_venta", "cobrar_venta", "pdf_factura", "importar_csv_inventario").forEach { id ->
            val accion = AccionesApp.porId(id)
            assertNotNull("Falta la accion $id", accion)
            assertEquals(TipoAccion.INFORMATIVA, accion!!.tipo)
            assertNull("$id es informativa y no deberia poder ejecutarse", EjecutorAcciones.ejecutar(id))
        }
    }

    @Test
    fun `el mapa dice lo que la app no hace`() {
        val texto = MapaApp.texto()
        assertTrue(texto.contains("LO QUE LA APP NO HACE"))
        assertTrue("Tiene que quedar claro que no hay navegador", texto.contains("navegador"))
        assertTrue(texto.contains("No manda correos"))
        assertTrue(MapaApp.REGLA.contains("Nunca inventes un camino"))
    }

    @Test
    fun `una frase conocida encuentra su accion`() {
        val accion = EjecutorAcciones.porFrase("exportar el dashboard a pdf")
        assertNotNull("La frase del usuario tiene que encontrar la accion del dashboard", accion)
        assertEquals("exportar_dashboard_pdf", accion!!.id)
    }

    @Test
    fun `navegar es ejecutable y una informativa no`() {
        assertTrue(EjecutorAcciones.puedeEjecutar(AccionesApp.porId("abrir_inicio")!!))
        assertFalse(EjecutorAcciones.puedeEjecutar(AccionesApp.porId("cobrar_venta")!!))
    }

    @Test
    fun `una frase que no existe no devuelve accion`() {
        assertNull(EjecutorAcciones.porFrase("mandame la factura por fax a la luna"))
        assertFalse(EjecutorAcciones.puedeEjecutar(AccionesApp.porId("anular_venta")!!))
    }
}
