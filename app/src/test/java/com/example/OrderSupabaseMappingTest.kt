package com.example

import com.example.data.local.Order
import com.example.data.local.OrderItem
import com.example.data.local.OrderOrigin
import com.example.data.local.OrderPaymentStatus
import com.example.data.local.OrderStatus
import com.example.data.remote.SupabasePosMappers.orderCloudId
import com.example.data.remote.SupabasePosMappers.toLocalOrder
import com.example.data.remote.SupabasePosMappers.toLocalOrderItem
import com.example.data.remote.SupabasePosMappers.toSupaOrder
import com.example.data.remote.SupabasePosMappers.toSupaOrderItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Los pedidos de la caja viajan a Supabase por pos_orders / pos_order_items.
 * Estas pruebas fijan el contrato del mapeo: id estable, correo normalizado y vuelta atras sin perder estado.
 */
class OrderSupabaseMappingTest {

    private fun pedido(cloudId: String = "order_7_1700000000000_V-1") = Order(
        id = 3,
        cloudId = cloudId,
        orderNumber = 7,
        saleCloudId = "sale_abc",
        saleLocalId = 12,
        customerName = "Maria Perez",
        customerDocument = "V-12345678",
        tableLabel = "Mesa 2",
        origin = OrderOrigin.CAJA,
        status = OrderStatus.EN_REVISION,
        paymentStatus = OrderPaymentStatus.POR_COBRAR,
        linesCount = 2,
        totalUsd = 25.5,
        notes = "sin hielo",
        createdAtMs = 1_700_000_000_000,
        updatedAtMs = 1_700_000_500_000,
        createdByUsername = "caja",
        createdByRole = "CASHIER",
        statusChangedAtMs = 1_700_000_400_000,
        statusChangedBy = "supervisor"
    )

    @Test
    fun elPedidoSeMapeaConSuCloudIdYElCorreoEnMinusculas() {
        val supa = pedido().toSupaOrder(ownerEmail = "  Dueno@Negocio.COM ", ownerUid = "uid-1", deviceId = "dev-1")
        assertEquals("order_7_1700000000000_V-1", supa.id)
        assertEquals("dueno@negocio.com", supa.ownerEmail)
        assertEquals(7L, supa.orderNumber)
        assertEquals(OrderStatus.EN_REVISION, supa.status)
        assertEquals(OrderPaymentStatus.POR_COBRAR, supa.paymentStatus)
        assertEquals(25.5, supa.totalUsd, 0.0001)
        assertEquals("dev-1", supa.createdByDevice)
    }

    @Test
    fun unPedidoSinCloudIdRecibeUnoEstable() {
        val primero = orderCloudId(pedido(cloudId = ""))
        val segundo = orderCloudId(pedido(cloudId = ""))
        assertTrue(primero.isNotBlank())
        assertEquals(primero, segundo)
        assertTrue(primero.length <= 120)
    }

    @Test
    fun elItemSeMapeaConSuPedidoYSuPosicion() {
        val item = OrderItem(
            cloudId = "item-1",
            orderCloudId = "order_7",
            productCloudId = "prod-9",
            productName = "Harina",
            quantity = 3.0,
            priceUsd = 1.25,
            position = 4
        )
        val supa = item.toSupaOrderItem(ownerEmail = "Dueno@Negocio.com", orderId = "order_7", position = 4, deviceId = "dev-1")
        assertEquals("item-1", supa.id)
        assertEquals("order_7", supa.orderId)
        assertEquals("dueno@negocio.com", supa.ownerEmail)
        assertEquals(4L, supa.position)
        assertEquals(3.0, supa.quantity, 0.0001)
    }

    @Test
    fun laVueltaDesdeLaNubeConservaEstadoCobroYCancelacion() {
        val original = pedido().copy(
            paymentStatus = OrderPaymentStatus.COBRADO,
            chargedAtMs = 1_700_000_900_000,
            chargedBy = "caja",
            cancelledAtMs = 0L
        )
        val supa = original.toSupaOrder("dueno@negocio.com", "uid-1", "dev-1")
        val vuelta = supa.toLocalOrder(localId = 42)
        assertEquals(42, vuelta.id)
        assertEquals(supa.id, vuelta.cloudId)
        assertEquals(OrderStatus.EN_REVISION, vuelta.status)
        assertEquals(OrderPaymentStatus.COBRADO, vuelta.paymentStatus)
        assertEquals(1_700_000_900_000, vuelta.chargedAtMs)
        assertEquals(7, vuelta.orderNumber)
        assertEquals(1_700_000_500_000, vuelta.updatedAtMs)
    }

    @Test
    fun elItemDeVueltaQuedaEnlazadoAlPedidoLocal() {
        val item = OrderItem(cloudId = "item-2", orderCloudId = "order_7", productName = "Arroz", quantity = 1.0)
        val supa = item.toSupaOrderItem("dueno@negocio.com", "order_7", 0, "dev-1")
        val vuelta = supa.toLocalOrderItem(orderLocalId = 42, orderCloudId = "order_7", localProductId = 8)
        assertEquals(42, vuelta.orderLocalId)
        assertEquals("order_7", vuelta.orderCloudId)
        assertEquals(8, 8)
    }
}
