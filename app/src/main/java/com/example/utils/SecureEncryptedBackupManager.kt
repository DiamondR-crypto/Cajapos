package com.example.utils

import android.content.Context
import android.net.Uri
import com.example.BuildConfig
import com.example.data.local.*
import com.squareup.moshi.JsonClass
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.charset.StandardCharsets
import java.security.SecureRandom
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * Data structure containing complete POS, inventory, billing, quotes, expenses, and user records.
 */
@JsonClass(generateAdapter = true)
data class EncryptedPosBackupPackage(
    val formatVersion: Int = 1,
    val exportedAt: Long = System.currentTimeMillis(),
    val storeName: String = "",
    val storeRif: String = "",
    val storePhone: String = "",
    val storeAddress: String = "",
    val bcvRate: Double = 0.0,
    val isCompanyRegistered: Boolean = false,
    val companyRegisteredAt: Long = 0L,
    val isLicensed: Boolean = false,
    val licenseKey: String = "",
    val licenseAdminUser: String = "",
    val licenseGoogleAccount: String = "",
    val licenseActivatedAt: Long = 0L,
    val isUnlimitedInventory: Boolean = true,
    val customProductLimit: Int = 50,
    val isUnlimitedDailyInvoices: Boolean = true,
    val customDailyInvoiceLimit: Int = 30,
    val isFullTimeLicense: Boolean = false,
    val hasUsedTrialCode12345678: Boolean = false,
    val licenseExpiryTimestamp: Long = 0L,
    val licenseStatus: String = "LIMITED",
    val products: List<Product> = emptyList(),
    val customers: List<Customer> = emptyList(),
    val sales: List<Sale> = emptyList(),
    val saleItems: List<SaleItem> = emptyList(),
    val suppliers: List<Supplier> = emptyList(),
    val purchaseInvoices: List<PurchaseInvoice> = emptyList(),
    val deliveryNotes: List<DeliveryNote> = emptyList(),
    val deliveryNoteItems: List<DeliveryNoteItem> = emptyList(),
    val expenses: List<Expense> = emptyList(),
    val users: List<User> = emptyList(),
    val quotes: List<Quote> = emptyList(),
    val quoteItems: List<QuoteItem> = emptyList(),
    val casheaSettlements: List<CasheaSettlement> = emptyList(),
    val posTerminalRecords: List<PosTerminalRecord> = emptyList()
)

data class EncryptedBackupPayloadResult(
    val encryptedBytes: ByteArray,
    val formatVersion: Int,
    val exportedAt: Long,
    val productsCount: Int,
    val salesCount: Int,
    val customersCount: Int
)

data class ImportBackupResult(
    val success: Boolean,
    val message: String,
    val productsCount: Int = 0,
    val customersCount: Int = 0,
    val salesCount: Int = 0,
    val invoicesCount: Int = 0,
    val deliveryNotesCount: Int = 0,
    val expensesCount: Int = 0
)

class SecureEncryptedBackupManager(
    private val context: Context,
    private val database: AppDatabase
) {
    private val moshi = Moshi.Builder()
        .add(KotlinJsonAdapterFactory())
        .build()

    companion object {
        private const val CIPHER_ALGO = "AES/GCM/NoPadding"
        private const val TAG_LENGTH_BITS = 128
        private const val IV_LENGTH_BYTES = 12
        private const val SALT_LENGTH_BYTES = 16
        private const val PBKDF2_ITERATIONS = 65536
        private const val KEY_LENGTH_BITS = 256

        // System master secret for seamless cross-device interoperability between app installations
        const val DEFAULT_SYSTEM_PASSPHRASE = "CAJA_POS_SECURE_MASTER_SYNC_KEY_2026_V1"
        private val FILE_MAGIC_HEADER = "CAJAPOS_ENC_JSON_V1".toByteArray(StandardCharsets.UTF_8)
        private val FILE_MAGIC_HEADER_V2 = "CAJAPOS_ENC_GZIP_V2".toByteArray(StandardCharsets.UTF_8)
    }

    private fun deriveAesKey(passphrase: String, salt: ByteArray): SecretKeySpec {
        val factory = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
        val spec = PBEKeySpec(passphrase.toCharArray(), salt, PBKDF2_ITERATIONS, KEY_LENGTH_BITS)
        val keyBytes = factory.generateSecret(spec).encoded
        return SecretKeySpec(keyBytes, "AES")
    }

    private fun gzipCompress(data: ByteArray): ByteArray {
        val baos = ByteArrayOutputStream()
        GZIPOutputStream(baos).use { it.write(data) }
        return baos.toByteArray()
    }

    private fun gzipDecompress(data: ByteArray): ByteArray {
        return GZIPInputStream(ByteArrayInputStream(data)).use { it.readBytes() }
    }

    /**
     * Serializes all Room database entities (and optional store preferences) into an encrypted,
     * tamper-evident AES-256-GCM byte payload.
     */
    suspend fun exportEncryptedBytes(
        storeName: String = "",
        storeRif: String = "",
        prefs: PreferencesManager? = null,
        customPassphrase: String? = null,
        compressGzip: Boolean = true
    ): Result<EncryptedBackupPayloadResult> = withContext(Dispatchers.IO) {
        try {
            val products = database.productDao().getAllProducts().first()
            val customers = database.customerDao().getAllCustomers().first()
            val sales = database.saleDao().getAllSales().first()
            val saleItems = database.saleDao().getAllSaleItems().first()
            val suppliers = database.supplierDao().getAllSuppliers().first()
            val purchaseInvoices = database.purchaseInvoiceDao().getAllInvoices().first()
            val deliveryNotes = database.deliveryNoteDao().getAllDeliveryNotes().first()
            val deliveryNoteItems = deliveryNotes.flatMap {
                database.deliveryNoteDao().getItemsForDeliveryNoteDirect(it.id)
            }
            val expenses = database.expenseDao().getAllExpenses().first()
            val users = database.userDao().getAllUsers().first()
            val quotes = database.quoteDao().getAllQuotes().first()
            val quoteItems = quotes.flatMap {
                database.quoteDao().getItemsForQuoteDirect(it.id)
            }
            val casheaSettlements = database.casheaSettlementDao().getAllSettlements().first()
            val posTerminalRecords = database.posTerminalRecordDao().getAllRecords().first()

            val exportedAt = System.currentTimeMillis()
            val formatVersion = if (compressGzip) 2 else 1

            val backupPackage = EncryptedPosBackupPackage(
                formatVersion = formatVersion,
                exportedAt = exportedAt,
                storeName = storeName.ifBlank { prefs?.storeName.orEmpty() },
                storeRif = storeRif.ifBlank { prefs?.storeRif.orEmpty() },
                storePhone = prefs?.storePhone.orEmpty(),
                storeAddress = prefs?.storeAddress.orEmpty(),
                bcvRate = prefs?.lastBcvRate?.toDouble() ?: 0.0,
                isCompanyRegistered = prefs?.isCompanyRegistered ?: false,
                companyRegisteredAt = prefs?.companyRegisteredAt ?: 0L,
                isLicensed = prefs?.isLicensed ?: false,
                licenseKey = prefs?.licenseKey.orEmpty(),
                licenseAdminUser = prefs?.licenseAdminUser.orEmpty(),
                licenseGoogleAccount = prefs?.licenseGoogleAccount.orEmpty(),
                licenseActivatedAt = prefs?.licenseActivatedAt ?: 0L,
                isUnlimitedInventory = prefs?.isUnlimitedInventory ?: true,
                customProductLimit = prefs?.customProductLimit ?: 50,
                isUnlimitedDailyInvoices = prefs?.isUnlimitedDailyInvoices ?: true,
                customDailyInvoiceLimit = prefs?.customDailyInvoiceLimit ?: 30,
                isFullTimeLicense = prefs?.isFullTimeLicense ?: false,
                hasUsedTrialCode12345678 = prefs?.hasUsedTrialCode12345678 ?: false,
                licenseExpiryTimestamp = prefs?.licenseExpiryTimestamp ?: 0L,
                licenseStatus = prefs?.licenseStatus ?: "LIMITED",
                products = products,
                customers = customers,
                sales = sales,
                saleItems = saleItems,
                suppliers = suppliers,
                purchaseInvoices = purchaseInvoices,
                deliveryNotes = deliveryNotes,
                deliveryNoteItems = deliveryNoteItems,
                expenses = expenses,
                users = users,
                quotes = quotes,
                quoteItems = quoteItems,
                casheaSettlements = casheaSettlements,
                posTerminalRecords = posTerminalRecords
            )

            val jsonString = moshi.adapter(EncryptedPosBackupPackage::class.java).toJson(backupPackage)
            val rawJsonBytes = jsonString.toByteArray(StandardCharsets.UTF_8)
            val plainBytes = if (compressGzip) gzipCompress(rawJsonBytes) else rawJsonBytes
            val header = if (compressGzip) FILE_MAGIC_HEADER_V2 else FILE_MAGIC_HEADER

            val random = SecureRandom()
            val salt = ByteArray(SALT_LENGTH_BYTES).apply { random.nextBytes(this) }
            val iv = ByteArray(IV_LENGTH_BYTES).apply { random.nextBytes(this) }

            // Respaldo nuevo: SIEMPRE con la contraseña del dueño. Sin ella no se sube nada.
            val effectivePassphrase = customPassphrase?.takeIf { it.isNotBlank() }
                ?: prefs?.backupPassphrase?.takeIf { it.isNotBlank() }
                ?: throw IllegalStateException(
                    "Define la contraseña de respaldo de tu cuenta antes de respaldar. " +
                        "Sin esa contraseña el respaldo no se puede abrir."
                )
            val secretKey = deriveAesKey(effectivePassphrase, salt)

            val cipher = Cipher.getInstance(CIPHER_ALGO)
            val gcmSpec = GCMParameterSpec(TAG_LENGTH_BITS, iv)
            cipher.init(Cipher.ENCRYPT_MODE, secretKey, gcmSpec)
            cipher.updateAAD(header)

            val ciphertextWithTag = cipher.doFinal(plainBytes)

            val outStream = ByteArrayOutputStream(
                header.size + salt.size + iv.size + ciphertextWithTag.size
            )
            outStream.write(header)
            outStream.write(salt)
            outStream.write(iv)
            outStream.write(ciphertextWithTag)

            Result.success(
                EncryptedBackupPayloadResult(
                    encryptedBytes = outStream.toByteArray(),
                    formatVersion = formatVersion,
                    exportedAt = exportedAt,
                    productsCount = products.size,
                    salesCount = sales.size,
                    customersCount = customers.size
                )
            )
        } catch (e: Exception) {
            e.printStackTrace()
            Result.failure(e)
        }
    }

    /**
     * Gathers all local database entities and serializes them into an encrypted, tamper-evident binary JSON package.
     */
    suspend fun exportEncryptedDataToUri(
        uri: Uri,
        storeName: String = "",
        storeRif: String = "",
        customPassphrase: String? = null
    ): Result<String> = withContext(Dispatchers.IO) {
        try {
            val payloadResult = exportEncryptedBytes(
                storeName = storeName,
                storeRif = storeRif,
                prefs = PreferencesManager(context),
                customPassphrase = customPassphrase,
                compressGzip = false
            ).getOrElse { return@withContext Result.failure(it) }

            context.contentResolver.openOutputStream(uri)?.use { os ->
                os.write(payloadResult.encryptedBytes)
                os.flush()
            } ?: return@withContext Result.failure(Exception("No se pudo abrir el archivo de destino para escritura."))

            val summaryMsg = "Exportación encriptada con éxito: ${payloadResult.productsCount} productos, ${payloadResult.salesCount} ventas y ${payloadResult.customersCount} clientes protegidos con AES-256 GCM."
            Result.success(summaryMsg)
        } catch (e: Exception) {
            e.printStackTrace()
            Result.failure(e)
        }
    }

    /**
     * Verifies cryptographic authenticity, decrypts and parses [EncryptedPosBackupPackage]
     * without writing to Room. Used by Bloque 3 initial migration from Firestore backup.
     */
    fun decryptBackupPackage(
        fileBytes: ByteArray,
        customPassphrase: String? = null
    ): Result<EncryptedPosBackupPackage> {
        return try {
            val headerLen = FILE_MAGIC_HEADER.size
            val minLength = headerLen + SALT_LENGTH_BYTES + IV_LENGTH_BYTES + 16
            if (fileBytes.size < minLength) {
                return Result.failure(IllegalArgumentException("El archivo es inválido o no corresponde a una copia encriptada de la aplicación."))
            }

            val buffer = ByteBuffer.wrap(fileBytes)
            val header = ByteArray(headerLen)
            buffer.get(header)
            val isGzipV2 = header.contentEquals(FILE_MAGIC_HEADER_V2)
            val isJsonV1 = header.contentEquals(FILE_MAGIC_HEADER)
            if (!isGzipV2 && !isJsonV1) {
                return Result.failure(IllegalArgumentException("Formato de archivo no reconocido. Debe ser un paquete JSON encriptado (.enc o .cajapos)."))
            }

            val salt = ByteArray(SALT_LENGTH_BYTES)
            buffer.get(salt)

            val iv = ByteArray(IV_LENGTH_BYTES)
            buffer.get(iv)

            val cipherBytes = ByteArray(buffer.remaining())
            buffer.get(cipherBytes)

            val effectivePassphrase = customPassphrase?.takeIf { it.isNotBlank() } ?: DEFAULT_SYSTEM_PASSPHRASE
            val secretKey = deriveAesKey(effectivePassphrase, salt)

            val cipher = Cipher.getInstance(CIPHER_ALGO)
            val gcmSpec = GCMParameterSpec(TAG_LENGTH_BITS, iv)
            cipher.init(Cipher.DECRYPT_MODE, secretKey, gcmSpec)
            cipher.updateAAD(header)

            val decryptedBytes = try {
                cipher.doFinal(cipherBytes)
            } catch (e: Exception) {
                return Result.failure(
                    SecurityException("Error de integridad: El respaldo está dañado, fue modificado externamente o la clave de desencriptación es incorrecta.")
                )
            }

            val plainBytes = if (isGzipV2) gzipDecompress(decryptedBytes) else decryptedBytes
            val jsonString = String(plainBytes, StandardCharsets.UTF_8)
            val backupPackage = moshi.adapter(EncryptedPosBackupPackage::class.java).fromJson(jsonString)
                ?: return Result.failure(IllegalStateException("Error al decodificar la estructura JSON de la copia."))
            Result.success(backupPackage)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /**
     * Reads, verifies cryptographic authenticity, decrypts, and restores/merges data from an encrypted byte array.
     */
    suspend fun importAndProcessEncryptedBytes(
        fileBytes: ByteArray,
        appendMode: Boolean = true,
        customPassphrase: String? = null,
        cloudSyncRestore: Boolean = false,
        preserveLocalProductStockWhenCloudAuthoritative: Boolean = false,
        prefs: PreferencesManager? = null
    ): ImportBackupResult = withContext(Dispatchers.IO) {
        try {
            val backupPackage = decryptBackupPackage(fileBytes, customPassphrase).getOrElse { err ->
                return@withContext ImportBackupResult(
                    false,
                    err.message ?: "Error al procesar la copia encriptada."
                )
            }

            // 5. Apply to database
            if (!appendMode && !cloudSyncRestore) {
                database.productDao().deleteAllProducts()
            }

            val existingProducts = database.productDao().getAllProducts().first()

            // Products: Insert missing products cleanly; NEVER sum or overwrite existing stock during restore.
            for (p in backupPackage.products) {
                val existing = if (p.code.isNotBlank()) {
                    database.productDao().getProductByCode(p.code)
                        ?: existingProducts.find { it.name.equals(p.name, ignoreCase = true) }
                } else {
                    existingProducts.find { it.name.equals(p.name, ignoreCase = true) }
                }
                if (existing != null) {
                    if (preserveLocalProductStockWhenCloudAuthoritative || appendMode) {
                        val mergedCode = existing.code.ifBlank { p.code }
                        val mergedCategory = if (existing.category.isBlank() || existing.category == "General") {
                            p.category.ifBlank { existing.category }
                        } else existing.category
                        if (mergedCode != existing.code || mergedCategory != existing.category) {
                            database.productDao().updateProduct(existing.copy(code = mergedCode, category = mergedCategory))
                        }
                    } else {
                        database.productDao().updateProduct(p.copy(id = existing.id, stock = existing.stock))
                    }
                } else {
                    database.productDao().insertProduct(p.copy(id = 0))
                }
            }

            // Customers
            for (c in backupPackage.customers) {
                if (database.customerDao().findExisting(c.documentId, c.name) == null) {
                    database.customerDao().insertCustomer(c.copy(id = 0))
                }
            }

            // Suppliers (deduplicate by documentId or name)
            val existingSuppliers = database.supplierDao().getAllSuppliers().first()
            for (s in backupPackage.suppliers) {
                val alreadyExists = existingSuppliers.any {
                    (s.documentId.isNotBlank() && it.documentId.equals(s.documentId, ignoreCase = true)) ||
                        it.name.equals(s.name, ignoreCase = true)
                }
                if (!alreadyExists) {
                    database.supplierDao().insertSupplier(s.copy(id = 0))
                }
            }

            // Sales & Sale Items (deduplicate by timestamp + totalUsd, merge credit/withholding updates)
            val existingSales = database.saleDao().getAllSales().first()
            for (s in backupPackage.sales) {
                val existing = existingSales.find {
                    it.timestamp == s.timestamp && kotlin.math.abs(it.totalUsd - s.totalUsd) < 0.001
                }
                if (existing == null) {
                    val newSaleId = database.saleDao().insertSale(s.copy(id = 0))
                    val relatedItems = backupPackage.saleItems.filter { it.saleId == s.id }
                    if (relatedItems.isNotEmpty()) {
                        val itemsToInsert = relatedItems.map { it.copy(id = 0, saleId = newSaleId.toInt()) }
                        database.saleDao().insertSaleItems(itemsToInsert)
                    }
                } else if (
                    (!existing.isCreditPaid && s.isCreditPaid) ||
                    s.creditPaidAmountUsd > existing.creditPaidAmountUsd + 0.001 ||
                    (existing.withholdingVoucherNumber.isBlank() && s.withholdingVoucherNumber.isNotBlank())
                ) {
                    database.saleDao().updateSale(
                        existing.copy(
                            isCreditPaid = existing.isCreditPaid || s.isCreditPaid,
                            creditPaidAmountUsd = maxOf(existing.creditPaidAmountUsd, s.creditPaidAmountUsd),
                            creditNotes = if (s.creditNotes.length >= existing.creditNotes.length) s.creditNotes else existing.creditNotes,
                            withholdingVoucherNumber = existing.withholdingVoucherNumber.ifBlank { s.withholdingVoucherNumber },
                            withholdingStatus = if (existing.withholdingVoucherNumber.isBlank() && s.withholdingVoucherNumber.isNotBlank()) s.withholdingStatus else existing.withholdingStatus
                        )
                    )
                }
            }

            // Purchase Invoices (deduplicate by invoiceNumber + timestamp, merge payment/withholding progress)
            val existingInvoices = database.purchaseInvoiceDao().getAllInvoices().first()
            for (inv in backupPackage.purchaseInvoices) {
                val existing = existingInvoices.find {
                    it.invoiceNumber.equals(inv.invoiceNumber, ignoreCase = true) && it.timestamp == inv.timestamp
                }
                if (existing == null) {
                    database.purchaseInvoiceDao().insertInvoice(inv.copy(id = 0))
                } else if (!existing.isPaid && inv.isPaid) {
                    database.purchaseInvoiceDao().updatePaymentStatus(
                        id = existing.id,
                        isPaid = true,
                        paidTimestamp = inv.paidTimestamp,
                        notes = inv.paymentNotes
                    )
                }
            }

            // Delivery Notes (deduplicate by noteNumber + timestamp, merge status transitions)
            val existingNotes = database.deliveryNoteDao().getAllDeliveryNotes().first()
            for (dn in backupPackage.deliveryNotes) {
                val existing = existingNotes.find {
                    it.noteNumber.equals(dn.noteNumber, ignoreCase = true) && it.timestamp == dn.timestamp
                }
                if (existing == null) {
                    val newDnId = database.deliveryNoteDao().insertDeliveryNote(dn.copy(id = 0))
                    val relatedItems = backupPackage.deliveryNoteItems.filter { it.deliveryNoteId == dn.id }
                    if (relatedItems.isNotEmpty()) {
                        val itemsToInsert = relatedItems.map { it.copy(id = 0, deliveryNoteId = newDnId.toInt()) }
                        database.deliveryNoteDao().insertDeliveryNoteItems(itemsToInsert)
                    }
                } else if (existing.status == "ENTREGADO" && dn.status in listOf("FACTURADO", "ANULADO")) {
                    database.deliveryNoteDao().updateStatus(existing.id, dn.status)
                }
            }

            // Expenses (deduplicate by timestamp + amountUsd + description)
            val existingExpenses = database.expenseDao().getAllExpenses().first()
            for (exp in backupPackage.expenses) {
                val alreadyExists = existingExpenses.any {
                    it.timestamp == exp.timestamp &&
                        kotlin.math.abs(it.amountUsd - exp.amountUsd) < 0.001 &&
                        it.description == exp.description
                }
                if (!alreadyExists) {
                    database.expenseDao().insertExpense(exp.copy(id = 0))
                }
            }

            // Quotes & Quote Items (deduplicate by quoteNumber + timestamp, merge status)
            val existingQuotes = database.quoteDao().getAllQuotes().first()
            for (q in backupPackage.quotes) {
                val existing = existingQuotes.find {
                    it.quoteNumber.equals(q.quoteNumber, ignoreCase = true) && it.timestamp == q.timestamp
                }
                if (existing == null) {
                    val newQuoteId = database.quoteDao().insertQuote(q.copy(id = 0))
                    val relatedItems = backupPackage.quoteItems.filter { it.quoteId == q.id }
                    if (relatedItems.isNotEmpty()) {
                        val itemsToInsert = relatedItems.map { it.copy(id = 0, quoteId = newQuoteId.toInt()) }
                        database.quoteDao().insertQuoteItems(itemsToInsert)
                    }
                } else if (existing.status != "ANULADO" && q.status != existing.status) {
                    database.quoteDao().updateStatus(existing.id, q.status)
                }
            }

            // Cashea Settlements (deduplicate by settlementDate + grossAmountUsd + commissionPercentage)
            val existingCashea = database.casheaSettlementDao().getAllSettlements().first()
            for (cs in backupPackage.casheaSettlements) {
                val alreadyExists = existingCashea.any {
                    it.settlementDate == cs.settlementDate &&
                        kotlin.math.abs(it.grossAmountUsd - cs.grossAmountUsd) < 0.001 &&
                        kotlin.math.abs(it.commissionPercentage - cs.commissionPercentage) < 0.001
                }
                if (!alreadyExists) {
                    database.casheaSettlementDao().insertSettlement(cs.copy(id = 0))
                }
            }

            // POS Terminal Records (deduplicate by timestamp + receiptNumber + totalAmount)
            val existingPosRecords = database.posTerminalRecordDao().getAllRecords().first()
            for (rec in backupPackage.posTerminalRecords) {
                val alreadyExists = existingPosRecords.any {
                    it.transactionTimestamp == rec.transactionTimestamp &&
                        it.receiptNumber.equals(rec.receiptNumber, ignoreCase = true) &&
                        kotlin.math.abs(it.totalAmount - rec.totalAmount) < 0.001
                }
                if (!alreadyExists) {
                    database.posTerminalRecordDao().insertRecord(rec.copy(id = 0))
                }
            }

            // Users (Preserve Olivtech/default; insert missing or update existing during cloud restore)
            for (u in backupPackage.users) {
                if (u.username.equals("Olivtech", ignoreCase = true) || u.username.equals("default", ignoreCase = true)) {
                    continue
                }
                val existing = database.userDao().getUserByUsername(u.username)
                if (existing == null) {
                    database.userDao().insertUser(u.copy(id = 0))
                } else if (cloudSyncRestore && !appendMode) {
                    database.userDao().updateUser(u.copy(id = existing.id))
                }
            }

            // Restore company profile preferences when present in backup
            if (prefs != null && backupPackage.storeName.isNotBlank() && !backupPackage.storeName.equals("Mi Tienda", ignoreCase = true)) {
                prefs.storeName = backupPackage.storeName
                if (backupPackage.storeRif.isNotBlank() && !backupPackage.storeRif.equals("J-00000000-0", ignoreCase = true)) {
                    prefs.storeRif = backupPackage.storeRif
                }
                if (backupPackage.storePhone.isNotBlank() && backupPackage.storePhone != "0000-0000000") {
                    prefs.storePhone = backupPackage.storePhone
                }
                if (backupPackage.storeAddress.isNotBlank() && backupPackage.storeAddress != "Dirección") {
                    prefs.storeAddress = backupPackage.storeAddress
                }
                if (backupPackage.bcvRate > 0.0) {
                    prefs.lastBcvRate = backupPackage.bcvRate.toFloat()
                }
                if (backupPackage.isCompanyRegistered) {
                    prefs.isCompanyRegistered = true
                    if (backupPackage.companyRegisteredAt > 0L) {
                        prefs.companyRegisteredAt = backupPackage.companyRegisteredAt
                    }
                }
            }

            // Restore license data from backup when present and not expired
            if (prefs != null) {
                if (backupPackage.hasUsedTrialCode12345678) {
                    prefs.hasUsedTrialCode12345678 = true
                }
                val now = System.currentTimeMillis()
                val backupExpired = backupPackage.licenseExpiryTimestamp > 0L &&
                    now >= backupPackage.licenseExpiryTimestamp
                val backupHasLicense = backupPackage.isLicensed &&
                    (backupPackage.licenseKey.isNotBlank() ||
                        backupPackage.isFullTimeLicense ||
                        backupPackage.licenseStatus.contains("ACTIVE", ignoreCase = true) ||
                        (BuildConfig.MASTER_USER.isNotBlank() && backupPackage.licenseStatus.contains(BuildConfig.MASTER_USER, ignoreCase = true)))

                if (backupHasLicense && !backupExpired) {
                    val shouldApplyLicense = !prefs.isLicensed ||
                        (cloudSyncRestore && !appendMode) ||
                        backupPackage.licenseActivatedAt >= prefs.licenseActivatedAt
                    if (shouldApplyLicense) {
                        prefs.isLicensed = true
                        prefs.licenseKey = backupPackage.licenseKey
                        prefs.licenseAdminUser = backupPackage.licenseAdminUser
                        prefs.licenseGoogleAccount = backupPackage.licenseGoogleAccount
                        prefs.licenseActivatedAt = backupPackage.licenseActivatedAt
                        prefs.isUnlimitedInventory = backupPackage.isUnlimitedInventory
                        prefs.customProductLimit = backupPackage.customProductLimit
                        prefs.isUnlimitedDailyInvoices = backupPackage.isUnlimitedDailyInvoices
                        prefs.customDailyInvoiceLimit = backupPackage.customDailyInvoiceLimit
                        prefs.isFullTimeLicense = backupPackage.isFullTimeLicense
                        prefs.licenseExpiryTimestamp = backupPackage.licenseExpiryTimestamp
                        prefs.licenseStatus = backupPackage.licenseStatus.ifBlank { "ACTIVE" }
                    }
                } else if (backupHasLicense && backupExpired && (!prefs.isLicensed || backupPackage.licenseActivatedAt >= prefs.licenseActivatedAt)) {
                    prefs.isLicensed = false
                    prefs.licenseKey = backupPackage.licenseKey
                    prefs.licenseAdminUser = backupPackage.licenseAdminUser
                    prefs.licenseGoogleAccount = backupPackage.licenseGoogleAccount
                    prefs.licenseActivatedAt = backupPackage.licenseActivatedAt
                    prefs.licenseExpiryTimestamp = backupPackage.licenseExpiryTimestamp
                    prefs.licenseStatus = "EXPIRED"
                }
            }

            ImportBackupResult(
                success = true,
                message = "Respaldo desencriptado y sincronizado: ${backupPackage.products.size} productos, ${backupPackage.sales.size} ventas, ${backupPackage.customers.size} clientes y ${backupPackage.purchaseInvoices.size} facturas.",
                productsCount = backupPackage.products.size,
                customersCount = backupPackage.customers.size,
                salesCount = backupPackage.sales.size,
                invoicesCount = backupPackage.purchaseInvoices.size,
                deliveryNotesCount = backupPackage.deliveryNotes.size,
                expensesCount = backupPackage.expenses.size
            )
        } catch (e: Exception) {
            e.printStackTrace()
            ImportBackupResult(false, "Fallo durante la recuperación del respaldo: ${e.message}")
        }
    }

    /**
     * Reads, verifies the cryptographic authenticity, decrypts, and optionally appends/merges
     * or replaces data into the local Room database from a local file URI.
     */
    suspend fun importAndProcessEncryptedUri(
        uri: Uri,
        appendMode: Boolean = true,
        customPassphrase: String? = null
    ): ImportBackupResult = withContext(Dispatchers.IO) {
        try {
            val inputStream: InputStream = context.contentResolver.openInputStream(uri)
                ?: return@withContext ImportBackupResult(false, "No se pudo abrir el archivo seleccionado.")
            val fileBytes = inputStream.use { it.readBytes() }
            importAndProcessEncryptedBytes(
                fileBytes = fileBytes,
                appendMode = appendMode,
                customPassphrase = customPassphrase,
                cloudSyncRestore = false,
                prefs = PreferencesManager(context)
            )
        } catch (e: Exception) {
            e.printStackTrace()
            ImportBackupResult(false, "Fallo durante la importación: ${e.message}")
        }
    }
}
