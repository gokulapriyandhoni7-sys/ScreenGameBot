package com.screenbot.gameagent.agent

import com.screenbot.gameagent.model.AgentDecision
import com.screenbot.gameagent.model.BotAction
import com.screenbot.gameagent.model.DebugArrow
import com.screenbot.gameagent.model.DebugBox
import com.screenbot.gameagent.model.DebugSeverity
import com.screenbot.gameagent.model.GameProfileId
import com.screenbot.gameagent.model.GestureStrokeSpec
import com.screenbot.gameagent.model.NormRect
import com.screenbot.gameagent.model.TrafficRiderConfig
import com.screenbot.gameagent.vision.FrameBuffer
import com.screenbot.gameagent.vision.VisionPrimitives
import kotlin.math.max

/**
 * Real-time 5-sector highway computer-vision agent for Traffic Rider.
 *
 * IMPORTANT: In Traffic Rider settings, Steering MUST be set to "Buttons" (Touch)
 * rather than "Tilt", because Android AccessibilityService injects screen touches/holds
 * rather than accelerometer tilt events.
 */
class TrafficRiderAgent(
    private var config: TrafficRiderConfig = TrafficRiderConfig()
) : GameAgent {

    override val id: GameProfileId = GameProfileId.TRAFFIC_RIDER

    private var lastActionTimeMs: Long = 0L

    fun updateConfig(newConfig: TrafficRiderConfig) {
        config = newConfig
    }

    override fun reset() {
        lastActionTimeMs = 0L
    }

    override fun analyze(frame: FrameBuffer, prevFrame: FrameBuffer?): AgentDecision {
        // 5 horizontal highway columns across the mid-lower lookahead zone
        val sectorBounds = listOf(
            NormRect(0.20f, 0.44f, 0.32f, 0.67f), // 0: Far Left
            NormRect(0.32f, 0.44f, 0.44f, 0.67f), // 1: Mid Left
            NormRect(0.44f, 0.44f, 0.56f, 0.67f), // 2: Ego Center
            NormRect(0.56f, 0.44f, 0.68f, 0.67f), // 3: Mid Right
            NormRect(0.68f, 0.44f, 0.80f, 0.67f)  // 4: Far Right
        )

        val threats = FloatArray(5)
        for (i in 0..4) {
            val stats = VisionPrimitives.sampleRoiStats(frame, sectorBounds[i], stride = 2)
            val motion = VisionPrimitives.computeMotionEnergy(prevFrame, frame, sectorBounds[i], stride = 3)
            threats[i] = (
                stats.horizontalEdgeDensity * 3.0f +
                    stats.edgeDensity * 2.1f +
                    stats.luminanceStdDev * 1.35f +
                    stats.warmTailLightRatio * 2.8f +
                    motion * 0.25f
                ).coerceIn(0f, 1f)
        }

        val threshold = (0.85f - config.threatSensitivity * 0.48f).coerceIn(0.30f, 0.78f)
        val labels = listOf("LL", "L", "EGO", "R", "RR")
        val debugBoxes = mutableListOf<DebugBox>()
        for (i in 0..4) {
            val sev = when {
                threats[i] >= threshold -> DebugSeverity.DANGER
                threats[i] >= threshold * 0.72f -> DebugSeverity.CAUTION
                else -> DebugSeverity.SAFE
            }
            debugBoxes.add(DebugBox(sectorBounds[i], labels[i], threats[i], sev))
        }

        // Also draw button tap markers in debug HUD
        debugBoxes.add(buttonBox(config.leftBtn.x, config.leftBtn.y, "SteerL"))
        debugBoxes.add(buttonBox(config.rightBtn.x, config.rightBtn.y, "SteerR"))
        debugBoxes.add(buttonBox(config.brakeBtn.x, config.brakeBtn.y, "Brake"))
        debugBoxes.add(buttonBox(config.throttleBtn.x, config.throttleBtn.y, "Gas"))

        val cooldownElapsed = (frame.timestampMs - lastActionTimeMs) >= config.actionCooldownMs
        if (!cooldownElapsed) {
            return AgentDecision(
                action = BotAction.NoOp("Cooldown"),
                debugBoxes = debugBoxes,
                statusSummary = "Cooldown"
            )
        }

        val egoThreat = threats[2]
        val leftSpace = 1f - (threats[0] * 0.42f + threats[1] * 0.58f)
        val rightSpace = 1f - (threats[3] * 0.58f + threats[4] * 0.42f)
        val allCenterBlocked = threats[1] >= threshold && threats[2] >= threshold && threats[3] >= threshold

        lastActionTimeMs = frame.timestampMs

        return when {
            allCenterBlocked -> {
                val steerBtn = if (leftSpace >= rightSpace) config.leftBtn else config.rightBtn
                val steerLabel = if (leftSpace >= rightSpace) "Left" else "Right"
                val strokes = listOf(
                    GestureStrokeSpec(
                        x1 = config.brakeBtn.x,
                        y1 = config.brakeBtn.y,
                        durationMs = config.steerHoldMs
                    ),
                    GestureStrokeSpec(
                        x1 = steerBtn.x,
                        y1 = steerBtn.y,
                        durationMs = config.steerHoldMs
                    )
                )
                AgentDecision(
                    action = BotAction.MultiStroke(strokes, "Brake + $steerLabel"),
                    debugBoxes = debugBoxes,
                    debugArrows = listOf(DebugArrow(0.50f, 0.72f, steerBtn.x, steerBtn.y, "Brake+$steerLabel")),
                    statusSummary = "Heavy traffic -> Brake & Steer $steerLabel"
                )
            }

            egoThreat >= threshold -> {
                val goLeft = leftSpace >= rightSpace
                val steerBtn = if (goLeft) config.leftBtn else config.rightBtn
                val dirLabel = if (goLeft) "Steer Left" else "Steer Right"
                val strokes = buildList {
                    add(GestureStrokeSpec(steerBtn.x, steerBtn.y, durationMs = config.steerHoldMs))
                    if (config.autoThrottle && max(threats[1], threats[3]) < threshold * 1.1f) {
                        add(GestureStrokeSpec(config.throttleBtn.x, config.throttleBtn.y, durationMs = config.steerHoldMs))
                    }
                }
                val action = if (strokes.size == 1) {
                    BotAction.Hold(steerBtn.x, steerBtn.y, config.steerHoldMs, dirLabel)
                } else {
                    BotAction.MultiStroke(strokes, "$dirLabel + Gas")
                }
                AgentDecision(
                    action = action,
                    debugBoxes = debugBoxes,
                    debugArrows = listOf(DebugArrow(0.50f, 0.62f, if (goLeft) 0.28f else 0.72f, 0.62f, dirLabel)),
                    statusSummary = "Vehicle ahead -> $dirLabel"
                )
            }

            config.autoThrottle -> {
                AgentDecision(
                    action = BotAction.Hold(
                        x = config.throttleBtn.x,
                        y = config.throttleBtn.y,
                        durationMs = config.throttleHoldMs,
                        label = "Hold Throttle"
                    ),
                    debugBoxes = debugBoxes,
                    debugArrows = listOf(DebugArrow(config.throttleBtn.x, config.throttleBtn.y, config.throttleBtn.x, config.throttleBtn.y - 0.12f, "Gas")),
                    statusSummary = "Lane clear -> Throttle"
                )
            }

            else -> {
                AgentDecision(
                    action = BotAction.NoOp("Clear Road"),
                    debugBoxes = debugBoxes,
                    statusSummary = "Lane clear"
                )
            }
        }
    }

    private fun buttonBox(cx: Float, cy: Float, label: String): DebugBox {
        val halfW = 0.045f
        val halfH = 0.065f
        return DebugBox(
            rect = NormRect(cx - halfW, cy - halfH, cx + halfW, cy + halfH),
            label = label,
            score = 0f,
            severity = DebugSeverity.ACTION
        )
    }
}
