package com.example

import com.example.data.local.Order
import com.example.data.local.OrderPaymentStatus
import com.example.data.local.OrderStatus
import com.example.ui.NotificationType
import com.example.ui.PosViewModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * Aviso de pedidos en la lista de notificaciones: tiene que aparecer cuando hay pedidos
 * por cobrar, ir primero (tipo ORDER) y no aparecer cuando no hay ninguno.
 */
class AvisoPedidosTest {

    private fun pedido(
        numero: Int,
        estado: String = OrderStatus.PENDIENTE,
        pago: String = OrderPaymentStatus.POR_COBRAR,
        cliente: String = "Cliente"
    ) = Order(
        orderNumber = numero,
        customerName = cliente,
        status = estado,
        paymentStatus = pago
    )

    @Test
    fun sinPedidosPendientesNoHayAviso() {
        assertNull(PosViewModel.avisoDePedidosPendientes(emptyList()))
        assertNull(PosViewModel.avisoDePedidosPendientes(listOf(pedido(1, pago = OrderPaymentStatus.COBRADO))))
        assertNull(PosViewModel.avisoDePedidosPendientes(listOf(pedido(2, estado = OrderStatus.CANCELADO))))
    }

    @Test
    fun conPedidosPendientesElAvisoEsDeTipoOrderYVaPrimero() {
        val aviso = PosViewModel.avisoDePedidosPendientes(
            listOf(
                pedido(7, cliente = "Ana"),
                pedido(8, cliente = "Luis"),
                pedido(9, cliente = "Pedro"),
                pedido(10, cliente = "Marta"),
                pedido(11, pago = OrderPaymentStatus.COBRADO)
            )
        )!!
        assertEquals(NotificationType.ORDER, aviso.type)
        assertEquals("Pedidos por cobrar (4)", aviso.title)
        // Muestra hasta 3 y resume el resto.
        assertEquals(true, aviso.message.contains("#7 Ana"))
        assertEquals(true, aviso.message.contains("#9 Pedro"))
        assertEquals(true, aviso.message.contains("y 1 más"))
        assertEquals(false, aviso.message.contains("Marta"))
    }

    @Test
    fun elPedidoSinClienteSeDescribeIgual() {
        val aviso = PosViewModel.avisoDePedidosPendientes(listOf(pedido(5, cliente = "  ")))!!
        assertEquals(true, aviso.message.contains("#5 sin cliente"))
    }
}
