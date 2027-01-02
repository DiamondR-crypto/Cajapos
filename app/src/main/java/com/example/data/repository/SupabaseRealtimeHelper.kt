package com.example.data.repository

import android.util.Log
import com.example.data.local.*
import com.example.data.remote.*
import com.example.data.remote.SupabasePosMappers.toLocalCasheaSettlement
import com.example.data.remote.SupabasePosMappers.toLocalCustomer
import com.example.data.remote.SupabasePosMappers.toLocalDeliveryNote
import com.example.data.remote.SupabasePosMappers.toLocalDeliveryNoteItem
import com.example.data.remote.SupabasePosMappers.toLocalExpense
import com.example.data.remote.SupabasePosMappers.toLocalOrder
import com.example.data.remote.SupabasePosMappers.toLocalOrderItem
import com.example.data.remote.SupabasePosMappers.toLocalProduct
import com.example.data.remote.SupabasePosMappers.toLocalPurchaseInvoice
import com.example.data.remote.SupabasePosMappers.toLocalQuote
import com.example.data.remote.SupabasePosMappers.toLocalQuoteItem
import com.example.data.remote.SupabasePosMappers.toLocalSale
import com.example.data.remote.SupabasePosMappers.toLocalSaleItem
import com.example.data.remote.SupabasePosMappers.toLocalSupplier
import com.example.data.remote.SupabasePosMappers.toLocalTerminalRecord
import com.example.data.remote.SupabasePosMappers.toLocalUser
import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.postgrest.postgrest
import io.github.jan.supabase.postgrest.query.filter.FilterOperator
import io.github.jan.supabase.realtime.PostgresAction
import io.github.jan.supabase.realtime.RealtimeChannel
import io.github.jan.supabase.realtime.channel
import io.github.jan.supabase.realtime.decodeRecord
import io.github.jan.supabase.realtime.postgresChangeFlow
import io.github.jan.supabase.realtime.realtime
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

class SupabaseRealtimeHelper(private val localRepository: AppRepository) {

    companion object {
        private const val TAG = "SupabaseRealtime"
        private val REALTIME_TABLES = listOf(
            "pos_company_profiles",
            "pos_products",
            "pos_customers",
            "pos_suppliers",
            "pos_sales",
            "pos_sale_items",
            "pos_purchase_invoices",
            "pos_delivery_notes",
            "pos_delivery_note_items",
            "pos_expenses",
            "pos_quotes",
            "pos_quote_items",
            "pos_users",
            "pos_cashea_settlements",
            "pos_terminal_records",
            "pos_orders",
            "pos_order_items"
        )
    }

    private val pullMutex = Mutex()
    private val activeChannels = mutableListOf<RealtimeChannel>()
    private var realtimeJobs = mutableListOf<Job>()
    private var pedidosChannel: RealtimeChannel? = null
    private var pedidosJob: Job? = null

    /**
     * Pedidos de la tienda publica (tabla `pedidos`). Se escuchan por negocio, no por correo,
     * y cada alta o cambio se entrega al callback para que la app lo importe al instante.
     */
    fun startPedidosRealtime(
        client: SupabaseClient,
        negocioId: String,
        scope: CoroutineScope,
        onPedido: suspend (PedidoCatalogo) -> Unit
    ) {
        if (negocioId.isBlank()) return
        scope.launch {
            stopPedidosRealtime(client)
            try {
                val channel = client.channel("catalogo_pedidos_rt")
                val flow = channel.postgresChangeFlow<PostgresAction>(schema = "public") {
                    table = "pedidos"
                    filter("negocio_id", FilterOperator.EQ, negocioId)
                }
                pedidosJob = flow.onEach { action ->
                    val pedido = when (action) {
                        is PostgresAction.Insert -> runCatching { action.decodeRecord<PedidoCatalogo>() }.getOrNull()
                        is PostgresAction.Update -> runCatching { action.decodeRecord<PedidoCatalogo>() }.getOrNull()
                        else -> null
                    }
                    if (pedido != null) {
                        try {
                            onPedido(pedido)
                        } catch (e: Exception) {
                            Log.w(TAG, "Pedido del catalogo no procesado: ${e.message}")
                        }
                    }
                }.launchIn(scope)
                channel.subscribe()
                pedidosChannel = channel
                Log.i(TAG, "Realtime de pedidos del catalogo activo ($negocioId).")
            } catch (e: Exception) {
                Log.w(TAG, "No se pudo suscribir a pedidos del catalogo: ${e.message}")
            }
        }
    }

    suspend fun stopPedidosRealtime(client: SupabaseClient?) {
        pedidosJob?.cancel()
        pedidosJob = null
        val channel = pedidosChannel
        pedidosChannel = null
        if (client != null && channel != null) {
            try {
                client.realtime.removeChannel(channel)
            } catch (_: Exception) {
            }
        }
    }

    /**
     * Single full pull from Supabase (executed on app launch, reconnect, or manual sync trigger).
     * Never overwrites local product stock with server stock (`stock = existing?.stock ?: remote.stock`),
     * and never calls stock-deducting sale insertion.
     */
    suspend fun pullAllFromSupabaseOnce(client: SupabaseClient, ownerEmail: String): Boolean = pullMutex.withLock {
        val cleanEmail = ownerEmail.trim().lowercase()
        if (cleanEmail.isBlank()) return@withLock false
        val prefs = localRepository.prefs
        val mappingDao = localRepository.cloudIdMappingDao()

        return@withLock try {
            // 1. Company Profile
            val profiles = client.postgrest["pos_company_profiles"]
                .select { filter { eq("ownerEmail", cleanEmail) } }
                .decodeList<SupaCompanyProfile>()
            profiles.firstOrNull()?.let { p ->
                val isPlaceholder = p.storeName.isBlank() ||
                    p.storeName.equals("Mi Tienda", true) ||
                    p.storeRif.isBlank() ||
                    p.storeRif.equals("J-00000000-0", true)
                if (p.isCompanyRegistered && !isPlaceholder) {
                    prefs.storeName = p.storeName
                    prefs.storeRif = p.storeRif
                    if (p.storePhone.isNotBlank()) prefs.storePhone = p.storePhone
                    if (p.storeAddress.isNotBlank()) prefs.storeAddress = p.storeAddress
                    if (p.companyRegisteredAt > 0L) prefs.companyRegisteredAt = p.companyRegisteredAt
                    prefs.companyGoogleAccount = cleanEmail
                    prefs.isCompanyRegistered = true
                }
                prefs.imprentaFallbackEmail = p.imprentaFallbackEmail.trim()
                // La tasa puede venir sin valor: no se pisa la local con un 1,0 ni con un nulo.
                val tasaRemota = p.bcvRate ?: 0.0
                if (tasaRemota > 1.0) prefs.lastBcvRate = tasaRemota.toFloat()
                prefs.isMinProfitMarginEnabled = p.minProfitMarginEnabled
                if (p.minProfitMarginPercent > 0.0) prefs.minProfitMarginPercent = p.minProfitMarginPercent.toFloat()
                prefs.isCashRegisterCommissionEnabled = p.cashRegisterCommissionEnabled
                prefs.commissionEnabledRegisters = p.commissionEnabledRegisters
                if (p.fiscalNextNumber > prefs.fiscalNextNumber) prefs.fiscalNextNumber = p.fiscalNextNumber
            }

            // 1b. Configuracion de la Imprenta Digital respaldada con la cuenta
            try {
                ImprentaSettingsSync.pull(client, cleanEmail, prefs)
            } catch (e: Exception) {
                Log.d(TAG, "Configuracion de imprenta desde la cuenta: ${e.message}")
            }

            // 1c. Logo de la tienda compartido con la web (misma fila de perfil)
            try {
                StoreLogoSync.pull(client, cleanEmail, prefs)
            } catch (e: Exception) {
                Log.d(TAG, "Logo de la tienda desde la cuenta: ${e.message}")
            }

            // 2. Products (non-combos first, then combos, preserving existing local stock)
            val remoteProducts = client.postgrest["pos_products"]
                .select { filter { eq("ownerEmail", cleanEmail) } }
                .decodeList<SupaProduct>()
            val cloudToLocalProduct = mergeRemoteProducts(remoteProducts, mappingDao)

            // 3. Customers
            val remoteCustomers = client.postgrest["pos_customers"]
                .select { filter { eq("ownerEmail", cleanEmail) } }
                .decodeList<SupaCustomer>()
            val existingCustomers = localRepository.allCustomers.first()
            for (rc in remoteCustomers) {
                val mappedId = mappingDao.getLocalId("customer", rc.id)
                val existing = (if (mappedId != null) existingCustomers.find { it.id == mappedId } else null)
                    ?: existingCustomers.find {
                        (rc.documentId.isNotBlank() && it.documentId.equals(rc.documentId, true)) ||
                            it.name.equals(rc.name, true)
                    }
                val saved = localRepository.upsertCustomer(rc.toLocalCustomer(existing?.id ?: 0))
                mappingDao.upsert(CloudIdMapping(entityType = "customer", localId = saved.id, cloudId = rc.id))
            }

            // 4. Suppliers
            val remoteSuppliers = client.postgrest["pos_suppliers"]
                .select { filter { eq("ownerEmail", cleanEmail) } }
                .decodeList<SupaSupplier>()
            val existingSuppliers = localRepository.allSuppliers.first()
            val cloudToLocalSupplier = mutableMapOf<String, Int>()
            for (rs in remoteSuppliers) {
                val mappedId = mappingDao.getLocalId("supplier", rs.id)
                val existing = (if (mappedId != null) existingSuppliers.find { it.id == mappedId } else null)
                    ?: existingSuppliers.find {
                        (rs.documentId.isNotBlank() && it.documentId.equals(rs.documentId, true)) ||
                            it.name.equals(rs.name, true)
                    }
                val saved = localRepository.upsertSupplier(rs.toLocalSupplier(existing?.id ?: 0))
                cloudToLocalSupplier[rs.id] = saved.id
                mappingDao.upsert(CloudIdMapping(entityType = "supplier", localId = saved.id, cloudId = rs.id))
            }

            // 5. Users
            val remoteUsers = client.postgrest["pos_users"]
                .select { filter { eq("ownerEmail", cleanEmail) } }
                .decodeList<SupaPosUser>()
            for (ru in remoteUsers) {
                val existing = localRepository.getUserByUsername(ru.username)
                if (existing == null) {
                    localRepository.insertUser(ru.toLocalUser(0))
                } else {
                    localRepository.updateUser(ru.toLocalUser(existing.id))
                }
            }

            // 6. Purchase Invoices
            val remotePurchases = client.postgrest["pos_purchase_invoices"]
                .select { filter { eq("ownerEmail", cleanEmail) } }
                .decodeList<SupaPurchaseInvoice>()
            val existingPurchases = localRepository.allPurchaseInvoices.first()
            for (rpi in remotePurchases) {
                val mappedId = mappingDao.getLocalId("purchase_invoice", rpi.id)
                val existing = (if (mappedId != null) existingPurchases.find { it.id == mappedId } else null)
                    ?: existingPurchases.find { SupabasePosMappers.purchaseInvoiceCloudId(it) == rpi.id }
                val supLocalId = cloudToLocalSupplier[rpi.supplierId]
                    ?: mappingDao.getLocalId("supplier", rpi.supplierId)
                    ?: existing?.supplierId
                    ?: 0
                if (existing == null) {
                    val newId = localRepository.insertPurchaseInvoiceAndGetId(rpi.toLocalPurchaseInvoice(0, supLocalId)).toInt()
                    mappingDao.upsert(CloudIdMapping(entityType = "purchase_invoice", localId = newId, cloudId = rpi.id))
                } else {
                    localRepository.updatePurchaseInvoice(rpi.toLocalPurchaseInvoice(existing.id, supLocalId))
                    mappingDao.upsert(CloudIdMapping(entityType = "purchase_invoice", localId = existing.id, cloudId = rpi.id))
                }
            }

            // 7. Expenses
            val remoteExpenses = client.postgrest["pos_expenses"]
                .select { filter { eq("ownerEmail", cleanEmail) } }
                .decodeList<SupaExpense>()
            val existingExpenses = localRepository.allExpenses.first()
            val seenExp = existingExpenses.map { SupabasePosMappers.expenseCloudId(it) }.toMutableSet()
            for (re in remoteExpenses) {
                val mappedId = mappingDao.getLocalId("expense", re.id)
                if (mappedId == null && seenExp.add(re.id)) {
                    localRepository.insertExpense(re.toLocalExpense(0))
                }
            }

            // 8. Sales & Sale Items (NO stock touch!)
            val remoteSales = client.postgrest["pos_sales"]
                .select { filter { eq("ownerEmail", cleanEmail) } }
                .decodeList<SupaSale>()
            val remoteSaleItems = if (remoteSales.isNotEmpty()) {
                client.postgrest["pos_sale_items"]
                    .select { filter { eq("ownerEmail", cleanEmail) } }
                    .decodeList<SupaSaleItem>()
            } else emptyList()
            val itemsBySaleId = remoteSaleItems.groupBy { it.saleId }
            val existingSales = localRepository.allSalesIncludingVoided.first()
            for (rs in remoteSales) {
                val mappedId = mappingDao.getLocalId("sale", rs.id)
                val existing = (if (mappedId != null) existingSales.find { it.id == mappedId } else null)
                    ?: existingSales.find { SupabasePosMappers.saleCloudId(it) == rs.id }
                if (existing == null) {
                    val items = itemsBySaleId[rs.id].orEmpty().map { si ->
                        val localProdId = cloudToLocalProduct[si.productId]?.id
                            ?: mappingDao.getLocalId("product", si.productId)
                            ?: 0
                        si.toLocalSaleItem(0, localProdId)
                    }
                    val newSaleId = localRepository.insertImportedSale(rs.toLocalSale(0), items).toInt()
                    mappingDao.upsert(CloudIdMapping(entityType = "sale", localId = newSaleId, cloudId = rs.id))
                } else {
                    // Si la nube no dice nada (null), se respeta la anulacion local.
                    localRepository.updateSale(
                        rs.toLocalSale(existing.id).copy(
                            anulada = rs.anulada ?: existing.anulada,
                            anuladaMotivo = existing.anuladaMotivo,
                            anuladaAt = existing.anuladaAt,
                            stockDeducido = existing.stockDeducido
                        )
                    )
                    mappingDao.upsert(CloudIdMapping(entityType = "sale", localId = existing.id, cloudId = rs.id))
                }
            }

            // 9. Delivery Notes & Items (NO stock touch!)
            val remoteNotes = client.postgrest["pos_delivery_notes"]
                .select { filter { eq("ownerEmail", cleanEmail) } }
                .decodeList<SupaDeliveryNote>()
            val remoteNoteItems = if (remoteNotes.isNotEmpty()) {
                client.postgrest["pos_delivery_note_items"]
                    .select { filter { eq("ownerEmail", cleanEmail) } }
                    .decodeList<SupaDeliveryNoteItem>()
            } else emptyList()
            val dnItemsByNote = remoteNoteItems.groupBy { it.deliveryNoteId }
            val existingNotes = localRepository.allDeliveryNotes.first()
            for (rdn in remoteNotes) {
                val mappedId = mappingDao.getLocalId("delivery_note", rdn.id)
                val existing = (if (mappedId != null) existingNotes.find { it.id == mappedId } else null)
                    ?: existingNotes.find { SupabasePosMappers.deliveryNoteCloudId(it) == rdn.id }
                if (existing == null) {
                    val newDnId = localRepository.deliveryNoteDao().insertDeliveryNote(rdn.toLocalDeliveryNote(0)).toInt()
                    val items = dnItemsByNote[rdn.id].orEmpty().map { item ->
                        val localProdId = cloudToLocalProduct[item.productId]?.id
                            ?: mappingDao.getLocalId("product", item.productId)
                            ?: 0
                        item.toLocalDeliveryNoteItem(newDnId, localProdId)
                    }
                    if (items.isNotEmpty()) {
                        localRepository.deliveryNoteDao().insertDeliveryNoteItems(items)
                    }
                    mappingDao.upsert(CloudIdMapping(entityType = "delivery_note", localId = newDnId, cloudId = rdn.id))
                } else if (existing.status != rdn.status) {
                    localRepository.deliveryNoteDao().updateStatus(existing.id, rdn.status)
                }
            }

            // 10. Quotes & Items
            val remoteQuotes = client.postgrest["pos_quotes"]
                .select { filter { eq("ownerEmail", cleanEmail) } }
                .decodeList<SupaQuote>()
            val remoteQuoteItems = if (remoteQuotes.isNotEmpty()) {
                client.postgrest["pos_quote_items"]
                    .select { filter { eq("ownerEmail", cleanEmail) } }
                    .decodeList<SupaQuoteItem>()
            } else emptyList()
            val qItemsByQuote = remoteQuoteItems.groupBy { it.quoteId }
            val existingQuotes = localRepository.allQuotes.first()
            for (rq in remoteQuotes) {
                val mappedId = mappingDao.getLocalId("quote", rq.id)
                val existing = (if (mappedId != null) existingQuotes.find { it.id == mappedId } else null)
                    ?: existingQuotes.find { SupabasePosMappers.quoteCloudId(it) == rq.id }
                if (existing == null) {
                    val items = qItemsByQuote[rq.id].orEmpty().map { item ->
                        val localProdId = cloudToLocalProduct[item.productId]?.id
                            ?: mappingDao.getLocalId("product", item.productId)
                            ?: 0
                        item.toLocalQuoteItem(0, localProdId)
                    }
                    val newQId = localRepository.createQuote(rq.toLocalQuote(0), items).toInt()
                    mappingDao.upsert(CloudIdMapping(entityType = "quote", localId = newQId, cloudId = rq.id))
                } else if (existing.status != rq.status) {
                    localRepository.updateQuoteStatus(existing.id, rq.status)
                }
            }

            // 11. Cashea & POS Terminal Records
            val remoteCashea = client.postgrest["pos_cashea_settlements"]
                .select { filter { eq("ownerEmail", cleanEmail) } }
                .decodeList<SupaCasheaSettlement>()
            val existingCashea = localRepository.allCasheaSettlements.first()
            val seenCashea = existingCashea.map { SupabasePosMappers.casheaSettlementCloudId(it) }.toMutableSet()
            for (rcs in remoteCashea) {
                if (seenCashea.add(rcs.id)) {
                    localRepository.insertCasheaSettlement(rcs.toLocalCasheaSettlement(0))
                }
            }

            val remoteTerminal = client.postgrest["pos_terminal_records"]
                .select { filter { eq("ownerEmail", cleanEmail) } }
                .decodeList<SupaTerminalRecord>()
            val existingTerminal = localRepository.allPosTerminalRecords.first()
            val seenTerm = existingTerminal.map { SupabasePosMappers.terminalRecordCloudId(it) }.toMutableSet()
            for (rtr in remoteTerminal) {
                if (seenTerm.add(rtr.id)) {
                    localRepository.insertPosTerminalRecord(rtr.toLocalTerminalRecord(0))
                }
            }

            // 12. Pedidos de la caja (pos_orders / pos_order_items)
            try {
                val remoteOrders = client.postgrest["pos_orders"]
                    .select { filter { eq("ownerEmail", cleanEmail) } }
                    .decodeList<SupaOrder>()
                if (remoteOrders.isNotEmpty()) {
                    val remoteOrderItems = client.postgrest["pos_order_items"]
                        .select { filter { eq("ownerEmail", cleanEmail) } }
                        .decodeList<SupaOrderItem>()
                    val oItemsByOrder = remoteOrderItems.groupBy { it.orderId }
                    val existingOrders = localRepository.allOrders.first()
                    for (ro in remoteOrders) {
                        val existing = existingOrders.find { it.cloudId == ro.id }
                        if (existing == null) {
                            val newId = localRepository.insertOrder(ro.toLocalOrder(0)).toInt()
                            val items = oItemsByOrder[ro.id].orEmpty().map { item ->
                                val localProdId = cloudToLocalProduct[item.productId]?.id
                                    ?: mappingDao.getLocalId("product", item.productId)
                                    ?: 0
                                item.toLocalOrderItem(newId, ro.id, localProdId)
                            }
                            if (items.isNotEmpty()) localRepository.insertOrderItems(items)
                        } else if (ro.updatedAtMs > existing.updatedAtMs) {
                            localRepository.updateOrder(ro.toLocalOrder(existing.id))
                        }
                    }
                }
            } catch (e: Exception) {
                Log.w(TAG, "Pedidos de la caja desde Supabase: ${e.message}")
            }

            true
        } catch (e: Exception) {
            Log.w(TAG, "Error en pullAllFromSupabaseOnce: ${e.message}")
            false
        }
    }

    private suspend fun mergeRemoteProducts(
        remoteProducts: List<SupaProduct>,
        mappingDao: CloudIdMappingDao
    ): Map<String, Product> {
        val localList = localRepository.allProducts.first().toMutableList()
        val cloudToLocal = mutableMapOf<String, Product>()

        // Pass 1: non-combos first
        for (rp in remoteProducts.filter { !it.isCombo }) {
            val mappedId = mappingDao.getLocalId("product", rp.id)
            val existing = (if (mappedId != null) localList.find { it.id == mappedId } else null)
                ?: localList.find {
                    (rp.code.isNotBlank() && it.code.equals(rp.code, true)) ||
                        it.name.equals(rp.name, true)
                }
            val localProd = if (existing == null) {
                val id = localRepository.insertProductAndGetId(rp.toLocalProduct(null, rp.comboItemsJson)).toInt()
                val inserted = rp.toLocalProduct(null, rp.comboItemsJson).copy(id = id)
                localList.add(inserted)
                inserted
            } else {
                // Rule: server NEVER overwrites local stock on existing product!
                val updated = rp.toLocalProduct(existing, rp.comboItemsJson)
                localRepository.updateProduct(updated)
                val idx = localList.indexOfFirst { it.id == existing.id }
                if (idx >= 0) localList[idx] = updated
                updated
            }
            cloudToLocal[rp.id] = localProd
            mappingDao.upsert(CloudIdMapping(entityType = "product", localId = localProd.id, cloudId = rp.id))
        }

        val byNameLower = localList.associateBy { it.name.trim().lowercase() }
        // Pass 2: combos with resolved local component IDs
        for (rp in remoteProducts.filter { it.isCombo }) {
            val mappedId = mappingDao.getLocalId("product", rp.id)
            val existing = (if (mappedId != null) localList.find { it.id == mappedId } else null)
                ?: localList.find {
                    (rp.code.isNotBlank() && it.code.equals(rp.code, true)) ||
                        it.name.equals(rp.name, true)
                }
            val localComboJson = SupabasePosMappers.resolveComboItemsFromCloud(
                cloudComboJson = rp.comboItemsJson,
                catalogByCloudId = cloudToLocal,
                catalogByNameLower = byNameLower
            )
            val localProd = if (existing == null) {
                val insertedBase = rp.toLocalProduct(null, localComboJson)
                val id = localRepository.insertProductAndGetId(insertedBase).toInt()
                val inserted = insertedBase.copy(id = id)
                localList.add(inserted)
                inserted
            } else {
                val updated = rp.toLocalProduct(existing, localComboJson.ifBlank { existing.comboItemsJson })
                localRepository.updateProduct(updated)
                updated
            }
            cloudToLocal[rp.id] = localProd
            mappingDao.upsert(CloudIdMapping(entityType = "product", localId = localProd.id, cloudId = rp.id))
        }
        return cloudToLocal
    }

    /**
     * Subscribes to per-table `supabase.realtime` channels filtered by `ownerEmail`.
     * Replaces all 5-second and 30-second REST pollers.
     */
    fun startRealtimeSubscriptions(
        client: SupabaseClient,
        ownerEmail: String,
        scope: CoroutineScope,
        onRemoteSaleOrItemArrived: suspend () -> Unit = {}
    ) {
        val cleanEmail = ownerEmail.trim().lowercase()
        if (cleanEmail.isBlank()) return

        scope.launch {
            stopRealtimeSubscriptions(client)
            var suscritas = 0
            for (tableName in REALTIME_TABLES) {
                try {
                    val channel = client.channel("pos_rt_$tableName")
                    val flow = channel.postgresChangeFlow<PostgresAction>(schema = "public") {
                        table = tableName
                        filter("ownerEmail", FilterOperator.EQ, cleanEmail)
                    }
                    val job = flow.onEach { action ->
                        handleRealtimeEvent(tableName, action, cleanEmail, onRemoteSaleOrItemArrived)
                    }.launchIn(scope)
                    realtimeJobs.add(job)
                    channel.subscribe()
                    activeChannels.add(channel)
                    suscritas++
                } catch (e: Exception) {
                    Log.w(TAG, "No se pudo suscribir a la tabla $tableName: ${e.message}")
                }
            }
            Log.i(TAG, "Suscripciones Realtime: $suscritas/${REALTIME_TABLES.size} tablas ($cleanEmail).")
        }
    }

    suspend fun stopRealtimeSubscriptions(client: SupabaseClient?) {
        realtimeJobs.forEach { it.cancel() }
        realtimeJobs.clear()
        val toRemove = activeChannels.toList()
        activeChannels.clear()
        if (client != null) {
            for (ch in toRemove) {
                try {
                    client.realtime.removeChannel(ch)
                } catch (_: Exception) {}
            }
        }
    }

    private suspend fun handleRealtimeEvent(
        tableName: String,
        action: PostgresAction,
        ownerEmail: String,
        onRemoteSaleOrItemArrived: suspend () -> Unit
    ) {
        val mappingDao = localRepository.cloudIdMappingDao()
        try {
            when (tableName) {
                "pos_products" -> when (action) {
                    is PostgresAction.Insert -> {
                        val rp = action.decodeRecord<SupaProduct>()
                        mergeRemoteProducts(listOf(rp), mappingDao)
                    }
                    is PostgresAction.Update -> {
                        val rp = action.decodeRecord<SupaProduct>()
                        mergeRemoteProducts(listOf(rp), mappingDao)
                    }
                    is PostgresAction.Delete -> {
                        val oldId = action.oldRecord["id"]?.toString()?.trim('"') ?: return
                        val localId = mappingDao.getLocalId("product", oldId)
                        if (localId != null) {
                            localRepository.deleteProduct(localId)
                            mappingDao.deleteByLocalId("product", localId)
                        }
                    }
                    else -> Unit
                }
                "pos_customers" -> if (action is PostgresAction.Insert || action is PostgresAction.Update) {
                    val rc = if (action is PostgresAction.Insert) action.decodeRecord<SupaCustomer>() else (action as PostgresAction.Update).decodeRecord<SupaCustomer>()
                    val mappedId = mappingDao.getLocalId("customer", rc.id)
                    val existing = if (mappedId != null) localRepository.getCustomerById(mappedId) else null
                    val saved = localRepository.upsertCustomer(rc.toLocalCustomer(existing?.id ?: 0))
                    mappingDao.upsert(CloudIdMapping(entityType = "customer", localId = saved.id, cloudId = rc.id))
                }
                "pos_suppliers" -> if (action is PostgresAction.Insert || action is PostgresAction.Update) {
                    val rs = if (action is PostgresAction.Insert) action.decodeRecord<SupaSupplier>() else (action as PostgresAction.Update).decodeRecord<SupaSupplier>()
                    val mappedId = mappingDao.getLocalId("supplier", rs.id)
                    val existing = if (mappedId != null) localRepository.getSupplierById(mappedId) else null
                    val saved = localRepository.upsertSupplier(rs.toLocalSupplier(existing?.id ?: 0))
                    mappingDao.upsert(CloudIdMapping(entityType = "supplier", localId = saved.id, cloudId = rs.id))
                }
                "pos_sales" -> if (action is PostgresAction.Insert || action is PostgresAction.Update) {
                    val rs = if (action is PostgresAction.Insert) action.decodeRecord<SupaSale>() else (action as PostgresAction.Update).decodeRecord<SupaSale>()
                    if (rs.createdByDevice != localRepository.prefs.deviceUniqueId) {
                        val mappedId = mappingDao.getLocalId("sale", rs.id)
                        val existing = if (mappedId != null) localRepository.getSaleById(mappedId)
                        else localRepository.allSalesIncludingVoided.first().find { SupabasePosMappers.saleCloudId(it) == rs.id }
                        if (existing == null) {
                            val newId = localRepository.insertImportedSale(rs.toLocalSale(0), emptyList()).toInt()
                            mappingDao.upsert(CloudIdMapping(entityType = "sale", localId = newId, cloudId = rs.id))
                            onRemoteSaleOrItemArrived()
                        } else {
                            localRepository.updateSale(
                                rs.toLocalSale(existing.id).copy(
                                    anulada = rs.anulada ?: existing.anulada,
                                    anuladaMotivo = existing.anuladaMotivo,
                                    anuladaAt = existing.anuladaAt,
                                    stockDeducido = existing.stockDeducido
                                )
                            )
                        }
                    }
                }
                "pos_sale_items" -> if (action is PostgresAction.Insert) {
                    val rsi = action.decodeRecord<SupaSaleItem>()
                    val saleLocalId = mappingDao.getLocalId("sale", rsi.saleId) ?: return
                    val currentItems = localRepository.getItemsForSaleDirect(saleLocalId)
                    val prodLocalId = mappingDao.getLocalId("product", rsi.productId) ?: 0
                    if (currentItems.none { it.productId == prodLocalId && it.productName == rsi.productName && kotlin.math.abs(it.quantity - rsi.quantity) < 1e-4 }) {
                        localRepository.insertSaleItems(listOf(rsi.toLocalSaleItem(saleLocalId, prodLocalId)))
                    }
                }
                "pos_expenses" -> if (action is PostgresAction.Insert) {
                    val re = action.decodeRecord<SupaExpense>()
                    val existing = localRepository.allExpenses.first()
                    if (existing.none { SupabasePosMappers.expenseCloudId(it) == re.id }) {
                        localRepository.insertExpense(re.toLocalExpense(0))
                    }
                } else if (action is PostgresAction.Delete) {
                    val oldId = action.oldRecord["id"]?.toString()?.trim('"') ?: return
                    val match = localRepository.allExpenses.first().find { SupabasePosMappers.expenseCloudId(it) == oldId }
                    if (match != null) localRepository.deleteExpenseById(match.id)
                }
                "pos_purchase_invoices" -> if (action is PostgresAction.Insert || action is PostgresAction.Update) {
                    val rpi = if (action is PostgresAction.Insert) action.decodeRecord<SupaPurchaseInvoice>() else (action as PostgresAction.Update).decodeRecord<SupaPurchaseInvoice>()
                    val existing = localRepository.allPurchaseInvoices.first().find { SupabasePosMappers.purchaseInvoiceCloudId(it) == rpi.id }
                    val supLocalId = mappingDao.getLocalId("supplier", rpi.supplierId) ?: existing?.supplierId ?: 0
                    if (existing == null) {
                        val id = localRepository.insertPurchaseInvoiceAndGetId(rpi.toLocalPurchaseInvoice(0, supLocalId)).toInt()
                        mappingDao.upsert(CloudIdMapping(entityType = "purchase_invoice", localId = id, cloudId = rpi.id))
                    } else {
                        localRepository.updatePurchaseInvoice(rpi.toLocalPurchaseInvoice(existing.id, supLocalId))
                    }
                }
                "pos_users" -> if (action is PostgresAction.Insert || action is PostgresAction.Update) {
                    val ru = if (action is PostgresAction.Insert) action.decodeRecord<SupaPosUser>() else (action as PostgresAction.Update).decodeRecord<SupaPosUser>()
                    val existing = localRepository.getUserByUsername(ru.username)
                    if (existing == null) localRepository.insertUser(ru.toLocalUser(0))
                    else localRepository.updateUser(ru.toLocalUser(existing.id))
                } else if (action is PostgresAction.Delete) {
                    val oldId = action.oldRecord["id"]?.toString()?.trim('"') ?: return
                    val user = localRepository.allUsers.first().find { SupabasePosMappers.userCloudId(it.username) == oldId }
                    if (user != null) localRepository.deleteUser(user)
                }
                "pos_delivery_notes" -> if (action is PostgresAction.Insert || action is PostgresAction.Update) {
                    val rdn = if (action is PostgresAction.Insert) action.decodeRecord<SupaDeliveryNote>() else (action as PostgresAction.Update).decodeRecord<SupaDeliveryNote>()
                    val existing = localRepository.allDeliveryNotes.first().find { SupabasePosMappers.deliveryNoteCloudId(it) == rdn.id }
                    if (existing == null) {
                        val id = localRepository.deliveryNoteDao().insertDeliveryNote(rdn.toLocalDeliveryNote(0)).toInt()
                        mappingDao.upsert(CloudIdMapping(entityType = "delivery_note", localId = id, cloudId = rdn.id))
                    } else if (existing.status != rdn.status) {
                        localRepository.deliveryNoteDao().updateStatus(existing.id, rdn.status)
                    }
                }
                "pos_delivery_note_items" -> if (action is PostgresAction.Insert) {
                    val item = action.decodeRecord<SupaDeliveryNoteItem>()
                    val dnId = mappingDao.getLocalId("delivery_note", item.deliveryNoteId) ?: return
                    val prodId = mappingDao.getLocalId("product", item.productId) ?: 0
                    val current = localRepository.getItemsForDeliveryNoteDirect(dnId)
                    if (current.none { it.productId == prodId && it.productName == item.productName }) {
                        localRepository.deliveryNoteDao().insertDeliveryNoteItems(listOf(item.toLocalDeliveryNoteItem(dnId, prodId)))
                    }
                }
                "pos_quotes" -> if (action is PostgresAction.Insert || action is PostgresAction.Update) {
                    val rq = if (action is PostgresAction.Insert) action.decodeRecord<SupaQuote>() else (action as PostgresAction.Update).decodeRecord<SupaQuote>()
                    val existing = localRepository.allQuotes.first().find { SupabasePosMappers.quoteCloudId(it) == rq.id }
                    if (existing == null) {
                        val id = localRepository.createQuote(rq.toLocalQuote(0), emptyList()).toInt()
                        mappingDao.upsert(CloudIdMapping(entityType = "quote", localId = id, cloudId = rq.id))
                    } else if (existing.status != rq.status) {
                        localRepository.updateQuoteStatus(existing.id, rq.status)
                    }
                } else if (action is PostgresAction.Delete) {
                    val oldId = action.oldRecord["id"]?.toString()?.trim('"') ?: return
                    val existing = localRepository.allQuotes.first().find { SupabasePosMappers.quoteCloudId(it) == oldId }
                    if (existing != null) localRepository.deleteQuote(existing.id)
                }
                "pos_orders" -> if (action is PostgresAction.Insert || action is PostgresAction.Update) {
                    val ro = if (action is PostgresAction.Insert) action.decodeRecord<SupaOrder>() else (action as PostgresAction.Update).decodeRecord<SupaOrder>()
                    val existing = localRepository.allOrders.first().find { it.cloudId == ro.id }
                    if (existing == null) {
                        localRepository.insertOrder(ro.toLocalOrder(0))
                    } else if (ro.updatedAtMs > existing.updatedAtMs) {
                        localRepository.updateOrder(ro.toLocalOrder(existing.id))
                    }
                }
                "pos_order_items" -> if (action is PostgresAction.Insert) {
                    val item = action.decodeRecord<SupaOrderItem>()
                    val orderLocalId = localRepository.allOrders.first().find { it.cloudId == item.orderId }?.id ?: return
                    val prodId = mappingDao.getLocalId("product", item.productId) ?: 0
                    val current = localRepository.getItemsByOrderCloudId(item.orderId)
                    if (current.none { it.cloudId == item.id }) {
                        localRepository.insertOrderItems(listOf(item.toLocalOrderItem(orderLocalId, item.orderId, prodId)))
                    }
                }
                "pos_quote_items" -> if (action is PostgresAction.Insert) {
                    val item = action.decodeRecord<SupaQuoteItem>()
                    val qId = mappingDao.getLocalId("quote", item.quoteId) ?: return
                    val prodId = mappingDao.getLocalId("product", item.productId) ?: 0
                    val current = localRepository.getItemsForQuoteDirect(qId)
                    if (current.none { it.productId == prodId && it.productName == item.productName }) {
                        localRepository.quoteDao().insertQuoteItems(listOf(item.toLocalQuoteItem(qId, prodId)))
                    }
                }
                "pos_cashea_settlements" -> if (action is PostgresAction.Insert) {
                    val rcs = action.decodeRecord<SupaCasheaSettlement>()
                    val existing = localRepository.allCasheaSettlements.first()
                    if (existing.none { SupabasePosMappers.casheaSettlementCloudId(it) == rcs.id }) {
                        localRepository.insertCasheaSettlement(rcs.toLocalCasheaSettlement(0))
                    }
                } else if (action is PostgresAction.Delete) {
                    val oldId = action.oldRecord["id"]?.toString()?.trim('"') ?: return
                    val existing = localRepository.allCasheaSettlements.first().find { SupabasePosMappers.casheaSettlementCloudId(it) == oldId }
                    if (existing != null) localRepository.deleteCasheaSettlementById(existing.id)
                }
                "pos_terminal_records" -> if (action is PostgresAction.Insert || action is PostgresAction.Update) {
                    val rtr = if (action is PostgresAction.Insert) action.decodeRecord<SupaTerminalRecord>() else (action as PostgresAction.Update).decodeRecord<SupaTerminalRecord>()
                    val existing = localRepository.allPosTerminalRecords.first().find { SupabasePosMappers.terminalRecordCloudId(it) == rtr.id }
                    if (existing == null) {
                        localRepository.insertPosTerminalRecord(rtr.toLocalTerminalRecord(0))
                    } else {
                        localRepository.updatePosTerminalRecord(rtr.toLocalTerminalRecord(existing.id))
                    }
                } else if (action is PostgresAction.Delete) {
                    val oldId = action.oldRecord["id"]?.toString()?.trim('"') ?: return
                    val existing = localRepository.allPosTerminalRecords.first().find { SupabasePosMappers.terminalRecordCloudId(it) == oldId }
                    if (existing != null) localRepository.deletePosTerminalRecordById(existing.id)
                }
                "pos_company_profiles" -> if (action is PostgresAction.Insert || action is PostgresAction.Update) {
                    val p = if (action is PostgresAction.Insert) action.decodeRecord<SupaCompanyProfile>() else (action as PostgresAction.Update).decodeRecord<SupaCompanyProfile>()
                    if (p.ownerEmail.equals(ownerEmail, true)) {
                        val tasaRemota = p.bcvRate ?: 0.0
                        if (tasaRemota > 1.0) localRepository.prefs.lastBcvRate = tasaRemota.toFloat()
                        localRepository.prefs.isMinProfitMarginEnabled = p.minProfitMarginEnabled
                        if (p.minProfitMarginPercent > 0.0) localRepository.prefs.minProfitMarginPercent = p.minProfitMarginPercent.toFloat()
                        localRepository.prefs.isCashRegisterCommissionEnabled = p.cashRegisterCommissionEnabled
                        localRepository.prefs.commissionEnabledRegisters = p.commissionEnabledRegisters
                    }
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "Error procesando evento Realtime ($tableName): ${e.message}")
        }
    }

    /**
     * Trae solo ventas y sus renglones. Se usa como red de seguridad cada 45 s y al volver a
     * primer plano: si un evento de Realtime no llega, la caja se pone al dia igual.
     */
    suspend fun pullSalesOnly(client: SupabaseClient, ownerEmail: String): Boolean = pullMutex.withLock {
        val cleanEmail = ownerEmail.trim().lowercase()
        if (cleanEmail.isBlank()) return@withLock false
        return@withLock try {
            val mappingDao = localRepository.cloudIdMappingDao()
            val remoteSales = client.postgrest["pos_sales"]
                .select { filter { eq("ownerEmail", cleanEmail) } }
                .decodeList<SupaSale>()
            val remoteItems = if (remoteSales.isNotEmpty()) {
                client.postgrest["pos_sale_items"]
                    .select { filter { eq("ownerEmail", cleanEmail) } }
                    .decodeList<SupaSaleItem>()
            } else emptyList()
            val itemsBySale = remoteItems.groupBy { it.saleId }
            val existingSales = localRepository.allSalesIncludingVoided.first()
            for (rs in remoteSales) {
                val mappedId = mappingDao.getLocalId("sale", rs.id)
                val existing = (if (mappedId != null) existingSales.find { it.id == mappedId } else null)
                    ?: existingSales.find { SupabasePosMappers.saleCloudId(it) == rs.id }
                if (existing == null) {
                    val items = itemsBySale[rs.id].orEmpty().map { si ->
                        val prodLocalId = mappingDao.getLocalId("product", si.productId) ?: 0
                        si.toLocalSaleItem(0, prodLocalId)
                    }
                    val newId = localRepository.insertImportedSale(rs.toLocalSale(0), items).toInt()
                    mappingDao.upsert(CloudIdMapping(entityType = "sale", localId = newId, cloudId = rs.id))
                } else if (localRepository.getItemsForSaleDirect(existing.id).isEmpty()) {
                    val items = itemsBySale[rs.id].orEmpty().map { si ->
                        val prodLocalId = mappingDao.getLocalId("product", si.productId) ?: 0
                        si.toLocalSaleItem(existing.id, prodLocalId)
                    }
                    if (items.isNotEmpty()) localRepository.insertSaleItems(items)
                }
            }
            true
        } catch (e: Exception) {
            Log.w(TAG, "Pull de ventas fallo: ${e.message}")
            false
        }
    }
}
