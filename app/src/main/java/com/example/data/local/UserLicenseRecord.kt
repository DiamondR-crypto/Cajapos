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
    val assistantMode: String? = null,
    val assistantWebSearch: Boolean? = null,
    val assistantDailyTurns: Int? = null,
    val assistantDailyLiveMinutes: Int? = null,
    val assistantTurnsPerMinute: Int? = null,
    val assistantRoles: String? = null,
    val assistantWhenExhausted: String? = null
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
}
