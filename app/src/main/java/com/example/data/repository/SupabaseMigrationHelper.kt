package com.example.data.repository

import android.util.Log
import com.example.data.local.*
import com.example.data.remote.*
import com.example.data.remote.SupabasePosMappers.toSupaCasheaSettlement
import com.example.data.remote.SupabasePosMappers.toSupaCustomer
import com.example.data.remote.SupabasePosMappers.toSupaDeliveryNote
import com.example.data.remote.SupabasePosMappers.toSupaDeliveryNoteItem
import com.example.data.remote.SupabasePosMappers.toSupaExpense
import com.example.data.remote.SupabasePosMappers.toSupaProduct
import com.example.data.remote.SupabasePosMappers.toSupaPurchaseInvoice
import com.example.data.remote.SupabasePosMappers.toSupaQuote
import com.example.data.remote.SupabasePosMappers.toSupaQuoteItem
import com.example.data.remote.SupabasePosMappers.toSupaSale
import com.example.data.remote.SupabasePosMappers.toSupaSaleItem
import com.example.data.remote.SupabasePosMappers.toSupaSupplier
import com.example.data.remote.SupabasePosMappers.toSupaTerminalRecord
import com.example.data.remote.SupabasePosMappers.toSupaUser
import com.example.utils.EncryptedPosBackupPackage
import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.postgrest.postgrest
import kotlinx.coroutines.flow.first
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

interface SupabaseMigrationGateway {
    suspend fun hasMigration(migrationId: String, ownerEmail: String): Boolean
    suspend fun hasAnyRemoteProducts(ownerEmail: String): Boolean
    suspend fun upsertCompanyProfileIgnore(profile: SupaCompanyProfile)
    suspend fun upsertProductsIgnore(products: List<SupaProduct>)
    suspend fun upsertCustomersIgnore(customers: List<SupaCustomer>)
    suspend fun upsertSuppliersIgnore(suppliers: List<SupaSupplier>)
    suspend fun upsertUsersIgnore(users: List<SupaPosUser>)
    suspend fun upsertPurchaseInvoicesIgnore(invoices: List<SupaPurchaseInvoice>)
    suspend fun upsertExpensesIgnore(expenses: List<SupaExpense>)
    suspend fun upsertCasheaIgnore(settlements: List<SupaCasheaSettlement>)
    suspend fun upsertTerminalRecordsIgnore(records: List<SupaTerminalRecord>)
    suspend fun upsertSalesIgnore(sales: List<SupaSale>)
    suspend fun upsertSaleItemsIgnore(items: List<SupaSaleItem>)
    suspend fun upsertDeliveryNotesIgnore(notes: List<SupaDeliveryNote>)
    suspend fun upsertDeliveryNoteItemsIgnore(items: List<SupaDeliveryNoteItem>)
    suspend fun upsertQuotesIgnore(quotes: List<SupaQuote>)
    suspend fun upsertQuoteItemsIgnore(items: List<SupaQuoteItem>)
    suspend fun upsertMigrationRecord(migration: SupaMigration)
}

class PostgrestMigrationGateway(private val client: SupabaseClient) : SupabaseMigrationGateway {

    private suspend inline fun <reified T : Any> upsertChunkedIgnore(table: String, items: List<T>, chunkSize: Int = 100) {
        if (items.isEmpty()) return
        for (chunk in items.chunked(chunkSize)) {
            client.postgrest[table].upsert(chunk) {
                ignoreDuplicates = true
            }
        }
    }

    override suspend fun hasMigration(migrationId: String, ownerEmail: String): Boolean {
        val rows = client.postgrest["pos_migrations"]
            .select {
                filter {
                    eq("id", migrationId)
                    eq("ownerEmail", ownerEmail.trim().lowercase())
                }
            }
            .decodeList<SupaMigration>()
        return rows.isNotEmpty()
    }

    override suspend fun hasAnyRemoteProducts(ownerEmail: String): Boolean {
        val rows = client.postgrest["pos_products"]
            .select {
                filter {
                    eq("ownerEmail", ownerEmail.trim().lowercase())
                }
                limit(1)
            }
            .decodeList<SupaProduct>()
        return rows.isNotEmpty()
    }

    override suspend fun upsertCompanyProfileIgnore(profile: SupaCompanyProfile) {
        client.postgrest["pos_company_profiles"].upsert(profile) {
            ignoreDuplicates = true
        }
    }

    override suspend fun upsertProductsIgnore(products: List<SupaProduct>) =
        upsertChunkedIgnore("pos_products", products)

    override suspend fun upsertCustomersIgnore(customers: List<SupaCustomer>) =
        upsertChunkedIgnore("pos_customers", customers)

    override suspend fun upsertSuppliersIgnore(suppliers: List<SupaSupplier>) =
        upsertChunkedIgnore("pos_suppliers", suppliers)

    override suspend fun upsertUsersIgnore(users: List<SupaPosUser>) =
        upsertChunkedIgnore("pos_users", users)

    override suspend fun upsertPurchaseInvoicesIgnore(invoices: List<SupaPurchaseInvoice>) =
        upsertChunkedIgnore("pos_purchase_invoices", invoices)

    override suspend fun upsertExpensesIgnore(expenses: List<SupaExpense>) =
        upsertChunkedIgnore("pos_expenses", expenses)

    override suspend fun upsertCasheaIgnore(settlements: List<SupaCasheaSettlement>) =
        upsertChunkedIgnore("pos_cashea_settlements", settlements)

    override suspend fun upsertTerminalRecordsIgnore(records: List<SupaTerminalRecord>) =
        upsertChunkedIgnore("pos_terminal_records", records)

    override suspend fun upsertSalesIgnore(sales: List<SupaSale>) =
        upsertChunkedIgnore("pos_sales", sales)

    override suspend fun upsertSaleItemsIgnore(items: List<SupaSaleItem>) =
        upsertChunkedIgnore("pos_sale_items", items)

    override suspend fun upsertDeliveryNotesIgnore(notes: List<SupaDeliveryNote>) =
        upsertChunkedIgnore("pos_delivery_notes", notes)

    override suspend fun upsertDeliveryNoteItemsIgnore(items: List<SupaDeliveryNoteItem>) =
        upsertChunkedIgnore("pos_delivery_note_items", items)

    override suspend fun upsertQuotesIgnore(quotes: List<SupaQuote>) =
        upsertChunkedIgnore("pos_quotes", quotes)

    override suspend fun upsertQuoteItemsIgnore(items: List<SupaQuoteItem>) =
        upsertChunkedIgnore("pos_quote_items", items)

    override suspend fun upsertMigrationRecord(migration: SupaMigration) {
        client.postgrest["pos_migrations"].upsert(migration) {
            ignoreDuplicates = true
        }
    }
}

data class MigrationSnapshot(
    val source: String,
    val sourceDeviceId: String,
    val exportedAtMs: Long,
    val companyProfile: SupaCompanyProfile?,
    val products: List<Product>,
    val customers: List<Customer>,
    val suppliers: List<Supplier>,
    val users: List<User>,
    val purchaseInvoices: List<PurchaseInvoice>,
    val expenses: List<Expense>,
    val casheaSettlements: List<CasheaSettlement>,
    val terminalRecords: List<PosTerminalRecord>,
    val sales: List<Sale>,
    val saleItems: List<SaleItem>,
    val deliveryNotes: List<DeliveryNote>,
    val deliveryNoteItems: List<DeliveryNoteItem>,
    val quotes: List<Quote>,
    val quoteItems: List<QuoteItem>
)

data class MigrationResult(
    val migrationId: String,
    val alreadyApplied: Boolean,
    val productsCount: Int,
    val customersCount: Int,
    val salesCount: Int,
    val expensesCount: Int,
    val purchasesCount: Int
)

object SupabaseMigrationHelper {

    private const val TAG = "SupabaseMigration"

    fun buildMigrationId(deviceId: String, exportedAtMs: Long): String {
        val safeDev = deviceId.trim().ifBlank { "unknown" }
        return "firestore_backup:$safeDev:$exportedAtMs"
    }

    /**
     * Collects the authoritative local Room snapshot.
     */
    suspend fun collectRoomSnapshot(
        localRepository: AppRepository,
        ownerEmail: String,
        ownerUid: String
    ): MigrationSnapshot {
        val prefs = localRepository.prefs
        val products = localRepository.allProducts.first()
        val customers = localRepository.allCustomers.first()
        val suppliers = localRepository.allSuppliers.first()
        val users = localRepository.allUsers.first()
        val purchases = localRepository.allPurchaseInvoices.first()
        val expenses = localRepository.allExpenses.first()
        val cashea = localRepository.allCasheaSettlements.first()
        val terminal = localRepository.allPosTerminalRecords.first()
        val sales = localRepository.allSalesIncludingVoided.first()
        val saleItems = localRepository.allSaleItems.first()
        val deliveryNotes = localRepository.allDeliveryNotes.first()
        val dnItems = mutableListOf<DeliveryNoteItem>()
        for (dn in deliveryNotes) {
            dnItems.addAll(localRepository.getItemsForDeliveryNoteDirect(dn.id))
        }
        val quotes = localRepository.allQuotes.first()
        val quoteItems = mutableListOf<QuoteItem>()
        for (q in quotes) {
            quoteItems.addAll(localRepository.getItemsForQuoteDirect(q.id))
        }

        val profile = if (prefs.isCompanyRegistered) {
            SupaCompanyProfile(
                ownerEmail = ownerEmail.trim().lowercase(),
                ownerUid = ownerUid,
                storeName = prefs.storeName,
                storeRif = prefs.storeRif,
                storePhone = prefs.storePhone,
                storeAddress = prefs.storeAddress,
                bcvRate = prefs.lastBcvRate.toDouble().takeIf { it > 1.0 },
                minProfitMarginEnabled = prefs.isMinProfitMarginEnabled,
                minProfitMarginPercent = prefs.minProfitMarginPercent.toDouble(),
                cashRegisterCommissionEnabled = prefs.isCashRegisterCommissionEnabled,
                commissionEnabledRegisters = prefs.commissionEnabledRegisters,
                isCompanyRegistered = prefs.isCompanyRegistered,
                companyRegisteredAt = prefs.companyRegisteredAt,
                fiscalNextNumber = prefs.fiscalNextNumber
            )
        } else null

        val stableTs = prefs.companyRegisteredAt.takeIf { it > 0L }
            ?: prefs.firstLaunchAt.takeIf { it > 0L }
            ?: 1L

        return MigrationSnapshot(
            source = "room_local",
            sourceDeviceId = prefs.deviceUniqueId,
            exportedAtMs = stableTs,
            companyProfile = profile,
            products = products,
            customers = customers,
            suppliers = suppliers,
            users = users,
            purchaseInvoices = purchases,
            expenses = expenses,
            casheaSettlements = cashea,
            terminalRecords = terminal,
            sales = sales,
            saleItems = saleItems,
            deliveryNotes = deliveryNotes,
            deliveryNoteItems = dnItems,
            quotes = quotes,
            quoteItems = quoteItems
        )
    }

    /**
     * Converts a decrypted `EncryptedPosBackupPackage` into a `MigrationSnapshot` and restores
     * it into Room WITHOUT touching stock of existing products and WITHOUT re-deducting sales/notes.
     */
    suspend fun restorePackageIntoRoomWithoutTouchingStock(
        pkg: EncryptedPosBackupPackage,
        localRepository: AppRepository,
        ownerEmail: String,
        ownerUid: String
    ): MigrationSnapshot {
        val prefs = localRepository.prefs
        val normalizedEmail = ownerEmail.trim().lowercase()

        localRepository.withDbTransaction {
            val mappingsToSave = mutableListOf<CloudIdMapping>()

            // 1. Products: non-combos first so combo component IDs exist locally, then combos
            val existingProducts = localRepository.allProducts.first().toMutableList()
            val backupIdToNewLocalId = mutableMapOf<Int, Int>()
            val pkgById = pkg.products.associateBy { it.id }

            suspend fun upsertLocalProductPreservingStock(p: Product, resolvedComboJson: String): Int {
                val cloudId = SupabasePosMappers.productCloudId(p)
                val existing = existingProducts.find {
                    (p.code.isNotBlank() && it.code.equals(p.code, ignoreCase = true)) ||
                        it.name.equals(p.name, ignoreCase = true)
                }
                val finalLocalId = if (existing == null) {
                    val insertedId = localRepository.insertProductAndGetId(
                        p.copy(id = 0, comboItemsJson = resolvedComboJson)
                    ).toInt()
                    existingProducts.add(p.copy(id = insertedId, comboItemsJson = resolvedComboJson))
                    insertedId
                } else {
                    // Preserve existing stock unconditionally (Bloque 3 & Bug Table Row 2 rule)
                    val updated = p.copy(
                        id = existing.id,
                        stock = existing.stock,
                        comboItemsJson = resolvedComboJson.ifBlank { existing.comboItemsJson }
                    )
                    localRepository.updateProduct(updated)
                    val idx = existingProducts.indexOfFirst { it.id == existing.id }
                    if (idx >= 0) existingProducts[idx] = updated
                    existing.id
                }
                backupIdToNewLocalId[p.id] = finalLocalId
                mappingsToSave.add(CloudIdMapping(entityType = "product", localId = finalLocalId, cloudId = cloudId))
                return finalLocalId
            }

            // Pass 1: non-combo products
            for (p in pkg.products.filter { !it.isCombo }) {
                upsertLocalProductPreservingStock(p, p.comboItemsJson)
            }
            // Pass 2: combo products rewriting ComboComponent.productId to new local IDs
            for (p in pkg.products.filter { it.isCombo }) {
                val oldComps = p.getComboComponents()
                val remapped = oldComps.map { comp ->
                    val resolvedLocal = backupIdToNewLocalId[comp.productId]
                        ?: pkgById[comp.productId]?.let { orig ->
                            existingProducts.find {
                                (orig.code.isNotBlank() && it.code.equals(orig.code, true)) ||
                                    it.name.equals(orig.name, true)
                            }?.id
                        }
                        ?: existingProducts.find { it.name.equals(comp.productName, true) }?.id
                        ?: comp.productId
                    comp.copy(productId = resolvedLocal)
                }
                val remappedJson = kotlinx.serialization.json.Json.encodeToString(
                    kotlinx.serialization.builtins.ListSerializer(ComboComponent.serializer()),
                    remapped
                )
                upsertLocalProductPreservingStock(p, remappedJson)
            }

            // 2. Customers
            for (c in pkg.customers) {
                val saved = localRepository.upsertCustomer(c.copy(id = 0))
                mappingsToSave.add(
                    CloudIdMapping(
                        entityType = "customer",
                        localId = saved.id,
                        cloudId = SupabasePosMappers.customerCloudId(saved)
                    )
                )
            }

            // 3. Suppliers
            val backupSupIdToNewLocalId = mutableMapOf<Int, Int>()
            for (s in pkg.suppliers) {
                val saved = localRepository.upsertSupplier(s.copy(id = 0))
                backupSupIdToNewLocalId[s.id] = saved.id
                mappingsToSave.add(
                    CloudIdMapping(
                        entityType = "supplier",
                        localId = saved.id,
                        cloudId = SupabasePosMappers.supplierCloudId(saved)
                    )
                )
            }

            // 4. Users
            for (u in pkg.users) {
                val existing = localRepository.getUserByUsername(u.username)
                if (existing == null) {
                    localRepository.insertUser(u.copy(id = 0))
                }
            }

            // 5. Expenses (idempotent)
            val existingExpenses = localRepository.allExpenses.first()
            val expSeen = existingExpenses.map { SupabasePosMappers.expenseCloudId(it) }.toMutableSet()
            for (e in pkg.expenses) {
                val cid = SupabasePosMappers.expenseCloudId(e)
                if (expSeen.add(cid)) {
                    localRepository.insertExpense(e.copy(id = 0))
                }
            }

            // 6. Purchase invoices
            val existingPurchases = localRepository.allPurchaseInvoices.first()
            val purSeen = existingPurchases.map { SupabasePosMappers.purchaseInvoiceCloudId(it) }.toMutableSet()
            for (pi in pkg.purchaseInvoices) {
                val cid = SupabasePosMappers.purchaseInvoiceCloudId(pi)
                if (purSeen.add(cid)) {
                    val mappedSup = backupSupIdToNewLocalId[pi.supplierId] ?: pi.supplierId
                    localRepository.insertPurchaseInvoiceAndGetId(pi.copy(id = 0, supplierId = mappedSup))
                }
            }

            // 7. Sales + items WITHOUT deducting stock!
            val existingSales = localRepository.allSalesIncludingVoided.first()
            val saleSeen = existingSales.map { SupabasePosMappers.saleCloudId(it) }.toMutableSet()
            for (s in pkg.sales) {
                val scid = SupabasePosMappers.saleCloudId(s)
                if (saleSeen.add(scid)) {
                    val items = pkg.saleItems.filter { it.saleId == s.id }.map { item ->
                        item.copy(
                            id = 0,
                            saleId = 0,
                            productId = backupIdToNewLocalId[item.productId] ?: item.productId
                        )
                    }
                    val newSaleId = localRepository.insertImportedSale(s.copy(id = 0), items).toInt()
                    mappingsToSave.add(CloudIdMapping(entityType = "sale", localId = newSaleId, cloudId = scid))
                }
            }

            // 8. Delivery notes WITHOUT deducting stock!
            val existingNotes = localRepository.allDeliveryNotes.first()
            val dnSeen = existingNotes.map { SupabasePosMappers.deliveryNoteCloudId(it) }.toMutableSet()
            for (dn in pkg.deliveryNotes) {
                val dcid = SupabasePosMappers.deliveryNoteCloudId(dn)
                if (dnSeen.add(dcid)) {
                    val newDnId = localRepository.deliveryNoteDao().insertDeliveryNote(dn.copy(id = 0)).toInt()
                    val dnItems = pkg.deliveryNoteItems.filter { it.deliveryNoteId == dn.id }.map { item ->
                        item.copy(
                            id = 0,
                            deliveryNoteId = newDnId,
                            productId = backupIdToNewLocalId[item.productId] ?: item.productId
                        )
                    }
                    if (dnItems.isNotEmpty()) {
                        localRepository.deliveryNoteDao().insertDeliveryNoteItems(dnItems)
                    }
                }
            }

            // 9. Quotes
            val existingQuotes = localRepository.allQuotes.first()
            val qSeen = existingQuotes.map { SupabasePosMappers.quoteCloudId(it) }.toMutableSet()
            for (q in pkg.quotes) {
                val qcid = SupabasePosMappers.quoteCloudId(q)
                if (qSeen.add(qcid)) {
                    val items = pkg.quoteItems.filter { it.quoteId == q.id }.map { item ->
                        item.copy(
                            id = 0,
                            quoteId = 0,
                            productId = backupIdToNewLocalId[item.productId] ?: item.productId
                        )
                    }
                    localRepository.createQuote(q.copy(id = 0), items)
                }
            }

            // 10. Cashea & POS terminal records
            val existingCashea = localRepository.allCasheaSettlements.first()
            val casheaSeen = existingCashea.map { SupabasePosMappers.casheaSettlementCloudId(it) }.toMutableSet()
            for (cs in pkg.casheaSettlements) {
                val csid = SupabasePosMappers.casheaSettlementCloudId(cs)
                if (casheaSeen.add(csid)) {
                    localRepository.insertCasheaSettlement(cs.copy(id = 0))
                }
            }

            val existingTerm = localRepository.allPosTerminalRecords.first()
            val termSeen = existingTerm.map { SupabasePosMappers.terminalRecordCloudId(it) }.toMutableSet()
            for (tr in pkg.posTerminalRecords) {
                val trid = SupabasePosMappers.terminalRecordCloudId(tr)
                if (termSeen.add(trid)) {
                    localRepository.insertPosTerminalRecord(tr.copy(id = 0))
                }
            }

            if (mappingsToSave.isNotEmpty()) {
                localRepository.cloudIdMappingDao().upsertAll(mappingsToSave)
            }
        }

        // Update company prefs from backup if registered and not placeholder
        val isPlaceholder = pkg.storeName.isBlank() ||
            pkg.storeName.equals("Mi Tienda", ignoreCase = true) ||
            pkg.storeRif.isBlank() ||
            pkg.storeRif.equals("J-00000000-0", ignoreCase = true)
        if (pkg.isCompanyRegistered && !isPlaceholder) {
            prefs.storeName = pkg.storeName
            prefs.storeRif = pkg.storeRif
            if (pkg.storePhone.isNotBlank()) prefs.storePhone = pkg.storePhone
            if (pkg.storeAddress.isNotBlank()) prefs.storeAddress = pkg.storeAddress
            if (pkg.companyRegisteredAt > 0L) prefs.companyRegisteredAt = pkg.companyRegisteredAt
            prefs.companyGoogleAccount = normalizedEmail
            prefs.isCompanyRegistered = true
        }
        if ((pkg.bcvRate ?: 0.0) > 1.0) {
            prefs.lastBcvRate = pkg.bcvRate.toFloat()
        }

        return collectRoomSnapshot(localRepository, normalizedEmail, ownerUid)
    }

    /**
     * Executes idempotent migration from a `MigrationSnapshot` into Supabase via [gateway].
     * Never recalculates stock, rewrites combo & line-item productIds to deterministic text IDs,
     * inserts everything with ON CONFLICT DO NOTHING, and records `pos_migrations` ONLY on 100% success.
     */
    suspend fun migrateSnapshotToSupabase(
        snapshot: MigrationSnapshot,
        ownerEmail: String,
        ownerUid: String,
        mappingDao: CloudIdMappingDao?,
        gateway: SupabaseMigrationGateway
    ): Result<MigrationResult> {
        val cleanEmail = ownerEmail.trim().lowercase()
        if (cleanEmail.isBlank() || ownerUid.isBlank()) {
            return Result.failure(IllegalStateException("Sin identidad de usuario (ownerEmail/ownerUid)."))
        }

        val migrationId = buildMigrationId(snapshot.sourceDeviceId, snapshot.exportedAtMs)
        return try {
            if (gateway.hasMigration(migrationId, cleanEmail)) {
                Log.i(TAG, "Migración '$migrationId' ya aplicada previamente; omitiendo.")
                return Result.success(
                    MigrationResult(
                        migrationId = migrationId,
                        alreadyApplied = true,
                        productsCount = snapshot.products.size,
                        customersCount = snapshot.customers.size,
                        salesCount = snapshot.sales.size,
                        expensesCount = snapshot.expenses.size,
                        purchasesCount = snapshot.purchaseInvoices.size
                    )
                )
            }

            // Build lookup maps
            val prodById = snapshot.products.associateBy { it.id }
            val existingMappings = mappingDao?.getAllByType("product").orEmpty()
                .associate { it.localId to it.cloudId }
                .toMutableMap()
            val supMappings = mappingDao?.getAllByType("supplier").orEmpty()
                .associate { it.localId to it.cloudId }
                .toMutableMap()

            val mappingsToSave = mutableListOf<CloudIdMapping>()
            for (p in snapshot.products) {
                val cid = existingMappings[p.id] ?: SupabasePosMappers.productCloudId(p)
                existingMappings[p.id] = cid
                if (p.id > 0) {
                    mappingsToSave.add(CloudIdMapping(entityType = "product", localId = p.id, cloudId = cid))
                }
            }
            for (c in snapshot.customers) {
                if (c.id > 0) {
                    mappingsToSave.add(
                        CloudIdMapping(
                            entityType = "customer",
                            localId = c.id,
                            cloudId = SupabasePosMappers.customerCloudId(c)
                        )
                    )
                }
            }
            val supById = snapshot.suppliers.associateBy { it.id }
            for (s in snapshot.suppliers) {
                val cid = supMappings[s.id] ?: SupabasePosMappers.supplierCloudId(s)
                supMappings[s.id] = cid
                if (s.id > 0) {
                    mappingsToSave.add(CloudIdMapping(entityType = "supplier", localId = s.id, cloudId = cid))
                }
            }
            if (mappingDao != null && mappingsToSave.isNotEmpty()) {
                mappingDao.upsertAll(mappingsToSave)
            }

            // 1. Company Profile
            snapshot.companyProfile?.let { gateway.upsertCompanyProfileIgnore(it) }

            // 2. Products (exact Room stock, comboItemsJson rewritten to pos_products text IDs)
            val supaProducts = snapshot.products.map { p ->
                val cid = existingMappings[p.id] ?: SupabasePosMappers.productCloudId(p)
                val rewrittenCombo = if (p.isCombo && p.comboItemsJson.isNotBlank()) {
                    SupabasePosMappers.rewriteComboItemsToCloud(p.comboItemsJson, prodById, existingMappings)
                } else {
                    p.comboItemsJson
                }
                p.toSupaProduct(
                    ownerEmail = cleanEmail,
                    ownerUid = ownerUid,
                    cloudId = cid,
                    cloudComboJson = rewrittenCombo
                )
            }
            gateway.upsertProductsIgnore(supaProducts)

            // 3. Customers, Suppliers, Users
            gateway.upsertCustomersIgnore(snapshot.customers.map { it.toSupaCustomer(cleanEmail, ownerUid) })
            gateway.upsertSuppliersIgnore(snapshot.suppliers.map {
                val cid = supMappings[it.id] ?: SupabasePosMappers.supplierCloudId(it)
                it.toSupaSupplier(cleanEmail, ownerUid, cid)
            })
            val realUsers = snapshot.users.filter { !it.username.equals("default", ignoreCase = true) }
            gateway.upsertUsersIgnore(realUsers.map { it.toSupaUser(cleanEmail, ownerUid) })

            // 4. Purchase Invoices & Expenses
            val supaPurchases = snapshot.purchaseInvoices.map { pi ->
                val supCid = supMappings[pi.supplierId]
                    ?: supById[pi.supplierId]?.let { SupabasePosMappers.supplierCloudId(it) }
                    ?: ""
                pi.toSupaPurchaseInvoice(cleanEmail, ownerUid, supCid)
            }
            gateway.upsertPurchaseInvoicesIgnore(supaPurchases)
            gateway.upsertExpensesIgnore(snapshot.expenses.map { it.toSupaExpense(cleanEmail, ownerUid) })

            // 5. Cashea & POS Terminal
            gateway.upsertCasheaIgnore(snapshot.casheaSettlements.map { it.toSupaCasheaSettlement(cleanEmail, ownerUid) })
            gateway.upsertTerminalRecordsIgnore(snapshot.terminalRecords.map { it.toSupaTerminalRecord(cleanEmail, ownerUid) })

            // 6. Sales & SaleItems (NO stock delta or recalculation!)
            val supaSales = mutableListOf<SupaSale>()
            val supaSaleItems = mutableListOf<SupaSaleItem>()
            for (sale in snapshot.sales) {
                val saleCid = SupabasePosMappers.saleCloudId(sale)
                supaSales.add(sale.toSupaSale(cleanEmail, ownerUid, snapshot.sourceDeviceId, saleCid))
                val items = snapshot.saleItems.filter { it.saleId == sale.id }
                items.forEachIndexed { idx, item ->
                    val prodCid = existingMappings[item.productId]
                        ?: prodById[item.productId]?.let { SupabasePosMappers.productCloudId(it) }
                        ?: SupabasePosMappers.productCloudId("", item.productName)
                    supaSaleItems.add(item.toSupaSaleItem(cleanEmail, saleCid, idx, prodCid))
                }
            }
            gateway.upsertSalesIgnore(supaSales)
            gateway.upsertSaleItemsIgnore(supaSaleItems)

            // 7. Delivery Notes & Items
            val supaNotes = mutableListOf<SupaDeliveryNote>()
            val supaNoteItems = mutableListOf<SupaDeliveryNoteItem>()
            for (dn in snapshot.deliveryNotes) {
                val dnCid = SupabasePosMappers.deliveryNoteCloudId(dn)
                supaNotes.add(dn.toSupaDeliveryNote(cleanEmail, ownerUid, dnCid))
                val items = snapshot.deliveryNoteItems.filter { it.deliveryNoteId == dn.id }
                items.forEachIndexed { idx, item ->
                    val prodCid = existingMappings[item.productId]
                        ?: prodById[item.productId]?.let { SupabasePosMappers.productCloudId(it) }
                        ?: SupabasePosMappers.productCloudId("", item.productName)
                    supaNoteItems.add(item.toSupaDeliveryNoteItem(cleanEmail, dnCid, idx, prodCid))
                }
            }
            gateway.upsertDeliveryNotesIgnore(supaNotes)
            gateway.upsertDeliveryNoteItemsIgnore(supaNoteItems)

            // 8. Quotes & Items
            val supaQuotes = mutableListOf<SupaQuote>()
            val supaQuoteItems = mutableListOf<SupaQuoteItem>()
            for (q in snapshot.quotes) {
                val qCid = SupabasePosMappers.quoteCloudId(q)
                supaQuotes.add(q.toSupaQuote(cleanEmail, ownerUid, qCid))
                val items = snapshot.quoteItems.filter { it.quoteId == q.id }
                items.forEachIndexed { idx, item ->
                    val prodCid = existingMappings[item.productId]
                        ?: prodById[item.productId]?.let { SupabasePosMappers.productCloudId(it) }
                        ?: SupabasePosMappers.productCloudId("", item.productName)
                    supaQuoteItems.add(item.toSupaQuoteItem(cleanEmail, qCid, idx, prodCid))
                }
            }
            gateway.upsertQuotesIgnore(supaQuotes)
            gateway.upsertQuoteItemsIgnore(supaQuoteItems)

            // 9. All tables succeeded -> record completion in pos_migrations
            val countsJson = buildJsonObject {
                put("products", supaProducts.size)
                put("customers", snapshot.customers.size)
                put("suppliers", snapshot.suppliers.size)
                put("sales", supaSales.size)
                put("saleItems", supaSaleItems.size)
                put("expenses", snapshot.expenses.size)
                put("purchaseInvoices", supaPurchases.size)
                put("deliveryNotes", supaNotes.size)
                put("quotes", supaQuotes.size)
                put("casheaSettlements", snapshot.casheaSettlements.size)
                put("terminalRecords", snapshot.terminalRecords.size)
                put("users", realUsers.size)
            }
            gateway.upsertMigrationRecord(
                SupaMigration(
                    id = migrationId,
                    ownerEmail = cleanEmail,
                    ownerUid = ownerUid,
                    deviceId = snapshot.sourceDeviceId,
                    source = snapshot.source,
                    sourceExportedAt = snapshot.exportedAtMs,
                    counts = countsJson
                )
            )

            Log.i(TAG, "Migración a Supabase '$migrationId' completada (${supaProducts.size} prod, ${supaSales.size} ventas).")
            Result.success(
                MigrationResult(
                    migrationId = migrationId,
                    alreadyApplied = false,
                    productsCount = supaProducts.size,
                    customersCount = snapshot.customers.size,
                    salesCount = supaSales.size,
                    expensesCount = snapshot.expenses.size,
                    purchasesCount = supaPurchases.size
                )
            )
        } catch (e: Exception) {
            Log.w(TAG, "Error en migración '$migrationId' (pos_migrations NO se escribió): ${e.message}")
            Result.failure(e)
        }
    }
}
