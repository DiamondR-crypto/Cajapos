package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.AppDatabase
import com.example.data.local.PreferencesManager
import com.example.data.local.Product
import com.example.data.local.Sale
import com.example.data.local.SaleItem
import com.example.data.local.UserLicenseRecord
import com.example.data.remote.PosApplySaleResponse
import com.example.data.remote.PosApplySaleRpcParams
import com.example.data.remote.PosApplyStockDeltaRpcParams
import com.example.data.remote.PosStockDeltaItem
import com.example.data.remote.SupaCasheaSettlement
import com.example.data.remote.SupaCompanyProfile
import com.example.data.remote.SupaCustomer
import com.example.data.remote.SupaDeliveryNote
import com.example.data.remote.SupaDeliveryNoteItem
import com.example.data.remote.SupaExpense
import com.example.data.remote.SupaMigration
import com.example.data.remote.SupaPosUser
import com.example.data.remote.SupaProduct
import com.example.data.remote.SupaProductUpsertNoStock
import com.example.data.remote.SupaPurchaseInvoice
import com.example.data.remote.SupaQuote
import com.example.data.remote.SupaQuoteItem
import com.example.data.remote.SupaSale
import com.example.data.remote.SupaSaleItem
import com.example.data.remote.SupaSupplier
import com.example.data.remote.SupaTerminalRecord
import com.example.data.remote.SupabasePosMappers
import com.example.data.remote.SupabasePosMappers.toSupaProductUpsertNoStock
import com.example.data.remote.SupabasePosMappers.toSupaSale
import com.example.data.remote.SupabasePosMappers.toSupaSaleItem
import com.example.data.repository.AppRepository
import com.example.data.repository.MigrationSnapshot
import com.example.data.repository.SupabaseMigrationGateway
import com.example.data.repository.SupabaseMigrationHelper
import com.example.data.repository.SupabaseOutboxGateway
import com.example.data.repository.SupabaseOutboxHelper
import com.example.utils.EncryptedPosBackupPackage
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.decodeFromJsonElement
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.io.IOException

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SupabaseMigrationRegressionTest {

    private lateinit var context: Context
    private lateinit var prefs: PreferencesManager
    private lateinit var database: AppDatabase
    private lateinit var repository: AppRepository

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        isLenient = true
    }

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

    private class FakeMigrationGateway : SupabaseMigrationGateway {
        val migrations = linkedMapOf<String, SupaMigration>()
        val profiles = linkedMapOf<String, SupaCompanyProfile>()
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

        override suspend fun hasMigration(migrationId: String, ownerEmail: String): Boolean {
            val m = migrations[migrationId] ?: return false
            return m.ownerEmail.equals(ownerEmail.trim(), ignoreCase = true)
        }

        override suspend fun hasAnyRemoteProducts(ownerEmail: String): Boolean =
            products.values.any { it.ownerEmail.equals(ownerEmail.trim(), ignoreCase = true) }

        override suspend fun upsertCompanyProfileIgnore(profile: SupaCompanyProfile) {
            profiles.putIfAbsent(profile.ownerEmail, profile)
        }

        override suspend fun upsertProductsIgnore(products: List<SupaProduct>) {
            products.forEach { this.products.putIfAbsent(it.id, it) }
        }

        override suspend fun upsertCustomersIgnore(customers: List<SupaCustomer>) {
            customers.forEach { this.customers.putIfAbsent(it.id, it) }
        }

        override suspend fun upsertSuppliersIgnore(suppliers: List<SupaSupplier>) {
            suppliers.forEach { this.suppliers.putIfAbsent(it.id, it) }
        }

        override suspend fun upsertUsersIgnore(users: List<SupaPosUser>) {
            users.forEach { this.users.putIfAbsent(it.id, it) }
        }

        override suspend fun upsertPurchaseInvoicesIgnore(invoices: List<SupaPurchaseInvoice>) {
            invoices.forEach { this.purchases.putIfAbsent(it.id, it) }
        }

        override suspend fun upsertExpensesIgnore(expenses: List<SupaExpense>) {
            expenses.forEach { this.expenses.putIfAbsent(it.id, it) }
        }

        override suspend fun upsertCasheaIgnore(settlements: List<SupaCasheaSettlement>) {
            settlements.forEach { this.cashea.putIfAbsent(it.id, it) }
        }

        override suspend fun upsertTerminalRecordsIgnore(records: List<SupaTerminalRecord>) {
            records.forEach { this.terminals.putIfAbsent(it.id, it) }
        }

        override suspend fun upsertSalesIgnore(sales: List<SupaSale>) {
            sales.forEach { this.sales.putIfAbsent(it.id, it) }
        }

        override suspend fun upsertSaleItemsIgnore(items: List<SupaSaleItem>) {
            items.forEach { this.saleItems.putIfAbsent(it.id, it) }
        }

        override suspend fun upsertDeliveryNotesIgnore(notes: List<SupaDeliveryNote>) {
            notes.forEach { this.notes.putIfAbsent(it.id, it) }
        }

        override suspend fun upsertDeliveryNoteItemsIgnore(items: List<SupaDeliveryNoteItem>) {
            items.forEach { this.noteItems.putIfAbsent(it.id, it) }
        }

        override suspend fun upsertQuotesIgnore(quotes: List<SupaQuote>) {
            quotes.forEach { this.quotes.putIfAbsent(it.id, it) }
        }

        override suspend fun upsertQuoteItemsIgnore(items: List<SupaQuoteItem>) {
            items.forEach { this.quoteItems.putIfAbsent(it.id, it) }
        }

        override suspend fun upsertMigrationRecord(migration: SupaMigration) {
            migrations.putIfAbsent(migration.id, migration)
        }
    }

    private inner class FakeOutboxGateway(
        var failWithNetworkError: Boolean = false
    ) : SupabaseOutboxGateway {
        val products = linkedMapOf<String, SupaProduct>()
        val sales = linkedMapOf<String, SupaSale>()
        val saleItems = linkedMapOf<String, SupaSaleItem>()
        var rpcApplyCount = 0

        override suspend fun applySaleRpc(params: PosApplySaleRpcParams): PosApplySaleResponse {
            if (failWithNetworkError) throw IOException("Network offline")
            val sale = json.decodeFromJsonElement<SupaSale>(params.p_sale)
            val items = json.decodeFromJsonElement<List<SupaSaleItem>>(params.p_items)
            val deltas = json.decodeFromJsonElement<List<PosStockDeltaItem>>(params.p_deltas)

            if (sales.containsKey(sale.id)) {
                return PosApplySaleResponse(applied = false)
            }
            sales[sale.id] = sale
            items.forEach { saleItems[it.id] = it }
            deltas.forEach { d ->
                val p = products[d.productId]
                if (p != null) {
                    products[d.productId] = p.copy(stock = maxOf(0.0, p.stock + d.delta))
                }
            }
            rpcApplyCount++
            return PosApplySaleResponse(applied = true)
        }

        override suspend fun applyStockDeltaRpc(params: PosApplyStockDeltaRpcParams): Double? {
            if (failWithNetworkError) throw IOException("Network offline")
            val p = products[params.p_product_id] ?: return null
            val nextStock = maxOf(0.0, p.stock + params.p_delta)
            products[params.p_product_id] = p.copy(stock = nextStock)
            return nextStock
        }

        override suspend fun upsertJson(tableName: String, payloadElement: JsonElement, ignoreDuplicates: Boolean) {
            if (failWithNetworkError) throw IOException("Network offline")
            if (tableName == "pos_products") {
                val noStock = json.decodeFromJsonElement<SupaProductUpsertNoStock>(payloadElement)
                val existing = products[noStock.id]
                products[noStock.id] = SupaProduct(
                    id = noStock.id,
                    ownerEmail = noStock.ownerEmail,
                    ownerUid = noStock.ownerUid,
                    code = noStock.code,
                    name = noStock.name,
                    category = noStock.category,
                    priceUsd = noStock.priceUsd,
                    costPriceUsd = noStock.costPriceUsd,
                    stock = existing?.stock ?: 0.0
                )
            }
        }

        override suspend fun deleteRow(tableName: String, idColumn: String, id: String, ownerEmail: String) {
            if (failWithNetworkError) throw IOException("Network offline")
            if (tableName == "pos_products") products.remove(id)
        }
    }

    // Test 1: Running initial migration twice produces exact counts and 0 duplicates
    @Test
    fun migration_is_idempotent() = runBlocking {
        val ownerEmail = "owner@tienda.com"
        val ownerUid = "fb_uid_001"
        val gateway = FakeMigrationGateway()

        val p1 = Product(id = 1, code = "A001", name = "Harina", category = "Víveres", priceUsd = 1.5, stock = 12.0)
        val s1 = Sale(
            id = 1,
            customerName = "Ana",
            customerDocument = "V-111",
            timestamp = 1766000001000L,
            rateBcv = 50.0,
            totalUsd = 3.0,
            totalBs = 150.0,
            paymentCashUsd = 3.0,
            paymentMobileBs = 0.0,
            paymentCardBs = 0.0
        )
        val si1 = SaleItem(id = 1, saleId = 1, productId = 1, productName = "Harina", quantity = 2.0, priceUsd = 1.5)

        val snapshot = MigrationSnapshot(
            source = "room_local",
            sourceDeviceId = "dev-1",
            exportedAtMs = 1766000000000L,
            companyProfile = SupaCompanyProfile(ownerEmail = ownerEmail, ownerUid = ownerUid, storeName = "Mi Bodega"),
            products = listOf(p1),
            customers = emptyList(),
            suppliers = emptyList(),
            users = emptyList(),
            purchaseInvoices = emptyList(),
            expenses = emptyList(),
            casheaSettlements = emptyList(),
            terminalRecords = emptyList(),
            sales = listOf(s1),
            saleItems = listOf(si1),
            deliveryNotes = emptyList(),
            deliveryNoteItems = emptyList(),
            quotes = emptyList(),
            quoteItems = emptyList()
        )

        val first = SupabaseMigrationHelper.migrateSnapshotToSupabase(
            snapshot = snapshot,
            ownerEmail = ownerEmail,
            ownerUid = ownerUid,
            mappingDao = repository.cloudIdMappingDao(),
            gateway = gateway
        ).getOrThrow()

        assertFalse(first.alreadyApplied)
        assertEquals(1, gateway.products.size)
        assertEquals(1, gateway.sales.size)
        assertEquals(1, gateway.saleItems.size)
        assertEquals(12.0, gateway.products.values.first().stock, 1e-6)

        val second = SupabaseMigrationHelper.migrateSnapshotToSupabase(
            snapshot = snapshot,
            ownerEmail = ownerEmail,
            ownerUid = ownerUid,
            mappingDao = repository.cloudIdMappingDao(),
            gateway = gateway
        ).getOrThrow()

        assertTrue(second.alreadyApplied)
        assertEquals(1, gateway.products.size)
        assertEquals(1, gateway.sales.size)
        assertEquals(1, gateway.saleItems.size)
        assertEquals(12.0, gateway.products.values.first().stock, 1e-6)
    }

    // Test 2: Restoring a Firestore backup into Room preserves existing stock and does not re-deduct historic sales
    @Test
    fun restore_does_not_touch_stock() = runBlocking {
        val currentId = repository.insertProductAndGetId(
            Product(code = "H01", name = "Harina PAN", category = "Víveres", priceUsd = 1.8, stock = 42.0)
        ).toInt()

        val oldProduct = Product(id = 99, code = "H01", name = "Harina PAN", category = "Víveres", priceUsd = 1.5, stock = 10.0)
        val historicSale = Sale(
            id = 55,
            customerName = "Carlos",
            customerDocument = "V-2222",
            timestamp = 1765000000000L,
            rateBcv = 45.0,
            totalUsd = 7.5,
            totalBs = 337.5,
            paymentCashUsd = 7.5,
            paymentMobileBs = 0.0,
            paymentCardBs = 0.0
        )
        val historicItem = SaleItem(
            id = 77,
            saleId = 55,
            productId = 99,
            productName = "Harina PAN",
            quantity = 5.0,
            priceUsd = 1.5
        )
        val pkg = EncryptedPosBackupPackage(
            storeName = "Bodega Real",
            storeRif = "J-99999999-0",
            bcvRate = 55.0,
            isCompanyRegistered = true,
            products = listOf(oldProduct),
            sales = listOf(historicSale),
            saleItems = listOf(historicItem)
        )

        SupabaseMigrationHelper.restorePackageIntoRoomWithoutTouchingStock(
            pkg = pkg,
            localRepository = repository,
            ownerEmail = "owner@tienda.com",
            ownerUid = "uid_1"
        )

        val afterProd = repository.getProductById(currentId)!!
        assertEquals(42.0, afterProd.stock, 1e-6)
        assertEquals(1, repository.allSales.first().size)
        assertEquals(1, repository.allSaleItems.first().size)
    }

    // Test 3: Two identical pos_apply_sale RPC payloads deduct stock only once
    @Test
    fun sale_rpc_is_idempotent() = runBlocking {
        val gateway = FakeOutboxGateway()
        val prodCid = SupabasePosMappers.productCloudId("A001", "Arroz")
        gateway.products[prodCid] = SupaProduct(
            id = prodCid,
            ownerEmail = "owner@tienda.com",
            ownerUid = "uid_1",
            code = "A001",
            name = "Arroz",
            priceUsd = 2.0,
            stock = 10.0
        )

        val sale = Sale(
            id = 10,
            customerName = "Luis",
            customerDocument = "V-333",
            timestamp = 1766001000000L,
            rateBcv = 50.0,
            totalUsd = 4.0,
            totalBs = 200.0,
            paymentCashUsd = 4.0,
            paymentMobileBs = 0.0,
            paymentCardBs = 0.0
        )
        val saleCid = SupabasePosMappers.saleCloudId(sale)
        val supaSale = sale.toSupaSale("owner@tienda.com", "uid_1", "dev-1", saleCid)
        val supaItems = listOf(
            SaleItem(saleId = 10, productId = 1, productName = "Arroz", quantity = 2.0, priceUsd = 2.0)
                .toSupaSaleItem("owner@tienda.com", saleCid, 0, prodCid)
        )
        val deltas = listOf(PosStockDeltaItem(productId = prodCid, delta = -2.0))
        val params = PosApplySaleRpcParams(
            p_sale = json.encodeToJsonElement(SupaSale.serializer(), supaSale),
            p_items = json.encodeToJsonElement(ListSerializer(SupaSaleItem.serializer()), supaItems),
            p_deltas = json.encodeToJsonElement(ListSerializer(PosStockDeltaItem.serializer()), deltas)
        )

        val firstResp = gateway.applySaleRpc(params)
        val secondResp = gateway.applySaleRpc(params)

        assertTrue(firstResp.applied)
        assertFalse(secondResp.applied)
        assertEquals(1, gateway.rpcApplyCount)
        assertEquals(8.0, gateway.products[prodCid]!!.stock, 1e-6)
    }

    // Test 4: Metadata upsert without stock preserves server stock while concurrent deltas converge
    @Test
    fun stock_delta_converges() = runBlocking {
        val gateway = FakeOutboxGateway()
        val prod = Product(id = 1, code = "C001", name = "Cafe", category = "Bebidas", priceUsd = 3.0, stock = 20.0)
        val prodCid = SupabasePosMappers.productCloudId(prod)
        gateway.products[prodCid] = SupaProduct(
            id = prodCid,
            ownerEmail = "owner@tienda.com",
            ownerUid = "uid_1",
            code = "C001",
            name = "Cafe",
            priceUsd = 3.0,
            stock = 20.0
        )

        val helper = SupabaseOutboxHelper(repository.pendingWriteDao())
        // Device A sells 3 units
        helper.enqueueStockDelta(prodCid, -3.0)
        // Device B edits price from 3.0 to 3.5 (without stock column)
        val noStockDto = prod.copy(priceUsd = 3.5, stock = 999.0)
            .toSupaProductUpsertNoStock("owner@tienda.com", "uid_1", prodCid, "")
        helper.enqueueUpsert("pos_products", prodCid, json.encodeToString(noStockDto))
        // Device A/B restocks +5 units
        helper.enqueueStockDelta(prodCid, 5.0)

        val (flushed, hadFailure) = helper.flushDueWrites(gateway, "owner@tienda.com", ignoreBackoff = true)
        assertFalse(hadFailure)
        assertEquals(3, flushed)
        assertEquals(3.5, gateway.products[prodCid]!!.priceUsd, 1e-6)
        assertEquals(22.0, gateway.products[prodCid]!!.stock, 1e-6)
    }

    // Test 5: user_licenses is the single source of truth; zero "account_licenses" or FsAccountLicense in app/src/main
    @Test
    fun license_single_source() {
        assertTrue(prefs.supabaseOnly)

        val now = 1_766_000_000_000L
        val activeRec = UserLicenseRecord(googleAccount = "a@b.com", status = "ACTIVE", expiryTimestamp = now + 86_400_000L)
        assertTrue(activeRec.isCurrentlyValid(now))
        assertEquals("ACTIVE", activeRec.effectiveStatus(now))

        val disabledRec = UserLicenseRecord(googleAccount = "a@b.com", status = "DISABLED", active = false)
        assertFalse(disabledRec.isCurrentlyValid(now))
        assertEquals("DISABLED", disabledRec.effectiveStatus(now))

        val expiredRec = UserLicenseRecord(googleAccount = "a@b.com", status = "ACTIVE", expiryTimestamp = now - 1L)
        assertFalse(expiredRec.isCurrentlyValid(now))
        assertEquals("EXPIRED", expiredRec.effectiveStatus(now))

        val limitedRec = UserLicenseRecord(googleAccount = "a@b.com", status = "LIMITED", active = false)
        assertFalse(limitedRec.isCurrentlyValid(now))
        assertEquals("LIMITED", limitedRec.effectiveStatus(now))

        // Scan app/src/main source tree if accessible from test CWD
        val candidates = listOf(
            File("src/main"),
            File("app/src/main")
        ).firstOrNull { it.exists() && it.isDirectory }
        if (candidates != null) {
            val hits = candidates.walkTopDown()
                .filter { it.isFile && (it.extension == "kt" || it.extension == "java" || it.extension == "xml") }
                .filter { file ->
                    val text = file.readText()
                    text.contains("account_licenses") || text.contains("FsAccountLicense")
                }
                .map { it.path }
                .toList()
            assertTrue("No debe haber referencias a account_licenses o FsAccountLicense: $hits", hits.isEmpty())
        }
    }

    // Test 6: Offline sale stays queued in Room pending_writes and flushes cleanly when signal returns
    @Test
    fun offline_sale_queues() = runBlocking {
        val gateway = FakeOutboxGateway(failWithNetworkError = true)
        val helper = SupabaseOutboxHelper(repository.pendingWriteDao())

        val prodCid = SupabasePosMappers.productCloudId("P10", "Refresco")
        gateway.products[prodCid] = SupaProduct(
            id = prodCid,
            ownerEmail = "owner@tienda.com",
            ownerUid = "uid_1",
            code = "P10",
            name = "Refresco",
            priceUsd = 1.5,
            stock = 10.0
        )

        val sale = Sale(
            id = 1,
            customerName = "Cliente",
            customerDocument = "V-000",
            timestamp = 1766002000000L,
            rateBcv = 50.0,
            totalUsd = 3.0,
            totalBs = 150.0,
            paymentCashUsd = 3.0,
            paymentMobileBs = 0.0,
            paymentCardBs = 0.0
        )
        val saleCid = SupabasePosMappers.saleCloudId(sale)
        helper.enqueueApplySale(
            sale = sale.toSupaSale("owner@tienda.com", "uid_1", "dev-1", saleCid),
            items = listOf(
                SaleItem(saleId = 1, productId = 1, productName = "Refresco", quantity = 2.0, priceUsd = 1.5)
                    .toSupaSaleItem("owner@tienda.com", saleCid, 0, prodCid)
            ),
            deltas = listOf(PosStockDeltaItem(productId = prodCid, delta = -2.0))
        )

        assertEquals(1, repository.pendingWriteDao().getPendingCount())

        // Attempt flush offline -> fails safely, remains in pending_writes with backoff
        val (offlineFlushed, hadOfflineErr) = helper.flushDueWrites(gateway, "owner@tienda.com", ignoreBackoff = true)
        assertEquals(0, offlineFlushed)
        assertTrue(hadOfflineErr)

        val pendingList = repository.pendingWriteDao().getAllPendingWrites()
        assertEquals(1, pendingList.size)
        assertEquals(1, pendingList.first().attempts)
        assertTrue(pendingList.first().nextAttemptAtMs > System.currentTimeMillis() - 1000L)
        assertEquals(10.0, gateway.products[prodCid]!!.stock, 1e-6)

        // Network returns -> flush succeeds and queue empties
        gateway.failWithNetworkError = false
        val (onlineFlushed, hadOnlineErr) = helper.flushDueWrites(gateway, "owner@tienda.com", ignoreBackoff = true)
        assertEquals(1, onlineFlushed)
        assertFalse(hadOnlineErr)
        assertEquals(0, repository.pendingWriteDao().getPendingCount())
        assertEquals(8.0, gateway.products[prodCid]!!.stock, 1e-6)
        assertTrue(gateway.sales.containsKey(saleCid))
    }
}
