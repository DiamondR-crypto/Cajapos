package com.example.data.remote

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp
import java.util.Calendar

@Keep
@IgnoreExtraProperties
data class FsUserAccount(
    @DocumentId val id: String = "",
    val userId: String = "",
    val email: String = "",
    val displayName: String = "",
    @ServerTimestamp val lastActiveAt: Timestamp? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun toCreateMap(uid: String): Map<String, Any> = mapOf(
        "userId" to uid.take(128),
        "email" to email.take(200),
        "displayName" to displayName.take(120),
        "lastActiveAt" to FieldValue.serverTimestamp(),
        "createdAt" to FieldValue.serverTimestamp(),
        "updatedAt" to FieldValue.serverTimestamp()
    )
}

@Keep
@IgnoreExtraProperties
data class FsCompanyProfile(
    @DocumentId val id: String = "main",
    val userId: String = "",
    val googleEmail: String = "",
    val storeName: String = "",
    val storeRif: String = "",
    val storePhone: String = "",
    val storeAddress: String = "",
    val bcvRate: Double = 1.0,
    val minProfitMarginEnabled: Boolean = false,
    val minProfitMarginPercent: Double = 30.0,
    val cashRegisterCommissionEnabled: Boolean = false,
    val commissionEnabledRegisters: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun toCreateMap(uid: String): Map<String, Any> = mapOf(
        "userId" to uid.take(128),
        "googleEmail" to googleEmail.take(200),
        "storeName" to storeName.take(120),
        "storeRif" to storeRif.take(40),
        "storePhone" to storePhone.take(40),
        "storeAddress" to storeAddress.take(300),
        "bcvRate" to maxOf(1.0, bcvRate),
        "minProfitMarginEnabled" to minProfitMarginEnabled,
        "minProfitMarginPercent" to maxOf(0.0, minProfitMarginPercent),
        "cashRegisterCommissionEnabled" to cashRegisterCommissionEnabled,
        "commissionEnabledRegisters" to commissionEnabledRegisters.take(200),
        "createdAt" to FieldValue.serverTimestamp(),
        "updatedAt" to FieldValue.serverTimestamp()
    )

    fun toUpdateMap(): Map<String, Any> = mapOf(
        "googleEmail" to googleEmail.take(200),
        "storeName" to storeName.take(120),
        "storeRif" to storeRif.take(40),
        "storePhone" to storePhone.take(40),
        "storeAddress" to storeAddress.take(300),
        "bcvRate" to maxOf(1.0, bcvRate),
        "minProfitMarginEnabled" to minProfitMarginEnabled,
        "minProfitMarginPercent" to maxOf(0.0, minProfitMarginPercent),
        "cashRegisterCommissionEnabled" to cashRegisterCommissionEnabled,
        "commissionEnabledRegisters" to commissionEnabledRegisters.take(200),
        "updatedAt" to FieldValue.serverTimestamp()
    )
}

@Keep
@IgnoreExtraProperties
data class FsProduct(
    @DocumentId val id: String = "",
    val userId: String = "",
    val code: String = "",
    val name: String = "",
    val category: String = "General",
    val priceUsd: Double = 0.0,
    val stock: Double = 0.0,
    val costPriceUsd: Double = 0.0,
    val invoiceNumber: String = "",
    val taxExempt: Boolean = false,
    val hasCommission: Boolean = false,
    val commissionPercentage: Double = 0.0,
    val commissionAmountUsd: Double = 0.0,
    val recipe: Boolean = false,
    val combo: Boolean = false,
    val comboItemsJson: String = "",
    val allowDecimalQuantity: Boolean = false,
    val priceModifiable: Boolean = false,
    val wholesalePriceUsd: Double = 0.0,
    val aisleNumber: String = "",
    val aisleQuantity: Double = 0.0,
    val depotQuantity: Double = 0.0,
    val counterQuantity: Double = 0.0,
    val minStockAlertQuantity: Double = 5.0,
    val lowStockAlertEnabled: Boolean = true,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun toCreateMap(uid: String): Map<String, Any> = mapOf(
        "userId" to uid.take(128),
        "code" to code.take(80),
        "name" to name.trim().ifBlank { "Producto" }.take(200),
        "category" to category.ifBlank { "General" }.take(80),
        "priceUsd" to maxOf(0.0, priceUsd),
        "stock" to maxOf(0.0, stock),
        "costPriceUsd" to maxOf(0.0, costPriceUsd),
        "invoiceNumber" to invoiceNumber.take(80),
        "taxExempt" to taxExempt,
        "hasCommission" to hasCommission,
        "commissionPercentage" to maxOf(0.0, commissionPercentage),
        "commissionAmountUsd" to maxOf(0.0, commissionAmountUsd),
        "recipe" to recipe,
        "combo" to combo,
        "comboItemsJson" to comboItemsJson.take(4000),
        "allowDecimalQuantity" to allowDecimalQuantity,
        "priceModifiable" to priceModifiable,
        "wholesalePriceUsd" to maxOf(0.0, wholesalePriceUsd),
        "aisleNumber" to aisleNumber.take(40),
        "aisleQuantity" to maxOf(0.0, aisleQuantity),
        "depotQuantity" to maxOf(0.0, depotQuantity),
        "counterQuantity" to maxOf(0.0, counterQuantity),
        "minStockAlertQuantity" to maxOf(0.0, minStockAlertQuantity),
        "lowStockAlertEnabled" to lowStockAlertEnabled,
        "createdAt" to FieldValue.serverTimestamp(),
        "updatedAt" to FieldValue.serverTimestamp()
    )

    fun toUpdateMap(): Map<String, Any> = mapOf(
        "code" to code.take(80),
        "name" to name.trim().ifBlank { "Producto" }.take(200),
        "category" to category.ifBlank { "General" }.take(80),
        "priceUsd" to maxOf(0.0, priceUsd),
        "stock" to maxOf(0.0, stock),
        "costPriceUsd" to maxOf(0.0, costPriceUsd),
        "invoiceNumber" to invoiceNumber.take(80),
        "taxExempt" to taxExempt,
        "hasCommission" to hasCommission,
        "commissionPercentage" to maxOf(0.0, commissionPercentage),
        "commissionAmountUsd" to maxOf(0.0, commissionAmountUsd),
        "recipe" to recipe,
        "combo" to combo,
        "comboItemsJson" to comboItemsJson.take(4000),
        "allowDecimalQuantity" to allowDecimalQuantity,
        "priceModifiable" to priceModifiable,
        "wholesalePriceUsd" to maxOf(0.0, wholesalePriceUsd),
        "aisleNumber" to aisleNumber.take(40),
        "aisleQuantity" to maxOf(0.0, aisleQuantity),
        "depotQuantity" to maxOf(0.0, depotQuantity),
        "counterQuantity" to maxOf(0.0, counterQuantity),
        "minStockAlertQuantity" to maxOf(0.0, minStockAlertQuantity),
        "lowStockAlertEnabled" to lowStockAlertEnabled,
        "updatedAt" to FieldValue.serverTimestamp()
    )
}

@Keep
@IgnoreExtraProperties
data class FsSale(
    @DocumentId val id: String = "",
    val userId: String = "",
    val customerName: String = "",
    val customerDocument: String = "",
    val timestampMs: Long = 0L,
    val rateBcv: Double = 1.0,
    val totalUsd: Double = 0.0,
    val totalBs: Double = 0.0,
    val paymentCashUsd: Double = 0.0,
    val paymentMobileBs: Double = 0.0,
    val paymentCardBs: Double = 0.0,
    val paymentCreditUsd: Double = 0.0,
    val paymentCasheaUsd: Double = 0.0,
    val creditPaid: Boolean = true,
    val creditPaidAmountUsd: Double = 0.0,
    val creditDueDate: Long = 0L,
    val creditNotes: String = "",
    val igtfUsd: Double = 0.0,
    val igtfBs: Double = 0.0,
    val baseTaxableUsd: Double = 0.0,
    val baseExemptUsd: Double = 0.0,
    val ivaUsd: Double = 0.0,
    val discountUsd: Double = 0.0,
    val cashierName: String = "",
    val cashRegisterNumber: String = "",
    val totalCommissionUsd: Double = 0.0,
    val retencionIvaUsd: Double = 0.0,
    val retencionIvaPercentage: Double = 0.0,
    val retencionIslrUsd: Double = 0.0,
    val retencionIslrPercentage: Double = 0.0,
    val withholdingVoucherNumber: String = "",
    val withholdingStatus: String = "NINGUNA",
    val deviceId: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun toCreateMap(uid: String): Map<String, Any> = mapOf(
        "userId" to uid.take(128),
        "customerName" to customerName.take(160),
        "customerDocument" to customerDocument.take(60),
        "timestampMs" to maxOf(0L, timestampMs),
        "rateBcv" to maxOf(1.0, rateBcv),
        "totalUsd" to maxOf(0.0, totalUsd),
        "totalBs" to maxOf(0.0, totalBs),
        "paymentCashUsd" to maxOf(0.0, paymentCashUsd),
        "paymentMobileBs" to maxOf(0.0, paymentMobileBs),
        "paymentCardBs" to maxOf(0.0, paymentCardBs),
        "paymentCreditUsd" to maxOf(0.0, paymentCreditUsd),
        "paymentCasheaUsd" to maxOf(0.0, paymentCasheaUsd),
        "creditPaid" to creditPaid,
        "creditPaidAmountUsd" to maxOf(0.0, creditPaidAmountUsd),
        "creditDueDate" to maxOf(0L, creditDueDate),
        "creditNotes" to creditNotes.take(500),
        "igtfUsd" to maxOf(0.0, igtfUsd),
        "igtfBs" to maxOf(0.0, igtfBs),
        "baseTaxableUsd" to maxOf(0.0, baseTaxableUsd),
        "baseExemptUsd" to maxOf(0.0, baseExemptUsd),
        "ivaUsd" to maxOf(0.0, ivaUsd),
        "discountUsd" to maxOf(0.0, discountUsd),
        "cashierName" to cashierName.take(80),
        "cashRegisterNumber" to cashRegisterNumber.take(40),
        "totalCommissionUsd" to maxOf(0.0, totalCommissionUsd),
        "retencionIvaUsd" to maxOf(0.0, retencionIvaUsd),
        "retencionIvaPercentage" to maxOf(0.0, retencionIvaPercentage),
        "retencionIslrUsd" to maxOf(0.0, retencionIslrUsd),
        "retencionIslrPercentage" to maxOf(0.0, retencionIslrPercentage),
        "withholdingVoucherNumber" to withholdingVoucherNumber.take(80),
        "withholdingStatus" to withholdingStatus.take(40),
        "deviceId" to deviceId.take(128),
        "createdAt" to FieldValue.serverTimestamp(),
        "updatedAt" to FieldValue.serverTimestamp()
    )
}

@Keep
@IgnoreExtraProperties
data class FsSaleItem(
    @DocumentId val id: String = "",
    val userId: String = "",
    val saleCloudId: String = "",
    val productCloudId: String = "",
    val productName: String = "",
    val quantity: Double = 0.0,
    val priceUsd: Double = 0.0,
    val taxExempt: Boolean = false,
    val commissionUsd: Double = 0.0,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun toCreateMap(uid: String): Map<String, Any> = mapOf(
        "userId" to uid.take(128),
        "saleCloudId" to saleCloudId.ifBlank { "sale" }.take(128),
        "productCloudId" to productCloudId.take(128),
        "productName" to productName.trim().ifBlank { "Producto" }.take(200),
        "quantity" to maxOf(0.0, quantity),
        "priceUsd" to maxOf(0.0, priceUsd),
        "taxExempt" to taxExempt,
        "commissionUsd" to maxOf(0.0, commissionUsd),
        "createdAt" to FieldValue.serverTimestamp(),
        "updatedAt" to FieldValue.serverTimestamp()
    )
}

@Keep
@IgnoreExtraProperties
data class FsCustomer(
    @DocumentId val id: String = "",
    val userId: String = "",
    val name: String = "",
    val documentId: String = "",
    val address: String = "",
    val phone: String = "",
    val clientType: String = "ORDINARIO",
    val withholdingAgent: Boolean = false,
    val ivaRetentionPercentage: Double = 0.0,
    val islrRetentionPercentage: Double = 0.0,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun toCreateMap(uid: String): Map<String, Any> = mapOf(
        "userId" to uid.take(128),
        "name" to name.trim().ifBlank { "Cliente" }.take(160),
        "documentId" to documentId.take(60),
        "address" to address.take(300),
        "phone" to phone.take(40),
        "clientType" to clientType.take(40),
        "withholdingAgent" to withholdingAgent,
        "ivaRetentionPercentage" to maxOf(0.0, ivaRetentionPercentage),
        "islrRetentionPercentage" to maxOf(0.0, islrRetentionPercentage),
        "createdAt" to FieldValue.serverTimestamp(),
        "updatedAt" to FieldValue.serverTimestamp()
    )

    fun toUpdateMap(): Map<String, Any> = mapOf(
        "name" to name.trim().ifBlank { "Cliente" }.take(160),
        "documentId" to documentId.take(60),
        "address" to address.take(300),
        "phone" to phone.take(40),
        "clientType" to clientType.take(40),
        "withholdingAgent" to withholdingAgent,
        "ivaRetentionPercentage" to maxOf(0.0, ivaRetentionPercentage),
        "islrRetentionPercentage" to maxOf(0.0, islrRetentionPercentage),
        "updatedAt" to FieldValue.serverTimestamp()
    )
}

@Keep
@IgnoreExtraProperties
data class FsQuote(
    @DocumentId val id: String = "",
    val userId: String = "",
    val quoteNumber: String = "",
    val customerName: String = "",
    val customerDocument: String = "",
    val customerPhone: String = "",
    val timestampMs: Long = 0L,
    val validityDays: Int = 15,
    val validUntil: Long = 0L,
    val rateBcv: Double = 1.0,
    val baseTaxableUsd: Double = 0.0,
    val baseExemptUsd: Double = 0.0,
    val ivaUsd: Double = 0.0,
    val discountUsd: Double = 0.0,
    val totalUsd: Double = 0.0,
    val totalBs: Double = 0.0,
    val notesOrConditions: String = "",
    val status: String = "VIGENTE",
    val cashierName: String = "",
    val cashRegisterNumber: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    private fun normalizedStatus(): String =
        if (status in listOf("VIGENTE", "ACEPTADO", "FACTURADO", "ANULADO")) status else "VIGENTE"

    fun toCreateMap(uid: String): Map<String, Any> = mapOf(
        "userId" to uid.take(128),
        "quoteNumber" to quoteNumber.take(40),
        "customerName" to customerName.take(160),
        "customerDocument" to customerDocument.take(60),
        "customerPhone" to customerPhone.take(40),
        "timestampMs" to maxOf(0L, timestampMs),
        "validityDays" to validityDays.coerceIn(1, 3650),
        "validUntil" to maxOf(0L, validUntil),
        "rateBcv" to maxOf(1.0, rateBcv),
        "baseTaxableUsd" to maxOf(0.0, baseTaxableUsd),
        "baseExemptUsd" to maxOf(0.0, baseExemptUsd),
        "ivaUsd" to maxOf(0.0, ivaUsd),
        "discountUsd" to maxOf(0.0, discountUsd),
        "totalUsd" to maxOf(0.0, totalUsd),
        "totalBs" to maxOf(0.0, totalBs),
        "notesOrConditions" to notesOrConditions.take(500),
        "status" to normalizedStatus(),
        "cashierName" to cashierName.take(80),
        "cashRegisterNumber" to cashRegisterNumber.take(40),
        "createdAt" to FieldValue.serverTimestamp(),
        "updatedAt" to FieldValue.serverTimestamp()
    )
}

@Keep
@IgnoreExtraProperties
data class FsQuoteItem(
    @DocumentId val id: String = "",
    val userId: String = "",
    val quoteCloudId: String = "",
    val productCloudId: String = "",
    val productName: String = "",
    val quantity: Double = 0.0,
    val priceUsd: Double = 0.0,
    val taxExempt: Boolean = false,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun toCreateMap(uid: String): Map<String, Any> = mapOf(
        "userId" to uid.take(128),
        "quoteCloudId" to quoteCloudId.ifBlank { "quote" }.take(128),
        "productCloudId" to productCloudId.take(128),
        "productName" to productName.trim().ifBlank { "Producto" }.take(200),
        "quantity" to maxOf(0.0, quantity),
        "priceUsd" to maxOf(0.0, priceUsd),
        "taxExempt" to taxExempt,
        "createdAt" to FieldValue.serverTimestamp(),
        "updatedAt" to FieldValue.serverTimestamp()
    )
}

@Keep
@IgnoreExtraProperties
data class FsDeliveryNote(
    @DocumentId val id: String = "",
    val userId: String = "",
    val noteNumber: String = "",
    val customerName: String = "",
    val customerDocument: String = "",
    val recipientName: String = "",
    val reasonOrObservation: String = "",
    val timestampMs: Long = 0L,
    val totalEstimatedUsd: Double = 0.0,
    val totalEstimatedBs: Double = 0.0,
    val rateBcv: Double = 1.0,
    val status: String = "ENTREGADO",
    val cashierName: String = "",
    val cashRegisterNumber: String = "",
    val displayCurrency: String = "USD",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    private fun normalizedStatus(): String =
        if (status in listOf("ENTREGADO", "FACTURADO", "ANULADO")) status else "ENTREGADO"

    fun toCreateMap(uid: String): Map<String, Any> = mapOf(
        "userId" to uid.take(128),
        "noteNumber" to noteNumber.take(40),
        "customerName" to customerName.take(160),
        "customerDocument" to customerDocument.take(60),
        "recipientName" to recipientName.take(160),
        "reasonOrObservation" to reasonOrObservation.take(400),
        "timestampMs" to maxOf(0L, timestampMs),
        "totalEstimatedUsd" to maxOf(0.0, totalEstimatedUsd),
        "totalEstimatedBs" to maxOf(0.0, totalEstimatedBs),
        "rateBcv" to maxOf(1.0, rateBcv),
        "status" to normalizedStatus(),
        "cashierName" to cashierName.take(80),
        "cashRegisterNumber" to cashRegisterNumber.take(40),
        "displayCurrency" to displayCurrency.take(16),
        "createdAt" to FieldValue.serverTimestamp(),
        "updatedAt" to FieldValue.serverTimestamp()
    )
}

@Keep
@IgnoreExtraProperties
data class FsDeliveryNoteItem(
    @DocumentId val id: String = "",
    val userId: String = "",
    val deliveryNoteCloudId: String = "",
    val productCloudId: String = "",
    val productName: String = "",
    val quantity: Double = 0.0,
    val priceUsd: Double = 0.0,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun toCreateMap(uid: String): Map<String, Any> = mapOf(
        "userId" to uid.take(128),
        "deliveryNoteCloudId" to deliveryNoteCloudId.ifBlank { "dn" }.take(128),
        "productCloudId" to productCloudId.take(128),
        "productName" to productName.trim().ifBlank { "Producto" }.take(200),
        "quantity" to maxOf(0.0, quantity),
        "priceUsd" to maxOf(0.0, priceUsd),
        "createdAt" to FieldValue.serverTimestamp(),
        "updatedAt" to FieldValue.serverTimestamp()
    )
}

@Keep
@IgnoreExtraProperties
data class FsExpense(
    @DocumentId val id: String = "",
    val userId: String = "",
    val category: String = "",
    val invoiceNumber: String = "",
    val amountUsd: Double = 0.0,
    val amountBs: Double = 0.0,
    val bcvRateUsed: Double = 1.0,
    val paymentMethod: String = "",
    val description: String = "",
    val timestampMs: Long = 0L,
    val registeredBy: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun toCreateMap(uid: String): Map<String, Any> = mapOf(
        "userId" to uid.take(128),
        "category" to category.take(100),
        "invoiceNumber" to invoiceNumber.take(80),
        "amountUsd" to maxOf(0.0, amountUsd),
        "amountBs" to maxOf(0.0, amountBs),
        "bcvRateUsed" to maxOf(1.0, bcvRateUsed),
        "paymentMethod" to paymentMethod.take(60),
        "description" to description.take(400),
        "timestampMs" to maxOf(0L, timestampMs),
        "registeredBy" to registeredBy.take(80),
        "createdAt" to FieldValue.serverTimestamp(),
        "updatedAt" to FieldValue.serverTimestamp()
    )
}

@Keep
@IgnoreExtraProperties
data class FsSupplier(
    @DocumentId val id: String = "",
    val userId: String = "",
    val name: String = "",
    val documentId: String = "",
    val phone: String = "",
    val address: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun toCreateMap(uid: String): Map<String, Any> = mapOf(
        "userId" to uid.take(128),
        "name" to name.trim().ifBlank { "Proveedor" }.take(160),
        "documentId" to documentId.take(60),
        "phone" to phone.take(40),
        "address" to address.take(300),
        "createdAt" to FieldValue.serverTimestamp(),
        "updatedAt" to FieldValue.serverTimestamp()
    )
}

@Keep
@IgnoreExtraProperties
data class FsPurchaseInvoice(
    @DocumentId val id: String = "",
    val userId: String = "",
    val supplierCloudId: String = "",
    val invoiceNumber: String = "",
    val timestampMs: Long = 0L,
    val totalAmount: Double = 0.0,
    val description: String = "",
    val paid: Boolean = false,
    val paidTimestamp: Long = 0L,
    val dueDate: Long = 0L,
    val paymentNotes: String = "",
    val subtotalUsd: Double = 0.0,
    val taxAmountUsd: Double = 0.0,
    val retencionIvaUsd: Double = 0.0,
    val retencionIvaPercentage: Double = 0.0,
    val retencionIslrUsd: Double = 0.0,
    val retencionIslrPercentage: Double = 0.0,
    val withholdingVoucherNumber: String = "",
    val withholdingStatus: String = "NO_APLICA",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun toCreateMap(uid: String): Map<String, Any> = mapOf(
        "userId" to uid.take(128),
        "supplierCloudId" to supplierCloudId.take(128),
        "invoiceNumber" to invoiceNumber.take(80),
        "timestampMs" to maxOf(0L, timestampMs),
        "totalAmount" to maxOf(0.0, totalAmount),
        "description" to description.take(400),
        "paid" to paid,
        "paidTimestamp" to maxOf(0L, paidTimestamp),
        "dueDate" to maxOf(0L, dueDate),
        "paymentNotes" to paymentNotes.take(400),
        "subtotalUsd" to maxOf(0.0, subtotalUsd),
        "taxAmountUsd" to maxOf(0.0, taxAmountUsd),
        "retencionIvaUsd" to maxOf(0.0, retencionIvaUsd),
        "retencionIvaPercentage" to maxOf(0.0, retencionIvaPercentage),
        "retencionIslrUsd" to maxOf(0.0, retencionIslrUsd),
        "retencionIslrPercentage" to maxOf(0.0, retencionIslrPercentage),
        "withholdingVoucherNumber" to withholdingVoucherNumber.take(80),
        "withholdingStatus" to withholdingStatus.take(40),
        "createdAt" to FieldValue.serverTimestamp(),
        "updatedAt" to FieldValue.serverTimestamp()
    )
}

@Keep
@IgnoreExtraProperties
data class FsPosUser(
    @DocumentId val id: String = "",
    val userId: String = "",
    val username: String = "",
    val pin: String = "",
    val role: String = "CAJERO",
    val avatarUrl: String = "",
    val earnCommission: Boolean = true,
    val allowedModules: String = "",
    val assistantLevel: String = "NONE",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    private fun normalizedRole(): String =
        if (role in listOf("ADMIN", "ADMINISTRADOR", "SUPERVISOR", "CASHIER", "CAJERO")) role else "CAJERO"

    fun normalizedAssistantLevel(): String {
        val clean = assistantLevel.trim().uppercase()
        return if (clean in listOf("NONE", "LOCAL", "TEXT", "LIVE")) clean else "NONE"
    }

    fun toCreateMap(uid: String): Map<String, Any> = mapOf(
        "userId" to uid.take(128),
        "username" to username.trim().ifBlank { "Usuario" }.take(80),
        "pin" to pin.ifBlank { "0000" }.take(40),
        "role" to normalizedRole(),
        "avatarUrl" to avatarUrl.take(500),
        "earnCommission" to earnCommission,
        "allowedModules" to allowedModules.take(500),
        "assistantLevel" to normalizedAssistantLevel(),
        "createdAt" to FieldValue.serverTimestamp(),
        "updatedAt" to FieldValue.serverTimestamp()
    )

    fun toUpdateMap(): Map<String, Any> = mapOf(
        "username" to username.trim().ifBlank { "Usuario" }.take(80),
        "pin" to pin.ifBlank { "0000" }.take(40),
        "role" to normalizedRole(),
        "avatarUrl" to avatarUrl.take(500),
        "earnCommission" to earnCommission,
        "allowedModules" to allowedModules.take(500),
        "assistantLevel" to normalizedAssistantLevel(),
        "updatedAt" to FieldValue.serverTimestamp()
    )
}

@Keep
@IgnoreExtraProperties
data class FsDevice(
    @DocumentId val id: String = "",
    val userId: String = "",
    val deviceModel: String = "",
    val googleEmail: String = "",
    @ServerTimestamp val lastActiveAt: Timestamp? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun toCreateMap(uid: String): Map<String, Any> = mapOf(
        "userId" to uid.take(128),
        "deviceModel" to deviceModel.take(120),
        "googleEmail" to googleEmail.take(200),
        "lastActiveAt" to FieldValue.serverTimestamp(),
        "createdAt" to FieldValue.serverTimestamp(),
        "updatedAt" to FieldValue.serverTimestamp()
    )
}

@Keep
@IgnoreExtraProperties
data class FsEncryptedBackup(
    @DocumentId val id: String = "latest",
    val userId: String = "",
    val googleEmail: String = "",
    val storeName: String = "",
    val storeRif: String = "",
    val deviceId: String = "",
    val deviceModel: String = "",
    val formatVersion: Int = 2,
    val productsCount: Int = 0,
    val salesCount: Int = 0,
    val customersCount: Int = 0,
    val exportedAtMs: Long = 0L,
    val encryptedPayload: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun toCreateMap(uid: String): Map<String, Any> = mapOf(
        "userId" to uid.take(128),
        "googleEmail" to googleEmail.take(200),
        "storeName" to storeName.take(120),
        "storeRif" to storeRif.take(40),
        "deviceId" to deviceId.take(128),
        "deviceModel" to deviceModel.take(120),
        "formatVersion" to formatVersion.coerceIn(1, 10),
        "productsCount" to maxOf(0, productsCount),
        "salesCount" to maxOf(0, salesCount),
        "customersCount" to maxOf(0, customersCount),
        "exportedAtMs" to maxOf(0L, exportedAtMs),
        "encryptedPayload" to encryptedPayload,
        "createdAt" to FieldValue.serverTimestamp(),
        "updatedAt" to FieldValue.serverTimestamp()
    )

    fun toUpdateMap(): Map<String, Any> = mapOf(
        "googleEmail" to googleEmail.take(200),
        "storeName" to storeName.take(120),
        "storeRif" to storeRif.take(40),
        "deviceId" to deviceId.take(128),
        "deviceModel" to deviceModel.take(120),
        "formatVersion" to formatVersion.coerceIn(1, 10),
        "productsCount" to maxOf(0, productsCount),
        "salesCount" to maxOf(0, salesCount),
        "customersCount" to maxOf(0, customersCount),
        "exportedAtMs" to maxOf(0L, exportedAtMs),
        "encryptedPayload" to encryptedPayload,
        "updatedAt" to FieldValue.serverTimestamp()
    )
}

enum class LicenseDurationPlan(
    val code: String,
    val label: String,
    val durationMonths: Int
) {
    NONE("NONE", "Sin Licencia", 0),
    ONE_MONTH("1_MONTH", "1 Mes", 1),
    THREE_MONTHS("3_MONTHS", "3 Meses", 3),
    SIX_MONTHS("6_MONTHS", "6 Meses", 6),
    ONE_YEAR("1_YEAR", "1 Año", 12),
    FIVE_YEARS("5_YEARS", "5 Años", 60),
    LIFETIME("LIFETIME", "Permanente", 0),
    CUSTOM("CUSTOM", "Personalizado", 0);

    companion object {
        fun fromCodeOrMonths(code: String, months: Int): LicenseDurationPlan {
            entries.firstOrNull { it.code.equals(code, ignoreCase = true) }?.let { return it }
            return when (months) {
                1 -> ONE_MONTH
                3 -> THREE_MONTHS
                6 -> SIX_MONTHS
                12 -> ONE_YEAR
                60 -> FIVE_YEARS
                else -> if (months > 0) CUSTOM else NONE
            }
        }

        val assignablePresets: List<LicenseDurationPlan>
            get() = listOf(ONE_MONTH, THREE_MONTHS, SIX_MONTHS, ONE_YEAR, FIVE_YEARS, LIFETIME)
    }
}

fun addMonthsToTimestamp(startMs: Long, months: Int): Long {
    if (months <= 0) return 0L
    val cal = Calendar.getInstance().apply {
        timeInMillis = startMs
        add(Calendar.MONTH, months)
    }
    return cal.timeInMillis
}

@Keep
@IgnoreExtraProperties
data class FsAccountLicense(
    @DocumentId val id: String = "",
    val email: String = "",
    val ownerUid: String = "",
    val active: Boolean = false,
    val status: String = "LIMITED",
    val planCode: String = "NONE",
    val planLabel: String = "Sin Licencia",
    val durationMonths: Int = 0,
    val activatedAtMs: Long = 0L,
    val expiryTimestampMs: Long = 0L,
    val unlimitedInventory: Boolean = false,
    val customProductLimit: Int = 10,
    val unlimitedDailyInvoices: Boolean = false,
    val customDailyInvoiceLimit: Int = 5,
    val maxDevices: Int = 3,
    val fullTime: Boolean = false,
    val notes: String = "",
    val updatedByEmail: String = "",
    val assistantMode: String? = null,
    val assistantWebSearch: Boolean? = null,
    val assistantDailyTurns: Int? = null,
    val assistantDailyLiveMinutes: Int? = null,
    val assistantTurnsPerMinute: Int? = null,
    val assistantRoles: String? = null,
    val assistantWhenExhausted: String? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun resolvedAssistantMode(): String {
        val raw = assistantMode?.trim()?.uppercase()
        if (raw in listOf("OFF", "LOCAL", "TEXT", "LIVE")) return raw!!
        return if (active) "LIVE" else "OFF"
    }

    fun resolvedAssistantWebSearch(): Boolean = assistantWebSearch ?: false
    fun resolvedAssistantDailyTurns(): Int = (assistantDailyTurns ?: 0).coerceAtLeast(0)
    fun resolvedAssistantDailyLiveMinutes(): Int = (assistantDailyLiveMinutes ?: 0).coerceAtLeast(0)
    fun resolvedAssistantTurnsPerMinute(): Int = (assistantTurnsPerMinute ?: 6).coerceAtLeast(0)
    fun resolvedAssistantRoles(): String =
        assistantRoles?.trim()?.takeIf { it.isNotBlank() }?.take(100) ?: "ADMIN,SUPERVISOR"
    fun resolvedAssistantWhenExhausted(): String {
        val raw = assistantWhenExhausted?.trim()?.uppercase()
        return if (raw == "BLOCK") "BLOCK" else "LOCAL"
    }

    fun normalizedEmail(): String = email.trim().lowercase()

    fun resolvedPlan(): LicenseDurationPlan =
        LicenseDurationPlan.fromCodeOrMonths(planCode, durationMonths)

    fun computeEffectiveExpiryMs(fallbackStartMs: Long = System.currentTimeMillis()): Long {
        if (!active || status.equals("DISABLED", ignoreCase = true) || status.equals("LIMITED", ignoreCase = true)) {
            return maxOf(0L, expiryTimestampMs)
        }
        if (expiryTimestampMs > 0L) return expiryTimestampMs
        if (planCode.equals("LIFETIME", ignoreCase = true)) return 0L
        val effectiveMonths = if (durationMonths > 0) durationMonths else resolvedPlan().durationMonths
        if (effectiveMonths > 0) {
            val baseStart = when {
                activatedAtMs > 0L -> activatedAtMs
                updatedAt != null -> updatedAt.toDate().time
                else -> fallbackStartMs
            }
            return addMonthsToTimestamp(baseStart, effectiveMonths)
        }
        return 0L
    }

    fun isCurrentlyValid(now: Long = System.currentTimeMillis()): Boolean {
        if (!active) return false
        if (status.equals("DISABLED", ignoreCase = true) ||
            status.equals("LIMITED", ignoreCase = true) ||
            status.equals("EXPIRED", ignoreCase = true)
        ) return false
        val effExpiry = computeEffectiveExpiryMs(now)
        return effExpiry == 0L || now < effExpiry
    }

    fun effectiveStatus(now: Long = System.currentTimeMillis()): String {
        if (!active || status.equals("DISABLED", ignoreCase = true)) {
            return if (status.equals("LIMITED", ignoreCase = true)) "LIMITED" else "DISABLED"
        }
        if (status.equals("LIMITED", ignoreCase = true)) return "LIMITED"
        val effExpiry = computeEffectiveExpiryMs(now)
        return if (effExpiry > 0L && now >= effExpiry) "EXPIRED" else "ACTIVE"
    }

    fun toCreateMap(): Map<String, Any> = mapOf(
        "email" to normalizedEmail().take(200),
        "ownerUid" to ownerUid.take(128),
        "active" to active,
        "status" to status.take(24),
        "planCode" to planCode.take(24),
        "planLabel" to planLabel.take(80),
        "durationMonths" to durationMonths.coerceIn(0, 600),
        "activatedAtMs" to maxOf(0L, activatedAtMs),
        "expiryTimestampMs" to maxOf(0L, expiryTimestampMs),
        "unlimitedInventory" to unlimitedInventory,
        "customProductLimit" to customProductLimit.coerceIn(0, 10_000_000),
        "unlimitedDailyInvoices" to unlimitedDailyInvoices,
        "customDailyInvoiceLimit" to customDailyInvoiceLimit.coerceIn(0, 10_000_000),
        "maxDevices" to maxDevices.coerceIn(1, 100),
        "fullTime" to fullTime,
        "notes" to notes.take(300),
        "updatedByEmail" to updatedByEmail.trim().lowercase().take(200),
        "assistantMode" to resolvedAssistantMode(),
        "assistantWebSearch" to resolvedAssistantWebSearch(),
        "assistantDailyTurns" to resolvedAssistantDailyTurns().coerceIn(0, 1_000_000),
        "assistantDailyLiveMinutes" to resolvedAssistantDailyLiveMinutes().coerceIn(0, 100_000),
        "assistantTurnsPerMinute" to resolvedAssistantTurnsPerMinute().coerceIn(0, 1_000),
        "assistantRoles" to resolvedAssistantRoles(),
        "assistantWhenExhausted" to resolvedAssistantWhenExhausted(),
        "createdAt" to FieldValue.serverTimestamp(),
        "updatedAt" to FieldValue.serverTimestamp()
    )

    fun toUpdateMap(): Map<String, Any> = mapOf(
        "ownerUid" to ownerUid.take(128),
        "active" to active,
        "status" to status.take(24),
        "planCode" to planCode.take(24),
        "planLabel" to planLabel.take(80),
        "durationMonths" to durationMonths.coerceIn(0, 600),
        "activatedAtMs" to maxOf(0L, activatedAtMs),
        "expiryTimestampMs" to maxOf(0L, expiryTimestampMs),
        "unlimitedInventory" to unlimitedInventory,
        "customProductLimit" to customProductLimit.coerceIn(0, 10_000_000),
        "unlimitedDailyInvoices" to unlimitedDailyInvoices,
        "customDailyInvoiceLimit" to customDailyInvoiceLimit.coerceIn(0, 10_000_000),
        "maxDevices" to maxDevices.coerceIn(1, 100),
        "fullTime" to fullTime,
        "notes" to notes.take(300),
        "updatedByEmail" to updatedByEmail.trim().lowercase().take(200),
        "assistantMode" to resolvedAssistantMode(),
        "assistantWebSearch" to resolvedAssistantWebSearch(),
        "assistantDailyTurns" to resolvedAssistantDailyTurns().coerceIn(0, 1_000_000),
        "assistantDailyLiveMinutes" to resolvedAssistantDailyLiveMinutes().coerceIn(0, 100_000),
        "assistantTurnsPerMinute" to resolvedAssistantTurnsPerMinute().coerceIn(0, 1_000),
        "assistantRoles" to resolvedAssistantRoles(),
        "assistantWhenExhausted" to resolvedAssistantWhenExhausted(),
        "updatedAt" to FieldValue.serverTimestamp()
    )

    companion object {
        fun selfRegisterLimited(uid: String, emailLower: String): Map<String, Any> = mapOf(
            "email" to emailLower.trim().lowercase().take(200),
            "ownerUid" to uid.take(128),
            "active" to false,
            "status" to "LIMITED",
            "planCode" to LicenseDurationPlan.NONE.code,
            "planLabel" to LicenseDurationPlan.NONE.label,
            "durationMonths" to 0,
            "activatedAtMs" to 0L,
            "expiryTimestampMs" to 0L,
            "unlimitedInventory" to false,
            "customProductLimit" to 10,
            "unlimitedDailyInvoices" to false,
            "customDailyInvoiceLimit" to 5,
            "maxDevices" to 1,
            "fullTime" to false,
            "notes" to "",
            "updatedByEmail" to emailLower.trim().lowercase().take(200),
            "assistantMode" to "OFF",
            "assistantWebSearch" to false,
            "assistantDailyTurns" to 0,
            "assistantDailyLiveMinutes" to 0,
            "assistantTurnsPerMinute" to 6,
            "assistantRoles" to "ADMIN,SUPERVISOR",
            "assistantWhenExhausted" to "LOCAL",
            "createdAt" to FieldValue.serverTimestamp(),
            "updatedAt" to FieldValue.serverTimestamp()
        )
    }
}
