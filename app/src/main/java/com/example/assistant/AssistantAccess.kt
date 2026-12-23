package com.example.assistant

import com.example.data.local.PreferencesManager
import com.example.data.local.User
import com.example.data.local.UserLicenseRecord
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class AssistantLevel {
    OFF, LOCAL, TEXT, LIVE;

    fun isAtLeast(other: AssistantLevel): Boolean = this.ordinal >= other.ordinal

    fun displayLabelEs(): String = when (this) {
        OFF -> "Apagado"
        LOCAL -> "Solo local"
        TEXT -> "Texto"
        LIVE -> "Texto + Live"
    }

    companion object {
        fun fromLicenseRaw(raw: String?, licenseActive: Boolean): AssistantLevel {
            // Una licencia vencida, limitada o desactivada no incluye el asistente,
            // aunque el campo assistantMode haya quedado en un nivel alto.
            if (!licenseActive) return OFF
            val clean = raw?.trim()?.uppercase()
            return when (clean) {
                "OFF" -> OFF
                "LOCAL" -> LOCAL
                "TEXT" -> TEXT
                "LIVE" -> LIVE
                null, "" -> if (licenseActive) LIVE else OFF
                else -> OFF
            }
        }

        fun fromUserRaw(raw: String?): AssistantLevel {
            return when (raw?.trim()?.uppercase()) {
                "LOCAL" -> LOCAL
                "TEXT" -> TEXT
                "LIVE" -> LIVE
                "NONE", "OFF", null, "" -> OFF
                else -> OFF
            }
        }
    }
}

enum class AssistantExhaustedPolicy {
    LOCAL, BLOCK;

    fun displayLabelEs(): String = when (this) {
        LOCAL -> "Solo local"
        BLOCK -> "Bloquear"
    }

    companion object {
        fun fromRaw(raw: String?): AssistantExhaustedPolicy {
            return if (raw?.trim()?.uppercase() == "BLOCK") BLOCK else LOCAL
        }
    }
}

data class AssistantLicenseSpec(
    val active: Boolean,
    val mode: String?,
    val webSearch: Boolean = false,
    val dailyTurns: Int = 0,
    val dailyLiveMinutes: Int = 0,
    val turnsPerMinute: Int = 6,
    val rolesCsv: String = "ADMIN,SUPERVISOR",
    val whenExhausted: String = "LOCAL"
) {
    fun resolvedLevel(): AssistantLevel = AssistantLevel.fromLicenseRaw(mode, active)
    fun resolvedWhenExhausted(): AssistantExhaustedPolicy = AssistantExhaustedPolicy.fromRaw(whenExhausted)

    companion object {
        fun fromPrefs(prefs: PreferencesManager): AssistantLicenseSpec = AssistantLicenseSpec(
            active = prefs.isLicensed,
            mode = prefs.assistantMode,
            webSearch = prefs.assistantWebSearch,
            dailyTurns = prefs.assistantDailyTurns.coerceAtLeast(0),
            dailyLiveMinutes = prefs.assistantDailyLiveMinutes.coerceAtLeast(0),
            turnsPerMinute = prefs.assistantTurnsPerMinute.coerceAtLeast(0),
            rolesCsv = prefs.assistantRoles.ifBlank { "ADMIN,SUPERVISOR" },
            whenExhausted = prefs.assistantWhenExhausted
        )

        fun fromUserLicenseRecord(license: UserLicenseRecord): AssistantLicenseSpec = AssistantLicenseSpec(
            active = license.isCurrentlyValid(),
            mode = license.resolvedAssistantMode(),
            webSearch = license.resolvedAssistantWebSearch(),
            dailyTurns = license.resolvedAssistantDailyTurns(),
            dailyLiveMinutes = license.resolvedAssistantDailyLiveMinutes(),
            turnsPerMinute = license.resolvedAssistantTurnsPerMinute(),
            rolesCsv = license.resolvedAssistantRoles(),
            whenExhausted = license.resolvedAssistantWhenExhausted()
        )
    }
}

data class AssistantGrant(
    val level: AssistantLevel,
    val webSearch: Boolean,
    val dailyTurns: Int,
    val dailyLiveMinutes: Int,
    val turnsPerMinute: Int,
    val whenExhausted: AssistantExhaustedPolicy
) {
    companion object {
        val DENIED = AssistantGrant(
            level = AssistantLevel.OFF,
            webSearch = false,
            dailyTurns = 0,
            dailyLiveMinutes = 0,
            turnsPerMinute = 6,
            whenExhausted = AssistantExhaustedPolicy.LOCAL
        )
    }
}

object AssistantGate {

    fun normalizeRole(rawRole: String?): String {
        return when (rawRole?.trim()?.uppercase()) {
            "ADMIN", "ADMINISTRADOR" -> "ADMIN"
            "SUPERVISOR" -> "SUPERVISOR"
            "CASHIER", "CAJERO" -> "CASHIER"
            else -> rawRole?.trim()?.uppercase().orEmpty()
        }
    }

    fun isAdminOrMaster(role: String?, isMasterAccount: Boolean): Boolean {
        if (isMasterAccount) return true
        val norm = normalizeRole(role)
        return norm == "ADMIN"
    }

    fun roleAllowed(rolesCsv: String, role: String?, isMasterAccount: Boolean): Boolean {
        if (isAdminOrMaster(role, isMasterAccount)) return true
        val normRole = normalizeRole(role)
        if (normRole.isBlank()) return false
        val allowed = rolesCsv.split(",")
            .map { normalizeRole(it) }
            .filter { it.isNotBlank() }
            .toSet()
        return normRole in allowed
    }

    fun grantFor(
        license: AssistantLicenseSpec,
        userRole: String?,
        userAssistantLevel: String?,
        isMasterAccount: Boolean = false
    ): AssistantGrant {
        val licenseLevel = license.resolvedLevel()
        if (licenseLevel == AssistantLevel.OFF) return AssistantGrant.DENIED

        if (!roleAllowed(license.rolesCsv, userRole, isMasterAccount)) {
            return AssistantGrant.DENIED
        }

        val effectiveUserLevel = if (isAdminOrMaster(userRole, isMasterAccount)) {
            // Admin / master always gets up to what the license allows
            licenseLevel
        } else {
            val parsedUser = AssistantLevel.fromUserRaw(userAssistantLevel)
            if (parsedUser == AssistantLevel.OFF) return AssistantGrant.DENIED
            parsedUser
        }

        val effectiveLevel = if (licenseLevel.ordinal <= effectiveUserLevel.ordinal) {
            licenseLevel
        } else {
            effectiveUserLevel
        }

        return AssistantGrant(
            level = effectiveLevel,
            webSearch = license.webSearch && effectiveLevel.isAtLeast(AssistantLevel.TEXT),
            dailyTurns = license.dailyTurns.coerceAtLeast(0),
            dailyLiveMinutes = license.dailyLiveMinutes.coerceAtLeast(0),
            turnsPerMinute = license.turnsPerMinute.coerceAtLeast(0),
            whenExhausted = license.resolvedWhenExhausted()
        )
    }

    fun grantFor(
        license: AssistantLicenseSpec,
        user: User?,
        isMasterAccount: Boolean = false
    ): AssistantGrant {
        if (user == null && !isMasterAccount) return AssistantGrant.DENIED
        return grantFor(
            license = license,
            userRole = user?.role,
            userAssistantLevel = user?.assistantLevel,
            isMasterAccount = isMasterAccount
        )
    }

    fun grantFor(
        prefs: PreferencesManager,
        user: User?,
        isMasterAccount: Boolean = false
    ): AssistantGrant = grantFor(
        license = AssistantLicenseSpec.fromPrefs(prefs),
        user = user,
        isMasterAccount = isMasterAccount
    )

    fun canOpen(grant: AssistantGrant): Boolean = grant.level != AssistantLevel.OFF

    fun canOpen(license: AssistantLicenseSpec, user: User?, isMasterAccount: Boolean = false): Boolean =
        canOpen(grantFor(license, user, isMasterAccount))

    fun canUseCloudText(grant: AssistantGrant): Boolean = grant.level.isAtLeast(AssistantLevel.TEXT)

    fun canUseLive(grant: AssistantGrant): Boolean = grant.level == AssistantLevel.LIVE

    fun canSearchWeb(grant: AssistantGrant): Boolean = grant.webSearch && grant.level.isAtLeast(AssistantLevel.TEXT)
}

interface AssistantUsageStore {
    var dayKey: String
    var turnsToday: Int
    var liveSecondsToday: Int
    var minuteWindowStartMs: Long
    var turnsInWindow: Int
    var exhaustedNoticeDayKey: String
}

class PrefsAssistantUsageStore(private val prefs: PreferencesManager) : AssistantUsageStore {
    override var dayKey: String
        get() = prefs.assistantUsageDayKey
        set(value) { prefs.assistantUsageDayKey = value }

    override var turnsToday: Int
        get() = prefs.assistantTurnsToday
        set(value) { prefs.assistantTurnsToday = value }

    override var liveSecondsToday: Int
        get() = prefs.assistantLiveSecondsToday
        set(value) { prefs.assistantLiveSecondsToday = value }

    override var minuteWindowStartMs: Long
        get() = prefs.assistantMinuteWindowStartMs
        set(value) { prefs.assistantMinuteWindowStartMs = value }

    override var turnsInWindow: Int
        get() = prefs.assistantTurnsInWindow
        set(value) { prefs.assistantTurnsInWindow = value }

    override var exhaustedNoticeDayKey: String
        get() = prefs.assistantExhaustedNoticeDayKey
        set(value) { prefs.assistantExhaustedNoticeDayKey = value }
}

sealed class AssistantQuotaDecision {
    data object Allowed : AssistantQuotaDecision()
    data class RateLimited(val waitSeconds: Int) : AssistantQuotaDecision()
    data class Exhausted(
        val policy: AssistantExhaustedPolicy,
        val shouldShowNotice: Boolean,
        val message: String
    ) : AssistantQuotaDecision()
}

class AssistantUsageTracker(
    private val store: AssistantUsageStore,
    private val clockMs: () -> Long = { System.currentTimeMillis() },
    private val dayFormatter: (Long) -> String = { ms ->
        SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(ms))
    }
) {
    constructor(prefs: PreferencesManager) : this(PrefsAssistantUsageStore(prefs))

    @Synchronized
    fun ensureCurrentDay(nowMs: Long = clockMs()): String {
        val today = dayFormatter(nowMs)
        if (store.dayKey != today) {
            // Reset daily counters on date change (including forward/backward clock jumps)
            store.dayKey = today
            store.turnsToday = 0
            store.liveSecondsToday = 0
            store.minuteWindowStartMs = nowMs
            store.turnsInWindow = 0
        }
        // Guard against clock jumping backwards inside the minute window
        if (store.minuteWindowStartMs > nowMs || store.minuteWindowStartMs <= 0L) {
            store.minuteWindowStartMs = nowMs
            store.turnsInWindow = 0
        }
        return today
    }

    @Synchronized
    fun turnsToday(): Int {
        ensureCurrentDay()
        return store.turnsToday.coerceAtLeast(0)
    }

    @Synchronized
    fun liveSecondsToday(): Int {
        ensureCurrentDay()
        return store.liveSecondsToday.coerceAtLeast(0)
    }

    @Synchronized
    fun liveMinutesToday(): Int = liveSecondsToday() / 60

    @Synchronized
    fun checkTextTurnQuota(grant: AssistantGrant, nowMs: Long = clockMs()): AssistantQuotaDecision {
        val today = ensureCurrentDay(nowMs)

        // Daily turns limit (0 = unlimited)
        if (grant.dailyTurns > 0 && store.turnsToday >= grant.dailyTurns) {
            val shouldNotice = store.exhaustedNoticeDayKey != today
            if (shouldNotice) {
                store.exhaustedNoticeDayKey = today
            }
            val msg = if (grant.whenExhausted == AssistantExhaustedPolicy.BLOCK) {
                "Se agotó la cuota de IA de tu licencia. Se renueva mañana."
            } else {
                "Modo local activo: se agotó la cuota de IA de hoy."
            }
            return AssistantQuotaDecision.Exhausted(
                policy = grant.whenExhausted,
                shouldShowNotice = shouldNotice,
                message = msg
            )
        }

        // Per-minute window (60 seconds; 0 = unlimited)
        if (grant.turnsPerMinute > 0) {
            val elapsedMs = nowMs - store.minuteWindowStartMs
            if (elapsedMs >= 60_000L) {
                store.minuteWindowStartMs = nowMs
                store.turnsInWindow = 0
            }
            if (store.turnsInWindow >= grant.turnsPerMinute) {
                val waitSec = (((60_000L - elapsedMs).coerceAtLeast(1_000L)) / 1000L).toInt()
                return AssistantQuotaDecision.RateLimited(waitSec)
            }
        }

        return AssistantQuotaDecision.Allowed
    }

    @Synchronized
    fun recordTextTurn(nowMs: Long = clockMs()) {
        ensureCurrentDay(nowMs)
        val elapsedMs = nowMs - store.minuteWindowStartMs
        if (elapsedMs >= 60_000L) {
            store.minuteWindowStartMs = nowMs
            store.turnsInWindow = 0
        }
        store.turnsToday = store.turnsToday.coerceAtLeast(0) + 1
        store.turnsInWindow = store.turnsInWindow.coerceAtLeast(0) + 1
    }

    @Synchronized
    fun checkLiveQuota(grant: AssistantGrant, nowMs: Long = clockMs()): AssistantQuotaDecision {
        val today = ensureCurrentDay(nowMs)
        if (!AssistantGate.canUseLive(grant)) {
            return AssistantQuotaDecision.Exhausted(
                policy = grant.whenExhausted,
                shouldShowNotice = true,
                message = "Tu licencia no incluye el asistente en vivo."
            )
        }
        if (grant.dailyLiveMinutes > 0 && store.liveSecondsToday >= grant.dailyLiveMinutes * 60) {
            val shouldNotice = store.exhaustedNoticeDayKey != today
            if (shouldNotice) {
                store.exhaustedNoticeDayKey = today
            }
            val msg = if (grant.whenExhausted == AssistantExhaustedPolicy.BLOCK) {
                "Se agotó la cuota de IA de tu licencia. Se renueva mañana."
            } else {
                "Modo local activo: se agotó la cuota de IA de hoy."
            }
            return AssistantQuotaDecision.Exhausted(
                policy = grant.whenExhausted,
                shouldShowNotice = shouldNotice,
                message = msg
            )
        }
        return AssistantQuotaDecision.Allowed
    }

    @Synchronized
    fun addLiveSeconds(seconds: Int, nowMs: Long = clockMs()) {
        if (seconds <= 0) return
        ensureCurrentDay(nowMs)
        store.liveSecondsToday = store.liveSecondsToday.coerceAtLeast(0) + seconds
    }

    @Synchronized
    fun isExhaustedForText(grant: AssistantGrant, nowMs: Long = clockMs()): Boolean {
        ensureCurrentDay(nowMs)
        return grant.dailyTurns > 0 && store.turnsToday >= grant.dailyTurns
    }

    @Synchronized
    fun isExhaustedForLive(grant: AssistantGrant, nowMs: Long = clockMs()): Boolean {
        ensureCurrentDay(nowMs)
        return grant.dailyLiveMinutes > 0 && store.liveSecondsToday >= grant.dailyLiveMinutes * 60
    }
}
