package com.screenbot.gameagent.model

import kotlin.math.max
import kotlin.math.min

enum class GameProfileId(
    val displayName: String,
    val subtitle: String,
    val knownPackages: List<String>
) {
    SUBWAY_SURFERS(
        displayName = "Subway Surfers",
        subtitle = "3-lane CV obstacle dodge + jump/roll swipes",
        knownPackages = listOf("com.kiloo.subwaysurf")
    ),
    TEMPLE_RUN(
        displayName = "Temple Run",
        subtitle = "90° turn, jump & slide CV swipes (tilt stays manual)",
        knownPackages = listOf("com.imangi.templerun", "com.imangi.templerun2")
    ),
    TRAFFIC_RIDER(
        displayName = "Traffic Rider",
        subtitle = "5-sector highway CV (requires Buttons steering in game)",
        knownPackages = listOf("com.skgames.trafficrider")
    ),
    CUSTOM_RULES(
        displayName = "Custom Rules",
        subtitle = "User-defined screen zones, color/motion triggers & macros",
        knownPackages = emptyList()
    ),
    VISION_AI(
        displayName = "Vision AI (Any Single-Player)",
        subtitle = "Multimodal VLM screen-to-action loop for turn-based games",
        knownPackages = emptyList()
    )
}

object BlockedMultiplayerPackages {
    val blockedPrefixes = listOf(
        "com.chess",
        "org.lichess",
        "com.chess24",
        "com.chessable",
        "com.playmagnus"
    )

    fun isBlocked(packageName: String?): Boolean {
        if (packageName.isNullOrBlank()) return false
        val lower = packageName.lowercase()
        return blockedPrefixes.any { lower == it || lower.startsWith("$it.") }
    }
}

data class NormPoint(
    val x: Float,
    val y: Float
) {
    fun clamped(): NormPoint = NormPoint(
        x = x.coerceIn(0f, 1f),
        y = y.coerceIn(0f, 1f)
    )
}

data class NormRect(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float
) {
    val clampedLeft: Float get() = min(left, right).coerceIn(0f, 1f)
    val clampedRight: Float get() = max(left, right).coerceIn(0f, 1f)
    val clampedTop: Float get() = min(top, bottom).coerceIn(0f, 1f)
    val clampedBottom: Float get() = max(top, bottom).coerceIn(0f, 1f)

    val centerX: Float get() = (clampedLeft + clampedRight) * 0.5f
    val centerY: Float get() = (clampedTop + clampedBottom) * 0.5f
    val width: Float get() = (clampedRight - clampedLeft).coerceAtLeast(0.001f)
    val height: Float get() = (clampedBottom - clampedTop).coerceAtLeast(0.001f)
}

data class GestureStrokeSpec(
    val x1: Float,
    val y1: Float,
    val x2: Float = x1,
    val y2: Float = y1,
    val durationMs: Long = 60L
)

sealed interface BotAction {
    val label: String

    data class Tap(
        val x: Float,
        val y: Float,
        val durationMs: Long = 55L,
        override val label: String = "Tap"
    ) : BotAction

    data class Hold(
        val x: Float,
        val y: Float,
        val durationMs: Long = 220L,
        override val label: String = "Hold"
    ) : BotAction

    data class Swipe(
        val x1: Float,
        val y1: Float,
        val x2: Float,
        val y2: Float,
        val durationMs: Long = 130L,
        override val label: String = "Swipe"
    ) : BotAction

    data class MultiStroke(
        val strokes: List<GestureStrokeSpec>,
        override val label: String = "MultiGesture"
    ) : BotAction

    data class NoOp(
        override val label: String = "Clear"
    ) : BotAction
}

enum class DebugSeverity {
    SAFE,
    CAUTION,
    DANGER,
    ACTION
}

data class DebugBox(
    val rect: NormRect,
    val label: String,
    val score: Float,
    val severity: DebugSeverity
)

data class DebugArrow(
    val x1: Float,
    val y1: Float,
    val x2: Float,
    val y2: Float,
    val label: String
)

data class AgentDecision(
    val action: BotAction,
    val debugBoxes: List<DebugBox> = emptyList(),
    val debugArrows: List<DebugArrow> = emptyList(),
    val statusSummary: String = "",
    val waitHintMs: Long = 0L
)

data class SubwaySurfersConfig(
    val sensitivity: Float = 0.55f,
    val lookaheadTop: Float = 0.40f,
    val lookaheadBottom: Float = 0.70f,
    val actionCooldownMs: Long = 240L,
    val autoRestart: Boolean = false
)

data class TempleRunConfig(
    val turnSensitivity: Float = 0.55f,
    val obstacleSensitivity: Float = 0.55f,
    val actionCooldownMs: Long = 280L
)

data class TrafficRiderConfig(
    val threatSensitivity: Float = 0.52f,
    val steerHoldMs: Long = 200L,
    val throttleHoldMs: Long = 220L,
    val actionCooldownMs: Long = 170L,
    val autoThrottle: Boolean = true,
    val leftBtn: NormPoint = NormPoint(0.11f, 0.79f),
    val rightBtn: NormPoint = NormPoint(0.24f, 0.79f),
    val brakeBtn: NormPoint = NormPoint(0.76f, 0.79f),
    val throttleBtn: NormPoint = NormPoint(0.89f, 0.79f)
)

enum class RuleConditionType(val label: String) {
    COLOR_MATCH("Color Match in Zone"),
    COLOR_MISMATCH("Color Missing / Changed"),
    HIGH_CONTRAST_EDGE("High Edge / Obstacle Density"),
    MOTION_SPIKE("Motion Spike in Zone"),
    PERIODIC_INTERVAL("Periodic Timer")
}

enum class RuleActionType(val label: String) {
    TAP_ROI_CENTER("Tap Zone Center"),
    TAP_POINT("Tap Custom Point"),
    HOLD_POINT("Hold Custom Point"),
    SWIPE("Swipe Between Points")
}

data class VisionRule(
    val id: String,
    val name: String,
    val enabled: Boolean = true,
    val roi: NormRect = NormRect(0.35f, 0.45f, 0.65f, 0.60f),
    val condition: RuleConditionType = RuleConditionType.HIGH_CONTRAST_EDGE,
    val targetColorHex: String = "#111111",
    val colorTolerance: Int = 45,
    val threshold: Float = 0.35f,
    val actionType: RuleActionType = RuleActionType.TAP_ROI_CENTER,
    val targetPoint: NormPoint = NormPoint(0.50f, 0.75f),
    val swipeEndPoint: NormPoint = NormPoint(0.50f, 0.45f),
    val durationMs: Long = 80L,
    val cooldownMs: Long = 250L
)

data class CustomRuleProfile(
    val id: String,
    val name: String,
    val targetPackage: String = "",
    val rules: List<VisionRule> = emptyList()
)

enum class VisionAiProvider(val label: String, val defaultEndpoint: String, val defaultModel: String) {
    GEMINI(
        label = "Google Gemini API",
        defaultEndpoint = "https://generativelanguage.googleapis.com/v1beta/models",
        defaultModel = "gemini-2.5-flash"
    ),
    OPENAI_COMPATIBLE(
        label = "OpenAI-Compatible API",
        defaultEndpoint = "https://api.openai.com/v1/chat/completions",
        defaultModel = "gpt-4o-mini"
    )
}

data class VisionAiConfig(
    val provider: VisionAiProvider = VisionAiProvider.GEMINI,
    val endpointUrl: String = VisionAiProvider.GEMINI.defaultEndpoint,
    val modelName: String = VisionAiProvider.GEMINI.defaultModel,
    val apiKey: String = "",
    val intervalMs: Long = 1600L,
    val gameHint: String = "Single-player puzzle or turn-based game"
)

data class BotRuntimeState(
    val isServiceRunning: Boolean = false,
    val isPlaying: Boolean = false,
    val showDebugOverlay: Boolean = true,
    val isAccessibilityConnected: Boolean = false,
    val hasOverlayPermission: Boolean = false,
    val hasNotificationPermission: Boolean = false,
    val activeProfile: GameProfileId = GameProfileId.SUBWAY_SURFERS,
    val activeCustomProfileId: String = "preset_tiles",
    val foregroundPackage: String = "",
    val isBlockedPackageActive: Boolean = false,
    val fps: Float = 0f,
    val processLatencyMs: Long = 0L,
    val totalActionsExecuted: Int = 0,
    val lastActionLabel: String = "Idle",
    val statusMessage: String = "Ready",
    val debugBoxes: List<DebugBox> = emptyList(),
    val debugArrows: List<DebugArrow> = emptyList()
)
