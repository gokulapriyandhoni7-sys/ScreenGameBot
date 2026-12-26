package com.screenbot.gameagent.service

import com.screenbot.gameagent.data.SettingsRepository
import com.screenbot.gameagent.model.AgentDecision
import com.screenbot.gameagent.model.BlockedMultiplayerPackages
import com.screenbot.gameagent.model.BotAction
import com.screenbot.gameagent.model.BotRuntimeState
import com.screenbot.gameagent.model.GameProfileId
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.lang.ref.WeakReference

/**
 * Coordinates runtime state between MainActivity, ScreenVisionService, and GameAccessibilityService.
 */
object AgentController {

    private val _state = MutableStateFlow(BotRuntimeState())
    val state: StateFlow<BotRuntimeState> = _state.asStateFlow()

    @Volatile
    private var accessibilityRef: WeakReference<GameAccessibilityService>? = null

    fun attachAccessibility(service: GameAccessibilityService?) {
        accessibilityRef = service?.let { WeakReference(it) }
        _state.update {
            it.copy(
                isAccessibilityConnected = service != null,
                statusMessage = if (service != null) "Touch service connected" else "Enable Accessibility Service"
            )
        }
    }

    fun updatePermissions(hasOverlay: Boolean, hasNotifications: Boolean) {
        _state.update {
            it.copy(
                hasOverlayPermission = hasOverlay,
                hasNotificationPermission = hasNotifications
            )
        }
    }

    fun setServiceRunning(running: Boolean) {
        _state.update {
            it.copy(
                isServiceRunning = running,
                isPlaying = if (!running) false else it.isPlaying,
                debugBoxes = if (!running) emptyList() else it.debugBoxes,
                debugArrows = if (!running) emptyList() else it.debugArrows,
                statusMessage = if (running) "Overlay ready - switch to game & press Play" else "Service stopped"
            )
        }
    }

    fun setPlaying(playing: Boolean, reason: String? = null) {
        _state.update { curr ->
            if (playing && curr.isBlockedPackageActive) {
                return@update curr.copy(
                    isPlaying = false,
                    statusMessage = "Blocked: competitive online chess apps are not supported"
                )
            }
            if (playing && !curr.isAccessibilityConnected) {
                return@update curr.copy(
                    isPlaying = false,
                    statusMessage = "Enable Accessibility Service first"
                )
            }
            curr.copy(
                isPlaying = playing,
                statusMessage = reason ?: if (playing) "Playing (${curr.activeProfile.displayName})" else "Paused"
            )
        }
    }

    fun togglePlaying() {
        setPlaying(!_state.value.isPlaying)
    }

    fun setShowDebugOverlay(show: Boolean) {
        _state.update {
            it.copy(
                showDebugOverlay = show,
                debugBoxes = if (!show) emptyList() else it.debugBoxes,
                debugArrows = if (!show) emptyList() else it.debugArrows
            )
        }
    }

    fun setActiveProfile(profileId: GameProfileId, customId: String? = null) {
        _state.update {
            it.copy(
                activeProfile = profileId,
                activeCustomProfileId = customId ?: it.activeCustomProfileId,
                statusMessage = "Profile: ${profileId.displayName}"
            )
        }
    }

    fun cycleActiveProfile(repo: SettingsRepository) {
        val all = GameProfileId.entries
        val nextIndex = (all.indexOf(_state.value.activeProfile) + 1) % all.size
        val next = all[nextIndex]
        repo.setSelectedProfile(next)
        setActiveProfile(next)
    }

    fun onForegroundPackageChanged(packageName: String, ownPackage: String, repo: SettingsRepository) {
        val blocked = BlockedMultiplayerPackages.isBlocked(packageName)
        if (blocked) {
            _state.update {
                it.copy(
                    foregroundPackage = packageName,
                    isBlockedPackageActive = true,
                    isPlaying = false,
                    statusMessage = "Paused: competitive online multiplayer ($packageName) is blocked"
                )
            }
            return
        }

        // Pause automatically when user returns into ScreenAgent's own UI so bot never taps its own controls
        if (packageName == ownPackage && _state.value.isPlaying) {
            _state.update {
                it.copy(
                    foregroundPackage = packageName,
                    isBlockedPackageActive = false,
                    isPlaying = false,
                    statusMessage = "Auto-paused inside ScreenAgent UI"
                )
            }
            return
        }

        val settings = repo.current()
        if (settings.autoSwitchByPackage && packageName != ownPackage) {
            val matchedBuiltIn = GameProfileId.entries.firstOrNull { id ->
                id.knownPackages.any { pkg -> packageName == pkg || packageName.startsWith("$pkg.") }
            }
            if (matchedBuiltIn != null && matchedBuiltIn != _state.value.activeProfile) {
                repo.setSelectedProfile(matchedBuiltIn)
                _state.update {
                    it.copy(
                        foregroundPackage = packageName,
                        isBlockedPackageActive = false,
                        activeProfile = matchedBuiltIn,
                        statusMessage = "Auto-selected ${matchedBuiltIn.displayName}"
                    )
                }
                return
            }

            val matchedCustom = settings.customProfiles.firstOrNull {
                it.targetPackage.isNotBlank() && packageName == it.targetPackage.trim()
            }
            if (matchedCustom != null) {
                repo.setSelectedProfile(GameProfileId.CUSTOM_RULES)
                repo.setSelectedCustomProfileId(matchedCustom.id)
                _state.update {
                    it.copy(
                        foregroundPackage = packageName,
                        isBlockedPackageActive = false,
                        activeProfile = GameProfileId.CUSTOM_RULES,
                        activeCustomProfileId = matchedCustom.id,
                        statusMessage = "Auto-selected rule: ${matchedCustom.name}"
                    )
                }
                return
            }
        }

        _state.update {
            it.copy(
                foregroundPackage = packageName,
                isBlockedPackageActive = false
            )
        }
    }

    fun dispatchDecision(
        decision: AgentDecision,
        screenWidth: Int,
        screenHeight: Int,
        fps: Float,
        latencyMs: Long,
        executeGestures: Boolean
    ) {
        var executedNow = false
        val action = decision.action
        if (executeGestures && action !is BotAction.NoOp) {
            val service = accessibilityRef?.get()
            if (service != null) {
                executedNow = service.dispatchBotAction(action, screenWidth, screenHeight)
            }
        }

        _state.update { curr ->
            val showDebug = curr.showDebugOverlay
            curr.copy(
                fps = fps,
                processLatencyMs = latencyMs,
                totalActionsExecuted = if (executedNow) curr.totalActionsExecuted + 1 else curr.totalActionsExecuted,
                lastActionLabel = if (executedNow) action.label else if (action is BotAction.NoOp) curr.lastActionLabel else "${action.label} (preview)",
                statusMessage = decision.statusSummary.ifBlank { curr.statusMessage },
                debugBoxes = if (showDebug) decision.debugBoxes else emptyList(),
                debugArrows = if (showDebug) decision.debugArrows else emptyList()
            )
        }
    }
}
