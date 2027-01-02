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
    /** 0 = sin tasa conocida. Nunca 1,0: un dolar a un bolivar arruina todos los precios. */
    val bcvRate: Double = 0.0,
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
        "bcvRate" to maxOf(0.0, bcvRate),
        "minProfitMarginEnabled" to minProfitMarginEnabled,
        "minProfitMarginPercent" to maxOf(0.0, minProfitMarginPercent),
        "cashRegisterCommissionEnabled" to cashRegisterCommissionEnabled,
        "commissionEnabledRegisters" to commissionEnabledRegisters.take(200),
        "createdAt" to FieldValue.serverTimestamp(),
        "updatedAt" to FieldValue.serverTimestamp()
    )

    fun toUpdateMap(): Map<String, Any> {
        val mapa = mutableMapOf<String, Any>(
            "googleEmail" to googleEmail.take(200),
            "storeName" to storeName.take(120),
            "storeRif" to storeRif.take(40),
            "storePhone" to storePhone.take(40),
            "storeAddress" to storeAddress.take(300),
            "minProfitMarginEnabled" to minProfitMarginEnabled,
            "minProfitMarginPercent" to maxOf(0.0, minProfitMarginPercent),
            "cashRegisterCommissionEnabled" to cashRegisterCommissionEnabled,
            "commissionEnabledRegisters" to commissionEnabledRegisters.take(200),
            "updatedAt" to FieldValue.serverTimestamp()
        )
        // La tasa solo se publica cuando se conoce: si este equipo todavia no la tiene, no se pisa
        // la que ya publico otro. Antes se mandaba maxOf(1.0, ...) y la nube quedaba en 1.
        if (bcvRate > 1.0) mapa["bcvRate"] = bcvRate
        return mapa
    }
}

@Keep
@IgnoreExtraProperties
data class FsProduct(
    @DocumentId val id: String = "",
    val userId: String = "",
    val code: String = "",
    /** Codigo de barras impreso, aparte del SKU interno. */
    val barcode: String = "",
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
        "barcode" to barcode.take(80),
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
        "barcode" to barcode.take(80),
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
        "rateBcv" to maxOf(0.0, rateBcv),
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
data class FsOrder(
    @DocumentId val id: String = "",
    val userId: String = "",
    val orderNumber: Int = 0,
    val saleCloudId: String = "",
    val saleLocalId: Int = 0,
    val customerName: String = "",
    val customerDocument: String = "",
    val tableLabel: String = "",
    val origin: String = "CAJA",
    val status: String = "PENDIENTE",
    val paymentStatus: String = "POR_COBRAR",
    val linesCount: Int = 0,
    val totalUsd: Double = 0.0,
    val notes: String = "",
    val createdAtMs: Long = 0L,
    val updatedAtMs: Long = 0L,
    val createdByUsername: String = "",
    val createdByRole: String = "",
    val statusChangedAtMs: Long = 0L,
    val statusChangedBy: String = "",
    val deliveredAtMs: Long = 0L,
    val cancelledAtMs: Long = 0L,
    val cancelledBy: String = "",
    val cancelReason: String = "",
    val chargedAtMs: Long = 0L,
    val chargedBy: String = "",
    val stockShortageAtCharge: Boolean = false,
    val readyNotifiedAtMs: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun toCreateMap(uid: String): Map<String, Any> = mapOf(
        "userId" to uid.take(128),
        "orderNumber" to maxOf(0, orderNumber),
        "saleCloudId" to saleCloudId.take(128),
        "saleLocalId" to maxOf(0, saleLocalId),
        "customerName" to customerName.take(160),
        "customerDocument" to customerDocument.take(60),
        "tableLabel" to tableLabel.take(60),
        "origin" to origin.trim().uppercase().takeIf { it in listOf("CAJA", "CATALOGO", "MANUAL") }.orEmpty().ifBlank { "MANUAL" },
        "status" to status.trim().uppercase().takeIf { it in listOf("PENDIENTE", "EN_REVISION", "ENTREGADO", "CANCELADO") }.orEmpty().ifBlank { "PENDIENTE" },
        "paymentStatus" to paymentStatus.trim().uppercase().takeIf { it in listOf("POR_COBRAR", "COBRADO") }.orEmpty().ifBlank { "POR_COBRAR" },
        "linesCount" to maxOf(0, linesCount),
        "totalUsd" to maxOf(0.0, totalUsd),
        "notes" to notes.take(500),
        "createdAtMs" to maxOf(0L, createdAtMs),
        "updatedAtMs" to maxOf(0L, updatedAtMs),
        "createdByUsername" to createdByUsername.take(80),
        "createdByRole" to createdByRole.take(30),
        "statusChangedAtMs" to maxOf(0L, statusChangedAtMs),
        "statusChangedBy" to statusChangedBy.take(80),
        "deliveredAtMs" to maxOf(0L, deliveredAtMs),
        "cancelledAtMs" to maxOf(0L, cancelledAtMs),
        "cancelledBy" to cancelledBy.take(80),
        "cancelReason" to cancelReason.take(300),
        "chargedAtMs" to maxOf(0L, chargedAtMs),
        "chargedBy" to chargedBy.take(80),
        "stockShortageAtCharge" to stockShortageAtCharge,
        "readyNotifiedAtMs" to maxOf(0L, readyNotifiedAtMs),
        "createdAt" to FieldValue.serverTimestamp(),
        "updatedAt" to FieldValue.serverTimestamp()
    )
}

@Keep
@IgnoreExtraProperties
data class FsOrderItem(
    @DocumentId val id: String = "",
    val userId: String = "",
    val orderCloudId: String = "",
    val productCloudId: String = "",
    val productName: String = "",
    val quantity: Double = 0.0,
    val priceUsd: Double = 0.0,
    val taxExempt: Boolean = false,
    val notes: String = "",
    val position: Int = 0,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun toCreateMap(uid: String): Map<String, Any> = mapOf(
        "userId" to uid.take(128),
        "orderCloudId" to orderCloudId.ifBlank { "ord" }.take(128),
        "productCloudId" to productCloudId.take(128),
        "productName" to productName.trim().ifBlank { "Producto" }.take(200),
        "quantity" to maxOf(0.0, quantity),
        "priceUsd" to maxOf(0.0, priceUsd),
        "taxExempt" to taxExempt,
        "notes" to notes.take(300),
        "position" to maxOf(0, position),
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
        "rateBcv" to maxOf(0.0, rateBcv),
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
        "rateBcv" to maxOf(0.0, rateBcv),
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
        "bcvRateUsed" to maxOf(0.0, bcvRateUsed),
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
        if (role in listOf("ADMIN", "ADMINISTRADOR", "SUPERVISOR", "CASHIER", "CAJERO", "ORDERS")) role else "CAJERO"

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
