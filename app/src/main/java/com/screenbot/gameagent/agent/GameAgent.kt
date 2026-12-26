package com.screenbot.gameagent.agent

import com.screenbot.gameagent.model.AgentDecision
import com.screenbot.gameagent.model.GameProfileId
import com.screenbot.gameagent.vision.FrameBuffer

interface GameAgent {
    val id: GameProfileId
    fun reset()
    fun analyze(frame: FrameBuffer, prevFrame: FrameBuffer?): AgentDecision
}
