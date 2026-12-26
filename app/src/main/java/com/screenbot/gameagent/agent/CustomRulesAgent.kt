package com.screenbot.gameagent.agent

import com.screenbot.gameagent.model.AgentDecision
import com.screenbot.gameagent.model.BotAction
import com.screenbot.gameagent.model.CustomRuleProfile
import com.screenbot.gameagent.model.DebugArrow
import com.screenbot.gameagent.model.DebugBox
import com.screenbot.gameagent.model.DebugSeverity
import com.screenbot.gameagent.model.GameProfileId
import com.screenbot.gameagent.model.NormPoint
import com.screenbot.gameagent.model.NormRect
import com.screenbot.gameagent.model.RuleActionType
import com.screenbot.gameagent.model.RuleConditionType
import com.screenbot.gameagent.model.VisionRule
import com.screenbot.gameagent.vision.FrameBuffer
import com.screenbot.gameagent.vision.VisionPrimitives

/**
 * Evaluates user-defined screen-zone vision rules for arbitrary single-player games
 * (e.g., Piano Tiles color zones, Geometry Dash / Dino jump triggers, or periodic tappers).
 */
class CustomRulesAgent(
    private var profile: CustomRuleProfile = DefaultRulePresets.presets.first()
) : GameAgent {

    override val id: GameProfileId = GameProfileId.CUSTOM_RULES

    private val lastTriggeredMs = mutableMapOf<String, Long>()

    fun updateProfile(newProfile: CustomRuleProfile) {
        profile = newProfile
    }

    override fun reset() {
        lastTriggeredMs.clear()
    }

    override fun analyze(frame: FrameBuffer, prevFrame: FrameBuffer?): AgentDecision {
        val enabledRules = profile.rules.filter { it.enabled }
        if (enabledRules.isEmpty()) {
            return AgentDecision(
                action = BotAction.NoOp("No enabled rules"),
                statusSummary = "Add or enable rules in Profiles tab"
            )
        }

        val debugBoxes = mutableListOf<DebugBox>()
        var chosenAction: BotAction = BotAction.NoOp("No rule matched")
        val debugArrows = mutableListOf<DebugArrow>()
        var summary = "Watching ${enabledRules.size} zone(s)"

        for (rule in enabledRules) {
            val score = evaluateCondition(rule, frame, prevFrame)
            val triggered = score >= rule.threshold
            val lastMs = lastTriggeredMs[rule.id] ?: 0L
            val cooldownReady = (frame.timestampMs - lastMs) >= rule.cooldownMs

            val severity = when {
                triggered && cooldownReady -> DebugSeverity.ACTION
                triggered -> DebugSeverity.CAUTION
                else -> DebugSeverity.SAFE
            }
            debugBoxes.add(DebugBox(rule.roi, rule.name, score.coerceIn(0f, 1f), severity))

            if (chosenAction is BotAction.NoOp && triggered && cooldownReady) {
                lastTriggeredMs[rule.id] = frame.timestampMs
                chosenAction = buildAction(rule)
                summary = "Rule '${rule.name}' triggered (${(score * 100).toInt()}%)"
                if (chosenAction is BotAction.Swipe) {
                    debugArrows.add(
                        DebugArrow(
                            chosenAction.x1,
                            chosenAction.y1,
                            chosenAction.x2,
                            chosenAction.y2,
                            rule.name
                        )
                    )
                }
            }
        }

        return AgentDecision(
            action = chosenAction,
            debugBoxes = debugBoxes,
            debugArrows = debugArrows,
            statusSummary = summary
        )
    }

    private fun evaluateCondition(
        rule: VisionRule,
        frame: FrameBuffer,
        prevFrame: FrameBuffer?
    ): Float {
        return when (rule.condition) {
            RuleConditionType.COLOR_MATCH -> {
                val target = VisionPrimitives.parseHexColor(rule.targetColorHex)
                VisionPrimitives.detectColorMatchRatio(frame, rule.roi, target, rule.colorTolerance, stride = 2)
            }

            RuleConditionType.COLOR_MISMATCH -> {
                val target = VisionPrimitives.parseHexColor(rule.targetColorHex)
                1f - VisionPrimitives.detectColorMatchRatio(frame, rule.roi, target, rule.colorTolerance, stride = 2)
            }

            RuleConditionType.HIGH_CONTRAST_EDGE -> {
                val stats = VisionPrimitives.sampleRoiStats(frame, rule.roi, stride = 2)
                (stats.edgeDensity * 2.8f + stats.luminanceStdDev * 1.4f).coerceIn(0f, 1f)
            }

            RuleConditionType.MOTION_SPIKE -> {
                (VisionPrimitives.computeMotionEnergy(prevFrame, frame, rule.roi, stride = 2) * 3.0f)
                    .coerceIn(0f, 1f)
            }

            RuleConditionType.PERIODIC_INTERVAL -> 1.0f
        }
    }

    private fun buildAction(rule: VisionRule): BotAction {
        return when (rule.actionType) {
            RuleActionType.TAP_ROI_CENTER -> BotAction.Tap(
                x = rule.roi.centerX,
                y = rule.roi.centerY,
                durationMs = rule.durationMs.coerceIn(30L, 400L),
                label = "Tap ${rule.name}"
            )

            RuleActionType.TAP_POINT -> BotAction.Tap(
                x = rule.targetPoint.x.coerceIn(0f, 1f),
                y = rule.targetPoint.y.coerceIn(0f, 1f),
                durationMs = rule.durationMs.coerceIn(30L, 400L),
                label = "Tap ${rule.name}"
            )

            RuleActionType.HOLD_POINT -> BotAction.Hold(
                x = rule.targetPoint.x.coerceIn(0f, 1f),
                y = rule.targetPoint.y.coerceIn(0f, 1f),
                durationMs = rule.durationMs.coerceIn(100L, 2000L),
                label = "Hold ${rule.name}"
            )

            RuleActionType.SWIPE -> BotAction.Swipe(
                x1 = rule.targetPoint.x.coerceIn(0f, 1f),
                y1 = rule.targetPoint.y.coerceIn(0f, 1f),
                x2 = rule.swipeEndPoint.x.coerceIn(0f, 1f),
                y2 = rule.swipeEndPoint.y.coerceIn(0f, 1f),
                durationMs = rule.durationMs.coerceIn(60L, 1200L),
                label = "Swipe ${rule.name}"
            )
        }
    }
}

object DefaultRulePresets {
    val presets: List<CustomRuleProfile> = listOf(
        CustomRuleProfile(
            id = "preset_tiles",
            name = "4-Column Tile Tapper",
            targetPackage = "",
            rules = (0..3).map { col ->
                val left = col * 0.25f + 0.03f
                val right = (col + 1) * 0.25f - 0.03f
                VisionRule(
                    id = "tile_col_$col",
                    name = "Col ${col + 1}",
                    enabled = true,
                    roi = NormRect(left, 0.58f, right, 0.72f),
                    condition = RuleConditionType.COLOR_MATCH,
                    targetColorHex = "#151515",
                    colorTolerance = 42,
                    threshold = 0.45f,
                    actionType = RuleActionType.TAP_ROI_CENTER,
                    durationMs = 45L,
                    cooldownMs = 110L
                )
            }
        ),
        CustomRuleProfile(
            id = "preset_runner_jump",
            name = "Obstacle Jump Trigger",
            targetPackage = "",
            rules = listOf(
                VisionRule(
                    id = "jump_watch",
                    name = "Approach Zone",
                    enabled = true,
                    roi = NormRect(0.32f, 0.56f, 0.48f, 0.72f),
                    condition = RuleConditionType.HIGH_CONTRAST_EDGE,
                    threshold = 0.48f,
                    actionType = RuleActionType.TAP_POINT,
                    targetPoint = NormPoint(0.75f, 0.75f),
                    durationMs = 55L,
                    cooldownMs = 320L
                )
            )
        ),
        CustomRuleProfile(
            id = "preset_auto_clicker",
            name = "Periodic Tapper (600ms)",
            targetPackage = "",
            rules = listOf(
                VisionRule(
                    id = "periodic_tap",
                    name = "Center Tap",
                    enabled = true,
                    roi = NormRect(0.42f, 0.46f, 0.58f, 0.56f),
                    condition = RuleConditionType.PERIODIC_INTERVAL,
                    threshold = 0.5f,
                    actionType = RuleActionType.TAP_ROI_CENTER,
                    durationMs = 45L,
                    cooldownMs = 600L
                )
            )
        )
    )
}
