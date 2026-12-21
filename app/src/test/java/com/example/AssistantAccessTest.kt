package com.example

import com.example.assistant.AssistantExhaustedPolicy
import com.example.assistant.AssistantGate
import com.example.assistant.AssistantGrant
import com.example.assistant.AssistantLevel
import com.example.assistant.AssistantLicenseSpec
import com.example.assistant.AssistantModeController
import com.example.assistant.AssistantPath
import com.example.assistant.AssistantQuotaDecision
import com.example.assistant.AssistantUsageStore
import com.example.assistant.AssistantUsageTracker
import com.example.data.local.Product
import com.example.data.local.User
import com.example.data.repository.GeminiRepository
import com.example.ui.assistant.ConversationalAssistantEngine
import com.example.ui.assistant.ProcessResult
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

private class InMemoryUsageStore : AssistantUsageStore {
    override var dayKey: String = ""
    override var turnsToday: Int = 0
    override var liveSecondsToday: Int = 0
    override var minuteWindowStartMs: Long = 0L
    override var turnsInWindow: Int = 0
    override var exhaustedNoticeDayKey: String = ""
}

class AssistantAccessTest {

    private fun userWith(role: String, assistantLevel: String): User = User(
        id = 1,
        username = "Test",
        pin = "1234",
        role = role,
        assistantLevel = assistantLevel
    )

    // --- Gate matrix ---

    @Test
    fun gate_legacyNullMode_activeTrueIsLive_activeFalseIsOff() {
        val activeLegacy = AssistantLicenseSpec(active = true, mode = null)
        assertEquals(AssistantLevel.LIVE, activeLegacy.resolvedLevel())

        val inactiveLegacy = AssistantLicenseSpec(active = false, mode = null)
        assertEquals(AssistantLevel.OFF, inactiveLegacy.resolvedLevel())

        val blankLegacy = AssistantLicenseSpec(active = true, mode = "   ")
        assertEquals(AssistantLevel.LIVE, blankLegacy.resolvedLevel())
    }

    @Test
    fun gate_offLicense_deniesEveryoneIncludingAdminAndMaster() {
        val offLicense = AssistantLicenseSpec(active = true, mode = "OFF", webSearch = true)
        assertFalse(AssistantGate.canOpen(offLicense, userWith("ADMIN", "LIVE")))
        assertFalse(AssistantGate.canOpen(offLicense, userWith("SUPERVISOR", "LIVE")))
        assertFalse(AssistantGate.canOpen(offLicense, userWith("CASHIER", "LIVE")))
        assertFalse(AssistantGate.canOpen(offLicense, null, isMasterAccount = true))
    }

    @Test
    fun gate_adminAndMasterAlwaysGetLicenseMaxIgnoringOwnUserLevel() {
        val textLicense = AssistantLicenseSpec(active = true, mode = "TEXT", webSearch = true)
        val adminGrant = AssistantGate.grantFor(textLicense, userWith("ADMIN", "NONE"))
        assertEquals(AssistantLevel.TEXT, adminGrant.level)
        assertTrue(adminGrant.webSearch)

        val masterGrant = AssistantGate.grantFor(textLicense, null, isMasterAccount = true)
        assertEquals(AssistantLevel.TEXT, masterGrant.level)
        assertTrue(masterGrant.webSearch)
    }

    @Test
    fun gate_rolesCsvAndUserLevelCap() {
        val liveLicense = AssistantLicenseSpec(
            active = true,
            mode = "LIVE",
            webSearch = true,
            rolesCsv = "ADMIN,SUPERVISOR"
        )
        // Cashier excluded by license roles even with LIVE user level
        assertEquals(
            AssistantLevel.OFF,
            AssistantGate.grantFor(liveLicense, userWith("CASHIER", "LIVE")).level
        )
        // Supervisor with NONE is denied
        assertEquals(
            AssistantLevel.OFF,
            AssistantGate.grantFor(liveLicense, userWith("SUPERVISOR", "NONE")).level
        )
        // Supervisor with TEXT gets TEXT + webSearch
        val supText = AssistantGate.grantFor(liveLicense, userWith("SUPERVISOR", "TEXT"))
        assertEquals(AssistantLevel.TEXT, supText.level)
        assertTrue(supText.webSearch)
        assertFalse(AssistantGate.canUseLive(supText))

        // Supervisor with LOCAL never gets webSearch even if license allows it
        val supLocal = AssistantGate.grantFor(liveLicense, userWith("SUPERVISOR", "LOCAL"))
        assertEquals(AssistantLevel.LOCAL, supLocal.level)
        assertFalse(supLocal.webSearch)
        assertFalse(AssistantGate.canSearchWeb(supLocal))
        assertFalse(AssistantGate.canUseCloudText(supLocal))

        // When rolesCsv includes CASHIER, cashier gets capped by license level
        val textForCashier = liveLicense.copy(mode = "TEXT", rolesCsv = "ADMIN,SUPERVISOR,CASHIER")
        val cashierGrant = AssistantGate.grantFor(textForCashier, userWith("CASHIER", "LIVE"))
        assertEquals(AssistantLevel.TEXT, cashierGrant.level)
        assertTrue(cashierGrant.webSearch)
    }

    // --- Usage tracker ---

    @Test
    fun usageTracker_dayRolloverForwardAndBackwardClockJumpResetCounters() {
        val store = InMemoryUsageStore()
        var nowMs = 1_700_000_000_000L
        var currentDay = "2026-12-20"
        val tracker = AssistantUsageTracker(
            store = store,
            clockMs = { nowMs },
            dayFormatter = { currentDay }
        )

        tracker.recordTextTurn(nowMs)
        tracker.recordTextTurn(nowMs)
        tracker.addLiveSeconds(120, nowMs)
        assertEquals(2, tracker.turnsToday())
        assertEquals(120, tracker.liveSecondsToday())

        // Next day resets counters
        currentDay = "2026-12-21"
        nowMs += 86_400_000L
        assertEquals(0, tracker.turnsToday())
        assertEquals(0, tracker.liveSecondsToday())

        // Record again, then jump clock backwards to previous day
        tracker.recordTextTurn(nowMs)
        tracker.addLiveSeconds(60, nowMs)
        currentDay = "2026-12-19"
        nowMs -= 2 * 86_400_000L
        assertEquals(0, tracker.turnsToday())
        assertEquals(0, tracker.liveSecondsToday())
    }

    @Test
    fun usageTracker_rateLimitPerMinuteAndResetAfter60Seconds() {
        val store = InMemoryUsageStore()
        var nowMs = 100_000L
        val tracker = AssistantUsageTracker(
            store = store,
            clockMs = { nowMs },
            dayFormatter = { "2026-12-20" }
        )
        val grant = AssistantGrant(
            level = AssistantLevel.TEXT,
            webSearch = false,
            dailyTurns = 50,
            dailyLiveMinutes = 0,
            turnsPerMinute = 2,
            whenExhausted = AssistantExhaustedPolicy.LOCAL
        )

        assertTrue(tracker.checkTextTurnQuota(grant, nowMs) is AssistantQuotaDecision.Allowed)
        tracker.recordTextTurn(nowMs)
        assertTrue(tracker.checkTextTurnQuota(grant, nowMs + 5_000L) is AssistantQuotaDecision.Allowed)
        tracker.recordTextTurn(nowMs + 5_000L)

        val limited = tracker.checkTextTurnQuota(grant, nowMs + 10_000L)
        assertTrue(limited is AssistantQuotaDecision.RateLimited)
        assertTrue((limited as AssistantQuotaDecision.RateLimited).waitSeconds > 0)

        // After 60 seconds window resets
        assertTrue(tracker.checkTextTurnQuota(grant, nowMs + 60_000L) is AssistantQuotaDecision.Allowed)
    }

    @Test
    fun usageTracker_exhaustedLocalShowsNoticeOncePerDay_andBlockReturnsBlockMessage() {
        val store = InMemoryUsageStore()
        val tracker = AssistantUsageTracker(
            store = store,
            clockMs = { 10_000L },
            dayFormatter = { "2026-12-20" }
        )
        val localGrant = AssistantGrant(
            level = AssistantLevel.TEXT,
            webSearch = false,
            dailyTurns = 1,
            dailyLiveMinutes = 0,
            turnsPerMinute = 6,
            whenExhausted = AssistantExhaustedPolicy.LOCAL
        )
        tracker.recordTextTurn(10_000L)

        val first = tracker.checkTextTurnQuota(localGrant, 10_000L) as AssistantQuotaDecision.Exhausted
        assertEquals(AssistantExhaustedPolicy.LOCAL, first.policy)
        assertTrue(first.shouldShowNotice)
        assertEquals("Modo local activo: se agotó la cuota de IA de hoy.", first.message)

        val second = tracker.checkTextTurnQuota(localGrant, 11_000L) as AssistantQuotaDecision.Exhausted
        assertFalse(second.shouldShowNotice)

        val blockGrant = localGrant.copy(whenExhausted = AssistantExhaustedPolicy.BLOCK)
        val store2 = InMemoryUsageStore()
        val tracker2 = AssistantUsageTracker(
            store = store2,
            clockMs = { 10_000L },
            dayFormatter = { "2026-12-20" }
        )
        tracker2.recordTextTurn(10_000L)
        val blocked = tracker2.checkTextTurnQuota(blockGrant, 10_000L) as AssistantQuotaDecision.Exhausted
        assertEquals(AssistantExhaustedPolicy.BLOCK, blocked.policy)
        assertEquals("Se agotó la cuota de IA de tu licencia. Se renueva mañana.", blocked.message)
    }

    @Test
    fun usageTracker_liveDailyMinutesExhaustion() {
        val store = InMemoryUsageStore()
        val tracker = AssistantUsageTracker(
            store = store,
            clockMs = { 10_000L },
            dayFormatter = { "2026-12-20" }
        )
        val liveGrant = AssistantGrant(
            level = AssistantLevel.LIVE,
            webSearch = false,
            dailyTurns = 0,
            dailyLiveMinutes = 2,
            turnsPerMinute = 6,
            whenExhausted = AssistantExhaustedPolicy.LOCAL
        )
        tracker.addLiveSeconds(110)
        assertTrue(tracker.checkLiveQuota(liveGrant) is AssistantQuotaDecision.Allowed)

        tracker.addLiveSeconds(10)
        assertTrue(tracker.isExhaustedForLive(liveGrant))
        assertTrue(tracker.checkLiveQuota(liveGrant) is AssistantQuotaDecision.Exhausted)
    }

    // --- ModeController ---

    @Test
    fun modeController_badgesOfflineAndDictationIsolation() {
        val controller = AssistantModeController()
        val tracker = AssistantUsageTracker(
            store = InMemoryUsageStore(),
            clockMs = { 10_000L },
            dayFormatter = { "2026-12-20" }
        )
        tracker.recordTextTurn()
        tracker.addLiveSeconds(125)

        val liveGrant = AssistantGrant(
            level = AssistantLevel.LIVE,
            webSearch = true,
            dailyTurns = 20,
            dailyLiveMinutes = 10,
            turnsPerMinute = 6,
            whenExhausted = AssistantExhaustedPolicy.BLOCK
        )

        val onlineText = controller.refresh(liveGrant, tracker, isOnline = true, isLiveSessionActive = false)
        assertEquals(AssistantPath.TEXTO, onlineText.activePath)
        assertEquals("1 de 20 hoy", onlineText.usageBadgeText())

        val liveState = controller.refresh(liveGrant, tracker, isOnline = true, isLiveSessionActive = true)
        assertEquals(AssistantPath.LIVE, liveState.activePath)
        assertEquals("2 de 10 min hoy", liveState.usageBadgeText())

        val dictadoState = controller.selectPath(AssistantPath.DICTADO, liveGrant, tracker, isOnline = true, isLiveSessionActive = false)
        assertEquals(AssistantPath.DICTADO, dictadoState.activePath)

        val offlineState = controller.clearExplicitPath(liveGrant, tracker, isOnline = false, isLiveSessionActive = false)
        assertEquals(AssistantPath.LOCAL, offlineState.activePath)
        assertFalse(offlineState.textAvailable)
        assertFalse(offlineState.liveAvailable)
        assertFalse(offlineState.webSearchAvailable)

        val deniedState = controller.refresh(AssistantGrant.DENIED, tracker, isOnline = true, isLiveSessionActive = false)
        assertFalse(deniedState.canOpen)
        assertNull(deniedState.usageBadgeText())
    }

    // --- Engine gating ---

    @Test
    fun engine_allowCloudFalse_neverCallsBeforeCloudCall() = runBlocking {
        val engine = ConversationalAssistantEngine(GeminiRepository())
        var cloudHookCalled = false
        val result = engine.processMessage(
            rawText = "cuéntame un chiste largo sobre el universo",
            currentPendingAction = null,
            products = emptyList(),
            suppliers = emptyList(),
            sales = emptyList(),
            bcvRate = 50.0,
            todaySalesTotalUsd = 0.0,
            todaySalesTotalBs = 0.0,
            todaySalesCount = 0,
            allowCloud = false,
            allowWebSearch = true,
            beforeCloudCall = {
                cloudHookCalled = true
                null
            }
        )
        assertFalse(cloudHookCalled)
        assertTrue(result is ProcessResult.DirectReply)
    }

    @Test
    fun engine_webSearchGating_blocksWithoutLicenseAndConsumesWithBlockMessage() = runBlocking {
        val engine = ConversationalAssistantEngine(GeminiRepository())
        val sampleProducts = listOf(
            Product(id = 1, code = "123", name = "Harina PAN", category = "Alimentos", priceUsd = 1.5, stock = 10.0, costPriceUsd = 1.0)
        )

        assertTrue(engine.needsWebSearch("busca en internet el clima de Caracas", sampleProducts))
        assertFalse(engine.needsWebSearch("cuánto vendí hoy", sampleProducts))

        var cloudHookCalled = false
        val deniedWeb = engine.processMessage(
            rawText = "busca en internet el clima de Caracas",
            currentPendingAction = null,
            products = sampleProducts,
            suppliers = emptyList(),
            sales = emptyList(),
            bcvRate = 50.0,
            todaySalesTotalUsd = 0.0,
            todaySalesTotalBs = 0.0,
            todaySalesCount = 0,
            allowCloud = true,
            allowWebSearch = false,
            beforeCloudCall = {
                cloudHookCalled = true
                null
            }
        )
        assertFalse(cloudHookCalled)
        assertTrue(deniedWeb is ProcessResult.DirectReply)
        assertEquals("No tengo búsqueda web en tu licencia.", (deniedWeb as ProcessResult.DirectReply).text)

        val blockedQuota = engine.processMessage(
            rawText = "busca en internet el clima de Caracas",
            currentPendingAction = null,
            products = sampleProducts,
            suppliers = emptyList(),
            sales = emptyList(),
            bcvRate = 50.0,
            todaySalesTotalUsd = 0.0,
            todaySalesTotalBs = 0.0,
            todaySalesCount = 0,
            allowCloud = true,
            allowWebSearch = true,
            beforeCloudCall = {
                cloudHookCalled = true
                "Se agotó la cuota de IA de tu licencia. Se renueva mañana."
            }
        )
        assertTrue(cloudHookCalled)
        assertTrue(blockedQuota is ProcessResult.DirectReply)
        assertEquals(
            "Se agotó la cuota de IA de tu licencia. Se renueva mañana.",
            (blockedQuota as ProcessResult.DirectReply).text
        )
    }
}
