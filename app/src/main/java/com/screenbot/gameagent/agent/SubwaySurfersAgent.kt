package com.screenbot.gameagent.agent

import com.screenbot.gameagent.model.AgentDecision
import com.screenbot.gameagent.model.BotAction
import com.screenbot.gameagent.model.DebugArrow
import com.screenbot.gameagent.model.DebugBox
import com.screenbot.gameagent.model.DebugSeverity
import com.screenbot.gameagent.model.GameProfileId
import com.screenbot.gameagent.model.NormRect
import com.screenbot.gameagent.model.SubwaySurfersConfig
import com.screenbot.gameagent.vision.FrameBuffer
import com.screenbot.gameagent.vision.VisionPrimitives
import kotlin.math.max

/**
 * Real-time 3-lane computer vision agent for Subway Surfers (Portrait mode).
 *
 * Splits each of the 3 perspective-aligned lanes into Upper (tall train / overhead sign)
 * and Lower (low barrier / hurdle / train front) bands to choose between lane switches,
 * jumping (Swipe Up), and rolling (Swipe Down).
 */
class SubwaySurfersAgent(
    private var config: SubwaySurfersConfig = SubwaySurfersConfig()
) : GameAgent {

    override val id: GameProfileId = GameProfileId.SUBWAY_SURFERS

    private var currentLane: Int = 1 // 0 = Left, 1 = Center, 2 = Right
    private var lastActionTimeMs: Long = 0L
    private var stationaryFrames: Int = 0

    fun updateConfig(newConfig: SubwaySurfersConfig) {
        config = newConfig
    }

    fun getCurrentLane(): Int = currentLane

    override fun reset() {
        currentLane = 1
        lastActionTimeMs = 0L
        stationaryFrames = 0
    }

    override fun analyze(frame: FrameBuffer, prevFrame: FrameBuffer?): AgentDecision {
        val top = config.lookaheadTop.coerceIn(0.20f, 0.55f)
        val bottom = config.lookaheadBottom.coerceIn(top + 0.12f, 0.85f)
        val mid = (top + bottom) * 0.5f

        val upperBoxes = listOf(
            NormRect(0.22f, top, 0.39f, mid), // Left upper
            NormRect(0.41f, top, 0.59f, mid), // Center upper
            NormRect(0.61f, top, 0.78f, mid)  // Right upper
        )
        val lowerBoxes = listOf(
            NormRect(0.14f, mid, 0.36f, bottom), // Left lower
            NormRect(0.38f, mid, 0.62f, bottom), // Center lower
            NormRect(0.64f, mid, 0.86f, bottom)  // Right lower
        )

        val upperScores = FloatArray(3)
        val lowerScores = FloatArray(3)
        val totalScores = FloatArray(3)

        for (lane in 0..2) {
            val uStats = VisionPrimitives.sampleRoiStats(frame, upperBoxes[lane], stride = 2)
            val lStats = VisionPrimitives.sampleRoiStats(frame, lowerBoxes[lane], stride = 2)
            val lMotion = VisionPrimitives.computeMotionEnergy(prevFrame, frame, lowerBoxes[lane], stride = 3)

            val uScore = (
                uStats.horizontalEdgeDensity * 3.2f +
                    uStats.edgeDensity * 2.4f +
                    uStats.luminanceStdDev * 1.35f +
                    uStats.meanSaturation * 0.30f
                ).coerceIn(0f, 1f)

            val lScore = (
                lStats.horizontalEdgeDensity * 3.2f +
                    lStats.edgeDensity * 2.4f +
                    lStats.luminanceStdDev * 1.35f +
                    lStats.meanSaturation * 0.30f +
                    lMotion * 0.25f
                ).coerceIn(0f, 1f)

            upperScores[lane] = uScore
            lowerScores[lane] = lScore
            totalScores[lane] = max(uScore, lScore) * 0.65f + ((uScore + lScore) * 0.5f) * 0.35f
        }

        val threshold = (0.86f - config.sensitivity * 0.48f).coerceIn(0.32f, 0.78f)

        val debugBoxes = mutableListOf<DebugBox>()
        val laneNames = listOf("L", "C", "R")
        for (lane in 0..2) {
            val isCurrent = lane == currentLane
            val prefix = if (isCurrent) "*${laneNames[lane]}" else laneNames[lane]
            val uSev = severityFor(upperScores[lane], threshold)
            val lSev = severityFor(lowerScores[lane], threshold)
            debugBoxes.add(DebugBox(upperBoxes[lane], "$prefix-Hi", upperScores[lane], uSev))
            debugBoxes.add(DebugBox(lowerBoxes[lane], "$prefix-Lo", lowerScores[lane], lSev))
        }

        // Optional Play/Retry button detection when screen is static
        if (config.autoRestart) {
            val fullMotion = VisionPrimitives.computeMotionEnergy(
                prevFrame,
                frame,
                NormRect(0.20f, 0.30f, 0.80f, 0.70f),
                stride = 6
            )
            if (prevFrame != null && fullMotion < 0.02f) {
                stationaryFrames++
            } else {
                stationaryFrames = 0
            }

            if (stationaryFrames >= 6 && frame.timestampMs - lastActionTimeMs >= 1200L) {
                val playBtnRect = NormRect(0.55f, 0.80f, 0.92f, 0.93f)
                val playStats = VisionPrimitives.sampleRoiStats(frame, playBtnRect, stride = 3)
                if (playStats.meanGreen > playStats.meanRed + 28f && playStats.meanGreen > playStats.meanBlue + 28f) {
                    lastActionTimeMs = frame.timestampMs
                    stationaryFrames = 0
                    currentLane = 1
                    return AgentDecision(
                        action = BotAction.Tap(playBtnRect.centerX, playBtnRect.centerY, 60L, "Tap Play"),
                        debugBoxes = debugBoxes + DebugBox(playBtnRect, "PlayBtn", 1f, DebugSeverity.ACTION),
                        statusSummary = "Detected Play button -> restarting run"
                    )
                }
            }
        }

        val cooldownElapsed = (frame.timestampMs - lastActionTimeMs) >= config.actionCooldownMs
        val currUpper = upperScores[currentLane]
        val currLower = lowerScores[currentLane]
        val currHazard = totalScores[currentLane]

        if (currHazard < threshold || !cooldownElapsed) {
            val reason = when {
                currHazard >= threshold && !cooldownElapsed -> "Cooldown (${laneNames[currentLane]} blocked)"
                else -> "Clear on lane ${laneNames[currentLane]}"
            }
            return AgentDecision(
                action = BotAction.NoOp(reason),
                debugBoxes = debugBoxes,
                statusSummary = reason
            )
        }

        // Current lane has an obstacle above threshold! Pick the best evasive swipe.
        val leftScore = if (currentLane > 0) totalScores[currentLane - 1] else Float.MAX_VALUE
        val rightScore = if (currentLane < 2) totalScores[currentLane + 1] else Float.MAX_VALUE

        val isLowHurdleOnly = currLower >= threshold && currUpper < threshold * 0.72f
        val isOverheadSignOnly = currUpper >= threshold && currLower < threshold * 0.72f

        val chosenAction: BotAction
        val summary: String
        val arrow: DebugArrow

        when {
            isOverheadSignOnly -> {
                chosenAction = BotAction.Swipe(0.50f, 0.50f, 0.50f, 0.80f, 130L, "Roll Down")
                arrow = DebugArrow(0.50f, 0.50f, 0.50f, 0.80f, "Roll")
                summary = "Overhead hazard on ${laneNames[currentLane]} -> Roll"
            }

            isLowHurdleOnly -> {
                chosenAction = BotAction.Swipe(0.50f, 0.76f, 0.50f, 0.42f, 130L, "Jump Up")
                arrow = DebugArrow(0.50f, 0.76f, 0.50f, 0.42f, "Jump")
                summary = "Low barrier on ${laneNames[currentLane]} -> Jump"
            }

            else -> {
                // Tall train or combined obstacle -> dodge to safest adjacent lane if possible
                val canMoveLeft = currentLane > 0 && leftScore < currHazard * 0.92f
                val canMoveRight = currentLane < 2 && rightScore < currHazard * 0.92f

                when {
                    canMoveLeft && (!canMoveRight || leftScore <= rightScore) -> {
                        currentLane -= 1
                        chosenAction = BotAction.Swipe(0.64f, 0.68f, 0.28f, 0.68f, 120L, "Swipe Left")
                        arrow = DebugArrow(0.64f, 0.68f, 0.28f, 0.68f, "Left")
                        summary = "Obstacle ahead -> Dodge Left to ${laneNames[currentLane]}"
                    }

                    canMoveRight -> {
                        currentLane += 1
                        chosenAction = BotAction.Swipe(0.36f, 0.68f, 0.72f, 0.68f, 120L, "Swipe Right")
                        arrow = DebugArrow(0.36f, 0.68f, 0.72f, 0.68f, "Right")
                        summary = "Obstacle ahead -> Dodge Right to ${laneNames[currentLane]}"
                    }

                    else -> {
                        // All adjacent lanes also look occupied -> jump as emergency fallback
                        chosenAction = BotAction.Swipe(0.50f, 0.76f, 0.50f, 0.42f, 130L, "Emergency Jump")
                        arrow = DebugArrow(0.50f, 0.76f, 0.50f, 0.42f, "Jump!")
                        summary = "Surrounded on ${laneNames[currentLane]} -> Emergency Jump"
                    }
                }
            }
        }

        lastActionTimeMs = frame.timestampMs
        return AgentDecision(
            action = chosenAction,
            debugBoxes = debugBoxes,
            debugArrows = listOf(arrow),
            statusSummary = summary
        )
    }

    private fun severityFor(score: Float, threshold: Float): DebugSeverity = when {
        score >= threshold -> DebugSeverity.DANGER
        score >= threshold * 0.72f -> DebugSeverity.CAUTION
        else -> DebugSeverity.SAFE
    }
}
