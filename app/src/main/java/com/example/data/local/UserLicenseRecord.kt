package com.example.data.local

import com.squareup.moshi.JsonClass
import kotlinx.serialization.Serializable

@JsonClass(generateAdapter = true)
@Serializable
data class UserLicenseRecord(
    val googleAccount: String,
    val licenseKey: String = "12345678",
    val activatedAtIso: String = "",
    val expirationDateIso: String = "",
    val expiryTimestamp: Long = 0L,
    val daysRemaining: Int = 0,
    val status: String = "ACTIVE", // "ACTIVE", "EXPIRED", "LIMITED"
    val storeName: String = "",
    val storeRif: String = "",
    val deviceModel: String = "",
    val lastCheckedAt: Long = System.currentTimeMillis(),
    val planCode: String? = null,
    val planLabel: String? = null,
    val unlimitedInventory: Boolean? = null,
    val customProductLimit: Int? = null,
    val unlimitedDailyInvoices: Boolean? = null,
    val customDailyInvoiceLimit: Int? = null,
    val maxDevices: Int? = null,
    val fullTime: Boolean? = null,
    val active: Boolean? = null,
    val assistantMode: String? = null,
    val assistantWebSearch: Boolean? = null,
    val assistantDailyTurns: Int? = null,
    val assistantDailyLiveMinutes: Int? = null,
    val assistantTurnsPerMinute: Int? = null,
    val assistantRoles: String? = null,
    val assistantWhenExhausted: String? = null,
    val ordersEnabled: Boolean? = null,
    val ordersLabel: String? = null,
    val ordersRoles: String? = null,
    val catalogEnabled: Boolean? = null,
    val catalogLabel: String? = null,
    val catalogRoles: String? = null,
    val catalogProductLimit: Int? = null,
    val accessPanelEnabled: Boolean? = null,
    val accessPanelLabel: String? = null,
    val accessPanelRoles: String? = null,
    val documentsPanelEnabled: Boolean? = null,
    val documentsPanelLabel: String? = null,
    val documentsPanelRoles: String? = null,
    val invoiceScannerEnabled: Boolean? = null,
    val invoiceScannerLabel: String? = null,
    val invoiceScannerRoles: String? = null
) {
    fun resolvedAssistantMode(): String {
        val raw = assistantMode?.trim()?.uppercase()
        if (raw in listOf("OFF", "LOCAL", "TEXT", "LIVE")) return raw!!
        return if (status.equals("ACTIVE", ignoreCase = true)) "LIVE" else "OFF"
    }

    fun resolvedAssistantWebSearch(): Boolean = assistantWebSearch ?: false
    fun resolvedAssistantDailyTurns(): Int = (assistantDailyTurns ?: 0).coerceAtLeast(0)
    fun resolvedAssistantDailyLiveMinutes(): Int = (assistantDailyLiveMinutes ?: 0).coerceAtLeast(0)
    fun resolvedAssistantTurnsPerMinute(): Int = (assistantTurnsPerMinute ?: 6).coerceAtLeast(0)
    fun resolvedAssistantRoles(): String = assistantRoles?.takeIf { it.isNotBlank() } ?: "ADMIN,SUPERVISOR"
    fun resolvedAssistantWhenExhausted(): String {
        val raw = assistantWhenExhausted?.trim()?.uppercase()
        return if (raw == "BLOCK") "BLOCK" else "LOCAL"
    }

    fun resolvedOrdersEnabled(): Boolean = ordersEnabled ?: false
    fun resolvedOrdersLabel(): String =
        ordersLabel?.trim()?.take(40)?.takeIf { it.isNotBlank() } ?: "Pedidos"
    fun resolvedOrdersRoles(): String =
        ordersRoles?.trim()?.takeIf { it.isNotBlank() } ?: "ADMIN,SUPERVISOR,CASHIER"

    fun resolvedCatalogEnabled(): Boolean = catalogEnabled ?: false
    fun resolvedCatalogLabel(): String =
        catalogLabel?.trim()?.takeIf { it.isNotBlank() }?.take(40) ?: "SmartList286"
    fun resolvedCatalogRoles(): String =
        catalogRoles?.trim()?.takeIf { it.isNotBlank() }?.take(100) ?: "ADMIN,SUPERVISOR"

    /** Documentos: ver lo que la propia app genera (PDF, CSV, imagenes). */
    fun resolvedDocumentsPanelEnabled(): Boolean = documentsPanelEnabled ?: false
    fun resolvedDocumentsPanelLabel(): String =
        documentsPanelLabel?.trim()?.take(40)?.takeIf { it.isNotBlank() } ?: "Documentos"
    fun resolvedDocumentsPanelRoles(): String =
        documentsPanelRoles?.trim()?.takeIf { it.isNotBlank() } ?: "ADMIN,SUPERVISOR,CASHIER"

    /** Pantalla de accesos del kiosco (WhatsApp, calculadora, llamadas, wifi). */
    fun resolvedAccessPanelEnabled(): Boolean = accessPanelEnabled ?: false
    fun resolvedAccessPanelLabel(): String =
        accessPanelLabel?.trim()?.take(40)?.takeIf { it.isNotBlank() } ?: "Accesos"
    fun resolvedAccessPanelRoles(): String =
        accessPanelRoles?.trim()?.takeIf { it.isNotBlank() } ?: "ADMIN,SUPERVISOR,CASHIER"

    /** Tope de productos publicados en el catálogo. 0 = sin límite. */
    fun resolvedCatalogProductLimit(): Int = (catalogProductLimit ?: 0).coerceAtLeast(0)

    /** Escáner de facturas por licencia. Apagado si la licencia no lo habilita. */
    fun resolvedInvoiceScannerEnabled(): Boolean = invoiceScannerEnabled ?: false
    fun resolvedInvoiceScannerLabel(): String =
        invoiceScannerLabel?.trim()?.take(40)?.takeIf { it.isNotBlank() } ?: "Escanear factura"
    fun resolvedInvoiceScannerRoles(): String =
        invoiceScannerRoles?.trim()?.takeIf { it.isNotBlank() } ?: "ADMIN,SUPERVISOR"

    fun isCurrentlyValid(nowMs: Long = System.currentTimeMillis()): Boolean {
        if (active == false) return false
        if (status.equals("DISABLED", ignoreCase = true) ||
            status.equals("LIMITED", ignoreCase = true) ||
            status.equals("EXPIRED", ignoreCase = true)
        ) return false
        if (!status.equals("ACTIVE", ignoreCase = true)) return false
        return expiryTimestamp == 0L || nowMs < expiryTimestamp
    }

    fun effectiveStatus(nowMs: Long = System.currentTimeMillis()): String {
        if (active == false || status.equals("DISABLED", ignoreCase = true)) {
            return if (status.equals("LIMITED", ignoreCase = true)) "LIMITED" else "DISABLED"
        }
        if (status.equals("LIMITED", ignoreCase = true)) return "LIMITED"
        if (status.equals("EXPIRED", ignoreCase = true)) return "EXPIRED"
        if (expiryTimestamp > 0L && nowMs >= expiryTimestamp) return "EXPIRED"
        return if (status.equals("ACTIVE", ignoreCase = true)) "ACTIVE" else status.uppercase()
    }
}
