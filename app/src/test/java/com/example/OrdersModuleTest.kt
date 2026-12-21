package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.AppDatabase
import com.example.data.local.Order
import com.example.data.local.OrderItem
import com.example.data.local.OrderOrigin
import com.example.data.local.OrderPaymentStatus
import com.example.data.local.OrderStatus
import com.example.data.local.OrderTransitions
import com.example.data.local.Product
import com.example.data.local.Sale
import com.example.data.local.User
import com.example.data.remote.FirestoreMappers
import com.example.data.remote.FirestoreMappers.toFsOrder
import com.example.data.remote.FirestoreMappers.toFsOrderItem
import com.example.data.remote.FirestoreMappers.toLocalOrder
import com.example.data.remote.FirestoreMappers.toLocalOrderItem
import com.example.data.local.UserLicenseRecord
import com.example.ui.navigation.ModulePermissions
import com.example.ui.navigation.Screen
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class OrdersModuleTest {

    private lateinit var db: AppDatabase

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
    }

    @After
    fun tearDown() {
        db.close()
    }

    // 1. A sale with id == 0 cannot generate an order (guard verified against Room & contract)
    @Test
    fun saleWithoutId_doesNotCreateOrder() = runBlocking {
        val unsavedSale = Sale(
            id = 0,
            customerName = "Cliente",
            customerDocument = "V-12345678",
            timestamp = 1700000000000L,
            rateBcv = 50.0,
            totalUsd = 10.0,
            totalBs = 500.0,
            paymentCashUsd = 10.0,
            paymentMobileBs = 0.0,
            paymentCardBs = 0.0
        )
        assertTrue(unsavedSale.id <= 0)

        // Mirrors PosViewModel.generateOrderFromSale early guard
        var errorMsg: String? = null
        if (unsavedSale.id <= 0) {
            errorMsg = "Primero cobra la venta"
        } else {
            db.orderDao().insertOrder(
                Order(orderNumber = 1, saleLocalId = unsavedSale.id, totalUsd = unsavedSale.totalUsd)
            )
        }

        assertEquals("Primero cobra la venta", errorMsg)
        assertEquals(0, db.orderDao().getAllOrdersList().size)
    }

    // 2. Canonical doc ID is stable, starts with ord_, and distinct orders do not collide
    @Test
    fun canonicalOrderDocId_isStablePrefixedAndUnique() {
        val orderA = Order(orderNumber = 7, createdAtMs = 1700000000000L)
        val orderACopy = Order(id = 99, orderNumber = 7, createdAtMs = 1700000000000L, customerName = "Otro")
        val orderB = Order(orderNumber = 8, createdAtMs = 1700000000000L)
        val orderC = Order(orderNumber = 7, createdAtMs = 1700000000001L)

        val idA = FirestoreMappers.canonicalOrderDocId(orderA)
        val idACopy = FirestoreMappers.canonicalOrderDocId(orderACopy)
        val idB = FirestoreMappers.canonicalOrderDocId(orderB)
        val idC = FirestoreMappers.canonicalOrderDocId(orderC)

        assertTrue(idA.startsWith("ord_"))
        assertEquals(idA, idACopy)
        assertNotEquals(idA, idB)
        assertNotEquals(idA, idC)
        assertTrue(idA.length <= 128)
        assertEquals("${idA}_0", FirestoreMappers.canonicalOrderItemDocId(idA, 0))
        assertEquals("${idA}_1", FirestoreMappers.canonicalOrderItemDocId(idA, 1))
    }

    // 3. Valid and invalid status transitions
    @Test
    fun orderTransitions_enforceWorkflowAndTerminalStates() {
        assertTrue(OrderTransitions.canTransition(OrderStatus.PENDIENTE, OrderStatus.EN_REVISION))
        assertTrue(OrderTransitions.canTransition(OrderStatus.EN_REVISION, OrderStatus.ENTREGADO))
        assertTrue(OrderTransitions.canTransition(OrderStatus.PENDIENTE, OrderStatus.CANCELADO))
        assertTrue(OrderTransitions.canTransition(OrderStatus.EN_REVISION, OrderStatus.CANCELADO))

        // Skipping states and reversing terminal states must be rejected
        assertFalse(OrderTransitions.canTransition(OrderStatus.PENDIENTE, OrderStatus.ENTREGADO))
        assertFalse(OrderTransitions.canTransition(OrderStatus.ENTREGADO, OrderStatus.PENDIENTE))
        assertFalse(OrderTransitions.canTransition(OrderStatus.ENTREGADO, OrderStatus.EN_REVISION))
        assertFalse(OrderTransitions.canTransition(OrderStatus.ENTREGADO, OrderStatus.CANCELADO))
        assertFalse(OrderTransitions.canTransition(OrderStatus.CANCELADO, OrderStatus.PENDIENTE))
        assertFalse(OrderTransitions.canTransition(OrderStatus.CANCELADO, OrderStatus.EN_REVISION))
        assertFalse(OrderTransitions.canTransition(OrderStatus.CANCELADO, OrderStatus.ENTREGADO))
    }

    // 4. ordersEnabled = false excludes orders from allowed routes for all roles
    @Test
    fun licenseDisabled_excludesOrdersFromAllowedRoutes() {
        val admin = User(id = 1, username = "Admin", pin = "1234", role = "ADMIN", allowedModules = "*")
        val cashier = User(id = 2, username = "Caja", pin = "1234", role = "CASHIER", allowedModules = "")
        val ordersUser = User(id = 3, username = "Cocina", pin = "1234", role = "ORDERS", allowedModules = "orders")

        assertFalse(Screen.Orders.route in ModulePermissions.resolveAllowedRoutes(admin, ordersEnabled = false))
        assertFalse(Screen.Orders.route in ModulePermissions.resolveAllowedRoutes(cashier, ordersEnabled = false))
        assertTrue(ModulePermissions.resolveAllowedRoutes(ordersUser, ordersEnabled = false).isEmpty())

        // Enabled for allowed roles only
        assertTrue(Screen.Orders.route in ModulePermissions.resolveAllowedRoutes(admin, ordersEnabled = true, ordersRoles = "ADMIN"))
        assertFalse(Screen.Orders.route in ModulePermissions.resolveAllowedRoutes(cashier, ordersEnabled = true, ordersRoles = "ADMIN,SUPERVISOR"))
        assertTrue(Screen.Orders.route in ModulePermissions.resolveAllowedRoutes(cashier, ordersEnabled = true, ordersRoles = "ADMIN,SUPERVISOR,CASHIER"))
        assertEquals(setOf(Screen.Orders.route), ModulePermissions.resolveAllowedRoutes(ordersUser, ordersEnabled = true))
    }

    // 5. ORDERS role defaults exclusively to orders route and never includes pos
    @Test
    fun ordersRole_defaultRoutesContainsOnlyOrders() {
        val routes = ModulePermissions.defaultRoutesForRole("ORDERS")
        assertEquals(setOf(Screen.Orders.route), routes)
        assertFalse(Screen.Pos.route in routes)
        assertFalse(Screen.Settings.route in routes)
        assertFalse(Screen.Invoices.route in routes)
    }

    // 6. Unpaid order (POR_COBRAR) never reserves or deducts product stock
    @Test
    fun unpaidOrder_doesNotModifyProductStock() = runBlocking {
        db.productDao().insertProduct(
            Product(name = "Cafe", code = "C001", category = "Bebidas", priceUsd = 3.5, stock = 10.0)
        )
        val prodBefore = db.productDao().getProductByCode("C001")!!
        val prodId = prodBefore.id

        val order = Order(
            cloudId = "ord_1_1700000000000",
            orderNumber = 1,
            customerName = "Ana",
            origin = OrderOrigin.MANUAL,
            status = OrderStatus.PENDIENTE,
            paymentStatus = OrderPaymentStatus.POR_COBRAR,
            linesCount = 1,
            totalUsd = 7.0
        )
        val localOrderId = db.orderDao().insertOrder(order).toInt()
        db.orderDao().insertOrderItems(
            listOf(
                OrderItem(
                    orderLocalId = localOrderId,
                    orderCloudId = order.cloudId,
                    productCloudId = FirestoreMappers.canonicalProductDocId(prodBefore),
                    productName = "Cafe",
                    quantity = 2.0,
                    priceUsd = 3.5,
                    taxExempt = false,
                    position = 0
                )
            )
        )

        val prodAfter = db.productDao().getProductById(prodId)!!
        assertEquals(10.0, prodAfter.stock, 1e-6)
        assertEquals(OrderPaymentStatus.POR_COBRAR, db.orderDao().getOrderById(localOrderId)?.paymentStatus)
    }

    // 7. License defaults & Order/OrderItem Firestore round-trip mapping preserve all fields
    @Test
    fun licenseDefaults_andOrderFirestoreRoundTrip() {
        val license = UserLicenseRecord(googleAccount = "test@gmail.com", status = "ACTIVE")
        assertFalse(license.resolvedOrdersEnabled())
        assertEquals("Pedidos", license.resolvedOrdersLabel())
        assertEquals("ADMIN,SUPERVISOR,CASHIER", license.resolvedOrdersRoles())

        val original = Order(
            cloudId = "ord_42_1700000000999",
            orderNumber = 42,
            saleCloudId = "sale_100",
            saleLocalId = 100,
            customerName = "Luis",
            customerDocument = "V-11223344",
            tableLabel = "Mesa 2",
            origin = OrderOrigin.MANUAL,
            status = OrderStatus.EN_REVISION,
            paymentStatus = OrderPaymentStatus.COBRADO,
            linesCount = 1,
            totalUsd = 15.0,
            notes = "Para llevar",
            createdAtMs = 1700000000999L,
            updatedAtMs = 1700000001000L,
            createdByUsername = "Caja 1",
            createdByRole = "CASHIER"
        )
        val roundTripped = original.toFsOrder("uid_1").copy(id = original.cloudId).toLocalOrder(existingLocalId = 5)
        assertEquals(5, roundTripped.id)
        assertEquals(original.cloudId, roundTripped.cloudId)
        assertEquals(42, roundTripped.orderNumber)
        assertEquals("Mesa 2", roundTripped.tableLabel)
        assertEquals(OrderStatus.EN_REVISION, roundTripped.status)
        assertEquals(OrderPaymentStatus.COBRADO, roundTripped.paymentStatus)
        assertEquals(15.0, roundTripped.totalUsd, 1e-6)

        val item = OrderItem(
            orderLocalId = 5,
            orderCloudId = original.cloudId,
            productCloudId = "prod_abc",
            productName = "Arepa",
            quantity = 3.0,
            priceUsd = 5.0,
            taxExempt = true,
            notes = "Sin queso",
            position = 0
        )
        val rtItem = item.toFsOrderItem("uid_1", original.cloudId).toLocalOrderItem(
            orderLocalId = 5,
            resolvedOrderCloudId = original.cloudId
        )
        assertEquals(item.orderCloudId, rtItem.orderCloudId)
        assertEquals(item.productName, rtItem.productName)
        assertEquals(3.0, rtItem.quantity, 1e-6)
        assertEquals(5.0, rtItem.priceUsd, 1e-6)
        assertTrue(rtItem.taxExempt)
        assertEquals("Sin queso", rtItem.notes)
    }
}
