package com.example.assistant

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class AssistantPath {
    LOCAL, DICTADO, TEXTO, LIVE;

    fun displayLabelEs(): String = when (this) {
        LOCAL -> "Local"
        DICTADO -> "Dictado"
        TEXTO -> "Texto"
        LIVE -> "Live"
    }
}

data class AssistantModeState(
    val activePath: AssistantPath = AssistantPath.LOCAL,
    val effectiveLevel: AssistantLevel = AssistantLevel.OFF,
    val liveAvailable: Boolean = false,
    val textAvailable: Boolean = false,
    val webSearchAvailable: Boolean = false,
    val isExhausted: Boolean = false,
    val blockInputWhenExhausted: Boolean = false,
    val turnsToday: Int = 0,
    val dailyTurnsLimit: Int = 0,
    val liveSecondsToday: Int = 0,
    val dailyLiveMinutesLimit: Int = 0
) {
    val canOpen: Boolean get() = effectiveLevel != AssistantLevel.OFF

    fun usageBadgeText(): String? {
        return when {
            activePath == AssistantPath.LIVE && dailyLiveMinutesLimit > 0 -> {
                val mins = liveSecondsToday / 60
                "$mins de $dailyLiveMinutesLimit min hoy"
            }
            dailyTurnsLimit > 0 -> "$turnsToday de $dailyTurnsLimit hoy"
            else -> null
        }
    }
}

/**
 * Controlador único de camino del asistente.
 * La interfaz solo lee su estado observable y no duplica lógica de licencias ni roles.
 */
class AssistantModeController {
    private val _state = MutableStateFlow(AssistantModeState())
    val state: StateFlow<AssistantModeState> = _state.asStateFlow()

    private var requestedPath: AssistantPath? = null

    fun refresh(
        grant: AssistantGrant,
        usageTracker: AssistantUsageTracker,
        isOnline: Boolean = true,
        isLiveSessionActive: Boolean = false
    ): AssistantModeState {
        val textExhausted = usageTracker.isExhaustedForText(grant)
        val liveExhausted = usageTracker.isExhaustedForLive(grant)

        val textAvailable = isOnline &&
            AssistantGate.canUseCloudText(grant) &&
            !textExhausted

        val liveAvailable = isOnline &&
            AssistantGate.canUseLive(grant) &&
            !liveExhausted

        val webSearchAvailable = isOnline &&
            AssistantGate.canSearchWeb(grant) &&
            !textExhausted

        val resolvedPath = when {
            isLiveSessionActive && liveAvailable -> AssistantPath.LIVE
            requestedPath == AssistantPath.LIVE && liveAvailable -> AssistantPath.LIVE
            requestedPath == AssistantPath.DICTADO && grant.level != AssistantLevel.OFF -> AssistantPath.DICTADO
            requestedPath == AssistantPath.LOCAL && grant.level != AssistantLevel.OFF -> AssistantPath.LOCAL
            textAvailable -> AssistantPath.TEXTO
            else -> AssistantPath.LOCAL
        }

        val exhaustedAny = (grant.level == AssistantLevel.LIVE && liveExhausted) ||
            (grant.level.isAtLeast(AssistantLevel.TEXT) && textExhausted)

        val blockInput = exhaustedAny && grant.whenExhausted == AssistantExhaustedPolicy.BLOCK

        val next = AssistantModeState(
            activePath = resolvedPath,
            effectiveLevel = grant.level,
            liveAvailable = liveAvailable,
            textAvailable = textAvailable,
            webSearchAvailable = webSearchAvailable,
            isExhausted = exhaustedAny,
            blockInputWhenExhausted = blockInput,
            turnsToday = usageTracker.turnsToday(),
            dailyTurnsLimit = grant.dailyTurns,
            liveSecondsToday = usageTracker.liveSecondsToday(),
            dailyLiveMinutesLimit = grant.dailyLiveMinutes
        )
        _state.value = next
        return next
    }

    fun selectPath(
        path: AssistantPath,
        grant: AssistantGrant,
        usageTracker: AssistantUsageTracker,
        isOnline: Boolean = true,
        isLiveSessionActive: Boolean = false
    ): AssistantModeState {
        requestedPath = path
        return refresh(grant, usageTracker, isOnline, isLiveSessionActive)
    }

    fun clearExplicitPath(
        grant: AssistantGrant,
        usageTracker: AssistantUsageTracker,
        isOnline: Boolean = true,
        isLiveSessionActive: Boolean = false
    ): AssistantModeState {
        requestedPath = null
        return refresh(grant, usageTracker, isOnline, isLiveSessionActive)
    }
}
