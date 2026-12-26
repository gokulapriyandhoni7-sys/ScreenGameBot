package com.screenbot.gameagent

import com.screenbot.gameagent.agent.CustomRulesAgent
import com.screenbot.gameagent.agent.DefaultRulePresets
import com.screenbot.gameagent.agent.SubwaySurfersAgent
import com.screenbot.gameagent.agent.TempleRunAgent
import com.screenbot.gameagent.agent.TrafficRiderAgent
import com.screenbot.gameagent.agent.VisionAiProtocol
import com.screenbot.gameagent.model.BlockedMultiplayerPackages
import com.screenbot.gameagent.model.BotAction
import com.screenbot.gameagent.model.CustomRuleProfile
import com.screenbot.gameagent.model.NormPoint
import com.screenbot.gameagent.model.NormRect
import com.screenbot.gameagent.model.RuleActionType
import com.screenbot.gameagent.model.RuleConditionType
import com.screenbot.gameagent.model.SubwaySurfersConfig
import com.screenbot.gameagent.model.TempleRunConfig
import com.screenbot.gameagent.model.TrafficRiderConfig
import com.screenbot.gameagent.model.VisionAiProvider
import com.screenbot.gameagent.model.VisionRule
import com.screenbot.gameagent.vision.SyntheticFrameGenerator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GameAgentsTest {

    @Test
    fun subway_clearLanes_returnsNoOp() {
        val agent = SubwaySurfersAgent(SubwaySurfersConfig())
        val frame = SyntheticFrameGenerator.subwayScenario()
        val decision = agent.analyze(frame, null)
        assertTrue(decision.action is BotAction.NoOp)
    }

    @Test
    fun subway_tallObstacleCenterAndRight_dodgesLeft() {
        val agent = SubwaySurfersAgent(SubwaySurfersConfig())
        val frame = SyntheticFrameGenerator.subwayScenario(
            blockedCenterTall = true,
            blockedRightTall = true,
            ts = 1000L
        )
        val decision = agent.analyze(frame, null)
        val swipe = decision.action as BotAction.Swipe
        assertTrue("Expected swipe left (x2 < x1), got $swipe", swipe.x2 < swipe.x1)
        assertEquals(0, agent.getCurrentLane())
    }

    @Test
    fun subway_tallObstacleCenterAndLeft_dodgesRight() {
        val agent = SubwaySurfersAgent(SubwaySurfersConfig())
        val frame = SyntheticFrameGenerator.subwayScenario(
            blockedCenterTall = true,
            blockedLeftTall = true,
            ts = 1000L
        )
        val decision = agent.analyze(frame, null)
        val swipe = decision.action as BotAction.Swipe
        assertTrue("Expected swipe right (x2 > x1), got $swipe", swipe.x2 > swipe.x1)
        assertEquals(2, agent.getCurrentLane())
    }

    @Test
    fun subway_lowHurdleInCenter_jumpsUp() {
        val agent = SubwaySurfersAgent(SubwaySurfersConfig())
        val frame = SyntheticFrameGenerator.subwayScenario(blockedCenterLow = true, ts = 1000L)
        val decision = agent.analyze(frame, null)
        val swipe = decision.action as BotAction.Swipe
        assertTrue("Expected swipe up (y2 < y1), got $swipe", swipe.y2 < swipe.y1)
    }

    @Test
    fun subway_overheadHazardInUpperBand_rollsDown() {
        val agent = SubwaySurfersAgent(SubwaySurfersConfig())
        val frame = SyntheticFrameGenerator.subwayScenario(ts = 1000L)
        SyntheticFrameGenerator.paintStripedObstacle(
            frame,
            NormRect(0.41f, 0.40f, 0.59f, 0.52f),
            0xFFD32F2F.toInt(),
            0xFFFFFFFF.toInt(),
            3
        )
        val decision = agent.analyze(frame, null)
        val swipe = decision.action as BotAction.Swipe
        assertTrue("Expected roll down (y2 > y1), got $swipe", swipe.y2 > swipe.y1)
    }

    @Test
    fun subway_cooldownBlocksDoubleSwipe() {
        val agent = SubwaySurfersAgent(SubwaySurfersConfig(actionCooldownMs = 300L))
        val f1 = SyntheticFrameGenerator.subwayScenario(blockedCenterTall = true, ts = 1000L)
        val d1 = agent.analyze(f1, null)
        assertTrue(d1.action is BotAction.Swipe)

        // Immediate next frame at +100ms in new lane also blocked, should respect cooldown
        val f2 = SyntheticFrameGenerator.subwayScenario(blockedLeftTall = true, blockedRightTall = true, ts = 1100L)
        val d2 = agent.analyze(f2, f1)
        assertTrue(d2.action is BotAction.NoOp)
    }

    @Test
    fun templeRun_leftAndRightTurnDetection() {
        val agent = TempleRunAgent(TempleRunConfig())
        val leftFrame = SyntheticFrameGenerator.templeTurnScenario(turnLeft = true, ts = 1000L)
        val leftSwipe = agent.analyze(leftFrame, null).action as BotAction.Swipe
        assertTrue("Expected left turn swipe, got $leftSwipe", leftSwipe.x2 < leftSwipe.x1)

        agent.reset()
        val rightFrame = SyntheticFrameGenerator.templeTurnScenario(turnLeft = false, ts = 2000L)
        val rightSwipe = agent.analyze(rightFrame, null).action as BotAction.Swipe
        assertTrue("Expected right turn swipe, got $rightSwipe", rightSwipe.x2 > rightSwipe.x1)
    }

    @Test
    fun templeRun_straightClearCorridor_returnsNoOp() {
        val agent = TempleRunAgent(TempleRunConfig())
        val frame = SyntheticFrameGenerator.createSolidFrame(180, 320, 0xFF1B3B1A.toInt(), ts = 1000L)
        SyntheticFrameGenerator.paintRect(frame, NormRect(0.35f, 0.34f, 0.65f, 0.78f), 0xFFC8B89A.toInt())
        val decision = agent.analyze(frame, null)
        assertTrue("Expected NoOp on clear straight corridor, got ${decision.action}", decision.action is BotAction.NoOp)
    }

    @Test
    fun templeRun_highAndLowObstacles() {
        val agent = TempleRunAgent(TempleRunConfig())
        // High branch obstacle
        val highFrame = SyntheticFrameGenerator.createSolidFrame(180, 320, 0xFF8B7355.toInt(), ts = 1000L)
        SyntheticFrameGenerator.paintStripedObstacle(
            highFrame,
            NormRect(0.36f, 0.43f, 0.64f, 0.54f),
            0xFFFF5722.toInt(),
            0xFF212121.toInt(),
            3
        )
        val slide = agent.analyze(highFrame, null).action as BotAction.Swipe
        assertTrue("Expected slide down (y2 > y1), got $slide", slide.y2 > slide.y1)

        // Low root obstacle
        agent.reset()
        val lowFrame = SyntheticFrameGenerator.createSolidFrame(180, 320, 0xFF8B7355.toInt(), ts = 2000L)
        SyntheticFrameGenerator.paintStripedObstacle(
            lowFrame,
            NormRect(0.36f, 0.57f, 0.64f, 0.70f),
            0xFF4E342E.toInt(),
            0xFFECEFF1.toInt(),
            3
        )
        val jump = agent.analyze(lowFrame, null).action as BotAction.Swipe
        assertTrue("Expected jump up (y2 < y1), got $jump", jump.y2 < jump.y1)
    }

    @Test
    fun trafficRider_clearRoadHoldsThrottle() {
        val cfg = TrafficRiderConfig(autoThrottle = true)
        val agent = TrafficRiderAgent(cfg)
        val clear = SyntheticFrameGenerator.trafficScenario(centerBlocked = false, leftBlocked = false, rightBlocked = false)
        val action = agent.analyze(clear, null).action as BotAction.Hold
        assertEquals(cfg.throttleBtn.x, action.x, 0.01f)
        assertEquals(cfg.throttleBtn.y, action.y, 0.01f)
    }

    @Test
    fun trafficRider_centerAndRightBlocked_steersLeft() {
        val cfg = TrafficRiderConfig(autoThrottle = false)
        val agent = TrafficRiderAgent(cfg)
        val frame = SyntheticFrameGenerator.trafficScenario(centerBlocked = true, leftBlocked = false, rightBlocked = true)
        val action = agent.analyze(frame, null).action as BotAction.Hold
        assertEquals(cfg.leftBtn.x, action.x, 0.01f)
    }

    @Test
    fun trafficRider_allCenterBlocked_brakesAndSteers() {
        val cfg = TrafficRiderConfig()
        val agent = TrafficRiderAgent(cfg)
        val frame = SyntheticFrameGenerator.trafficScenario(centerBlocked = true, leftBlocked = true, rightBlocked = true)
        val action = agent.analyze(frame, null).action as BotAction.MultiStroke
        assertEquals(2, action.strokes.size)
        assertEquals(cfg.brakeBtn.x, action.strokes[0].x1, 0.01f)
    }

    @Test
    fun customRules_tileTapperMatchesColumn3() {
        val agent = CustomRulesAgent(DefaultRulePresets.presets.first())
        val frame = SyntheticFrameGenerator.createSolidFrame(180, 320, 0xFFFDFDFD.toInt(), ts = 1000L)
        SyntheticFrameGenerator.paintRect(frame, NormRect(0.51f, 0.56f, 0.74f, 0.74f), 0xFF121212.toInt())
        val tap = agent.analyze(frame, null).action as BotAction.Tap
        assertTrue("Expected tap in column 3 (x around 0.625), got ${tap.x}", tap.x in 0.52f..0.73f)
    }

    @Test
    fun customRules_motionTriggerFiresOnChange() {
        val profile = CustomRuleProfile(
            id = "motion_test",
            name = "Motion Test",
            rules = listOf(
                VisionRule(
                    id = "r1",
                    name = "Motion",
                    roi = NormRect(0.3f, 0.3f, 0.7f, 0.7f),
                    condition = RuleConditionType.MOTION_SPIKE,
                    threshold = 0.25f,
                    actionType = RuleActionType.TAP_POINT,
                    targetPoint = NormPoint(0.8f, 0.8f)
                )
            )
        )
        val agent = CustomRulesAgent(profile)
        val prev = SyntheticFrameGenerator.createSolidFrame(120, 120, 0xFF101010.toInt(), ts = 1000L)
        val curr = SyntheticFrameGenerator.createSolidFrame(120, 120, 0xFF101010.toInt(), ts = 1300L)
        SyntheticFrameGenerator.paintRect(curr, NormRect(0.32f, 0.32f, 0.68f, 0.68f), 0xFFFFFFFF.toInt())

        val tap = agent.analyze(curr, prev).action as BotAction.Tap
        assertEquals(0.8f, tap.x, 0.01f)
        assertEquals(0.8f, tap.y, 0.01f)
    }

    @Test
    fun blockedMultiplayerPackages_blocksChessPlatformsAndAllowsSinglePlayer() {
        assertTrue(BlockedMultiplayerPackages.isBlocked("com.chess"))
        assertTrue(BlockedMultiplayerPackages.isBlocked("com.chess.play"))
        assertTrue(BlockedMultiplayerPackages.isBlocked("org.lichess.mobileapp"))
        assertFalse(BlockedMultiplayerPackages.isBlocked("com.kiloo.subwaysurf"))
        assertFalse(BlockedMultiplayerPackages.isBlocked("com.imangi.templerun2"))
        assertFalse(BlockedMultiplayerPackages.isBlocked("com.skgames.trafficrider"))
    }

    @Test
    fun visionAiProtocol_parsesMarkdownWrappedJsonAndClampsCoords() {
        val raw = """
            ```json
            {"action":"swipe","x1":1.4,"y1":0.5,"x2":-0.2,"y2":0.5,"duration_ms":200,"wait_ms":1500,"thought":"Swipe left"}
            ```
        """.trimIndent()
        val decision = VisionAiProtocol.parseDecisionFromText(raw)
        val swipe = decision.action as BotAction.Swipe
        assertEquals(1.0f, swipe.x1, 0.001f)
        assertEquals(0.0f, swipe.x2, 0.001f)
        assertEquals("Swipe left", decision.statusSummary)
        assertEquals(1500L, decision.waitHintMs)
    }

    @Test
    fun visionAiProtocol_extractsGeminiAndOpenAiPayloads() {
        val geminiResp = """
            {"candidates":[{"content":{"parts":[{"text":"{\"action\":\"tap\",\"x\":0.42,\"y\":0.73,\"thought\":\"Tap play\"}"}]}}]}
        """.trimIndent()
        val extractedGemini = VisionAiProtocol.extractModelText(VisionAiProvider.GEMINI, geminiResp)
        val tap = VisionAiProtocol.parseDecisionFromText(extractedGemini).action as BotAction.Tap
        assertEquals(0.42f, tap.x, 0.001f)
        assertEquals(0.73f, tap.y, 0.001f)

        val openAiResp = """
            {"choices":[{"message":{"content":"{\"action\":\"wait\",\"wait_ms\":1800,\"thought\":\"Wait for turn\"}"}}]}
        """.trimIndent()
        val extractedOpenAi = VisionAiProtocol.extractModelText(VisionAiProvider.OPENAI_COMPATIBLE, openAiResp)
        val wait = VisionAiProtocol.parseDecisionFromText(extractedOpenAi)
        assertTrue(wait.action is BotAction.NoOp)
        assertEquals(1800L, wait.waitHintMs)
    }
}
