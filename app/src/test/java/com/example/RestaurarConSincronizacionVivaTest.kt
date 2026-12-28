package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.AppDatabase
import com.example.data.local.Customer
import com.example.data.local.PreferencesManager
import com.example.data.local.Product
import com.example.data.local.Sale
import com.example.data.local.SaleItem
import com.example.data.local.User
import com.example.data.remote.SupaCasheaSettlement
import com.example.data.remote.SupaCompanyProfile
import com.example.data.remote.SupaCustomer
import com.example.data.remote.SupaDeliveryNote
import com.example.data.remote.SupaDeliveryNoteItem
import com.example.data.remote.SupaExpense
import com.example.data.remote.SupaMigration
import com.example.data.remote.SupaPosUser
import com.example.data.remote.SupaProduct
import com.example.data.remote.SupaPurchaseInvoice
import com.example.data.remote.SupaQuote
import com.example.data.remote.SupaQuoteItem
import com.example.data.remote.SupaSale
import com.example.data.remote.SupaSaleItem
import com.example.data.remote.SupaSupplier
import com.example.data.remote.SupaTerminalRecord
import com.example.data.remote.SupabasePosMappers
import com.example.data.remote.SupabasePosMappers.toSupaProduct
import com.example.data.repository.AppRepository
import com.example.data.repository.MigrationSnapshot
import com.example.data.repository.RestorePreview
import com.example.data.repository.RestoreWarningPolicy
import com.example.data.repository.SupabaseMigrationGateway
import com.example.data.repository.SupabaseMigrationHelper
import com.example.utils.EncryptedPosBackupPackage
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Restaurar un respaldo tiene que comportarse como abrir la cuenta en un equipo nuevo:
 * lo restaurado sube a la nube (sin borrar ni pisar) y los demas equipos lo reciben.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class RestaurarConSincronizacionVivaTest {

    private lateinit var context: Context
    private lateinit var prefs: PreferencesManager
    private lateinit var database: AppDatabase
    private lateinit var repository: AppRepository

    private val ownerEmail = "dueno@tienda.com"
    private val ownerUid = "uid_dueno"

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        context.getSharedPreferences("pos_prefs", Context.MODE_PRIVATE).edit().clear().commit()
        prefs = PreferencesManager(context)
        database = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        repository = AppRepository(database, prefs)
    }

    @After
    fun tearDown() {
        database.close()
    }

    /** Nube falsa con la misma regla que Supabase: si la fila ya existe, no se toca. */
    private class FakeCloud : SupabaseMigrationGateway {
        val migrations = linkedMapOf<String, SupaMigration>()
        val products = linkedMapOf<String, SupaProduct>()
        val customers = linkedMapOf<String, SupaCustomer>()
        val suppliers = linkedMapOf<String, SupaSupplier>()
        val users = linkedMapOf<String, SupaPosUser>()
        val purchases = linkedMapOf<String, SupaPurchaseInvoice>()
        val expenses = linkedMapOf<String, SupaExpense>()
        val cashea = linkedMapOf<String, SupaCasheaSettlement>()
        val terminals = linkedMapOf<String, SupaTerminalRecord>()
        val sales = linkedMapOf<String, SupaSale>()
        val saleItems = linkedMapOf<String, SupaSaleItem>()
        val notes = linkedMapOf<String, SupaDeliveryNote>()
        val noteItems = linkedMapOf<String, SupaDeliveryNoteItem>()
        val quotes = linkedMapOf<String, SupaQuote>()
        val quoteItems = linkedMapOf<String, SupaQuoteItem>()
        var upsertCalls = 0

        override suspend fun hasMigration(migrationId: String, ownerEmail: String): Boolean =
            migrations.containsKey(migrationId)

        override suspend fun hasAnyRemoteProducts(ownerEmail: String): Boolean = products.isNotEmpty()
        override suspend fun upsertCompanyProfileIgnore(profile: SupaCompanyProfile) { upsertCalls++ }
        override suspend fun upsertProductsIgnore(products: List<SupaProduct>) {
            upsertCalls++
            products.forEach { this.products.putIfAbsent(it.id, it) }
        }
        override suspend fun upsertCustomersIgnore(customers: List<SupaCustomer>) {
            upsertCalls++
            customers.forEach { this.customers.putIfAbsent(it.id, it) }
        }
        override suspend fun upsertSuppliersIgnore(suppliers: List<SupaSupplier>) {
            upsertCalls++
            suppliers.forEach { this.suppliers.putIfAbsent(it.id, it) }
        }
        override suspend fun upsertUsersIgnore(users: List<SupaPosUser>) {
            upsertCalls++
            users.forEach { this.users.putIfAbsent(it.id, it) }
        }
        override suspend fun upsertPurchaseInvoicesIgnore(invoices: List<SupaPurchaseInvoice>) {
            upsertCalls++
            invoices.forEach { this.purchases.putIfAbsent(it.id, it) }
        }
        override suspend fun upsertExpensesIgnore(expenses: List<SupaExpense>) {
            upsertCalls++
            expenses.forEach { this.expenses.putIfAbsent(it.id, it) }
        }
        override suspend fun upsertCasheaIgnore(settlements: List<SupaCasheaSettlement>) {
            upsertCalls++
            settlements.forEach { this.cashea.putIfAbsent(it.id, it) }
        }
        override suspend fun upsertTerminalRecordsIgnore(records: List<SupaTerminalRecord>) {
            upsertCalls++
            records.forEach { this.terminals.putIfAbsent(it.id, it) }
        }
        override suspend fun upsertSalesIgnore(sales: List<SupaSale>) {
            upsertCalls++
            sales.forEach { this.sales.putIfAbsent(it.id, it) }
        }
        override suspend fun upsertSaleItemsIgnore(items: List<SupaSaleItem>) {
            upsertCalls++
            items.forEach { this.saleItems.putIfAbsent(it.id, it) }
        }
        override suspend fun upsertDeliveryNotesIgnore(notes: List<SupaDeliveryNote>) {
            upsertCalls++
            notes.forEach { this.notes.putIfAbsent(it.id, it) }
        }
        override suspend fun upsertDeliveryNoteItemsIgnore(items: List<SupaDeliveryNoteItem>) {
            upsertCalls++
            items.forEach { this.noteItems.putIfAbsent(it.id, it) }
        }
        override suspend fun upsertQuotesIgnore(quotes: List<SupaQuote>) {
            upsertCalls++
            quotes.forEach { this.quotes.putIfAbsent(it.id, it) }
        }
        override suspend fun upsertQuoteItemsIgnore(items: List<SupaQuoteItem>) {
            upsertCalls++
            items.forEach { this.quoteItems.putIfAbsent(it.id, it) }
        }
        override suspend fun upsertMigrationRecord(migration: SupaMigration) {
            migrations.putIfAbsent(migration.id, migration)
        }
    }

    private fun snapshot(
        deviceId: String,
        exportedAtMs: Long,
        sales: List<Sale> = emptyList(),
        saleItems: List<SaleItem> = emptyList(),
        products: List<Product> = emptyList(),
        customers: List<Customer> = emptyList(),
        users: List<User> = emptyList(),
        source: String = "room_local"
    ) = MigrationSnapshot(
        source = source,
        sourceDeviceId = deviceId,
        exportedAtMs = exportedAtMs,
        companyProfile = null,
        products = products,
        customers = customers,
        suppliers = emptyList(),
        users = users,
        purchaseInvoices = emptyList(),
        expenses = emptyList(),
        casheaSettlements = emptyList(),
        terminalRecords = emptyList(),
        sales = sales,
        saleItems = saleItems,
        deliveryNotes = emptyList(),
        deliveryNoteItems = emptyList(),
        quotes = emptyList(),
        quoteItems = emptyList()
    )

    private fun venta(id: Int = 0, ts: Long, total: Double) = Sale(
        id = id,
        customerName = "Ana",
        customerDocument = "V-111",
        timestamp = ts,
        rateBcv = 50.0,
        totalUsd = total,
        totalBs = total * 50.0,
        paymentCashUsd = total,
        paymentMobileBs = 0.0,
        paymentCardBs = 0.0
    )

    // 1) El equipo ya hizo su sincronizacion inicial y aun asi lo restaurado sube.
    @Test
    fun lo_restaurado_sube_aunque_el_equipo_ya_sincronizo() = runBlocking {
        val cloud = FakeCloud()
        val primera = venta(id = 1, ts = 1766000000000L, total = 3.0)
        val base = snapshot("dev-B", 1766000000000L, sales = listOf(primera))

        // Sincronizacion inicial del equipo: queda registrada y la siguiente se saltea.
        val inicial = SupabaseMigrationHelper.migrateSnapshotToSupabase(
            base, ownerEmail, ownerUid, repository.cloudIdMappingDao(), cloud
        ).getOrThrow()
        assertFalse(inicial.alreadyApplied)
        assertEquals(1, cloud.sales.size)

        val repetida = SupabaseMigrationHelper.migrateSnapshotToSupabase(
            base, ownerEmail, ownerUid, repository.cloudIdMappingDao(), cloud
        ).getOrThrow()
        assertTrue(repetida.alreadyApplied)

        // Restauracion: la subida va con fecha nueva, asi que no se saltea y empuja lo restaurado.
        val restaurada = venta(id = 2, ts = 1766100000000L, total = 8.0)
        val trasRestaurar = snapshot("dev-B", System.currentTimeMillis(), sales = listOf(primera, restaurada))
        val push = SupabaseMigrationHelper.migrateSnapshotToSupabase(
            trasRestaurar, ownerEmail, ownerUid, repository.cloudIdMappingDao(), cloud
        ).getOrThrow()

        assertFalse("La subida posterior a restaurar no puede saltearse", push.alreadyApplied)
        assertEquals(2, cloud.sales.size)
    }

    // 2) Sin borrar ni pisar: lo que ya esta en la nube queda igual y no se duplica.
    @Test
    fun restaurar_no_pisa_ni_duplica_lo_que_ya_esta_en_la_nube() = runBlocking {
        val cloud = FakeCloud()
        val productoNube = Product(id = 1, code = "A001", name = "Harina", category = "Viveres", priceUsd = 2.0, stock = 5.0)
        val cloudId = SupabasePosMappers.productCloudId(productoNube)
        cloud.products[cloudId] = productoNube.toSupaProduct(ownerEmail, ownerUid, cloudId, "")

        // El respaldo trae el mismo producto con otro precio: la nube no se toca.
        val productoRespaldo = productoNube.copy(id = 7, priceUsd = 1.0)
        val snap = snapshot("dev-B", System.currentTimeMillis(), products = listOf(productoRespaldo))

        SupabaseMigrationHelper.migrateSnapshotToSupabase(
            snap, ownerEmail, ownerUid, repository.cloudIdMappingDao(), cloud
        ).getOrThrow()
        SupabaseMigrationHelper.migrateSnapshotToSupabase(
            snap.copy(exportedAtMs = System.currentTimeMillis() + 1000L), ownerEmail, ownerUid,
            repository.cloudIdMappingDao(), cloud
        ).getOrThrow()

        assertEquals(1, cloud.products.size)
        assertEquals(2.0, cloud.products.values.first().priceUsd, 1e-6)
    }

    // 3) Restaurar el paquete en el equipo y subirlo: llega a la nube lo restaurado.
    @Test
    fun el_paquete_restaurado_llega_a_la_nube() = runBlocking {
        val cloud = FakeCloud()
        val paquete = EncryptedPosBackupPackage(
            formatVersion = 2,
            exportedAt = 1766000000000L,
            storeName = "Bodega La Esquina",
            storeRif = "J-12345678-9",
            products = listOf(Product(id = 1, code = "A001", name = "Harina", category = "Viveres", priceUsd = 1.5, stock = 12.0)),
            customers = listOf(Customer(id = 1, name = "Ana", documentId = "V-111", address = "Calle 1", phone = "0414-0000000")),
            users = listOf(User(id = 1, username = "caja1", pin = "1234", role = "CAJERO")),
            sales = listOf(venta(id = 1, ts = 1766000000000L, total = 3.0)),
            saleItems = listOf(SaleItem(id = 1, saleId = 1, productId = 1, productName = "Harina", quantity = 2.0, priceUsd = 1.5))
        )

        SupabaseMigrationHelper.restorePackageIntoRoomWithoutTouchingStock(
            pkg = paquete,
            localRepository = repository,
            ownerEmail = ownerEmail,
            ownerUid = ownerUid
        )

        val snap = SupabaseMigrationHelper.collectRoomSnapshot(repository, ownerEmail, ownerUid)
            .copy(source = "restore_push", exportedAtMs = System.currentTimeMillis())
        val push = SupabaseMigrationHelper.migrateSnapshotToSupabase(
            snap, ownerEmail, ownerUid, repository.cloudIdMappingDao(), cloud
        ).getOrThrow()

        assertFalse(push.alreadyApplied)
        assertEquals(1, cloud.sales.size)
        assertEquals(1, cloud.customers.size)
        assertEquals(1, cloud.users.size)
        assertEquals(1, cloud.products.size)
        assertTrue(cloud.products.values.first().stock > 0.0)
    }

    // 4) El aviso previo: solo cuando hay datos y el respaldo es mas viejo.
    @Test
    fun aviso_solo_cuando_el_respaldo_es_mas_viejo_que_los_datos() {
        val ahora = 1766100000000L
        assertTrue(RestoreWarningPolicy.needsWarning(true, ahora - 86_400_000L, ahora))
        assertFalse(RestoreWarningPolicy.needsWarning(false, ahora - 86_400_000L, ahora))
        assertFalse(RestoreWarningPolicy.needsWarning(true, ahora, ahora))
        assertFalse(RestoreWarningPolicy.needsWarning(true, ahora + 1000L, ahora))
        assertFalse(RestoreWarningPolicy.needsWarning(true, 0L, ahora))
        assertTrue(RestorePreview(ahora - 1000L, ahora, true).needsWarning)
        assertFalse(RestorePreview(ahora - 1000L, ahora, false).needsWarning)
    }
}
