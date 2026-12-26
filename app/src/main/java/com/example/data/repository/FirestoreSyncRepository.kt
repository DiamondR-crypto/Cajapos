package com.example.data.repository

import android.content.Context
import android.os.Build
import android.util.Base64
import android.util.Log
import com.example.BuildConfig
import com.example.R
import com.example.data.local.*
import com.example.data.remote.*
import com.example.data.remote.FirestoreMappers.toFsCustomer
import com.example.data.remote.FirestoreMappers.toFsDeliveryNote
import com.example.data.remote.FirestoreMappers.toFsExpense
import com.example.data.remote.FirestoreMappers.toFsPosUser
import com.example.data.remote.FirestoreMappers.toFsProduct
import com.example.data.remote.FirestoreMappers.toFsPurchaseInvoice
import com.example.data.remote.FirestoreMappers.toFsQuote
import com.example.data.remote.FirestoreMappers.toFsOrder
import com.example.data.remote.FirestoreMappers.toFsOrderItem
import com.example.data.remote.FirestoreMappers.toFsSale
import com.example.data.remote.FirestoreMappers.toFsSupplier
import com.example.data.remote.FirestoreMappers.toLocalCustomer
import com.example.data.remote.FirestoreMappers.toLocalDeliveryNote
import com.example.data.remote.FirestoreMappers.toLocalOrder
import com.example.data.remote.FirestoreMappers.toLocalOrderItem
import com.example.data.remote.FirestoreMappers.toLocalProduct
import com.example.data.remote.FirestoreMappers.toLocalSale
import com.example.data.remote.FirestoreMappers.toLocalSupplier
import com.example.utils.ImportBackupResult
import com.example.utils.SecureEncryptedBackupManager
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.DocumentChange
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.tasks.await
import kotlin.math.abs

data class AiBatchProductUpdate(
    val product: Product,
    val stockDelta: Double? = null,
    val isNewProduct: Boolean = false,
    val oldProductBeforeEdit: Product? = null,
    val raiseCostOnly: Boolean = false
)

class FirestoreSyncRepository(
    private val localRepository: AppRepository,
    private val context: Context,
    private val auth: FirebaseAuth = FirebaseAuth.getInstance()
) {
    companion object {
        const val ENCRYPTED_BACKUP_INTERVAL_MS = 20L * 60L * 1000L // 20 minutos
        const val LICENSE_ADMIN_EMAIL = "leornardcano@gmail.com"
        private const val ENCRYPTED_BACKUP_DOC_ID = "latest"
        private const val MAX_FIRESTORE_PAYLOAD_CHARS = 950_000
        private const val BACKUP_DEBOUNCE_MS = 1_500L
    }

    private val TAG = "FirestoreSync"
    private val databaseId: String = try {
        context.getString(R.string.firestore_database_id)
    } catch (_: Exception) {
        "ai-studio-android-cajapos-9575fbef-8e43-46f9-8f4a-798a9b59d5bf"
    }

    val firestore: FirebaseFirestore = FirebaseFirestore.getInstance(databaseId)

    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    private var syncJob: Job? = null
    private var periodicBackupJob: Job? = null
    private var backupDebounceJob: Job? = null
    private val listenerRegistrations = mutableListOf<ListenerRegistration>()

    private val localRoomSyncMutex = Mutex()
    private val backupSyncMutex = Mutex()

    private val _isSyncing = MutableStateFlow(false)
    val isSyncing: StateFlow<Boolean> = _isSyncing.asStateFlow()

    private val _lastError = MutableStateFlow<String?>(null)
    val lastError: StateFlow<String?> = _lastError.asStateFlow()

    private val _companyProfile = MutableStateFlow<FsCompanyProfile?>(null)
    val companyProfile: StateFlow<FsCompanyProfile?> = _companyProfile.asStateFlow()

    private val _lastEncryptedBackupTimestamp = MutableStateFlow(localRepository.prefs.lastFirebaseEncryptedBackupTimestamp)
    val lastEncryptedBackupTimestamp: StateFlow<Long> = _lastEncryptedBackupTimestamp.asStateFlow()

    private val _lastEncryptedBackupSummary = MutableStateFlow(localRepository.prefs.lastFirebaseEncryptedBackupSummary)
    val lastEncryptedBackupSummary: StateFlow<String> = _lastEncryptedBackupSummary.asStateFlow()

    private val _remoteEncryptedBackupInfo = MutableStateFlow<FsEncryptedBackup?>(null)
    val remoteEncryptedBackupInfo: StateFlow<FsEncryptedBackup?> = _remoteEncryptedBackupInfo.asStateFlow()

    private val _isUploadingEncryptedBackup = MutableStateFlow(false)
    val isUploadingEncryptedBackup: StateFlow<Boolean> = _isUploadingEncryptedBackup.asStateFlow()

    private val _isRestoringEncryptedBackup = MutableStateFlow(false)
    val isRestoringEncryptedBackup: StateFlow<Boolean> = _isRestoringEncryptedBackup.asStateFlow()

    private val _encryptedBackupAppliedAt = MutableStateFlow(0L)
    val encryptedBackupAppliedAt: StateFlow<Long> = _encryptedBackupAppliedAt.asStateFlow()

    private val _orderReadyAlertOrder = MutableStateFlow<Order?>(null)
    val orderReadyAlertOrder: StateFlow<Order?> = _orderReadyAlertOrder.asStateFlow()

    fun consumeOrderReadyAlert() {
        _orderReadyAlertOrder.value = null
    }

    val currentUserEmail: String?
        get() = auth.currentUser?.email

    val currentUserId: String?
        get() = auth.currentUser?.uid

    private fun isDefaultPlaceholderCompany(name: String, rif: String): Boolean {
        val cleanName = name.trim()
        val cleanRif = rif.trim()
        val isDefaultName = cleanName.isBlank() || cleanName.equals("Mi Tienda", ignoreCase = true)
        val isDefaultRif = cleanRif.isBlank() ||
            cleanRif.equals("J-00000000-0", ignoreCase = true) ||
            cleanRif == "00000000"
        return isDefaultName && isDefaultRif
    }

    fun startSync() {
        stopSync()
        if (localRepository.prefs.supabaseOnly) {
            Log.i(TAG, "Firestore sync disabled (supabaseOnly = true).")
            return
        }
        val uid = currentUserId
        if (uid.isNullOrBlank()) {
            Log.i(TAG, "Not starting Firestore sync: user not authenticated.")
            return
        }

        syncJob = scope.launch {
            _isSyncing.value = true
            try {
                Log.i(TAG, "Starting Firestore real-time sync for user: $uid")
                registerCurrentDevice()
                bootstrapInitialSync(uid)
                reconcileOrdersOnStart()
                attachSnapshotListeners(uid)
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                val err = FirestoreErrorHandler.handleFirestoreError(e, OperationType.GET, "users/$uid")
                _lastError.value = err
            } finally {
                _isSyncing.value = false
            }
        }

        // Respaldo encriptado automático periódico cada 20 minutos además de los disparadores por transacción
        periodicBackupJob = scope.launch {
            delay(15_000L)
            while (isActive) {
                try {
                    val lastTs = localRepository.prefs.lastFirebaseEncryptedBackupTimestamp
                    val elapsed = System.currentTimeMillis() - lastTs
                    if (lastTs <= 0L || elapsed >= ENCRYPTED_BACKUP_INTERVAL_MS) {
                        uploadEncryptedJsonBackup(skipIfLocalEmptyAndRemoteExists = true)
                    } else {
                        val remaining = (ENCRYPTED_BACKUP_INTERVAL_MS - elapsed).coerceAtLeast(1000L)
                        delay(remaining)
                        uploadEncryptedJsonBackup(skipIfLocalEmptyAndRemoteExists = true)
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.w(TAG, "Periodic 20-min encrypted backup notice: ${e.message}")
                }
                delay(ENCRYPTED_BACKUP_INTERVAL_MS)
            }
        }
    }

    fun stopSync() {
        synchronized(listenerRegistrations) {
            listenerRegistrations.forEach {
                try { it.remove() } catch (_: Exception) {}
            }
            listenerRegistrations.clear()
        }
        backupDebounceJob?.cancel()
        backupDebounceJob = null
        syncJob?.cancel()
        syncJob = null
        periodicBackupJob?.cancel()
        periodicBackupJob = null
        _isSyncing.value = false
    }

    /**
     * Schedules a fast debounced encrypted backup upload so multiple rapid writes (e.g. AI batch loads)
     * coalesce into a single pre-merged encrypted snapshot update in `encrypted_backups/latest`.
     */
    fun scheduleEncryptedBackupSync() {
        if (localRepository.prefs.supabaseOnly) return
        if (currentUserId.isNullOrBlank()) return
        backupDebounceJob?.cancel()
        backupDebounceJob = scope.launch {
            delay(BACKUP_DEBOUNCE_MS)
            try {
                uploadEncryptedJsonBackup(skipIfLocalEmptyAndRemoteExists = true)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Scheduled encrypted backup notice: ${e.message}")
            }
        }
    }

    private fun applyRemoteCompanyToLocalIfValid(p: FsCompanyProfile, uid: String) {
        val prefs = localRepository.prefs
        if (p.bcvRate > 1.0) {
            prefs.lastBcvRate = p.bcvRate.toFloat()
        }
        prefs.isMinProfitMarginEnabled = p.minProfitMarginEnabled
        prefs.minProfitMarginPercent = maxOf(0.0, p.minProfitMarginPercent).toFloat()
        prefs.isCashRegisterCommissionEnabled = p.cashRegisterCommissionEnabled
        prefs.commissionEnabledRegisters = p.commissionEnabledRegisters

        if (!isDefaultPlaceholderCompany(p.storeName, p.storeRif)) {
            if (p.storeName.isNotBlank() && !p.storeName.equals("Mi Tienda", ignoreCase = true)) {
                prefs.storeName = p.storeName
            }
            if (p.storeRif.isNotBlank() && !p.storeRif.equals("J-00000000-0", ignoreCase = true) && p.storeRif != "00000000") {
                prefs.storeRif = p.storeRif
            }
            if (p.storePhone.isNotBlank() && p.storePhone != "0000-0000000") {
                prefs.storePhone = p.storePhone
            }
            if (p.storeAddress.isNotBlank() && p.storeAddress != "Dirección") {
                prefs.storeAddress = p.storeAddress
            }
            if (p.googleEmail.isNotBlank()) {
                prefs.companyGoogleAccount = p.googleEmail
            }
            prefs.isCompanyRegistered = true
        }
        _companyProfile.value = p
    }

    private suspend fun ensureUserDocument(uid: String) {
        val userRef = firestore.collection("users").document(uid)
        val doc = userRef.get().await()
        if (!doc.exists()) {
            val acc = FsUserAccount(
                userId = uid,
                email = auth.currentUser?.email ?: "",
                displayName = auth.currentUser?.displayName ?: "Administrador"
            )
            userRef.set(acc.toCreateMap(uid)).await()
        }
    }

    private suspend fun mergeRemoteEncryptedBackup(
        remote: FsEncryptedBackup,
        preserveLocalStock: Boolean
    ): Result<ImportBackupResult> {
        if (remote.encryptedPayload.isBlank()) {
            return Result.failure(Exception("Respaldo remoto vacío."))
        }
        return localRoomSyncMutex.withLock {
            try {
                val encryptedBytes = Base64.decode(remote.encryptedPayload, Base64.NO_WRAP)
                val db = AppDatabase.getDatabase(context)
                val backupManager = SecureEncryptedBackupManager(context, db)
                val importResult = backupManager.importAndProcessEncryptedBytes(
                    fileBytes = encryptedBytes,
                    appendMode = true,
                    cloudSyncRestore = true,
                    preserveLocalProductStockWhenCloudAuthoritative = preserveLocalStock,
                    prefs = localRepository.prefs
                )
                if (importResult.success) {
                    val effectiveTs = maxOf(
                        remote.exportedAtMs,
                        remote.updatedAt?.toDate()?.time ?: 0L
                    )
                    if (remote.exportedAtMs > localRepository.prefs.lastMergedRemoteBackupExportedAtMs) {
                        localRepository.prefs.lastMergedRemoteBackupExportedAtMs = remote.exportedAtMs
                    }
                    if (effectiveTs > _lastEncryptedBackupTimestamp.value) {
                        localRepository.prefs.lastFirebaseEncryptedBackupTimestamp = effectiveTs
                        _lastEncryptedBackupTimestamp.value = effectiveTs
                    }
                    val summary = "${remote.productsCount} prod. • ${remote.salesCount} ventas • ${remote.deviceModel.ifBlank { "Dispositivo" }}"
                    localRepository.prefs.lastFirebaseEncryptedBackupSummary = summary
                    _lastEncryptedBackupSummary.value = summary
                    _remoteEncryptedBackupInfo.value = remote
                    _encryptedBackupAppliedAt.value = System.currentTimeMillis()
                    Result.success(importResult)
                } else {
                    Result.failure(Exception(importResult.message))
                }
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                Log.w(TAG, "Auto-merge remote encrypted backup error: ${e.message}")
                Result.failure(e)
            }
        }
    }

    private suspend fun bootstrapInitialSync(uid: String) {
        try {
            ensureUserDocument(uid)
            val userRef = firestore.collection("users").document(uid)
            val prefs = localRepository.prefs
            val hasLocalRealCompany = prefs.isCompanyRegistered &&
                !isDefaultPlaceholderCompany(prefs.storeName, prefs.storeRif)

            val profileRef = userRef.collection("company_profile").document("main")
            val profileSnap = profileRef.get().await()

            if (!profileSnap.exists()) {
                val profile = FsCompanyProfile(
                    userId = uid,
                    googleEmail = auth.currentUser?.email ?: "",
                    storeName = if (hasLocalRealCompany) prefs.storeName else "",
                    storeRif = if (hasLocalRealCompany) prefs.storeRif else "",
                    storePhone = if (hasLocalRealCompany) prefs.storePhone else "",
                    storeAddress = if (hasLocalRealCompany) prefs.storeAddress else "",
                    bcvRate = maxOf(1.0, prefs.lastBcvRate.toDouble()),
                    minProfitMarginEnabled = prefs.isMinProfitMarginEnabled,
                    minProfitMarginPercent = maxOf(0.0, prefs.minProfitMarginPercent.toDouble()),
                    cashRegisterCommissionEnabled = prefs.isCashRegisterCommissionEnabled,
                    commissionEnabledRegisters = prefs.commissionEnabledRegisters
                )
                profileRef.set(profile.toCreateMap(uid)).await()
            } else {
                val p = profileSnap.toObject(FsCompanyProfile::class.java)
                if (p != null) {
                    applyRemoteCompanyToLocalIfValid(p, uid)
                    if (isDefaultPlaceholderCompany(p.storeName, p.storeRif) && hasLocalRealCompany) {
                        syncCompanyProfile(
                            storeName = prefs.storeName,
                            storeRif = prefs.storeRif,
                            storePhone = prefs.storePhone,
                            storeAddress = prefs.storeAddress
                        )
                    }
                }
            }

            // Verificar primero si otro dispositivo subió un respaldo encriptado más reciente antes de sembrar nube
            val remoteProductsEmpty = userRef.collection("products").limit(1).get().await().isEmpty
            val backupSnap = userRef.collection("encrypted_backups").document(ENCRYPTED_BACKUP_DOC_ID).get().await()
            if (backupSnap.exists()) {
                val remoteBackup = backupSnap.toObject(
                    FsEncryptedBackup::class.java,
                    DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                )
                if (remoteBackup != null) {
                    _remoteEncryptedBackupInfo.value = remoteBackup
                    if (remoteBackup.deviceId != prefs.deviceUniqueId &&
                        remoteBackup.exportedAtMs > prefs.lastMergedRemoteBackupExportedAtMs &&
                        remoteBackup.encryptedPayload.isNotBlank()
                    ) {
                        val localHasProducts = localRepository.allProducts.first().isNotEmpty()
                        mergeRemoteEncryptedBackup(
                            remote = remoteBackup,
                            preserveLocalStock = !remoteProductsEmpty || localHasProducts
                        )
                    }
                }
            }

            // Si la subcolección de productos en Firestore está vacía y local ya tiene datos, publicarlos
            if (remoteProductsEmpty) {
                val localProducts = localRepository.allProducts.first()
                for (prod in localProducts) {
                    syncProductDeltaOrUpsert(product = prod, stockDelta = null, scheduleBackup = false)
                }
            }

            // Sembrar catálogos secundarios en Firestore si están vacíos remotamente
            if (userRef.collection("customers").limit(1).get().await().isEmpty) {
                for (cust in localRepository.allCustomers.first()) {
                    syncCustomer(cust, scheduleBackup = false)
                }
            }
            if (userRef.collection("suppliers").limit(1).get().await().isEmpty) {
                for (sup in localRepository.allSuppliers.first()) {
                    syncSupplier(sup, scheduleBackup = false)
                }
            }
            if (userRef.collection("pos_users").limit(1).get().await().isEmpty) {
                for (u in localRepository.allUsers.first()) {
                    if (!(BuildConfig.MASTER_USER.isNotBlank() && u.username.equals(BuildConfig.MASTER_USER, true)) && !u.username.equals("default", true)) {
                        syncPosUser(u, scheduleBackup = false)
                    }
                }
            }
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            Log.w(TAG, "Bootstrap sync error: ${e.message}")
        }
    }

    private fun attachSnapshotListeners(uid: String) {
        val userRef = firestore.collection("users").document(uid)

        // 1. Perfil y estructura interna de empresa en tiempo real (tasa BCV, margen, comisiones, datos)
        val profileListener = userRef.collection("company_profile").document("main")
            .addSnapshotListener { snapshot, error ->
                if (error != null) return@addSnapshotListener
                if (snapshot != null && snapshot.exists() && !snapshot.metadata.hasPendingWrites()) {
                    val p = snapshot.toObject(FsCompanyProfile::class.java)
                    if (p != null) {
                        applyRemoteCompanyToLocalIfValid(p, uid)
                    }
                }
            }

        // 2. Inventario (productos y existencias en tiempo real por cambios incrementales)
        val productsListener = userRef.collection("products").addSnapshotListener { snapshot, error ->
            if (error != null) {
                _lastError.value = FirestoreErrorHandler.handleFirestoreError(error, OperationType.LIST, "users/$uid/products")
                return@addSnapshotListener
            }
            if (snapshot == null) return@addSnapshotListener
            scope.launch {
                localRoomSyncMutex.withLock {
                    try {
                        val localProducts = localRepository.allProducts.first().toMutableList()
                        for (change in snapshot.documentChanges) {
                            if (change.type != DocumentChange.Type.REMOVED && change.document.metadata.hasPendingWrites()) {
                                continue
                            }
                            val doc = change.document
                            val fsProd = doc.toObject(FsProduct::class.java)

                            when (change.type) {
                                DocumentChange.Type.ADDED, DocumentChange.Type.MODIFIED -> {
                                    val existing = localProducts.find {
                                        FirestoreMappers.canonicalProductDocId(it) == doc.id
                                    } ?: localProducts.find {
                                        fsProd.code.isNotBlank() && it.code.equals(fsProd.code, ignoreCase = true)
                                    } ?: localProducts.find {
                                        it.name.trim().equals(fsProd.name.trim(), ignoreCase = true)
                                    }

                                    if (existing == null) {
                                        val created = fsProd.toLocalProduct()
                                        localRepository.insertProduct(created)
                                        localProducts.add(created)
                                    } else {
                                        val mapped = fsProd.toLocalProduct(existingId = existing.id)
                                        if (hasProductChanged(existing, mapped)) {
                                            localRepository.updateProduct(mapped)
                                            val idx = localProducts.indexOfFirst { it.id == existing.id }
                                            if (idx >= 0) localProducts[idx] = mapped
                                        }
                                    }
                                }
                                DocumentChange.Type.REMOVED -> {
                                    if (!snapshot.metadata.isFromCache) {
                                        val existing = localProducts.find {
                                            FirestoreMappers.canonicalProductDocId(it) == doc.id
                                        } ?: localProducts.find {
                                            fsProd.code.isNotBlank() && it.code.equals(fsProd.code, ignoreCase = true)
                                        }
                                        if (existing != null) {
                                            localRepository.deleteProduct(existing.id)
                                            localProducts.removeAll { it.id == existing.id }
                                        }
                                    }
                                }
                            }
                        }
                    } catch (e: Exception) {
                        if (e is CancellationException) throw e
                        Log.w(TAG, "Error processing product snapshot: ${e.message}")
                    }
                }
            }
        }

        // 3. Facturas / Ventas + sincronización de abonos/retenciones
        val salesListener = userRef.collection("sales").addSnapshotListener { snapshot, error ->
            if (error != null) return@addSnapshotListener
            if (snapshot == null) return@addSnapshotListener
            scope.launch {
                localRoomSyncMutex.withLock {
                    try {
                        val localSales = localRepository.allSalesIncludingVoided.first().toMutableList()
                        val localProducts = localRepository.allProducts.first()
                        for (change in snapshot.documentChanges) {
                            if (change.document.metadata.hasPendingWrites()) continue
                            if (change.type == DocumentChange.Type.REMOVED) continue
                            val doc = change.document
                            val fsSale = doc.toObject(FsSale::class.java)
                            val existing = localSales.find {
                                it.timestamp == fsSale.timestampMs && abs(it.totalUsd - fsSale.totalUsd) < 0.01
                            }
                            if (existing == null) {
                                val newId = localRepository.insertSale(fsSale.toLocalSale()).toInt()
                                localSales.add(fsSale.toLocalSale(existingId = newId))

                                val itemsSnap = userRef.collection("sale_items")
                                    .whereEqualTo("saleCloudId", doc.id)
                                    .get()
                                    .await()
                                val saleItems = itemsSnap.documents.mapNotNull { itemDoc ->
                                    val fsItem = itemDoc.toObject(FsSaleItem::class.java) ?: return@mapNotNull null
                                    val matchedProd = localProducts.find {
                                        FirestoreMappers.canonicalProductDocId(it) == fsItem.productCloudId
                                    } ?: localProducts.find {
                                        it.name.trim().equals(fsItem.productName.trim(), ignoreCase = true)
                                    }
                                    SaleItem(
                                        saleId = newId,
                                        productId = matchedProd?.id ?: 0,
                                        productName = fsItem.productName,
                                        quantity = fsItem.quantity,
                                        priceUsd = fsItem.priceUsd,
                                        isTaxExempt = fsItem.taxExempt,
                                        commissionUsd = fsItem.commissionUsd
                                    )
                                }
                                if (saleItems.isNotEmpty()) {
                                    localRepository.insertSaleItems(saleItems)
                                }
                            } else {
                                val mergedPaid = existing.isCreditPaid || fsSale.creditPaid
                                val mergedPaidAmt = maxOf(existing.creditPaidAmountUsd, fsSale.creditPaidAmountUsd)
                                val mergedNotes = if (fsSale.creditNotes.length > existing.creditNotes.length) fsSale.creditNotes else existing.creditNotes
                                val mergedVoucher = existing.withholdingVoucherNumber.ifBlank { fsSale.withholdingVoucherNumber }
                                val mergedWhStatus = if (existing.withholdingVoucherNumber.isBlank() && fsSale.withholdingVoucherNumber.isNotBlank()) {
                                    fsSale.withholdingStatus
                                } else existing.withholdingStatus

                                if (mergedPaid != existing.isCreditPaid ||
                                    abs(mergedPaidAmt - existing.creditPaidAmountUsd) > 0.001 ||
                                    mergedNotes != existing.creditNotes ||
                                    mergedVoucher != existing.withholdingVoucherNumber ||
                                    mergedWhStatus != existing.withholdingStatus
                                ) {
                                    val updated = existing.copy(
                                        isCreditPaid = mergedPaid,
                                        creditPaidAmountUsd = mergedPaidAmt,
                                        creditNotes = mergedNotes,
                                        withholdingVoucherNumber = mergedVoucher,
                                        withholdingStatus = mergedWhStatus
                                    )
                                    localRepository.updateSale(updated)
                                    val idx = localSales.indexOfFirst { it.id == existing.id }
                                    if (idx >= 0) localSales[idx] = updated
                                }
                            }
                        }
                    } catch (e: Exception) {
                        if (e is CancellationException) throw e
                        Log.w(TAG, "Error processing sales snapshot: ${e.message}")
                    }
                }
            }
        }

        // 4. Ítems de venta en caso de llegar después de la cabecera
        val saleItemsListener = userRef.collection("sale_items").addSnapshotListener { snapshot, error ->
            if (error != null || snapshot == null) return@addSnapshotListener
            scope.launch {
                localRoomSyncMutex.withLock {
                    try {
                        val addedDocs = snapshot.documentChanges
                            .filter { it.type == DocumentChange.Type.ADDED && !it.document.metadata.hasPendingWrites() }
                            .map { it.document }
                        if (addedDocs.isEmpty()) return@withLock

                        val localSales = localRepository.allSalesIncludingVoided.first()
                        val localProducts = localRepository.allProducts.first()
                        val saleDocCache = mutableMapOf<String, FsSale?>()

                        for (doc in addedDocs) {
                            val fsItem = doc.toObject(FsSaleItem::class.java)
                            val fsSale = saleDocCache.getOrPut(fsItem.saleCloudId) {
                                userRef.collection("sales").document(fsItem.saleCloudId).get().await()
                                    .toObject(FsSale::class.java)
                            } ?: continue
                            val localSale = localSales.find {
                                it.timestamp == fsSale.timestampMs && abs(it.totalUsd - fsSale.totalUsd) < 0.01
                            } ?: continue
                            val existingItems = localRepository.getItemsForSaleDirect(localSale.id)
                            val alreadyPresent = existingItems.any {
                                it.productName.equals(fsItem.productName, ignoreCase = true) &&
                                    abs(it.quantity - fsItem.quantity) < 0.0001 &&
                                    abs(it.priceUsd - fsItem.priceUsd) < 0.001
                            }
                            if (!alreadyPresent) {
                                val matchedProd = localProducts.find {
                                    FirestoreMappers.canonicalProductDocId(it) == fsItem.productCloudId
                                } ?: localProducts.find {
                                    it.name.trim().equals(fsItem.productName.trim(), ignoreCase = true)
                                }
                                localRepository.insertSaleItems(
                                    listOf(
                                        SaleItem(
                                            saleId = localSale.id,
                                            productId = matchedProd?.id ?: 0,
                                            productName = fsItem.productName,
                                            quantity = fsItem.quantity,
                                            priceUsd = fsItem.priceUsd,
                                            isTaxExempt = fsItem.taxExempt,
                                            commissionUsd = fsItem.commissionUsd
                                        )
                                    )
                                )
                            }
                        }
                    } catch (e: Exception) {
                        if (e is CancellationException) throw e
                        Log.w(TAG, "Error processing sale_items snapshot: ${e.message}")
                    }
                }
            }
        }

        // 5. Recibos / Notas de entrega en tiempo real
        val deliveryNotesListener = userRef.collection("delivery_notes").addSnapshotListener { snapshot, error ->
            if (error != null || snapshot == null) return@addSnapshotListener
            scope.launch {
                localRoomSyncMutex.withLock {
                    try {
                        val localNotes = localRepository.allDeliveryNotes.first().toMutableList()
                        val localProducts = localRepository.allProducts.first()
                        val db = AppDatabase.getDatabase(context)
                        for (change in snapshot.documentChanges) {
                            if (change.document.metadata.hasPendingWrites() || change.type == DocumentChange.Type.REMOVED) continue
                            val doc = change.document
                            val fsNote = doc.toObject(FsDeliveryNote::class.java)
                            val existing = localNotes.find {
                                it.noteNumber.equals(fsNote.noteNumber, ignoreCase = true) && it.timestamp == fsNote.timestampMs
                            }
                            if (existing == null) {
                                val newId = db.deliveryNoteDao().insertDeliveryNote(fsNote.toLocalDeliveryNote()).toInt()
                                localNotes.add(fsNote.toLocalDeliveryNote(existingId = newId))

                                val itemsSnap = userRef.collection("delivery_note_items")
                                    .whereEqualTo("deliveryNoteCloudId", doc.id)
                                    .get()
                                    .await()
                                val items = itemsSnap.documents.mapNotNull { itemDoc ->
                                    val fsItem = itemDoc.toObject(FsDeliveryNoteItem::class.java) ?: return@mapNotNull null
                                    val matchedProd = localProducts.find {
                                        FirestoreMappers.canonicalProductDocId(it) == fsItem.productCloudId
                                    } ?: localProducts.find {
                                        it.name.trim().equals(fsItem.productName.trim(), ignoreCase = true)
                                    }
                                    DeliveryNoteItem(
                                        deliveryNoteId = newId,
                                        productId = matchedProd?.id ?: 0,
                                        productName = fsItem.productName,
                                        quantity = fsItem.quantity,
                                        priceUsd = fsItem.priceUsd
                                    )
                                }
                                if (items.isNotEmpty()) {
                                    db.deliveryNoteDao().insertDeliveryNoteItems(items)
                                }
                            } else if (existing.status != "ANULADO" && fsNote.status != existing.status) {
                                // El stock autoritativo lo aplica productsListener; aquí solo actualizamos el estado del recibo
                                db.deliveryNoteDao().updateStatus(existing.id, fsNote.status)
                                val idx = localNotes.indexOfFirst { it.id == existing.id }
                                if (idx >= 0) localNotes[idx] = existing.copy(status = fsNote.status)
                            }
                        }
                    } catch (e: Exception) {
                        if (e is CancellationException) throw e
                        Log.w(TAG, "Error processing delivery_notes snapshot: ${e.message}")
                    }
                }
            }
        }

        // 6. Clientes en tiempo real
        val customersListener = userRef.collection("customers").addSnapshotListener { snapshot, error ->
            if (error != null || snapshot == null) return@addSnapshotListener
            scope.launch {
                localRoomSyncMutex.withLock {
                    try {
                        val localCustomers = localRepository.allCustomers.first().toMutableList()
                        for (change in snapshot.documentChanges) {
                            if (change.document.metadata.hasPendingWrites() || change.type == DocumentChange.Type.REMOVED) continue
                            val fsCust = change.document.toObject(FsCustomer::class.java)
                            val existing = localCustomers.find {
                                (fsCust.documentId.isNotBlank() && it.documentId.equals(fsCust.documentId, ignoreCase = true)) ||
                                    it.name.trim().equals(fsCust.name.trim(), ignoreCase = true)
                            }
                            val mapped = fsCust.toLocalCustomer(existingId = existing?.id ?: 0)
                            if (existing == null || existing != mapped) {
                                localRepository.upsertCustomer(mapped)
                                if (existing == null) localCustomers.add(mapped)
                            }
                        }
                    } catch (e: Exception) {
                        if (e is CancellationException) throw e
                        Log.w(TAG, "Error processing customers snapshot: ${e.message}")
                    }
                }
            }
        }

        // 7. Proveedores en tiempo real
        val suppliersListener = userRef.collection("suppliers").addSnapshotListener { snapshot, error ->
            if (error != null || snapshot == null) return@addSnapshotListener
            scope.launch {
                localRoomSyncMutex.withLock {
                    try {
                        val localSuppliers = localRepository.allSuppliers.first().toMutableList()
                        for (change in snapshot.documentChanges) {
                            if (change.document.metadata.hasPendingWrites() || change.type == DocumentChange.Type.REMOVED) continue
                            val fsSup = change.document.toObject(FsSupplier::class.java)
                            val existing = localSuppliers.find {
                                (fsSup.documentId.isNotBlank() && it.documentId.equals(fsSup.documentId, ignoreCase = true)) ||
                                    it.name.trim().equals(fsSup.name.trim(), ignoreCase = true)
                            }
                            if (existing == null) {
                                val newId = localRepository.insertSupplierAndGetId(fsSup.toLocalSupplier()).toInt()
                                localSuppliers.add(fsSup.toLocalSupplier(existingId = newId))
                            }
                        }
                    } catch (e: Exception) {
                        if (e is CancellationException) throw e
                        Log.w(TAG, "Error processing suppliers snapshot: ${e.message}")
                    }
                }
            }
        }

        // 8. Facturas de compra en tiempo real
        val purchaseInvoicesListener = userRef.collection("purchase_invoices").addSnapshotListener { snapshot, error ->
            if (error != null || snapshot == null) return@addSnapshotListener
            scope.launch {
                localRoomSyncMutex.withLock {
                    try {
                        val localInvoices = localRepository.allPurchaseInvoices.first().toMutableList()
                        val localSuppliers = localRepository.allSuppliers.first()
                        for (change in snapshot.documentChanges) {
                            if (change.document.metadata.hasPendingWrites() || change.type == DocumentChange.Type.REMOVED) continue
                            val fsInv = change.document.toObject(FsPurchaseInvoice::class.java)
                            val existing = localInvoices.find {
                                it.invoiceNumber.equals(fsInv.invoiceNumber, ignoreCase = true) &&
                                    it.timestamp == fsInv.timestampMs
                            }
                            if (existing == null) {
                                val resolvedSupplierId = localSuppliers.find {
                                    FirestoreMappers.canonicalSupplierDocId(it) == fsInv.supplierCloudId
                                }?.id ?: 0
                                val inv = PurchaseInvoice(
                                    supplierId = resolvedSupplierId,
                                    invoiceNumber = fsInv.invoiceNumber,
                                    timestamp = fsInv.timestampMs,
                                    totalAmount = fsInv.totalAmount,
                                    description = fsInv.description,
                                    isPaid = fsInv.paid,
                                    paidTimestamp = fsInv.paidTimestamp,
                                    dueDate = fsInv.dueDate,
                                    paymentNotes = fsInv.paymentNotes,
                                    subtotalUsd = fsInv.subtotalUsd,
                                    taxAmountUsd = fsInv.taxAmountUsd,
                                    retencionIvaUsd = fsInv.retencionIvaUsd,
                                    retencionIvaPercentage = fsInv.retencionIvaPercentage,
                                    retencionIslrUsd = fsInv.retencionIslrUsd,
                                    retencionIslrPercentage = fsInv.retencionIslrPercentage,
                                    withholdingVoucherNumber = fsInv.withholdingVoucherNumber,
                                    withholdingStatus = fsInv.withholdingStatus
                                )
                                localRepository.insertPurchaseInvoice(inv)
                                localInvoices.add(inv)
                            } else {
                                if (!existing.isPaid && fsInv.paid) {
                                    localRepository.updatePurchaseInvoicePayment(
                                        id = existing.id,
                                        isPaid = true,
                                        paidTimestamp = fsInv.paidTimestamp,
                                        notes = fsInv.paymentNotes
                                    )
                                }
                                if (existing.withholdingVoucherNumber.isBlank() && fsInv.withholdingVoucherNumber.isNotBlank()) {
                                    localRepository.updatePurchaseInvoiceWithholding(
                                        id = existing.id,
                                        voucherNumber = fsInv.withholdingVoucherNumber,
                                        status = fsInv.withholdingStatus
                                    )
                                }
                            }
                        }
                    } catch (e: Exception) {
                        if (e is CancellationException) throw e
                        Log.w(TAG, "Error processing purchase_invoices snapshot: ${e.message}")
                    }
                }
            }
        }

        // 9. Presupuestos en tiempo real
        val quotesListener = userRef.collection("quotes").addSnapshotListener { snapshot, error ->
            if (error != null || snapshot == null) return@addSnapshotListener
            scope.launch {
                localRoomSyncMutex.withLock {
                    try {
                        val localQuotes = localRepository.allQuotes.first().toMutableList()
                        val localProducts = localRepository.allProducts.first()
                        for (change in snapshot.documentChanges) {
                            if (change.document.metadata.hasPendingWrites()) continue
                            val doc = change.document
                            val fsQuote = doc.toObject(FsQuote::class.java)
                            val existing = localQuotes.find {
                                it.quoteNumber.equals(fsQuote.quoteNumber, ignoreCase = true) &&
                                    it.timestamp == fsQuote.timestampMs
                            }
                            if (change.type == DocumentChange.Type.REMOVED) {
                                if (!snapshot.metadata.isFromCache && existing != null) {
                                    localRepository.deleteQuote(existing.id)
                                    localQuotes.removeAll { it.id == existing.id }
                                }
                                continue
                            }
                            if (existing == null) {
                                val q = Quote(
                                    quoteNumber = fsQuote.quoteNumber,
                                    customerName = fsQuote.customerName,
                                    customerDocument = fsQuote.customerDocument,
                                    customerPhone = fsQuote.customerPhone,
                                    timestamp = fsQuote.timestampMs,
                                    validityDays = fsQuote.validityDays,
                                    validUntil = fsQuote.validUntil,
                                    rateBcv = fsQuote.rateBcv,
                                    baseTaxableUsd = fsQuote.baseTaxableUsd,
                                    baseExemptUsd = fsQuote.baseExemptUsd,
                                    ivaUsd = fsQuote.ivaUsd,
                                    discountUsd = fsQuote.discountUsd,
                                    totalUsd = fsQuote.totalUsd,
                                    totalBs = fsQuote.totalBs,
                                    notesOrConditions = fsQuote.notesOrConditions,
                                    status = fsQuote.status,
                                    cashierName = fsQuote.cashierName,
                                    cashRegisterNumber = fsQuote.cashRegisterNumber
                                )
                                val itemsSnap = userRef.collection("quote_items")
                                    .whereEqualTo("quoteCloudId", doc.id)
                                    .get()
                                    .await()
                                val items = itemsSnap.documents.mapNotNull { itemDoc ->
                                    val fsItem = itemDoc.toObject(FsQuoteItem::class.java) ?: return@mapNotNull null
                                    val matchedProd = localProducts.find {
                                        FirestoreMappers.canonicalProductDocId(it) == fsItem.productCloudId
                                    } ?: localProducts.find {
                                        it.name.trim().equals(fsItem.productName.trim(), ignoreCase = true)
                                    }
                                    QuoteItem(
                                        quoteId = 0,
                                        productId = matchedProd?.id ?: 0,
                                        productName = fsItem.productName,
                                        quantity = fsItem.quantity,
                                        priceUsd = fsItem.priceUsd,
                                        isTaxExempt = fsItem.taxExempt
                                    )
                                }
                                val newId = localRepository.createQuote(q, items).toInt()
                                localQuotes.add(q.copy(id = newId))
                            } else if (existing.status != "ANULADO" && fsQuote.status != existing.status) {
                                localRepository.updateQuoteStatus(existing.id, fsQuote.status)
                                val idx = localQuotes.indexOfFirst { it.id == existing.id }
                                if (idx >= 0) localQuotes[idx] = existing.copy(status = fsQuote.status)
                            }
                        }
                    } catch (e: Exception) {
                        if (e is CancellationException) throw e
                        Log.w(TAG, "Error processing quotes snapshot: ${e.message}")
                    }
                }
            }
        }

        // 10. Gastos operativos en tiempo real
        val expensesListener = userRef.collection("expenses").addSnapshotListener { snapshot, error ->
            if (error != null || snapshot == null) return@addSnapshotListener
            scope.launch {
                localRoomSyncMutex.withLock {
                    try {
                        val localExpenses = localRepository.allExpenses.first().toMutableList()
                        for (change in snapshot.documentChanges) {
                            if (change.document.metadata.hasPendingWrites()) continue
                            val fsExp = change.document.toObject(FsExpense::class.java)
                            val existing = localExpenses.find {
                                it.timestamp == fsExp.timestampMs &&
                                    abs(it.amountUsd - fsExp.amountUsd) < 0.01 &&
                                    it.description == fsExp.description
                            }
                            if (change.type == DocumentChange.Type.REMOVED) {
                                if (!snapshot.metadata.isFromCache && existing != null) {
                                    localRepository.deleteExpense(existing)
                                    localExpenses.removeAll { it.id == existing.id }
                                }
                                continue
                            }
                            if (existing == null) {
                                val exp = Expense(
                                    category = fsExp.category,
                                    invoiceNumber = fsExp.invoiceNumber,
                                    amountUsd = fsExp.amountUsd,
                                    amountBs = fsExp.amountBs,
                                    bcvRateUsed = fsExp.bcvRateUsed,
                                    paymentMethod = fsExp.paymentMethod,
                                    description = fsExp.description,
                                    timestamp = fsExp.timestampMs,
                                    registeredBy = fsExp.registeredBy
                                )
                                localRepository.insertExpense(exp)
                                localExpenses.add(exp)
                            }
                        }
                    } catch (e: Exception) {
                        if (e is CancellationException) throw e
                        Log.w(TAG, "Error processing expenses snapshot: ${e.message}")
                    }
                }
            }
        }

        // 11. Estructura de usuarios/cajeros de la empresa en tiempo real
        val posUsersListener = userRef.collection("pos_users").addSnapshotListener { snapshot, error ->
            if (error != null || snapshot == null) return@addSnapshotListener
            scope.launch {
                localRoomSyncMutex.withLock {
                    try {
                        for (change in snapshot.documentChanges) {
                            if (change.document.metadata.hasPendingWrites()) continue
                            val fsUser = change.document.toObject(FsPosUser::class.java)
                            if ((BuildConfig.MASTER_USER.isNotBlank() && fsUser.username.equals(BuildConfig.MASTER_USER, true)) || fsUser.username.equals("default", true)) {
                                continue
                            }
                            val existing = localRepository.getUserByUsername(fsUser.username)
                            if (change.type == DocumentChange.Type.REMOVED) {
                                if (!snapshot.metadata.isFromCache && existing != null) {
                                    localRepository.deleteUser(existing)
                                }
                                continue
                            }
                            if (existing == null) {
                                localRepository.insertUser(
                                    User(
                                        username = fsUser.username,
                                        pin = fsUser.pin,
                                        role = fsUser.role,
                                        avatarUrl = fsUser.avatarUrl,
                                        canEarnCommission = fsUser.earnCommission,
                                        allowedModules = fsUser.allowedModules,
                                        assistantLevel = fsUser.normalizedAssistantLevel()
                                    )
                                )
                            } else {
                                val updated = existing.copy(
                                    pin = fsUser.pin,
                                    role = fsUser.role,
                                    avatarUrl = fsUser.avatarUrl,
                                    canEarnCommission = fsUser.earnCommission,
                                    allowedModules = fsUser.allowedModules,
                                    assistantLevel = fsUser.normalizedAssistantLevel()
                                )
                                if (updated != existing) {
                                    localRepository.updateUser(updated)
                                }
                            }
                        }
                    } catch (e: Exception) {
                        if (e is CancellationException) throw e
                        Log.w(TAG, "Error processing pos_users snapshot: ${e.message}")
                    }
                }
            }
        }

        // 12. Listener del respaldo encriptado maestro para detección automática de cambios desde otro dispositivo
        val encryptedBackupListener = userRef.collection("encrypted_backups").document(ENCRYPTED_BACKUP_DOC_ID)
            .addSnapshotListener { snapshot, error ->
                if (error != null) return@addSnapshotListener
                if (snapshot != null && snapshot.exists()) {
                    val remote = snapshot.toObject(
                        FsEncryptedBackup::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ) ?: return@addSnapshotListener

                    _remoteEncryptedBackupInfo.value = remote
                    val effectiveTs = remote.updatedAt?.toDate()?.time ?: remote.exportedAtMs
                    if (effectiveTs > _lastEncryptedBackupTimestamp.value) {
                        _lastEncryptedBackupTimestamp.value = effectiveTs
                        localRepository.prefs.lastFirebaseEncryptedBackupTimestamp = effectiveTs
                    }
                    val summary = "${remote.productsCount} prod. • ${remote.salesCount} ventas • ${remote.deviceModel.ifBlank { "Dispositivo" }}"
                    _lastEncryptedBackupSummary.value = summary
                    localRepository.prefs.lastFirebaseEncryptedBackupSummary = summary

                    val prefs = localRepository.prefs
                    if (!snapshot.metadata.hasPendingWrites() &&
                        remote.deviceId.isNotBlank() &&
                        remote.deviceId != prefs.deviceUniqueId &&
                        remote.exportedAtMs > prefs.lastMergedRemoteBackupExportedAtMs &&
                        remote.encryptedPayload.isNotBlank()
                    ) {
                        scope.launch {
                            mergeRemoteEncryptedBackup(remote = remote, preserveLocalStock = true)
                        }
                    }
                }
            }

        // 12. Pedidos (escucha en vivo transaccional sin temporizador)
        val ordersListener = userRef.collection("orders").addSnapshotListener { snapshot, error ->
            if (error != null || snapshot == null) return@addSnapshotListener
            scope.launch {
                localRoomSyncMutex.withLock {
                    try {
                        for (change in snapshot.documentChanges) {
                            if (change.document.metadata.hasPendingWrites()) continue
                            if (change.type == DocumentChange.Type.REMOVED) continue
                            val doc = change.document
                            val fsOrder = doc.toObject(FsOrder::class.java)
                            val existing = localRepository.getOrderByCloudId(doc.id)
                            val prevStatus = existing?.status

                            val localOrderId = if (existing == null) {
                                localRepository.insertOrder(fsOrder.toLocalOrder()).toInt()
                            } else {
                                val updated = fsOrder.toLocalOrder(existingLocalId = existing.id)
                                localRepository.updateOrder(updated)
                                existing.id
                            }

                            val itemsSnap = userRef.collection("order_items")
                                .whereEqualTo("orderCloudId", doc.id)
                                .get()
                                .await()
                            if (!itemsSnap.isEmpty) {
                                localRepository.deleteItemsByOrderCloudId(doc.id)
                                val localItems = itemsSnap.documents.mapNotNull { itemDoc ->
                                    val fsItem = itemDoc.toObject(FsOrderItem::class.java) ?: return@mapNotNull null
                                    fsItem.toLocalOrderItem(localOrderId, doc.id)
                                }
                                if (localItems.isNotEmpty()) {
                                    localRepository.insertOrderItems(localItems)
                                }
                            }

                            val becameReady = fsOrder.status == OrderStatus.ENTREGADO &&
                                fsOrder.readyNotifiedAtMs == 0L &&
                                (prevStatus == null || prevStatus != OrderStatus.ENTREGADO)
                            if (becameReady) {
                                val savedOrder = localRepository.getOrderByCloudId(doc.id)
                                if (savedOrder != null) {
                                    _orderReadyAlertOrder.value = savedOrder
                                    markOrderReadyNotified(doc.id)
                                }
                            }
                        }
                    } catch (e: Exception) {
                        if (e is CancellationException) throw e
                        Log.w(TAG, "Error processing orders snapshot: ${e.message}")
                    }
                }
            }
        }

        synchronized(listenerRegistrations) {
            listenerRegistrations.add(profileListener)
            listenerRegistrations.add(productsListener)
            listenerRegistrations.add(salesListener)
            listenerRegistrations.add(saleItemsListener)
            listenerRegistrations.add(deliveryNotesListener)
            listenerRegistrations.add(customersListener)
            listenerRegistrations.add(suppliersListener)
            listenerRegistrations.add(purchaseInvoicesListener)
            listenerRegistrations.add(quotesListener)
            listenerRegistrations.add(expensesListener)
            listenerRegistrations.add(posUsersListener)
            listenerRegistrations.add(encryptedBackupListener)
            listenerRegistrations.add(ordersListener)
        }
    }

    private fun hasProductChanged(a: Product, b: Product): Boolean {
        return a.code != b.code ||
            a.name != b.name ||
            a.category != b.category ||
            abs(a.priceUsd - b.priceUsd) > 0.0001 ||
            abs(a.stock - b.stock) > 0.0001 ||
            abs(a.costPriceUsd - b.costPriceUsd) > 0.0001 ||
            a.invoiceNumber != b.invoiceNumber ||
            a.isTaxExempt != b.isTaxExempt ||
            a.hasCommission != b.hasCommission ||
            abs(a.commissionPercentage - b.commissionPercentage) > 0.0001 ||
            abs(a.commissionAmountUsd - b.commissionAmountUsd) > 0.0001 ||
            a.isRecipe != b.isRecipe ||
            a.isCombo != b.isCombo ||
            a.comboItemsJson != b.comboItemsJson ||
            a.allowDecimalQuantity != b.allowDecimalQuantity ||
            a.isPriceModifiable != b.isPriceModifiable ||
            abs(a.wholesalePriceUsd - b.wholesalePriceUsd) > 0.0001 ||
            a.aisleNumber != b.aisleNumber ||
            abs(a.aisleQuantity - b.aisleQuantity) > 0.0001 ||
            abs(a.depotQuantity - b.depotQuantity) > 0.0001 ||
            abs(a.counterQuantity - b.counterQuantity) > 0.0001 ||
            abs(a.minStockAlertQuantity - b.minStockAlertQuantity) > 0.0001 ||
            a.isLowStockAlertEnabled != b.isLowStockAlertEnabled
    }

    suspend fun syncCompanyProfile(
        storeName: String,
        storeRif: String,
        storePhone: String,
        storeAddress: String
    ): Result<Unit> {
        if (localRepository.prefs.supabaseOnly) return Result.success(Unit)
        val uid = currentUserId ?: return Result.success(Unit)
        val prefs = localRepository.prefs
        return try {
            ensureUserDocument(uid)
            val profileRef = firestore.collection("users").document(uid)
                .collection("company_profile").document("main")
            val snap = profileRef.get().await()
            val email = auth.currentUser?.email ?: prefs.googleAccount
            val profile = FsCompanyProfile(
                userId = uid,
                googleEmail = email,
                storeName = storeName.take(120),
                storeRif = storeRif.take(40),
                storePhone = storePhone.take(40),
                storeAddress = storeAddress.take(300),
                bcvRate = maxOf(1.0, prefs.lastBcvRate.toDouble()),
                minProfitMarginEnabled = prefs.isMinProfitMarginEnabled,
                minProfitMarginPercent = maxOf(0.0, prefs.minProfitMarginPercent.toDouble()),
                cashRegisterCommissionEnabled = prefs.isCashRegisterCommissionEnabled,
                commissionEnabledRegisters = prefs.commissionEnabledRegisters.take(200)
            )
            if (!snap.exists()) {
                profileRef.set(profile.toCreateMap(uid)).await()
            } else {
                profileRef.update(profile.toUpdateMap()).await()
            }
            scheduleEncryptedBackupSync()
            Result.success(Unit)
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            val err = FirestoreErrorHandler.handleFirestoreError(e, OperationType.WRITE, "users/$uid/company_profile/main")
            Result.failure(Exception(err))
        }
    }

    suspend fun syncCompanySettingsOnly(): Result<Unit> {
        val uid = currentUserId ?: return Result.success(Unit)
        val prefs = localRepository.prefs
        return syncCompanyProfile(
            storeName = if (isDefaultPlaceholderCompany(prefs.storeName, prefs.storeRif)) "" else prefs.storeName,
            storeRif = if (isDefaultPlaceholderCompany(prefs.storeName, prefs.storeRif)) "" else prefs.storeRif,
            storePhone = prefs.storePhone,
            storeAddress = prefs.storeAddress
        )
    }

    /**
     * Crea o actualiza un producto de forma transaccional en Firestore:
     * - Usa ID canónico determinista basado en código o nombre para evitar duplicados entre dispositivos.
     * - Si `stockDelta` != null, suma o resta ese delta a las existencias remotas actuales.
     * - Si `stockDelta` == null, preserva las existencias remotas si otro dispositivo las modificó en paralelo.
     * - Preserva `createdAt` en actualizaciones y migra documentos si cambió el código.
     */
    suspend fun syncProductDeltaOrUpsert(
        product: Product,
        stockDelta: Double? = null,
        isNewProduct: Boolean = false,
        oldProductBeforeEdit: Product? = null,
        raiseCostOnly: Boolean = false,
        scheduleBackup: Boolean = true
    ): Result<Unit> {
        if (localRepository.prefs.supabaseOnly) return Result.success(Unit)
        val uid = currentUserId ?: return Result.success(Unit)
        val productsCol = firestore.collection("users").document(uid).collection("products")
        val newDocId = FirestoreMappers.canonicalProductDocId(product)
        val oldDocId = oldProductBeforeEdit?.let { FirestoreMappers.canonicalProductDocId(it) }

        return try {
            val (resolvedStock, resolvedCost) = firestore.runTransaction { tx ->
                val newRef = productsCol.document(newDocId)
                val oldRef = if (oldDocId != null && oldDocId != newDocId) productsCol.document(oldDocId) else null

                val newSnap = tx.get(newRef)
                val oldSnap = oldRef?.let { tx.get(it) }

                val baseRemoteStock: Double? = when {
                    newSnap.exists() -> newSnap.getDouble("stock")
                    oldSnap?.exists() == true -> oldSnap.getDouble("stock")
                    else -> null
                }

                val targetStock = when {
                    product.isRecipe || product.isCombo -> 0.0
                    stockDelta != null -> {
                        if (baseRemoteStock != null) {
                            maxOf(0.0, baseRemoteStock + stockDelta)
                        } else {
                            maxOf(0.0, product.stock)
                        }
                    }
                    else -> {
                        if (isNewProduct && newSnap.exists()) {
                            maxOf(0.0, (baseRemoteStock ?: 0.0) + product.stock)
                        } else {
                            baseRemoteStock ?: maxOf(0.0, product.stock)
                        }
                    }
                }

                val remoteCost = newSnap.takeIf { it.exists() }?.getDouble("costPriceUsd")
                    ?: oldSnap?.takeIf { it.exists() }?.getDouble("costPriceUsd")
                val targetCost = if (raiseCostOnly && remoteCost != null) {
                    maxOf(remoteCost, product.costPriceUsd)
                } else {
                    maxOf(0.0, product.costPriceUsd)
                }

                val fsProd = product.toFsProduct(
                    uid = uid,
                    overrideStock = targetStock,
                    overrideCost = targetCost
                )
                if (newSnap.exists()) {
                    tx.update(newRef, fsProd.toUpdateMap())
                } else {
                    tx.set(newRef, fsProd.toCreateMap(uid))
                }
                if (oldSnap != null && oldSnap.exists()) {
                    tx.delete(oldSnap.reference)
                }

                targetStock to targetCost
            }.await()

            if (product.id > 0 && (abs(resolvedStock - product.stock) > 0.0001 || abs(resolvedCost - product.costPriceUsd) > 0.0001)) {
                localRoomSyncMutex.withLock {
                    localRepository.getProductById(product.id)?.let { current ->
                        localRepository.updateProduct(current.copy(stock = resolvedStock, costPriceUsd = resolvedCost))
                    }
                }
            }
            if (scheduleBackup) scheduleEncryptedBackupSync()
            Result.success(Unit)
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            val err = FirestoreErrorHandler.handleFirestoreError(e, OperationType.WRITE, "users/$uid/products/$newDocId")
            Result.failure(Exception(err))
        }
    }

    suspend fun syncProductDelete(product: Product): Result<Unit> {
        if (localRepository.prefs.supabaseOnly) return Result.success(Unit)
        val uid = currentUserId ?: return Result.success(Unit)
        val docId = FirestoreMappers.canonicalProductDocId(product)
        return try {
            firestore.collection("users").document(uid)
                .collection("products").document(docId)
                .delete()
                .await()
            scheduleEncryptedBackupSync()
            Result.success(Unit)
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            val err = FirestoreErrorHandler.handleFirestoreError(e, OperationType.DELETE, "users/$uid/products/$docId")
            Result.failure(Exception(err))
        }
    }

    /**
     * Registra una venta/factura y descuenta de forma atómica el stock remoto (incluyendo expansión de combos)
     * sobre las existencias actuales en Firestore. `preSaleCatalogProducts` debe reflejar los productos antes de descontar localmente.
     */
    suspend fun recordSaleAtomically(
        sale: Sale,
        items: List<SaleItem>,
        preSaleCatalogProducts: List<Product>,
        linkedOrderCloudId: String? = null,
        actorUsername: String = "",
        stockShortageAtCharge: Boolean = false,
        stockQuantitiesOverride: List<Pair<Int, Double>>? = null
    ): Result<Unit> {
        if (localRepository.prefs.supabaseOnly) return Result.success(Unit)
        val uid = currentUserId ?: return Result.success(Unit)
        val saleCloudId = FirestoreMappers.canonicalSaleDocId(sale)
        val userRef = firestore.collection("users").document(uid)
        val saleRef = userRef.collection("sales").document(saleCloudId)
        val productsCol = userRef.collection("products")
        val saleItemsCol = userRef.collection("sale_items")
        val linkedOrderRef = linkedOrderCloudId?.takeIf { it.isNotBlank() }?.let {
            userRef.collection("orders").document(it)
        }

        val stockDeltas = FirestoreMappers.expandStockDeltas(
            lineItems = stockQuantitiesOverride ?: items.map { it.productId to it.quantity },
            catalogProducts = preSaleCatalogProducts,
            multiplier = -1.0
        )

        return try {
            val nowMs = System.currentTimeMillis()
            firestore.runTransaction { tx ->
                // 1. Todas las lecturas primero (requisito estricto de Firestore runTransaction)
                val existingSaleSnap = tx.get(saleRef)
                val prodSnaps = stockDeltas.keys.associateWith { docId ->
                    tx.get(productsCol.document(docId))
                }
                val orderSnap = linkedOrderRef?.let { tx.get(it) }

                // Validar pedido enlazado antes de escribir
                if (orderSnap != null && orderSnap.exists()) {
                    val existingPaymentStatus = orderSnap.getString("paymentStatus").orEmpty()
                    val existingSaleCloudId = orderSnap.getString("saleCloudId").orEmpty()
                    if (existingPaymentStatus == OrderPaymentStatus.COBRADO &&
                        existingSaleCloudId.isNotBlank() &&
                        existingSaleCloudId != saleCloudId
                    ) {
                        throw IllegalStateException("Este pedido ya fue cobrado en otro equipo")
                    }
                }

                // 2. Descontar inventario solo si esta venta no había sido procesada previamente
                if (!existingSaleSnap.exists()) {
                    for ((docId, deltaPair) in stockDeltas) {
                        val (delta, preProd) = deltaPair
                        val snap = prodSnaps[docId] ?: continue
                        if (snap.exists()) {
                            val remoteStock = snap.getDouble("stock") ?: preProd.stock
                            val newStock = maxOf(0.0, remoteStock + delta)
                            tx.update(
                                snap.reference,
                                mapOf("stock" to newStock, "updatedAt" to FieldValue.serverTimestamp())
                            )
                        } else {
                            val postStock = maxOf(0.0, preProd.stock + delta)
                            tx.set(snap.reference, preProd.toFsProduct(uid, overrideStock = postStock).toCreateMap(uid))
                        }
                    }
                }

                // 3. Registrar cabecera e ítems de factura
                tx.set(saleRef, sale.toFsSale(uid, localRepository.prefs.deviceUniqueId).toCreateMap(uid))

                for ((index, item) in items.withIndex()) {
                    val itemCloudId = "${saleCloudId}_$index".take(128)
                    val matchedProd = preSaleCatalogProducts.find { it.id == item.productId }
                    val prodCloudId = if (matchedProd != null) {
                        FirestoreMappers.canonicalProductDocId(matchedProd)
                    } else {
                        item.productId.toString()
                    }
                    val fsItem = FsSaleItem(
                        userId = uid,
                        saleCloudId = saleCloudId,
                        productCloudId = prodCloudId,
                        productName = item.productName,
                        quantity = item.quantity,
                        priceUsd = item.priceUsd,
                        taxExempt = item.isTaxExempt,
                        commissionUsd = item.commissionUsd
                    )
                    tx.set(saleItemsCol.document(itemCloudId), fsItem.toCreateMap(uid))
                }

                // 4. Si viene de un pedido por cobrar, marcarlo COBRADO y enlazar en la misma transacción
                if (orderSnap != null && orderSnap.exists()) {
                    tx.update(
                        orderSnap.reference,
                        mapOf(
                            "paymentStatus" to OrderPaymentStatus.COBRADO,
                            "saleCloudId" to saleCloudId,
                            "saleLocalId" to maxOf(0, sale.id),
                            "chargedAtMs" to nowMs,
                            "chargedBy" to actorUsername.take(80),
                            "stockShortageAtCharge" to stockShortageAtCharge,
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    )
                }
            }.await()

            scheduleEncryptedBackupSync()
            Result.success(Unit)
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            val err = if (e is IllegalStateException && e.message?.contains("ya fue cobrado") == true) {
                e.message!!
            } else {
                FirestoreErrorHandler.handleFirestoreError(e, OperationType.WRITE, "users/$uid/sales/$saleCloudId")
            }
            _lastError.value = err
            Result.failure(Exception(err))
        }
    }

    suspend fun recordOrderAtomically(order: Order, items: List<OrderItem>): Result<Unit> {
        if (localRepository.prefs.supabaseOnly) return Result.success(Unit)
        val uid = currentUserId ?: return Result.success(Unit)
        val orderCloudId = order.cloudId.ifBlank { FirestoreMappers.canonicalOrderDocId(order) }
        val userRef = firestore.collection("users").document(uid)
        val orderRef = userRef.collection("orders").document(orderCloudId)
        val orderItemsCol = userRef.collection("order_items")

        return try {
            firestore.runTransaction { tx ->
                // 1. Lectura primero
                val existingSnap = tx.get(orderRef)
                if (existingSnap.exists()) {
                    return@runTransaction
                }

                // 2. Escrituras (idempotente por id canónico)
                tx.set(orderRef, order.copy(cloudId = orderCloudId).toFsOrder(uid).toCreateMap(uid))
                items.forEachIndexed { index, item ->
                    val itemDocId = FirestoreMappers.canonicalOrderItemDocId(orderCloudId, index)
                    tx.set(
                        orderItemsCol.document(itemDocId),
                        item.copy(position = index).toFsOrderItem(uid, orderCloudId).toCreateMap(uid)
                    )
                }
            }.await()
            Result.success(Unit)
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            val err = FirestoreErrorHandler.handleFirestoreError(e, OperationType.WRITE, "users/$uid/orders/$orderCloudId")
            _lastError.value = err
            Result.failure(Exception(err))
        }
    }

    suspend fun updateOrderStatusAtomically(
        orderCloudId: String,
        target: String,
        actorUsername: String,
        actorRole: String,
        reason: String = ""
    ): Result<Unit> {
        if (localRepository.prefs.supabaseOnly) return Result.success(Unit)
        val uid = currentUserId ?: return Result.failure(Exception("Debes iniciar sesión para actualizar pedidos."))
        val targetNorm = target.trim().uppercase()
        if (targetNorm !in OrderStatus.ALL) {
            return Result.failure(Exception("Estado de pedido inválido."))
        }
        val userRef = firestore.collection("users").document(uid)
        val orderRef = userRef.collection("orders").document(orderCloudId)
        val orderItemsCol = userRef.collection("order_items")

        // Pre-fetch local fallback for reconciliation outside transaction
        val localOrder = localRepository.getOrderByCloudId(orderCloudId)
        val localItems = if (localOrder != null) localRepository.getItemsByOrderCloudId(orderCloudId) else emptyList()
        val nowMs = System.currentTimeMillis()

        return try {
            firestore.runTransaction { tx ->
                val snap = tx.get(orderRef)
                val currentStatus = if (snap.exists()) {
                    snap.getString("status").orEmpty().ifBlank { OrderStatus.PENDIENTE }
                } else {
                    if (localOrder == null) {
                        throw IllegalStateException("No se encontró el pedido para actualizar.")
                    }
                    localOrder.status
                }

                if (currentStatus.equals(targetNorm, ignoreCase = true)) {
                    return@runTransaction
                }

                if (!OrderTransitions.canTransition(currentStatus, targetNorm)) {
                    throw IllegalStateException(OrderTransitions.rejectionMessage(currentStatus, targetNorm))
                }

                if (!snap.exists() && localOrder != null) {
                    val created = localOrder.copy(
                        cloudId = orderCloudId,
                        status = targetNorm,
                        statusChangedAtMs = nowMs,
                        statusChangedBy = actorUsername.take(80),
                        deliveredAtMs = if (targetNorm == OrderStatus.ENTREGADO) nowMs else localOrder.deliveredAtMs,
                        cancelledAtMs = if (targetNorm == OrderStatus.CANCELADO) nowMs else localOrder.cancelledAtMs,
                        cancelledBy = if (targetNorm == OrderStatus.CANCELADO) actorUsername.take(80) else localOrder.cancelledBy,
                        cancelReason = if (targetNorm == OrderStatus.CANCELADO) reason.take(300) else localOrder.cancelReason,
                        updatedAtMs = nowMs
                    )
                    tx.set(orderRef, created.toFsOrder(uid).toCreateMap(uid))
                    localItems.forEachIndexed { index, item ->
                        val itemDocId = FirestoreMappers.canonicalOrderItemDocId(orderCloudId, index)
                        tx.set(orderItemsCol.document(itemDocId), item.toFsOrderItem(uid, orderCloudId).toCreateMap(uid))
                    }
                } else {
                    val updates = mutableMapOf<String, Any>(
                        "status" to targetNorm,
                        "statusChangedAtMs" to nowMs,
                        "statusChangedBy" to actorUsername.take(80),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                    if (targetNorm == OrderStatus.ENTREGADO) {
                        updates["deliveredAtMs"] = nowMs
                    } else if (targetNorm == OrderStatus.CANCELADO) {
                        updates["cancelledAtMs"] = nowMs
                        updates["cancelledBy"] = actorUsername.take(80)
                        updates["cancelReason"] = reason.take(300)
                    }
                    tx.update(orderRef, updates)
                }
            }.await()

            if (localOrder != null) {
                localRepository.updateOrder(
                    localOrder.copy(
                        status = targetNorm,
                        statusChangedAtMs = nowMs,
                        statusChangedBy = actorUsername.take(80),
                        deliveredAtMs = if (targetNorm == OrderStatus.ENTREGADO) nowMs else localOrder.deliveredAtMs,
                        cancelledAtMs = if (targetNorm == OrderStatus.CANCELADO) nowMs else localOrder.cancelledAtMs,
                        cancelledBy = if (targetNorm == OrderStatus.CANCELADO) actorUsername.take(80) else localOrder.cancelledBy,
                        cancelReason = if (targetNorm == OrderStatus.CANCELADO) reason.take(300) else localOrder.cancelReason,
                        updatedAtMs = nowMs
                    )
                )
            }
            Result.success(Unit)
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            val err = if (e is IllegalStateException) {
                e.message ?: "Transición de pedido no permitida."
            } else {
                FirestoreErrorHandler.handleFirestoreError(e, OperationType.UPDATE, "users/$uid/orders/$orderCloudId")
            }
            _lastError.value = err
            Result.failure(Exception(err))
        }
    }

    suspend fun fetchRemoteOrderByCloudId(orderCloudId: String): FsOrder? {
        val uid = currentUserId ?: return null
        return try {
            val snap = firestore.collection("users").document(uid)
                .collection("orders").document(orderCloudId)
                .get()
                .await()
            if (snap.exists()) snap.toObject(FsOrder::class.java) else null
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            null
        }
    }

    suspend fun markOrderReadyNotified(orderCloudId: String) {
        val nowMs = System.currentTimeMillis()
        localRepository.getOrderByCloudId(orderCloudId)?.let { local ->
            localRepository.updateOrder(local.copy(readyNotifiedAtMs = nowMs))
        }
        if (localRepository.prefs.supabaseOnly) return
        val uid = currentUserId ?: return
        try {
            firestore.collection("users").document(uid)
                .collection("orders").document(orderCloudId)
                .update(
                    mapOf(
                        "readyNotifiedAtMs" to nowMs,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
                .await()
        } catch (e: Exception) {
            if (e is CancellationException) throw e
        }
    }

    suspend fun cancelOrderLinkedToSale(sale: Sale, actorUsername: String): Result<Unit> {
        if (localRepository.prefs.supabaseOnly) return Result.success(Unit)
        val saleCloudId = FirestoreMappers.canonicalSaleDocId(sale)
        val linkedOrder = localRepository.getOrderBySaleCloudId(saleCloudId)
            ?: (if (sale.id > 0) localRepository.getOrderBySaleLocalId(sale.id) else null)
            ?: return Result.success(Unit)
        if (linkedOrder.status == OrderStatus.CANCELADO || linkedOrder.status == OrderStatus.ENTREGADO) {
            return Result.success(Unit)
        }
        return updateOrderStatusAtomically(
            orderCloudId = linkedOrder.cloudId,
            target = OrderStatus.CANCELADO,
            actorUsername = actorUsername,
            actorRole = "ADMIN",
            reason = "Venta anulada"
        )
    }

    suspend fun reconcileOrdersOnStart() {
        if (localRepository.prefs.supabaseOnly) return
        val uid = currentUserId ?: return
        val userRef = firestore.collection("users").document(uid)
        localRoomSyncMutex.withLock {
            try {
                val remoteSnap = userRef.collection("orders").get().await()
                val remoteById = remoteSnap.documents.associateBy { it.id }
                val localOrders = localRepository.getAllOrdersList()
                val localById = localOrders.associateBy { it.cloudId.ifBlank { FirestoreMappers.canonicalOrderDocId(it) } }

                // 1. Subir pedidos locales faltantes en Firestore (idempotente por id canónico)
                for (local in localOrders) {
                    val cloudId = local.cloudId.ifBlank { FirestoreMappers.canonicalOrderDocId(local) }
                    if (local.cloudId.isBlank()) {
                        localRepository.updateOrder(local.copy(cloudId = cloudId))
                    }
                    if (cloudId !in remoteById) {
                        val items = localRepository.getItemsByOrderLocalId(local.id)
                            .ifEmpty { localRepository.getItemsByOrderCloudId(cloudId) }
                        recordOrderAtomically(local.copy(cloudId = cloudId), items)
                    }
                }

                // 2. Bajar pedidos remotos que falten en local o hayan avanzado
                for ((docId, doc) in remoteById) {
                    val fsOrder = doc.toObject(FsOrder::class.java) ?: continue
                    val existing = localById[docId]
                    val localId = if (existing == null) {
                        localRepository.insertOrder(fsOrder.toLocalOrder()).toInt()
                    } else if (fsOrder.updatedAtMs >= existing.updatedAtMs || fsOrder.status != existing.status || fsOrder.paymentStatus != existing.paymentStatus) {
                        localRepository.updateOrder(fsOrder.toLocalOrder(existingLocalId = existing.id))
                        existing.id
                    } else {
                        existing.id
                    }
                    val existingItems = localRepository.getItemsByOrderCloudId(docId)
                    if (existingItems.isEmpty()) {
                        val itemsSnap = userRef.collection("order_items")
                            .whereEqualTo("orderCloudId", docId)
                            .get()
                            .await()
                        val localItems = itemsSnap.documents.mapNotNull { itemDoc ->
                            itemDoc.toObject(FsOrderItem::class.java)?.toLocalOrderItem(localId, docId)
                        }
                        if (localItems.isNotEmpty()) {
                            localRepository.insertOrderItems(localItems)
                        }
                    }
                }
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                Log.w(TAG, "Order reconciliation on start failed: ${e.message}")
            }
        }
    }

    suspend fun syncSaleUpdate(sale: Sale): Result<Unit> {
        if (localRepository.prefs.supabaseOnly) return Result.success(Unit)
        val uid = currentUserId ?: return Result.success(Unit)
        val saleCloudId = FirestoreMappers.canonicalSaleDocId(sale)
        val saleRef = firestore.collection("users").document(uid).collection("sales").document(saleCloudId)
        return try {
            val snap = saleRef.get().await()
            if (snap.exists()) {
                saleRef.update(
                    mapOf(
                        "creditPaid" to sale.isCreditPaid,
                        "creditPaidAmountUsd" to maxOf(0.0, sale.creditPaidAmountUsd),
                        "creditNotes" to sale.creditNotes.take(500),
                        "withholdingVoucherNumber" to sale.withholdingVoucherNumber.take(80),
                        "withholdingStatus" to sale.withholdingStatus.take(40),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            } else {
                saleRef.set(sale.toFsSale(uid, localRepository.prefs.deviceUniqueId).toCreateMap(uid)).await()
            }
            scheduleEncryptedBackupSync()
            Result.success(Unit)
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            val err = FirestoreErrorHandler.handleFirestoreError(e, OperationType.UPDATE, "users/$uid/sales/$saleCloudId")
            Result.failure(Exception(err))
        }
    }

    /**
     * Registra un recibo / nota de entrega de forma atómica descontando las existencias en Firestore.
     */
    suspend fun recordDeliveryNoteAtomically(
        note: DeliveryNote,
        items: List<DeliveryNoteItem>,
        preNoteCatalogProducts: List<Product>
    ): Result<Unit> {
        if (localRepository.prefs.supabaseOnly) return Result.success(Unit)
        val uid = currentUserId ?: return Result.success(Unit)
        val dnCloudId = FirestoreMappers.canonicalDeliveryNoteDocId(note)
        val userRef = firestore.collection("users").document(uid)
        val noteRef = userRef.collection("delivery_notes").document(dnCloudId)
        val productsCol = userRef.collection("products")
        val noteItemsCol = userRef.collection("delivery_note_items")

        val stockDeltas = FirestoreMappers.expandStockDeltas(
            lineItems = items.map { it.productId to it.quantity },
            catalogProducts = preNoteCatalogProducts,
            multiplier = -1.0
        )

        return try {
            firestore.runTransaction { tx ->
                val existingSnap = tx.get(noteRef)
                val prodSnaps = stockDeltas.keys.associateWith { docId ->
                    tx.get(productsCol.document(docId))
                }

                if (!existingSnap.exists()) {
                    for ((docId, deltaPair) in stockDeltas) {
                        val (delta, preProd) = deltaPair
                        val snap = prodSnaps[docId] ?: continue
                        if (snap.exists()) {
                            val remoteStock = snap.getDouble("stock") ?: preProd.stock
                            val newStock = maxOf(0.0, remoteStock + delta)
                            tx.update(
                                snap.reference,
                                mapOf("stock" to newStock, "updatedAt" to FieldValue.serverTimestamp())
                            )
                        } else {
                            val postStock = maxOf(0.0, preProd.stock + delta)
                            tx.set(snap.reference, preProd.toFsProduct(uid, overrideStock = postStock).toCreateMap(uid))
                        }
                    }
                }

                tx.set(noteRef, note.toFsDeliveryNote(uid).toCreateMap(uid))

                for ((index, item) in items.withIndex()) {
                    val itemCloudId = "${dnCloudId}_$index".take(128)
                    val matchedProd = preNoteCatalogProducts.find { it.id == item.productId }
                    val prodCloudId = if (matchedProd != null) {
                        FirestoreMappers.canonicalProductDocId(matchedProd)
                    } else {
                        item.productId.toString()
                    }
                    val fsItem = FsDeliveryNoteItem(
                        userId = uid,
                        deliveryNoteCloudId = dnCloudId,
                        productCloudId = prodCloudId,
                        productName = item.productName,
                        quantity = item.quantity,
                        priceUsd = item.priceUsd
                    )
                    tx.set(noteItemsCol.document(itemCloudId), fsItem.toCreateMap(uid))
                }
            }.await()

            scheduleEncryptedBackupSync()
            Result.success(Unit)
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            val err = FirestoreErrorHandler.handleFirestoreError(e, OperationType.WRITE, "users/$uid/delivery_notes/$dnCloudId")
            Result.failure(Exception(err))
        }
    }

    /**
     * Anula un recibo / nota de entrega de forma idempotente: solo devuelve las existencias
     * una única vez incluso si la anulación se intenta desde dos dispositivos en paralelo.
     */
    suspend fun cancelDeliveryNoteAtomically(
        note: DeliveryNote,
        items: List<DeliveryNoteItem>,
        catalogProducts: List<Product>
    ): Result<Unit> {
        if (localRepository.prefs.supabaseOnly) return Result.success(Unit)
        val uid = currentUserId ?: return Result.success(Unit)
        val dnCloudId = FirestoreMappers.canonicalDeliveryNoteDocId(note)
        val userRef = firestore.collection("users").document(uid)
        val noteRef = userRef.collection("delivery_notes").document(dnCloudId)
        val productsCol = userRef.collection("products")

        val returnDeltas = FirestoreMappers.expandStockDeltas(
            lineItems = items.map { it.productId to it.quantity },
            catalogProducts = catalogProducts,
            multiplier = +1.0
        )

        return try {
            firestore.runTransaction { tx ->
                val noteSnap = tx.get(noteRef)
                val remoteAlreadyCancelled = noteSnap.exists() && noteSnap.getString("status") == "ANULADO"
                val prodSnaps = if (!remoteAlreadyCancelled) {
                    returnDeltas.keys.associateWith { docId -> tx.get(productsCol.document(docId)) }
                } else emptyMap()

                if (!remoteAlreadyCancelled) {
                    for ((docId, deltaPair) in returnDeltas) {
                        val (delta, prod) = deltaPair
                        val snap = prodSnaps[docId] ?: continue
                        if (snap.exists()) {
                            val remoteStock = snap.getDouble("stock") ?: prod.stock
                            val newStock = maxOf(0.0, remoteStock + delta)
                            tx.update(
                                snap.reference,
                                mapOf("stock" to newStock, "updatedAt" to FieldValue.serverTimestamp())
                            )
                        }
                    }
                    if (noteSnap.exists()) {
                        tx.update(
                            noteRef,
                            mapOf("status" to "ANULADO", "updatedAt" to FieldValue.serverTimestamp())
                        )
                    } else {
                        tx.set(noteRef, note.copy(status = "ANULADO").toFsDeliveryNote(uid).toCreateMap(uid))
                    }
                }
            }.await()

            scheduleEncryptedBackupSync()
            Result.success(Unit)
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            val err = FirestoreErrorHandler.handleFirestoreError(e, OperationType.UPDATE, "users/$uid/delivery_notes/$dnCloudId")
            Result.failure(Exception(err))
        }
    }

    suspend fun syncAiBatchInventoryUpdates(
        items: List<AiBatchProductUpdate>,
        supplier: Supplier? = null,
        purchaseInvoice: PurchaseInvoice? = null
    ): Result<Unit> {
        if (localRepository.prefs.supabaseOnly) return Result.success(Unit)
        val uid = currentUserId ?: return Result.success(Unit)
        return try {
            if (supplier != null) {
                syncSupplier(supplier, scheduleBackup = false)
            }
            for (entry in items) {
                syncProductDeltaOrUpsert(
                    product = entry.product,
                    stockDelta = entry.stockDelta,
                    isNewProduct = entry.isNewProduct,
                    oldProductBeforeEdit = entry.oldProductBeforeEdit,
                    raiseCostOnly = entry.raiseCostOnly,
                    scheduleBackup = false
                )
            }
            if (purchaseInvoice != null) {
                syncPurchaseInvoice(purchaseInvoice, supplier, scheduleBackup = false)
            }
            scheduleEncryptedBackupSync()
            Result.success(Unit)
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            val err = FirestoreErrorHandler.handleFirestoreError(e, OperationType.WRITE, "users/$uid/products")
            Result.failure(Exception(err))
        }
    }

    suspend fun syncCustomer(customer: Customer, scheduleBackup: Boolean = true): Result<Unit> {
        if (localRepository.prefs.supabaseOnly) return Result.success(Unit)
        val uid = currentUserId ?: return Result.success(Unit)
        val docId = FirestoreMappers.canonicalCustomerDocId(customer)
        val ref = firestore.collection("users").document(uid).collection("customers").document(docId)
        return try {
            val snap = ref.get().await()
            val fsCust = customer.toFsCustomer(uid)
            if (snap.exists()) {
                ref.update(fsCust.toUpdateMap()).await()
            } else {
                ref.set(fsCust.toCreateMap(uid)).await()
            }
            if (scheduleBackup) scheduleEncryptedBackupSync()
            Result.success(Unit)
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            val err = FirestoreErrorHandler.handleFirestoreError(e, OperationType.WRITE, "users/$uid/customers/$docId")
            Result.failure(Exception(err))
        }
    }

    suspend fun syncSupplier(supplier: Supplier, scheduleBackup: Boolean = true): Result<Unit> {
        if (localRepository.prefs.supabaseOnly) return Result.success(Unit)
        val uid = currentUserId ?: return Result.success(Unit)
        val docId = FirestoreMappers.canonicalSupplierDocId(supplier)
        val ref = firestore.collection("users").document(uid).collection("suppliers").document(docId)
        return try {
            val snap = ref.get().await()
            val fsSup = supplier.toFsSupplier(uid)
            if (snap.exists()) {
                ref.update(
                    mapOf(
                        "name" to supplier.name.trim().ifBlank { "Proveedor" }.take(160),
                        "documentId" to supplier.documentId.take(60),
                        "phone" to supplier.phone.take(40),
                        "address" to supplier.address.take(300),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            } else {
                ref.set(fsSup.toCreateMap(uid)).await()
            }
            if (scheduleBackup) scheduleEncryptedBackupSync()
            Result.success(Unit)
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            val err = FirestoreErrorHandler.handleFirestoreError(e, OperationType.WRITE, "users/$uid/suppliers/$docId")
            Result.failure(Exception(err))
        }
    }

    suspend fun syncPurchaseInvoice(
        invoice: PurchaseInvoice,
        supplier: Supplier?,
        scheduleBackup: Boolean = true
    ): Result<Unit> {
        if (localRepository.prefs.supabaseOnly) return Result.success(Unit)
        val uid = currentUserId ?: return Result.success(Unit)
        val docId = FirestoreMappers.canonicalPurchaseInvoiceDocId(invoice)
        val supCloudId = supplier?.let { FirestoreMappers.canonicalSupplierDocId(it) }.orEmpty()
        val ref = firestore.collection("users").document(uid).collection("purchase_invoices").document(docId)
        return try {
            val snap = ref.get().await()
            if (snap.exists()) {
                ref.update(
                    mapOf(
                        "paid" to invoice.isPaid,
                        "paidTimestamp" to maxOf(0L, invoice.paidTimestamp),
                        "paymentNotes" to invoice.paymentNotes.take(400),
                        "withholdingVoucherNumber" to invoice.withholdingVoucherNumber.take(80),
                        "withholdingStatus" to invoice.withholdingStatus.take(40),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            } else {
                ref.set(invoice.toFsPurchaseInvoice(uid, supCloudId).toCreateMap(uid)).await()
            }
            if (scheduleBackup) scheduleEncryptedBackupSync()
            Result.success(Unit)
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            val err = FirestoreErrorHandler.handleFirestoreError(e, OperationType.WRITE, "users/$uid/purchase_invoices/$docId")
            Result.failure(Exception(err))
        }
    }

    suspend fun syncQuote(
        quote: Quote,
        items: List<QuoteItem>,
        catalogProducts: List<Product>,
        scheduleBackup: Boolean = true
    ): Result<Unit> {
        if (localRepository.prefs.supabaseOnly) return Result.success(Unit)
        val uid = currentUserId ?: return Result.success(Unit)
        val quoteCloudId = FirestoreMappers.canonicalQuoteDocId(quote)
        val userRef = firestore.collection("users").document(uid)
        val quoteRef = userRef.collection("quotes").document(quoteCloudId)
        val quoteItemsCol = userRef.collection("quote_items")

        return try {
            firestore.runTransaction { tx ->
                tx.set(quoteRef, quote.toFsQuote(uid).toCreateMap(uid))
                for ((idx, item) in items.withIndex()) {
                    val itemCloudId = "${quoteCloudId}_$idx".take(128)
                    val matchedProd = catalogProducts.find { it.id == item.productId }
                    val prodCloudId = if (matchedProd != null) {
                        FirestoreMappers.canonicalProductDocId(matchedProd)
                    } else {
                        item.productId.toString()
                    }
                    val fsItem = FsQuoteItem(
                        userId = uid,
                        quoteCloudId = quoteCloudId,
                        productCloudId = prodCloudId,
                        productName = item.productName,
                        quantity = item.quantity,
                        priceUsd = item.priceUsd,
                        taxExempt = item.isTaxExempt
                    )
                    tx.set(quoteItemsCol.document(itemCloudId), fsItem.toCreateMap(uid))
                }
            }.await()
            if (scheduleBackup) scheduleEncryptedBackupSync()
            Result.success(Unit)
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            val err = FirestoreErrorHandler.handleFirestoreError(e, OperationType.WRITE, "users/$uid/quotes/$quoteCloudId")
            Result.failure(Exception(err))
        }
    }

    suspend fun syncQuoteStatus(quote: Quote, newStatus: String): Result<Unit> {
        if (localRepository.prefs.supabaseOnly) return Result.success(Unit)
        val uid = currentUserId ?: return Result.success(Unit)
        val quoteCloudId = FirestoreMappers.canonicalQuoteDocId(quote)
        val quoteRef = firestore.collection("users").document(uid).collection("quotes").document(quoteCloudId)
        val safeStatus = if (newStatus in listOf("VIGENTE", "ACEPTADO", "FACTURADO", "ANULADO")) newStatus else "VIGENTE"
        return try {
            val snap = quoteRef.get().await()
            if (snap.exists()) {
                quoteRef.update(
                    mapOf("status" to safeStatus, "updatedAt" to FieldValue.serverTimestamp())
                ).await()
            } else {
                quoteRef.set(quote.copy(status = safeStatus).toFsQuote(uid).toCreateMap(uid)).await()
            }
            scheduleEncryptedBackupSync()
            Result.success(Unit)
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            val err = FirestoreErrorHandler.handleFirestoreError(e, OperationType.UPDATE, "users/$uid/quotes/$quoteCloudId")
            Result.failure(Exception(err))
        }
    }

    suspend fun syncQuoteDelete(quote: Quote): Result<Unit> {
        if (localRepository.prefs.supabaseOnly) return Result.success(Unit)
        val uid = currentUserId ?: return Result.success(Unit)
        val quoteCloudId = FirestoreMappers.canonicalQuoteDocId(quote)
        return try {
            firestore.collection("users").document(uid)
                .collection("quotes").document(quoteCloudId)
                .delete()
                .await()
            scheduleEncryptedBackupSync()
            Result.success(Unit)
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            val err = FirestoreErrorHandler.handleFirestoreError(e, OperationType.DELETE, "users/$uid/quotes/$quoteCloudId")
            Result.failure(Exception(err))
        }
    }

    suspend fun syncExpense(expense: Expense, scheduleBackup: Boolean = true): Result<Unit> {
        if (localRepository.prefs.supabaseOnly) return Result.success(Unit)
        val uid = currentUserId ?: return Result.success(Unit)
        val docId = FirestoreMappers.canonicalExpenseDocId(expense)
        val ref = firestore.collection("users").document(uid).collection("expenses").document(docId)
        return try {
            ref.set(expense.toFsExpense(uid).toCreateMap(uid)).await()
            if (scheduleBackup) scheduleEncryptedBackupSync()
            Result.success(Unit)
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            val err = FirestoreErrorHandler.handleFirestoreError(e, OperationType.WRITE, "users/$uid/expenses/$docId")
            Result.failure(Exception(err))
        }
    }

    suspend fun syncExpenseDelete(expense: Expense): Result<Unit> {
        if (localRepository.prefs.supabaseOnly) return Result.success(Unit)
        val uid = currentUserId ?: return Result.success(Unit)
        val docId = FirestoreMappers.canonicalExpenseDocId(expense)
        return try {
            firestore.collection("users").document(uid)
                .collection("expenses").document(docId)
                .delete()
                .await()
            scheduleEncryptedBackupSync()
            Result.success(Unit)
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            val err = FirestoreErrorHandler.handleFirestoreError(e, OperationType.DELETE, "users/$uid/expenses/$docId")
            Result.failure(Exception(err))
        }
    }

    suspend fun syncPosUser(user: User, scheduleBackup: Boolean = true): Result<Unit> {
        if (localRepository.prefs.supabaseOnly) return Result.success(Unit)
        if ((BuildConfig.MASTER_USER.isNotBlank() && user.username.equals(BuildConfig.MASTER_USER, true)) || user.username.equals("default", true)) {
            return Result.success(Unit)
        }
        val uid = currentUserId ?: return Result.success(Unit)
        val docId = FirestoreMappers.canonicalPosUserDocId(user.username)
        val ref = firestore.collection("users").document(uid).collection("pos_users").document(docId)
        return try {
            val snap = ref.get().await()
            val fsUser = user.toFsPosUser(uid)
            if (snap.exists()) {
                ref.update(fsUser.toUpdateMap()).await()
            } else {
                ref.set(fsUser.toCreateMap(uid)).await()
            }
            if (scheduleBackup) scheduleEncryptedBackupSync()
            Result.success(Unit)
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            val err = FirestoreErrorHandler.handleFirestoreError(e, OperationType.WRITE, "users/$uid/pos_users/$docId")
            Result.failure(Exception(err))
        }
    }

    suspend fun syncPosUserDelete(user: User): Result<Unit> {
        if (localRepository.prefs.supabaseOnly) return Result.success(Unit)
        if ((BuildConfig.MASTER_USER.isNotBlank() && user.username.equals(BuildConfig.MASTER_USER, true)) || user.username.equals("default", true)) {
            return Result.success(Unit)
        }
        val uid = currentUserId ?: return Result.success(Unit)
        val docId = FirestoreMappers.canonicalPosUserDocId(user.username)
        return try {
            firestore.collection("users").document(uid)
                .collection("pos_users").document(docId)
                .delete()
                .await()
            scheduleEncryptedBackupSync()
            Result.success(Unit)
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            val err = FirestoreErrorHandler.handleFirestoreError(e, OperationType.DELETE, "users/$uid/pos_users/$docId")
            Result.failure(Exception(err))
        }
    }

    /**
     * Generates an AES-256-GCM encrypted JSON backup of the local Room database and
     * overwrites/modifies the single cloud record `users/{uid}/encrypted_backups/latest`
     * after merging any unseen changes uploaded by another device so no parallel updates are lost.
     */
    suspend fun uploadEncryptedJsonBackup(skipIfLocalEmptyAndRemoteExists: Boolean = false): Result<String> {
        if (localRepository.prefs.supabaseOnly) {
            return Result.failure(Exception("Sincronización con Firestore desactivada (Modo Solo Supabase)."))
        }
        val uid = currentUserId ?: return Result.failure(Exception("Debes iniciar sesión con Google para respaldar en Firebase."))
        val prefs = localRepository.prefs
        return backupSyncMutex.withLock {
            _isUploadingEncryptedBackup.value = true
            try {
                ensureUserDocument(uid)
                val userRef = firestore.collection("users").document(uid)
                val backupRef = userRef.collection("encrypted_backups").document(ENCRYPTED_BACKUP_DOC_ID)
                val existingSnap = backupRef.get().await()

                // Si otro dispositivo publicó cambios más recientes en el respaldo antes de nuestro upload, fusionarlos primero
                if (existingSnap.exists()) {
                    val remote = existingSnap.toObject(
                        FsEncryptedBackup::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                    if (remote != null &&
                        remote.deviceId.isNotBlank() &&
                        remote.deviceId != prefs.deviceUniqueId &&
                        remote.exportedAtMs > prefs.lastMergedRemoteBackupExportedAtMs &&
                        remote.encryptedPayload.isNotBlank()
                    ) {
                        mergeRemoteEncryptedBackup(remote = remote, preserveLocalStock = true)
                    }
                }

                val db = AppDatabase.getDatabase(context)
                val backupManager = SecureEncryptedBackupManager(context, db)
                val payload = backupManager.exportEncryptedBytes(
                    storeName = prefs.storeName,
                    storeRif = prefs.storeRif,
                    prefs = prefs,
                    compressGzip = true
                ).getOrElse { err ->
                    return@withLock Result.failure(err)
                }

                val isLocalEmpty = payload.productsCount == 0 &&
                    payload.salesCount == 0 &&
                    payload.customersCount == 0 &&
                    !prefs.isCompanyRegistered &&
                    !prefs.isLicensed

                if (skipIfLocalEmptyAndRemoteExists && isLocalEmpty && existingSnap.exists()) {
                    Log.i(TAG, "Skipping auto encrypted backup: local DB is empty and cloud backup already exists.")
                    return@withLock Result.success("Respaldo remoto preservado (dispositivo local sin datos aún).")
                }

                val encodedPayload = Base64.encodeToString(payload.encryptedBytes, Base64.NO_WRAP)
                if (encodedPayload.length > MAX_FIRESTORE_PAYLOAD_CHARS) {
                    return@withLock Result.failure(
                        Exception("El respaldo encriptado (${encodedPayload.length} bytes) excede el límite de 1 MB de Firestore.")
                    )
                }

                val deviceModel = "${Build.MANUFACTURER.replaceFirstChar { it.uppercase() }} ${Build.MODEL}".take(120)
                val email = (auth.currentUser?.email ?: prefs.googleAccount).take(200)
                val fsBackup = FsEncryptedBackup(
                    userId = uid,
                    googleEmail = email,
                    storeName = prefs.storeName.take(120),
                    storeRif = prefs.storeRif.take(40),
                    deviceId = prefs.deviceUniqueId.take(128),
                    deviceModel = deviceModel,
                    formatVersion = payload.formatVersion,
                    productsCount = payload.productsCount,
                    salesCount = payload.salesCount,
                    customersCount = payload.customersCount,
                    exportedAtMs = payload.exportedAt,
                    encryptedPayload = encodedPayload
                )

                if (!existingSnap.exists()) {
                    backupRef.set(fsBackup.toCreateMap(uid)).await()
                } else {
                    backupRef.update(fsBackup.toUpdateMap()).await()
                }

                registerCurrentDevice()

                val summary = "${payload.productsCount} prod. • ${payload.salesCount} ventas • $deviceModel"
                prefs.lastFirebaseEncryptedBackupTimestamp = payload.exportedAt
                prefs.lastMergedRemoteBackupExportedAtMs = maxOf(prefs.lastMergedRemoteBackupExportedAtMs, payload.exportedAt)
                prefs.lastFirebaseEncryptedBackupSummary = summary
                _lastEncryptedBackupTimestamp.value = payload.exportedAt
                _lastEncryptedBackupSummary.value = summary
                _remoteEncryptedBackupInfo.value = fsBackup

                Log.i(TAG, "Encrypted backup updated in Firestore ($summary)")
                Result.success("Respaldo encriptado actualizado en Firebase ($summary).")
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                val err = FirestoreErrorHandler.handleFirestoreError(
                    e,
                    OperationType.WRITE,
                    "users/$uid/encrypted_backups/$ENCRYPTED_BACKUP_DOC_ID"
                )
                _lastError.value = err
                Result.failure(Exception(err))
            } finally {
                _isUploadingEncryptedBackup.value = false
            }
        }
    }

    suspend fun registerCurrentDevice() {
        if (localRepository.prefs.supabaseOnly) return
        val uid = currentUserId ?: return
        val prefs = localRepository.prefs
        val safeDeviceId = prefs.deviceUniqueId.replace(Regex("[^a-zA-Z0-9_\\-]"), "_").take(128)
        if (safeDeviceId.isBlank()) return
        val deviceModel = "${Build.MANUFACTURER.replaceFirstChar { it.uppercase() }} ${Build.MODEL}".take(120)
        val email = (auth.currentUser?.email ?: prefs.googleAccount).take(200)
        try {
            val deviceRef = firestore.collection("users").document(uid).collection("devices").document(safeDeviceId)
            val devSnap = deviceRef.get().await()
            if (!devSnap.exists()) {
                val fsDev = FsDevice(userId = uid, deviceModel = deviceModel, googleEmail = email)
                deviceRef.set(fsDev.toCreateMap(uid)).await()
            } else {
                deviceRef.update(
                    mapOf(
                        "deviceModel" to deviceModel,
                        "googleEmail" to email,
                        "lastActiveAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            Log.w(TAG, "Device heartbeat update skipped: ${e.message}")
        }
    }

    suspend fun countActiveDevices(): Result<Int> {
        val uid = currentUserId ?: return Result.failure(Exception("Sin sesión de Google activa."))
        return try {
            val cutoffMs = System.currentTimeMillis() - 30L * 24L * 60L * 60L * 1000L
            val snap = firestore.collection("users").document(uid).collection("devices").get().await()
            val count = snap.documents.count { doc ->
                val ts = doc.getTimestamp("lastActiveAt")?.toDate()?.time ?: 0L
                ts >= cutoffMs
            }
            Result.success(count)
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            Result.failure(e)
        }
    }

    suspend fun enforceDeviceLimit(maxDevices: Int): Result<Boolean> {
        if (localRepository.prefs.supabaseOnly) return Result.success(true)
        // Si el equipo usa solo Supabase (sin sesión de Google/Firebase), no hay registro de dispositivos: falla abierto y no bloquea.
        val uid = currentUserId ?: return Result.success(true)
        if (maxDevices <= 0) return Result.success(true)
        val safeDeviceId = localRepository.prefs.deviceUniqueId.replace(Regex("[^a-zA-Z0-9_\\-]"), "_").take(128)
        if (safeDeviceId.isBlank()) return Result.success(true)
        return try {
            val cutoffMs = System.currentTimeMillis() - 30L * 24L * 60L * 60L * 1000L
            val snap = firestore.collection("users").document(uid).collection("devices").get().await()
            val activeEntries = snap.documents.mapNotNull { doc ->
                val ts = doc.getTimestamp("lastActiveAt")?.toDate()?.time ?: 0L
                if (ts >= cutoffMs) doc.id to ts else null
            }.toMutableList()
            if (activeEntries.none { it.first == safeDeviceId }) {
                activeEntries.add(safeDeviceId to System.currentTimeMillis())
            }
            val topIds = activeEntries
                .sortedByDescending { it.second }
                .take(maxDevices)
                .map { it.first }
            Result.success(safeDeviceId in topIds)
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            Log.w(TAG, "Device limit check skipped (fail-open): ${e.message}")
            Result.success(true)
        }
    }

    /**
     * Reads the latest AES-256-GCM encrypted backup from Firestore without modifying Firestore
     * or starting Firestore listeners (used for one-time migration to Supabase in Bloque 3).
     */
    suspend fun fetchLatestEncryptedBackup(): FsEncryptedBackup? {
        val uid = currentUserId ?: return null
        return try {
            val snap = firestore.collection("users")
                .document(uid)
                .collection("encrypted_backups")
                .document(ENCRYPTED_BACKUP_DOC_ID)
                .get()
                .await()
            if (!snap.exists()) return null
            val fsBackup = snap.toObject(
                FsEncryptedBackup::class.java,
                DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
            ) ?: return null
            if (fsBackup.encryptedPayload.isBlank()) null else fsBackup
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            Log.w(TAG, "fetchLatestEncryptedBackup skipped: ${e.message}")
            null
        }
    }

    /**
     * Downloads the latest AES-256-GCM encrypted backup from Firestore for the signed-in
     * Google account, decrypts and verifies its integrity, restores it into Room, and keeps sync active.
     */
    suspend fun restoreEncryptedJsonBackupAndSync(appendMode: Boolean = false): Result<ImportBackupResult> {
        val uid = currentUserId ?: return Result.failure(Exception("Debes iniciar sesión con Google para recuperar el respaldo."))
        return backupSyncMutex.withLock {
            _isRestoringEncryptedBackup.value = true
            try {
                val backupRef = firestore.collection("users")
                    .document(uid)
                    .collection("encrypted_backups")
                    .document(ENCRYPTED_BACKUP_DOC_ID)

                val snap = backupRef.get().await()
                if (!snap.exists()) {
                    return@withLock Result.failure(Exception("No se encontró ningún respaldo encriptado en la cuenta de Google."))
                }

                val fsBackup = snap.toObject(
                    FsEncryptedBackup::class.java,
                    DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                ) ?: return@withLock Result.failure(Exception("No se pudo leer el respaldo encriptado de Firebase."))

                if (fsBackup.encryptedPayload.isBlank()) {
                    return@withLock Result.failure(Exception("El respaldo en Firebase está vacío."))
                }

                val encryptedBytes = Base64.decode(fsBackup.encryptedPayload, Base64.NO_WRAP)
                val db = AppDatabase.getDatabase(context)
                val backupManager = SecureEncryptedBackupManager(context, db)
                val importResult = localRoomSyncMutex.withLock {
                    backupManager.importAndProcessEncryptedBytes(
                        fileBytes = encryptedBytes,
                        appendMode = appendMode,
                        cloudSyncRestore = true,
                        preserveLocalProductStockWhenCloudAuthoritative = false,
                        prefs = localRepository.prefs
                    )
                }

                if (!importResult.success) {
                    return@withLock Result.failure(Exception(importResult.message))
                }

                val effectiveTs = fsBackup.updatedAt?.toDate()?.time ?: fsBackup.exportedAtMs
                val summary = "${fsBackup.productsCount} prod. • ${fsBackup.salesCount} ventas • ${fsBackup.deviceModel.ifBlank { "Nube Google" }}"
                localRepository.prefs.lastFirebaseEncryptedBackupTimestamp = effectiveTs
                localRepository.prefs.lastMergedRemoteBackupExportedAtMs = maxOf(
                    localRepository.prefs.lastMergedRemoteBackupExportedAtMs,
                    fsBackup.exportedAtMs
                )
                localRepository.prefs.lastFirebaseEncryptedBackupSummary = summary
                _lastEncryptedBackupTimestamp.value = effectiveTs
                _lastEncryptedBackupSummary.value = summary
                _remoteEncryptedBackupInfo.value = fsBackup

                val prefs = localRepository.prefs
                if (prefs.isCompanyRegistered && !isDefaultPlaceholderCompany(prefs.storeName, prefs.storeRif)) {
                    syncCompanyProfile(
                        storeName = prefs.storeName,
                        storeRif = prefs.storeRif,
                        storePhone = prefs.storePhone,
                        storeAddress = prefs.storeAddress
                    )
                }
                if (syncJob == null || listenerRegistrations.isEmpty()) {
                    startSync()
                }
                _encryptedBackupAppliedAt.value = System.currentTimeMillis()

                Result.success(importResult)
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                val err = FirestoreErrorHandler.handleFirestoreError(
                    e,
                    OperationType.GET,
                    "users/$uid/encrypted_backups/$ENCRYPTED_BACKUP_DOC_ID"
                )
                _lastError.value = err
                Result.failure(Exception(err))
            } finally {
                _isRestoringEncryptedBackup.value = false
            }
        }
    }
}
