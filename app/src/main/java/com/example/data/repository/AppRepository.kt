package com.example.data.repository

import com.example.data.local.AppDatabase
import com.example.data.local.CasheaSettlement
import com.example.data.local.Customer
import com.example.data.local.DeliveryNote
import com.example.data.local.DeliveryNoteItem
import com.example.data.local.Expense
import com.example.data.local.HeldSale
import com.example.data.local.HeldSaleItem
import com.example.data.local.Order
import com.example.data.local.OrderItem
import com.example.data.local.PosTerminalRecord
import com.example.data.local.PreferencesManager
import com.example.data.local.Product
import com.example.data.local.Quote
import com.example.data.local.QuoteItem
import com.example.data.local.Sale
import com.example.data.local.SaleItem
import com.example.data.local.Supplier
import com.example.data.local.PurchaseInvoice
import com.example.data.local.User
import com.example.data.remote.RetrofitClient
import androidx.room.withTransaction
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.Locale

class AppRepository(
    private val database: AppDatabase,
    val prefs: PreferencesManager
) {
    // Users
    val allUsers: Flow<List<User>> = database.userDao().getAllUsers()
    suspend fun insertUser(user: User) = database.userDao().insertUser(user)
    suspend fun updateUser(user: User) = database.userDao().updateUser(user)
    suspend fun deleteUser(user: User) = database.userDao().deleteUser(user)
    suspend fun getUserById(id: Int) = database.userDao().getUserById(id)
    suspend fun getUserByUsername(username: String) = database.userDao().getUserByUsername(username)
    suspend fun getUsersCount() = database.userDao().getUsersCount()

    // Orders (Pedidios module)
    val allOrders: Flow<List<Order>> = database.orderDao().getAllOrders()
    val allOrderItems: Flow<List<OrderItem>> = database.orderDao().getAllOrderItems()
    suspend fun getAllOrdersList(): List<Order> = database.orderDao().getAllOrdersList()
    suspend fun getOrderByCloudId(cloudId: String): Order? = database.orderDao().getOrderByCloudId(cloudId)
    suspend fun getOrderById(id: Int): Order? = database.orderDao().getOrderById(id)
    suspend fun getOrderBySaleCloudId(saleCloudId: String): Order? = database.orderDao().getOrderBySaleCloudId(saleCloudId)
    suspend fun getOrderBySaleLocalId(saleLocalId: Int): Order? = database.orderDao().getOrderBySaleLocalId(saleLocalId)
    suspend fun getMaxOrderNumber(): Int = database.orderDao().getMaxOrderNumber()
    suspend fun getItemsByOrderCloudId(orderCloudId: String): List<OrderItem> = database.orderDao().getItemsByOrderCloudId(orderCloudId)
    suspend fun getItemsByOrderLocalId(orderLocalId: Int): List<OrderItem> = database.orderDao().getItemsByOrderLocalId(orderLocalId)
    suspend fun insertOrder(order: Order): Long = database.orderDao().insertOrder(order)
    suspend fun updateOrder(order: Order) = database.orderDao().updateOrder(order)
    suspend fun insertOrderItems(items: List<OrderItem>) = database.orderDao().insertOrderItems(items)
    suspend fun deleteItemsByOrderCloudId(orderCloudId: String) = database.orderDao().deleteItemsByOrderCloudId(orderCloudId)
    suspend fun deleteItemsByOrderLocalId(orderLocalId: Int) = database.orderDao().deleteItemsByOrderLocalId(orderLocalId)

    // Suppliers
    val allSuppliers: Flow<List<Supplier>> = database.supplierDao().getAllSuppliers()
    suspend fun insertSupplier(supplier: Supplier) = database.supplierDao().insertSupplier(supplier)
    suspend fun insertSupplierAndGetId(supplier: Supplier): Long = database.supplierDao().insertSupplierAndGetId(supplier)
    suspend fun getSupplierById(id: Int): Supplier? = database.supplierDao().getSupplierById(id)

    // Purchase Invoices
    val allPurchaseInvoices: Flow<List<PurchaseInvoice>> = database.purchaseInvoiceDao().getAllInvoices()
    suspend fun insertPurchaseInvoice(invoice: PurchaseInvoice) = database.purchaseInvoiceDao().insertInvoice(invoice)
    suspend fun updatePurchaseInvoice(invoice: PurchaseInvoice) = database.purchaseInvoiceDao().updateInvoice(invoice)
    suspend fun updatePurchaseInvoicePayment(id: Int, isPaid: Boolean, paidTimestamp: Long, notes: String = "") =
        database.purchaseInvoiceDao().updatePaymentStatus(id, isPaid, paidTimestamp, notes)
    suspend fun updatePurchaseInvoiceWithholding(id: Int, voucherNumber: String, status: String) =
        database.purchaseInvoiceDao().updateWithholding(id, voucherNumber, status)
    suspend fun deletePurchaseInvoice(id: Int) = database.purchaseInvoiceDao().deleteInvoiceById(id)
    suspend fun getPurchaseInvoiceById(id: Int) = database.purchaseInvoiceDao().getInvoiceById(id)

    // Products
    val allProducts: Flow<List<Product>> = database.productDao().getAllProducts()
    fun searchProducts(query: String) = database.productDao().searchProducts(query)
    suspend fun getProductById(id: Int) = database.productDao().getProductById(id)
    suspend fun insertProduct(product: Product) = database.productDao().insertProduct(product)
    suspend fun insertProductAndGetId(product: Product): Long = database.productDao().insertProductAndGetId(product)
    suspend fun insertProducts(products: List<Product>) = database.productDao().insertProducts(products)
    suspend fun updateProduct(product: Product) = database.productDao().updateProduct(product)
    suspend fun deleteProduct(id: Int) = database.productDao().deleteProductById(id)
    suspend fun deleteAllProducts() = database.productDao().deleteAllProducts()
    suspend fun getProductByCode(code: String) = database.productDao().getProductByCode(code)
    suspend fun getProductByName(name: String) = database.productDao().getProductByName(name)
    suspend fun getCustomerById(id: Int) = database.customerDao().getCustomerById(id)
    suspend fun insertPurchaseInvoiceAndGetId(invoice: PurchaseInvoice): Long = database.purchaseInvoiceDao().insertInvoiceAndGetId(invoice)
    fun pendingWriteDao() = database.pendingWriteDao()
    fun cloudIdMappingDao() = database.cloudIdMappingDao()
    suspend fun <T> withDbTransaction(block: suspend () -> T): T = database.withTransaction { block() }
    fun deliveryNoteDao() = database.deliveryNoteDao()
    fun quoteDao() = database.quoteDao()

    // Customers
    val allCustomers: Flow<List<Customer>> = database.customerDao().getAllCustomers()
    suspend fun getCustomerByDocument(doc: String) = database.customerDao().getCustomerByDocument(doc)
    suspend fun insertCustomer(customer: Customer) = database.customerDao().insertCustomer(customer)
    suspend fun deleteCustomer(id: Int) = database.customerDao().deleteCustomerById(id)
    suspend fun deleteSupplier(id: Int) = database.supplierDao().deleteSupplierById(id)
    suspend fun updateSupplier(supplier: Supplier) = database.supplierDao().updateSupplier(supplier)
    suspend fun getPurchaseInvoicesForSupplier(supplierId: Int): List<PurchaseInvoice> =
        allPurchaseInvoices.firstOrNull().orEmpty().filter { it.supplierId == supplierId }

    suspend fun upsertCustomer(customer: Customer): Customer {
        val existing = database.customerDao().findExisting(customer.documentId, customer.name)
        return if (existing == null) {
            customer.copy(id = database.customerDao().insertCustomer(customer.copy(id = 0)).toInt())
        } else {
            customer.copy(id = existing.id).also { database.customerDao().insertCustomer(it) }
        }
    }

    suspend fun upsertSupplier(supplier: Supplier): Supplier {
        val existing = database.supplierDao().findExisting(supplier.documentId, supplier.name)
        return if (existing == null) {
            supplier.copy(id = database.supplierDao().insertSupplierAndGetId(supplier.copy(id = 0)).toInt())
        } else {
            supplier.copy(id = existing.id).also { database.supplierDao().updateSupplier(it) }
        }
    }

    suspend fun dedupeCustomersAndSuppliers() {
        database.customerDao().dedupeCustomers()
        database.supplierDao().dedupeSuppliers()
    }

    // Sales
    val allSales: Flow<List<Sale>> = database.saleDao().getAllSales()
    /** Incluye las ventas anuladas: sirve para respaldos, migraciones y para la lista de facturas. */
    val allSalesIncludingVoided: Flow<List<Sale>> = database.saleDao().getAllSalesIncludingVoided()
    val allSaleItems: Flow<List<SaleItem>> = database.saleDao().getAllSaleItems()
    val allCreditSales: Flow<List<Sale>> = database.saleDao().getCreditSales()
    fun getItemsForSale(saleId: Int) = database.saleDao().getItemsForSale(saleId)
    suspend fun getItemsForSaleDirect(saleId: Int) = database.saleDao().getItemsForSaleDirect(saleId)
    fun getItemsForSales(saleIds: List<Int>) = database.saleDao().getItemsForSales(saleIds)
    suspend fun getSaleById(saleId: Int): Sale? = database.saleDao().getSaleById(saleId)
    suspend fun updateSale(sale: Sale) = database.saleDao().updateSale(sale)
    suspend fun insertSale(sale: Sale): Long = database.saleDao().insertSale(sale)
    suspend fun insertSaleItems(items: List<SaleItem>) = database.saleDao().insertSaleItems(items)
    suspend fun updateCreditPayment(saleId: Int, isPaid: Boolean, paidAmount: Double, notes: String = "") =
        database.saleDao().updateCreditPayment(saleId, isPaid, paidAmount, notes)
    suspend fun updateSaleWithholding(saleId: Int, voucherNumber: String, status: String) =
        database.saleDao().updateWithholding(saleId, voucherNumber, status)
    suspend fun getPendingFiscalSales(): List<Sale> = database.saleDao().getPendingFiscalSales()

    /** Pendientes mas las marcadas FALLIDA, para el reintento manual desde Facturas y Ajustes. */
    suspend fun getFiscalSalesToRetry(): List<Sale> = database.saleDao().getFiscalSalesToRetry()

    private val fiscalNumberMutex = Mutex()

    suspend fun assignFiscalNumber(saleId: Int): String = fiscalNumberMutex.withLock {
        database.withTransaction {
            val sale = database.saleDao().getSaleById(saleId) ?: return@withTransaction ""
            if (sale.fiscalDocNumber.isNotBlank()) return@withTransaction sale.fiscalDocNumber
            val intento = prefs.fiscalNextNumber.takeIf { it > 0 } ?: 1
            prefs.fiscalNextNumber = intento + 1
            val numero = String.format(Locale.US, "%08d", intento)
            database.saleDao().updateSale(sale.copy(fiscalDocNumber = numero, fiscalStatus = "PENDIENTE"))
            numero
        }
    }

    suspend fun processSale(sale: Sale, items: List<SaleItem>) {
        processSaleAndGetId(sale, items)
    }

    /**
     * [preDeductedQuantities] son las cantidades que ya salieron del inventario antes de esta venta
     * (por ejemplo, las de una nota de entrega que se esta facturando). Solo se descuenta el resto.
     */
    suspend fun processSaleAndGetId(
        sale: Sale,
        items: List<SaleItem>,
        preDeductedQuantities: Map<Int, Double> = emptyMap()
    ): Long {
        val saleId = database.saleDao().insertSale(sale)
        val itemsWithId = items.map { it.copy(saleId = saleId.toInt()) }
        database.saleDao().insertSaleItems(itemsWithId)

        // Deduct inventory
        // Se guarda exactamente cuanto se le quito a cada producto para que una anulacion
        // devuelva al inventario solo esa cantidad (una venta que viene de una nota de entrega
        // ya tenia descontado el resto).
        val descontado = mutableMapOf<Int, Double>()
        for (item in items) {
            val alreadyDeducted = preDeductedQuantities[item.productId] ?: 0.0
            val qtyToDeduct = (item.quantity - alreadyDeducted).coerceAtLeast(0.0)
            if (qtyToDeduct <= 0.0001) continue
            val product = database.productDao().getProductById(item.productId)
            if (product != null && !product.isRecipe) {
                if (product.isCombo) {
                    val components = product.getComboComponents()
                    for (comp in components) {
                        val subProduct = database.productDao().getProductById(comp.productId)
                        if (subProduct != null && !subProduct.isRecipe) {
                            val comboQtyToDeduct = comp.quantity * qtyToDeduct
                            val newStock = maxOf(0.0, subProduct.stock - comboQtyToDeduct)
                            database.productDao().updateProduct(subProduct.copy(stock = newStock))
                            descontado[subProduct.id] = (descontado[subProduct.id] ?: 0.0) + comboQtyToDeduct
                        }
                    }
                } else {
                    database.productDao().updateProduct(product.copy(stock = maxOf(0.0, product.stock - qtyToDeduct)))
                    descontado[product.id] = (descontado[product.id] ?: 0.0) + qtyToDeduct
                }
            }
        }
        if (descontado.isNotEmpty()) {
            database.saleDao().updateStockDeducido(
                saleId.toInt(),
                descontado.entries.joinToString(";") { "${it.key}:${it.value}" }
            )
        }
        return saleId
    }

    /**
     * Anula una venta: la deja registrada con su motivo (no se borra, para no romper la
     * numeracion fiscal) y devuelve al inventario lo que esa venta habia descontado.
     * Las ventas viejas no tienen registrado el detalle descontado; en ese caso se usa la
     * cantidad de la venta solo si [restoreStockFromItems] es true.
     */
    suspend fun voidSale(saleId: Int, motivo: String, restoreStockFromItems: Boolean = true): Boolean =
        database.withTransaction {
            val sale = database.saleDao().getSaleById(saleId) ?: return@withTransaction false
            if (sale.anulada) return@withTransaction false
            val aDevolver = if (sale.stockDeducido.isNotBlank()) {
                sale.stockDeducido.split(";").mapNotNull { par ->
                    val partes = par.split(":")
                    val pid = partes.getOrNull(0)?.toIntOrNull() ?: return@mapNotNull null
                    val qty = partes.getOrNull(1)?.toDoubleOrNull() ?: return@mapNotNull null
                    pid to qty
                }.toMap()
            } else if (restoreStockFromItems) {
                database.saleDao().getItemsForSaleDirect(saleId).associate { it.productId to it.quantity }
            } else {
                emptyMap()
            }
            for ((productId, qty) in aDevolver) {
                if (qty <= 0.0001) continue
                val product = database.productDao().getProductById(productId) ?: continue
                if (product.isRecipe) continue
                database.productDao().updateProduct(product.copy(stock = product.stock + qty))
            }
            database.saleDao().voidSale(saleId, motivo.trim(), System.currentTimeMillis())
            true
        }

    suspend fun insertImportedSale(sale: Sale, items: List<SaleItem>): Long {
        return database.withTransaction {
            val saleId = database.saleDao().insertSale(sale)
            val itemsWithId = items.map { it.copy(saleId = saleId.toInt()) }
            database.saleDao().insertSaleItems(itemsWithId)
            saleId
        }
    }

    // Held Sales (Facturas en Espera / Guardadas)
    val allHeldSales: Flow<List<HeldSale>> = database.heldSaleDao().getAllHeldSales()
    fun getItemsForHeldSale(heldSaleId: Int) = database.heldSaleDao().getItemsForHeldSale(heldSaleId)
    suspend fun getItemsForHeldSaleDirect(heldSaleId: Int) = database.heldSaleDao().getItemsForHeldSaleDirect(heldSaleId)

    suspend fun saveHeldSale(heldSale: HeldSale, items: List<HeldSaleItem>): Long {
        val heldSaleId = database.heldSaleDao().insertHeldSale(heldSale)
        val itemsWithId = items.map { it.copy(heldSaleId = heldSaleId.toInt()) }
        database.heldSaleDao().insertHeldSaleItems(itemsWithId)
        return heldSaleId
    }

    suspend fun deleteHeldSale(heldSaleId: Int) {
        database.heldSaleDao().deleteHeldSaleWithItems(heldSaleId)
    }

    // Delivery Notes (Notas de Entrega sin Facturar)
    val allDeliveryNotes: Flow<List<DeliveryNote>> = database.deliveryNoteDao().getAllDeliveryNotes()
    fun getItemsForDeliveryNote(noteId: Int) = database.deliveryNoteDao().getItemsForDeliveryNote(noteId)
    suspend fun getItemsForDeliveryNoteDirect(noteId: Int) = database.deliveryNoteDao().getItemsForDeliveryNoteDirect(noteId)
    suspend fun getDeliveryNoteById(noteId: Int) = database.deliveryNoteDao().getDeliveryNoteById(noteId)

    suspend fun getNextDeliveryNoteNumber(): String {
        val count = database.deliveryNoteDao().getDeliveryNotesCount()
        return "NE-${String.format("%05d", count + 1)}"
    }

    suspend fun processDeliveryNote(note: DeliveryNote, items: List<DeliveryNoteItem>): Long {
        val noteId = database.deliveryNoteDao().insertDeliveryNote(note)
        val itemsWithId = items.map { it.copy(deliveryNoteId = noteId.toInt()) }
        database.deliveryNoteDao().insertDeliveryNoteItems(itemsWithId)

        // Deduct inventory for delivered goods
        for (item in items) {
            val product = database.productDao().getProductById(item.productId)
            if (product != null && !product.isRecipe) {
                if (product.isCombo) {
                    val components = product.getComboComponents()
                    for (comp in components) {
                        val subProduct = database.productDao().getProductById(comp.productId)
                        if (subProduct != null && !subProduct.isRecipe) {
                            val qtyToDeduct = comp.quantity * item.quantity
                            val newStock = maxOf(0.0, subProduct.stock - qtyToDeduct)
                            database.productDao().updateProduct(subProduct.copy(stock = newStock))
                        }
                    }
                } else {
                    database.productDao().updateProduct(product.copy(stock = maxOf(0.0, product.stock - item.quantity)))
                }
            }
        }
        return noteId
    }

    suspend fun cancelDeliveryNote(noteId: Int) {
        val items = database.deliveryNoteDao().getItemsForDeliveryNoteDirect(noteId)
        // Return inventory
        for (item in items) {
            val product = database.productDao().getProductById(item.productId)
            if (product != null && !product.isRecipe) {
                if (product.isCombo) {
                    val components = product.getComboComponents()
                    for (comp in components) {
                        val subProduct = database.productDao().getProductById(comp.productId)
                        if (subProduct != null && !subProduct.isRecipe) {
                            val qtyToReturn = comp.quantity * item.quantity
                            database.productDao().updateProduct(subProduct.copy(stock = subProduct.stock + qtyToReturn))
                        }
                    }
                } else {
                    database.productDao().updateProduct(product.copy(stock = product.stock + item.quantity))
                }
            }
        }
        database.deliveryNoteDao().updateStatus(noteId, "ANULADO")
    }

    suspend fun markDeliveryNoteAsInvoiced(noteId: Int) {
        database.deliveryNoteDao().updateStatus(noteId, "FACTURADO")
    }

    // Quotes (Presupuestos / Cotizaciones)
    val allQuotes: Flow<List<Quote>> = database.quoteDao().getAllQuotes()
    fun getItemsForQuote(quoteId: Int) = database.quoteDao().getItemsForQuote(quoteId)
    suspend fun getItemsForQuoteDirect(quoteId: Int) = database.quoteDao().getItemsForQuoteDirect(quoteId)
    suspend fun getQuoteById(quoteId: Int) = database.quoteDao().getQuoteById(quoteId)

    suspend fun getNextQuoteNumber(): String {
        val count = database.quoteDao().getQuotesCount()
        return "PRE-${String.format("%05d", count + 1)}"
    }

    suspend fun createQuote(quote: Quote, items: List<QuoteItem>): Long {
        val quoteId = database.quoteDao().insertQuote(quote)
        val itemsWithId = items.map { it.copy(quoteId = quoteId.toInt()) }
        database.quoteDao().insertQuoteItems(itemsWithId)
        return quoteId
    }

    suspend fun updateQuoteStatus(quoteId: Int, status: String) {
        database.quoteDao().updateStatus(quoteId, status)
    }

    suspend fun deleteQuote(quoteId: Int) {
        database.quoteDao().deleteQuote(quoteId)
    }

    // Expenses (Gastos Operativos del Negocio)
    val allExpenses: Flow<List<Expense>> = database.expenseDao().getAllExpenses()
    suspend fun insertExpense(expense: Expense) = database.expenseDao().insertExpense(expense)
    suspend fun deleteExpense(expense: Expense) = database.expenseDao().deleteExpense(expense)
    suspend fun deleteExpenseById(id: Int) = database.expenseDao().deleteExpenseById(id)

    // Cashea Settlements (Liquidaciones y Comisiones de Cashea)
    val allCasheaSettlements: Flow<List<CasheaSettlement>> = database.casheaSettlementDao().getAllSettlements()
    suspend fun insertCasheaSettlement(settlement: CasheaSettlement) = database.casheaSettlementDao().insertSettlement(settlement)
    suspend fun deleteCasheaSettlement(settlement: CasheaSettlement) = database.casheaSettlementDao().deleteSettlement(settlement)
    suspend fun deleteCasheaSettlementById(id: Int) = database.casheaSettlementDao().deleteSettlementById(id)

    // POS Terminal Voucher Records (Registros de Puntos de Venta)
    val allPosTerminalRecords: Flow<List<PosTerminalRecord>> = database.posTerminalRecordDao().getAllRecords()
    suspend fun insertPosTerminalRecord(record: PosTerminalRecord): Long = database.posTerminalRecordDao().insertRecord(record)
    suspend fun updatePosTerminalRecord(record: PosTerminalRecord) = database.posTerminalRecordDao().updateRecord(record)
    suspend fun deletePosTerminalRecord(record: PosTerminalRecord) = database.posTerminalRecordDao().deleteRecord(record)
    suspend fun deletePosTerminalRecordById(id: Int) = database.posTerminalRecordDao().deleteRecordById(id)

    // Rate
    fun updateRate(newRate: Double) {
        prefs.lastBcvRate = newRate.toFloat()
    }

    suspend fun getBcvRate(): Double = fetchCurrentBcvRate()

    /**
     * La tasa del BCV, con su fecha de valor.
     *
     * Antes, si la respuesta venia sin el valor, se guardaba 1,0 como tasa: un dolar a un bolivar,
     * que arruina todos los precios en bolivares. Ahora solo se guarda una tasa que sirva, y cuando
     * no se puede consultar queda la ultima conocida marcada como vieja, para que la app lo avise.
     */
    suspend fun fetchCurrentBcvRate(): Double {
        val respuesta = try {
            RetrofitClient.dolarVzlaService.getCurrentRate()
        } catch (e: Exception) {
            prefs.lastBcvRateFromNetwork = false
            return prefs.lastBcvRate.toDouble()
        }
        val valor = respuesta.current?.usd
        if (valor == null || valor <= 1.0) {
            prefs.lastBcvRateFromNetwork = false
            return prefs.lastBcvRate.toDouble()
        }
        prefs.lastBcvRate = valor.toFloat()
        respuesta.current?.date?.trim()?.takeIf { it.isNotBlank() }?.let { prefs.lastBcvRateDate = it }
        prefs.lastBcvRateFromNetwork = true
        return valor
    }

    suspend fun fetchLatestBcvRateOrNull(): Double? {
        return try {
            val respuesta = RetrofitClient.dolarVzlaService.getCurrentRate()
            val rate = respuesta.current?.usd
            if (rate != null && rate > 1.0) {
                prefs.lastBcvRate = rate.toFloat()
                respuesta.current?.date?.trim()?.takeIf { it.isNotBlank() }?.let { prefs.lastBcvRateDate = it }
                prefs.lastBcvRateFromNetwork = true
                rate
            } else {
                prefs.lastBcvRateFromNetwork = false
                null
            }
        } catch (_: Exception) {
            prefs.lastBcvRateFromNetwork = false
            null
        }
    }
}
