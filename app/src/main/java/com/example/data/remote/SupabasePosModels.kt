package com.example.data.remote

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject

@Serializable
data class CloudComboComponent(
    val productId: String,
    val productName: String,
    val quantity: Double
)

@Serializable
data class SupaCompanyProfile(
    val ownerEmail: String,
    val ownerUid: String,
    val storeName: String = "",
    val storeRif: String = "",
    val storePhone: String = "",
    val storeAddress: String = "",
    /** Tasa BCV publicada. null = no se toca la que ya esta en la nube. */
    val bcvRate: Double? = null,
    val minProfitMarginEnabled: Boolean = false,
    val minProfitMarginPercent: Double = 0.0,
    val cashRegisterCommissionEnabled: Boolean = false,
    val commissionEnabledRegisters: String = "",
    val isCompanyRegistered: Boolean = false,
    val companyRegisteredAt: Long = 0L,
    val fiscalNextNumber: Int = 0,
    val imprentaFallbackEmail: String = ""
)

/**
 * Logo de la tienda dentro de pos_company_profiles (una fila por cuenta).
 * Va como DTO aparte, igual que la imprenta, para que el guardado del perfil de
 * empresa no toque estas columnas y para que el logo de la web no se pierda.
 */
@Serializable
data class SupaStoreLogo(
    val ownerEmail: String,
    val ownerUid: String,
    val logoDataUrl: String = "",
    val logoUpdatedAtMs: Long = 0L
)

/**
 * Configuracion de la Imprenta Digital dentro de pos_company_profiles (una fila por cuenta).
 * Va como DTO aparte para que el guardado del perfil de empresa no toque estas columnas.
 * Todos los campos son obligatorios: se codifican siempre, incluso cuando valen false o "".
 */
@Serializable
data class SupaImprentaConfig(
    val ownerEmail: String,
    val ownerUid: String,
    val imprentaEnabled: Boolean,
    val imprentaBaseUrl: String,
    val imprentaUsuario: String,
    val imprentaClave: String,
    val imprentaSerie: String,
    val imprentaAmbiente: String,
    val imprentaFallbackEmail: String,
    val imprentaUpdatedAt: String? = null,
    val imprentaUpdatedByDevice: String
)

/** Full product row used on reads & initial inserts with stock (e.g. Bloque 3 migration or brand-new product). */
@Serializable
data class SupaProduct(
    val id: String,
    val ownerEmail: String,
    val ownerUid: String,
    val code: String = "",
    /** Codigo de barras tal como viene impreso. Aparte del SKU interno. */
    val barcode: String = "",
    val name: String,
    val category: String = "General",
    val priceUsd: Double = 0.0,
    val costPriceUsd: Double = 0.0,
    val stock: Double = 0.0,
    val invoiceNumber: String = "",
    val isTaxExempt: Boolean = false,
    val hasCommission: Boolean = false,
    val commissionPercentage: Double = 0.0,
    val commissionAmountUsd: Double = 0.0,
    val isRecipe: Boolean = false,
    val isCombo: Boolean = false,
    val comboItemsJson: String = "",
    val allowDecimalQuantity: Boolean = false,
    val isPriceModifiable: Boolean = false,
    val wholesalePriceUsd: Double = 0.0,
    val aisleNumber: String = "",
    val aisleQuantity: Double = 0.0,
    val depotQuantity: Double = 0.0,
    val counterQuantity: Double = 0.0,
    val minStockAlertQuantity: Double = 5.0,
    val isLowStockAlertEnabled: Boolean = true
)

/**
 * Product upsert payload WITHOUT `stock`, so metadata/price edits never overwrite
 * server-side stock computed via `pos_apply_sale` or `pos_apply_stock_delta`.
 */
@Serializable
data class SupaProductUpsertNoStock(
    val id: String,
    val ownerEmail: String,
    val ownerUid: String,
    val code: String = "",
    /** Codigo de barras tal como viene impreso. Aparte del SKU interno. */
    val barcode: String = "",
    val name: String,
    val category: String = "General",
    val priceUsd: Double = 0.0,
    val costPriceUsd: Double = 0.0,
    val invoiceNumber: String = "",
    val isTaxExempt: Boolean = false,
    val hasCommission: Boolean = false,
    val commissionPercentage: Double = 0.0,
    val commissionAmountUsd: Double = 0.0,
    val isRecipe: Boolean = false,
    val isCombo: Boolean = false,
    val comboItemsJson: String = "",
    val allowDecimalQuantity: Boolean = false,
    val isPriceModifiable: Boolean = false,
    val wholesalePriceUsd: Double = 0.0,
    val aisleNumber: String = "",
    val aisleQuantity: Double = 0.0,
    val depotQuantity: Double = 0.0,
    val counterQuantity: Double = 0.0,
    val minStockAlertQuantity: Double = 5.0,
    val isLowStockAlertEnabled: Boolean = true
)

@Serializable
data class SupaCustomer(
    val id: String,
    val ownerEmail: String,
    val ownerUid: String,
    val name: String,
    val documentId: String = "",
    val address: String = "",
    val phone: String = "",
    val email: String = "",
    val clientType: String = "PERSONA_NATURAL",
    val isWithholdingAgent: Boolean = false,
    val ivaRetentionPercentage: Double = 75.0,
    val islrRetentionPercentage: Double = 2.0
)

@Serializable
data class SupaSupplier(
    val id: String,
    val ownerEmail: String,
    val ownerUid: String,
    val name: String,
    val documentId: String = "",
    val phone: String = "",
    val address: String = ""
)

@Serializable
data class SupaSale(
    val id: String,
    val ownerEmail: String,
    val ownerUid: String,
    val customerName: String = "",
    val customerDocument: String = "",
    val timestamp: Long,
    val rateBcv: Double = 1.0,
    val totalUsd: Double = 0.0,
    val totalBs: Double = 0.0,
    val paymentCashUsd: Double = 0.0,
    val paymentMobileBs: Double = 0.0,
    val paymentCardBs: Double = 0.0,
    val paymentCreditUsd: Double = 0.0,
    val paymentCasheaUsd: Double = 0.0,
    /** Biopago: debito con huella por el punto. Va aparte del punto comun. */
    val paymentBiopagoBs: Double = 0.0,
    /** Efectivo en bolivares, aparte del efectivo en divisas. */
    val paymentCashBs: Double = 0.0,
    /** Divisas electronicas: dolares por transferencia o billetera, no en efectivo. */
    val paymentDivisasElectronicasUsd: Double = 0.0,
    val isCreditPaid: Boolean = false,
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
    val withholdingStatus: String = "SIN_RETENCION",
    val customerEmail: String = "",
    val fiscalStatus: String = "NO_APLICA",
    val fiscalDocNumber: String = "",
    val createdByDevice: String = "",
    /** true solo si la venta fue anulada; null en las ventas normales y en las filas viejas. */
    val anulada: Boolean? = null
)

@Serializable
data class SupaSaleItem(
    val id: String,
    val ownerEmail: String,
    val saleId: String,
    val productId: String = "",
    val productName: String = "",
    val quantity: Double = 0.0,
    val priceUsd: Double = 0.0,
    val isTaxExempt: Boolean = false,
    val commissionUsd: Double = 0.0
)

@Serializable
data class SupaPurchaseInvoice(
    val id: String,
    val ownerEmail: String,
    val ownerUid: String,
    val supplierId: String = "",
    val invoiceNumber: String = "",
    val timestamp: Long,
    val totalAmount: Double = 0.0,
    val description: String = "",
    val isPaid: Boolean = false,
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
    val withholdingStatus: String = "NO_APLICA"
)

@Serializable
data class SupaDeliveryNote(
    val id: String,
    val ownerEmail: String,
    val ownerUid: String,
    val noteNumber: String = "",
    val customerName: String = "",
    val customerDocument: String = "",
    val recipientName: String = "",
    val reasonOrObservation: String = "",
    val timestamp: Long,
    val totalEstimatedUsd: Double = 0.0,
    val totalEstimatedBs: Double = 0.0,
    val rateBcv: Double = 1.0,
    val status: String = "ENTREGADO",
    val cashierName: String = "",
    val cashRegisterNumber: String = "",
    val displayCurrency: String = "USD"
)

@Serializable
data class SupaDeliveryNoteItem(
    val id: String,
    val ownerEmail: String,
    val deliveryNoteId: String,
    val productId: String = "",
    val productName: String = "",
    val quantity: Double = 0.0,
    val priceUsd: Double = 0.0
)

@Serializable
data class SupaExpense(
    val id: String,
    val ownerEmail: String,
    val ownerUid: String,
    val category: String = "",
    val invoiceNumber: String = "",
    val amountUsd: Double = 0.0,
    val amountBs: Double = 0.0,
    val bcvRateUsed: Double = 1.0,
    val paymentMethod: String = "",
    val description: String = "",
    val timestamp: Long,
    val registeredBy: String = ""
)

@Serializable
data class SupaQuote(
    val id: String,
    val ownerEmail: String,
    val ownerUid: String,
    val quoteNumber: String = "",
    val customerName: String = "",
    val customerDocument: String = "",
    val customerPhone: String = "",
    val timestamp: Long,
    val validityDays: Int = 7,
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
    val cashRegisterNumber: String = ""
)

@Serializable
data class SupaQuoteItem(
    val id: String,
    val ownerEmail: String,
    val quoteId: String,
    val productId: String = "",
    val productName: String = "",
    val quantity: Double = 1.0,
    val priceUsd: Double = 0.0,
    val isTaxExempt: Boolean = false
)

@Serializable
data class SupaPosUser(
    val id: String,
    val ownerEmail: String,
    val ownerUid: String,
    val username: String,
    val pin: String = "",
    val role: String = "CASHIER",
    val avatarUrl: String = "",
    val canEarnCommission: Boolean = true,
    val allowedModules: String = "",
    val assistantLevel: String = "NONE"
)

@Serializable
data class SupaCasheaSettlement(
    val id: String,
    val ownerEmail: String,
    val ownerUid: String,
    val settlementDate: Long,
    val grossAmountUsd: Double = 0.0,
    val commissionPercentage: Double = 0.0,
    val commissionAmountUsd: Double = 0.0,
    val netReceivedUsd: Double = 0.0,
    val rateBcv: Double = 1.0,
    val notes: String = "",
    val registeredBy: String = ""
)

@Serializable
data class SupaTerminalRecord(
    val id: String,
    val ownerEmail: String,
    val ownerUid: String,
    val transactionDateTime: String = "",
    val transactionTimestamp: Long,
    val receiptNumber: String = "",
    val referenceNumber: String = "",
    val approvalNumber: String = "",
    val maskedCardNumber: String = "",
    val operationType: String = "COMPRA",
    val totalAmount: Double = 0.0,
    val currency: String = "VES",
    val transactionStatus: String = "APROBADA",
    val bankOrTerminal: String = "",
    val notes: String = "",
    val rawOcrText: String = "",
    val registeredBy: String = ""
)

@Serializable
data class SupaDevice(
    val id: String,
    val ownerEmail: String,
    val ownerUid: String,
    val deviceModel: String = "",
    val storeName: String = ""
)

/**
 * Un reporte de error o una sugerencia que manda el dueno desde Ajustes.
 *
 * Va a `pos_reportes`, con la version, el equipo y el usuario para que sirva de algo al leerlo.
 */
@Serializable
data class SupaReporte(
    val id: String,
    val ownerEmail: String,
    val tipo: String,
    val mensaje: String,
    val appVersion: String = "",
    val deviceId: String = "",
    val deviceModel: String = "",
    val usuario: String = "",
    val capturaPath: String? = null
)

/**
 * Fila de `chat_devices`, la tabla que lee NOMA Chat. La escribe la app del POS cuando se registra
 * el equipo, asi el equipo aparece en el chat sin tener que registrarlo dos veces.
 */
@Serializable
data class SupaChatDevice(
    val id: String,
    @SerialName("owner_email") val ownerEmail: String,
    val name: String,
    val platform: String = "android"
)

@Serializable
data class SupaBackup(
    val ownerEmail: String,
    /** Origen del respaldo: "app" o "web". La clave primaria es (ownerEmail, source). */
    val source: String = "app",
    val ownerUid: String,
    val encryptedPayload: String = "",
    val formatVersion: Int = 2,
    val productsCount: Int = 0,
    val salesCount: Int = 0,
    val customersCount: Int = 0,
    val deviceId: String = "",
    val deviceModel: String = "",
    val exportedAtMs: Long = 0L
)

@Serializable
data class SupaMigration(
    val id: String,
    val ownerEmail: String,
    val ownerUid: String,
    val deviceId: String = "",
    val source: String = "firestore_backup",
    val sourceExportedAt: Long = 0L,
    val counts: JsonObject = JsonObject(emptyMap())
)

@Serializable
data class PosStockDeltaItem(
    val productId: String,
    val delta: Double
)

@Serializable
data class PosApplySaleRpcParams(
    val p_sale: JsonElement,
    val p_items: JsonElement,
    val p_deltas: JsonElement
)

@Serializable
data class PosApplySaleResponse(
    val applied: Boolean = false
)

@Serializable
data class PosApplyStockDeltaRpcParams(
    val p_product_id: String,
    val p_delta: Double
)

/** Wrapper queued inside Room `pending_writes` when op is `DELETE`. */
@Serializable
data class PendingDeletePayload(
    val id: String,
    val idColumn: String = "id"
)

/**
 * Pedido creado en la caja (modulo Pedidos). No tiene relacion con la tabla `pedidos`
 * de la tienda publica, que es otro flujo y solo se lee desde la app.
 */
@Serializable
data class SupaOrder(
    val id: String,
    val ownerEmail: String,
    val ownerUid: String = "",
    val orderNumber: Long = 0,
    val saleCloudId: String = "",
    val customerName: String = "",
    val customerDocument: String = "",
    val tableLabel: String = "",
    val origin: String = "",
    val status: String = "",
    val paymentStatus: String = "",
    val linesCount: Long = 0,
    val totalUsd: Double = 0.0,
    val notes: String = "",
    val createdAtMs: Long = 0,
    val updatedAtMs: Long = 0,
    val createdByUsername: String = "",
    val createdByRole: String = "",
    val statusChangedAtMs: Long = 0,
    val statusChangedBy: String = "",
    val deliveredAtMs: Long = 0,
    val cancelledAtMs: Long = 0,
    val cancelledBy: String = "",
    val cancelReason: String = "",
    val chargedAtMs: Long = 0,
    val chargedBy: String = "",
    val stockShortageAtCharge: Boolean = false,
    val readyNotifiedAtMs: Long = 0,
    val createdByDevice: String = ""
)

@Serializable
data class SupaOrderItem(
    val id: String,
    val ownerEmail: String,
    val orderId: String = "",
    val productId: String = "",
    val productName: String = "",
    val quantity: Double = 0.0,
    val priceUsd: Double = 0.0,
    val taxExempt: Boolean = false,
    val notes: String = "",
    val position: Long = 0,
    val createdByDevice: String = ""
)
