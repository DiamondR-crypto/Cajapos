package com.example

import com.example.data.local.OrderOrigin
import com.example.data.local.OrderStatus
import com.example.ui.PosViewModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * El estado del modulo Pedidos se devuelve a la tabla `pedidos` de la tienda publica:
 * solo se escribe el estado (y la fecha de cobro), con los valores que la web ya usa.
 */
class PedidoTiendaEstadoTest {

    @Test
    fun cancelarEscribeAnulado() {
        assertEquals("anulado", PosViewModel.estadoTiendaPara(OrderStatus.CANCELADO))
        assertEquals("anulado", PosViewModel.estadoTiendaPara("cancelado"))
    }

    @Test
    fun entregarEscribeCobrado() {
        assertEquals("cobrado", PosViewModel.estadoTiendaPara(OrderStatus.ENTREGADO))
    }

    @Test
    fun pasarARevisionEscribeEnRevision() {
        assertEquals("en_revision", PosViewModel.estadoTiendaPara(OrderStatus.EN_REVISION))
    }

    @Test
    fun pendienteNoEscribeNada() {
        assertNull(PosViewModel.estadoTiendaPara(OrderStatus.PENDIENTE))
        assertNull(PosViewModel.estadoTiendaPara(""))
        assertNull(PosViewModel.estadoTiendaPara("OTRA_COSA"))
    }

    @Test
    fun soloLosPedidosDeLaTiendaSeDevuelven() {
        // El id de la tienda viaja en el cloudId con el prefijo "cat:"; los de la caja no.
        assertEquals("8d1f0e2a-1111", PosViewModel.pedidoIdDeLaTienda("cat:8d1f0e2a-1111", OrderOrigin.CATALOGO))
        assertNull(PosViewModel.pedidoIdDeLaTienda("cat:", OrderOrigin.CATALOGO))
        assertNull(PosViewModel.pedidoIdDeLaTienda("8d1f0e2a-1111", OrderOrigin.CATALOGO))
        assertNull(PosViewModel.pedidoIdDeLaTienda("cat:8d1f0e2a-1111", OrderOrigin.CAJA))
        assertNull(PosViewModel.pedidoIdDeLaTienda("cat:8d1f0e2a-1111", OrderOrigin.MANUAL))
    }
}
