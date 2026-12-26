package com.screenbot.gameagent.agent

import com.screenbot.gameagent.model.AgentDecision
import com.screenbot.gameagent.model.BotAction
import com.screenbot.gameagent.model.DebugArrow
import com.screenbot.gameagent.model.DebugBox
import com.screenbot.gameagent.model.DebugSeverity
import com.screenbot.gameagent.model.GameProfileId
import com.screenbot.gameagent.model.NormRect
import com.screenbot.gameagent.model.TempleRunConfig
import com.screenbot.gameagent.vision.FrameBuffer
import com.screenbot.gameagent.vision.RoiStats
import com.screenbot.gameagent.vision.VisionPrimitives
import kotlin.math.abs

/**
 * Computer-vision agent for Temple Run / Temple Run 2 (Portrait mode).
 *
 * Automates swipe gestures:
 * - 90-degree Left / Right turns when the forward horizon closes and one wing opens into a path
 * - Jump (Swipe Up) for low tree roots or dark cliff/river gaps
 * - Slide (Swipe Down) for overhead tree branches or flame traps
 *
 * Note: Android AccessibilityService cannot inject gyroscope/accelerometer tilt events on
 * unrooted phones, so slight lateral leaning stays manual.
 */
class TempleRunAgent(
    private var config: TempleRunConfig = TempleRunConfig()
) : GameAgent {

    override val id: GameProfileId = GameProfileId.TEMPLE_RUN

    private var lastActionTimeMs: Long = 0L

    fun updateConfig(newConfig: TempleRunConfig) {
        config = newConfig
    }

    override fun reset() {
        lastActionTimeMs = 0L
    }

    override fun analyze(frame: FrameBuffer, prevFrame: FrameBuffer?): AgentDecision {
        val leftWing = NormRect(0.05f, 0.43f, 0.27f, 0.61f)
        val rightWing = NormRect(0.73f, 0.43f, 0.95f, 0.61f)
        val centerHorizon = NormRect(0.36f, 0.34f, 0.64f, 0.47f)
        val centerHigh = NormRect(0.36f, 0.43f, 0.64f, 0.55f)
        val centerLow = NormRect(0.35f, 0.56f, 0.65f, 0.72f)

        val lStats = VisionPrimitives.sampleRoiStats(frame, leftWing, stride = 2)
        val rStats = VisionPrimitives.sampleRoiStats(frame, rightWing, stride = 2)
        val horizonStats = VisionPrimitives.sampleRoiStats(frame, centerHorizon, stride = 2)
        val highStats = VisionPrimitives.sampleRoiStats(frame, centerHigh, stride = 2)
        val lowStats = VisionPrimitives.sampleRoiStats(frame, centerLow, stride = 2)

        val maxWingLum = kotlin.math.max(lStats.meanLuminance, rStats.meanLuminance)
        val wingOverHorizon = (maxWingLum - horizonStats.meanLuminance).coerceAtLeast(0f)
        val horizonBreak = abs(horizonStats.meanLuminance - highStats.meanLuminance)

        // Turn detection: forward horizon ends in wall/cliff while a side wing shows an open stone path
        val horizonBarrierScore = (
            horizonStats.horizontalEdgeDensity * 3.5f +
                horizonStats.edgeDensity * 2.2f +
                horizonStats.luminanceStdDev * 1.5f +
                wingOverHorizon * 0.90f +
                horizonBreak * 0.60f
            ).coerceIn(0f, 1f)

        val leftPathScore = pathOpennessScore(lStats)
        val rightPathScore = pathOpennessScore(rStats)
        val wingDelta = abs(leftPathScore - rightPathScore)

        val highObstacleScore = (
            highStats.horizontalEdgeDensity * 3.0f +
                highStats.edgeDensity * 2.2f +
                highStats.luminanceStdDev * 1.3f +
                highStats.warmTailLightRatio * 1.5f
            ).coerceIn(0f, 1f)

        // Low obstacle = either textured tree root OR dark abyss/river gap (very low luminance & flat/edge rim)
        val gapFactor = if (lowStats.meanLuminance < 0.17f && lowStats.meanSaturation < 0.32f) {
            (0.17f - lowStats.meanLuminance) * 4.0f
        } else {
            0f
        }
        val lowObstacleScore = (
            lowStats.horizontalEdgeDensity * 3.0f +
                lowStats.edgeDensity * 2.2f +
                lowStats.luminanceStdDev * 1.3f +
                gapFactor
            ).coerceIn(0f, 1f)

        val turnThreshold = (0.82f - config.turnSensitivity * 0.45f).coerceIn(0.32f, 0.75f)
        val obsThreshold = (0.84f - config.obstacleSensitivity * 0.45f).coerceIn(0.32f, 0.75f)

        val debugBoxes = listOf(
            DebugBox(leftWing, "L-Wing", leftPathScore, if (leftPathScore > rightPathScore + 0.12f) DebugSeverity.ACTION else DebugSeverity.SAFE),
            DebugBox(rightWing, "R-Wing", rightPathScore, if (rightPathScore > leftPathScore + 0.12f) DebugSeverity.ACTION else DebugSeverity.SAFE),
            DebugBox(centerHorizon, "Horizon", horizonBarrierScore, if (horizonBarrierScore >= turnThreshold) DebugSeverity.CAUTION else DebugSeverity.SAFE),
            DebugBox(centerHigh, "C-High", highObstacleScore, if (highObstacleScore >= obsThreshold) DebugSeverity.DANGER else DebugSeverity.SAFE),
            DebugBox(centerLow, "C-Low", lowObstacleScore, if (lowObstacleScore >= obsThreshold) DebugSeverity.DANGER else DebugSeverity.SAFE)
        )

        val cooldownElapsed = (frame.timestampMs - lastActionTimeMs) >= config.actionCooldownMs
        if (!cooldownElapsed) {
            return AgentDecision(
                action = BotAction.NoOp("Cooldown"),
                debugBoxes = debugBoxes,
                statusSummary = "Cooldown"
            )
        }

        // Priority 1: Clear 90-degree turn junction
        if (horizonBarrierScore >= turnThreshold && wingDelta >= 0.14f) {
            lastActionTimeMs = frame.timestampMs
            return if (leftPathScore > rightPathScore) {
                AgentDecision(
                    action = BotAction.Swipe(0.72f, 0.62f, 0.24f, 0.62f, 125L, "Turn Left"),
                    debugBoxes = debugBoxes,
                    debugArrows = listOf(DebugArrow(0.72f, 0.62f, 0.24f, 0.62f, "Turn L")),
                    statusSummary = "Left corridor open -> Turn Left"
                )
            } else {
                AgentDecision(
                    action = BotAction.Swipe(0.28f, 0.62f, 0.76f, 0.62f, 125L, "Turn Right"),
                    debugBoxes = debugBoxes,
                    debugArrows = listOf(DebugArrow(0.28f, 0.62f, 0.76f, 0.62f, "Turn R")),
                    statusSummary = "Right corridor open -> Turn Right"
                )
            }
        }

        // Priority 2: Overhead obstacle (branch/flame) with clear lower track -> Slide
        if (highObstacleScore >= obsThreshold && lowObstacleScore < obsThreshold * 0.78f) {
            lastActionTimeMs = frame.timestampMs
            return AgentDecision(
                action = BotAction.Swipe(0.50f, 0.50f, 0.50f, 0.80f, 130L, "Slide Down"),
                debugBoxes = debugBoxes,
                debugArrows = listOf(DebugArrow(0.50f, 0.50f, 0.50f, 0.80f, "Slide")),
                statusSummary = "Overhead trap -> Slide"
            )
        }

        // Priority 3: Low root or cliff gap -> Jump
        if (lowObstacleScore >= obsThreshold) {
            lastActionTimeMs = frame.timestampMs
            return AgentDecision(
                action = BotAction.Swipe(0.50f, 0.76f, 0.50f, 0.42f, 130L, "Jump Up"),
                debugBoxes = debugBoxes,
                debugArrows = listOf(DebugArrow(0.50f, 0.76f, 0.50f, 0.42f, "Jump")),
                statusSummary = "Low root/gap -> Jump"
            )
        }

        return AgentDecision(
            action = BotAction.NoOp("Path Clear"),
            debugBoxes = debugBoxes,
            statusSummary = "Corridor clear"
        )
    }

    /**
     * Stone path wings tend to be brighter, less green-foliage saturated, and smoother
     * than dense jungle walls or void edges.
     */
    private fun pathOpennessScore(stats: RoiStats): Float {
        val nonGreenness = if (stats.meanGreen > stats.meanRed + 12f) 0f else 0.25f
        return (stats.meanLuminance * 0.70f + (1f - stats.meanSaturation) * 0.20f + nonGreenness)
            .coerceIn(0f, 1f)
    }
}
