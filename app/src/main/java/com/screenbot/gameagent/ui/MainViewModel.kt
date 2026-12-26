package com.screenbot.gameagent.ui

import android.app.Application
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import androidx.lifecycle.AndroidViewModel
import com.screenbot.gameagent.agent.CustomRulesAgent
import com.screenbot.gameagent.agent.DefaultRulePresets
import com.screenbot.gameagent.agent.SubwaySurfersAgent
import com.screenbot.gameagent.agent.TempleRunAgent
import com.screenbot.gameagent.agent.TrafficRiderAgent
import com.screenbot.gameagent.data.AppSettingsSnapshot
import com.screenbot.gameagent.data.SettingsRepository
import com.screenbot.gameagent.model.AgentDecision
import com.screenbot.gameagent.model.BotRuntimeState
import com.screenbot.gameagent.model.CustomRuleProfile
import com.screenbot.gameagent.model.DebugSeverity
import com.screenbot.gameagent.model.GameProfileId
import com.screenbot.gameagent.model.NormRect
import com.screenbot.gameagent.model.SubwaySurfersConfig
import com.screenbot.gameagent.model.TempleRunConfig
import com.screenbot.gameagent.model.TrafficRiderConfig
import com.screenbot.gameagent.model.VisionAiConfig
import com.screenbot.gameagent.model.VisionRule
import com.screenbot.gameagent.service.AgentController
import com.screenbot.gameagent.vision.FrameBuffer
import com.screenbot.gameagent.vision.SyntheticFrameGenerator
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.UUID
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

data class SimScenarioResult(
    val title: String,
    val subtitle: String,
    val decision: AgentDecision,
    val latencyUs: Long,
    val previewBitmap: Bitmap
)

class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val repo = SettingsRepository.get(application)

    val runtimeState: StateFlow<BotRuntimeState> = AgentController.state
    val settings: StateFlow<AppSettingsSnapshot> = repo.settings

    private val _simResults = MutableStateFlow<List<SimScenarioResult>>(emptyList())
    val simResults: StateFlow<List<SimScenarioResult>> = _simResults.asStateFlow()

    init {
        val snap = repo.current()
        AgentController.setActiveProfile(snap.selectedProfile, snap.selectedCustomProfileId)
    }

    fun selectProfile(profileId: GameProfileId) {
        repo.setSelectedProfile(profileId)
        AgentController.setActiveProfile(profileId)
    }

    fun selectCustomProfile(customProfileId: String) {
        repo.setSelectedCustomProfileId(customProfileId)
        repo.setSelectedProfile(GameProfileId.CUSTOM_RULES)
        AgentController.setActiveProfile(GameProfileId.CUSTOM_RULES, customProfileId)
    }

    fun setAutoSwitchByPackage(enabled: Boolean) {
        repo.setAutoSwitchByPackage(enabled)
    }

    fun updateSubwayConfig(config: SubwaySurfersConfig) {
        repo.updateSubwayConfig(config)
    }

    fun updateTempleConfig(config: TempleRunConfig) {
        repo.updateTempleConfig(config)
    }

    fun updateTrafficConfig(config: TrafficRiderConfig) {
        repo.updateTrafficConfig(config)
    }

    fun updateVisionAiConfig(config: VisionAiConfig) {
        repo.updateVisionAiConfig(config)
    }

    fun addCustomProfile(name: String, packageName: String) {
        val newProfile = CustomRuleProfile(
            id = "custom_${UUID.randomUUID().toString().take(8)}",
            name = name.ifBlank { "Custom Game" },
            targetPackage = packageName.trim(),
            rules = listOf(
                VisionRule(
                    id = "rule_${UUID.randomUUID().toString().take(6)}",
                    name = "Tap Zone 1",
                    roi = NormRect(0.35f, 0.50f, 0.65f, 0.65f)
                )
            )
        )
        val updated = repo.current().customProfiles + newProfile
        repo.saveCustomProfiles(updated)
        selectCustomProfile(newProfile.id)
    }

    fun updateCustomProfile(updatedProfile: CustomRuleProfile) {
        val updated = repo.current().customProfiles.map {
            if (it.id == updatedProfile.id) updatedProfile else it
        }
        repo.saveCustomProfiles(updated)
    }

    fun deleteCustomProfile(profileId: String) {
        val currentList = repo.current().customProfiles
        if (currentList.size <= 1) return
        val updated = currentList.filterNot { it.id == profileId }
        repo.saveCustomProfiles(updated)
        val nextId = repo.current().selectedCustomProfileId
        AgentController.setActiveProfile(GameProfileId.CUSTOM_RULES, nextId)
    }

    fun isPackageInstalled(pkg: String): Boolean {
        val pm = getApplication<Application>().packageManager
        return pm.getLaunchIntentForPackage(pkg) != null
    }

    fun launchGamePackage(packages: List<String>): Boolean {
        val ctx = getApplication<Application>()
        val pm = ctx.packageManager
        for (pkg in packages) {
            val intent = pm.getLaunchIntentForPackage(pkg)
            if (intent != null) {
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                ctx.startActivity(intent)
                return true
            }
        }
        return false
    }

    fun runCvSimulator() {
        val snap = repo.current()
        val scenarios = mutableListOf<SimScenarioResult>()

        // 1. Subway Surfers: Tall Train in Center -> Dodge Left or Right
        run {
            val agent = SubwaySurfersAgent(snap.subwayConfig)
            val frame = SyntheticFrameGenerator.subwayScenario(blockedCenterTall = true, blockedRightTall = true)
            val t0 = System.nanoTime()
            val decision = agent.analyze(frame, null)
            val us = (System.nanoTime() - t0) / 1000L
            scenarios.add(
                SimScenarioResult(
                    title = "Subway Surfers: Tall Train Ahead",
                    subtitle = "Center & Right blocked -> should dodge Left",
                    decision = decision,
                    latencyUs = us,
                    previewBitmap = renderAnnotatedFrame(frame, decision)
                )
            )
        }

        // 2. Subway Surfers: Low Hurdle in Center -> Jump
        run {
            val agent = SubwaySurfersAgent(snap.subwayConfig)
            val frame = SyntheticFrameGenerator.subwayScenario(blockedCenterLow = true)
            val t0 = System.nanoTime()
            val decision = agent.analyze(frame, null)
            val us = (System.nanoTime() - t0) / 1000L
            scenarios.add(
                SimScenarioResult(
                    title = "Subway Surfers: Low Hurdle",
                    subtitle = "Low barrier in active lane -> should Jump",
                    decision = decision,
                    latencyUs = us,
                    previewBitmap = renderAnnotatedFrame(frame, decision)
                )
            )
        }

        // 3. Temple Run: 90-degree Left Turn
        run {
            val agent = TempleRunAgent(snap.templeConfig)
            val frame = SyntheticFrameGenerator.templeTurnScenario(turnLeft = true)
            val t0 = System.nanoTime()
            val decision = agent.analyze(frame, null)
            val us = (System.nanoTime() - t0) / 1000L
            scenarios.add(
                SimScenarioResult(
                    title = "Temple Run: 90° Left Turn",
                    subtitle = "Horizon closed, left stone corridor open -> Turn Left",
                    decision = decision,
                    latencyUs = us,
                    previewBitmap = renderAnnotatedFrame(frame, decision)
                )
            )
        }

        // 4. Traffic Rider: Vehicle Ahead -> Steer Left
        run {
            val agent = TrafficRiderAgent(snap.trafficConfig)
            val frame = SyntheticFrameGenerator.trafficScenario(centerBlocked = true, leftBlocked = false, rightBlocked = true)
            val t0 = System.nanoTime()
            val decision = agent.analyze(frame, null)
            val us = (System.nanoTime() - t0) / 1000L
            scenarios.add(
                SimScenarioResult(
                    title = "Traffic Rider: Highway Dodge",
                    subtitle = "Center & Right occupied, Left open -> Steer Left",
                    decision = decision,
                    latencyUs = us,
                    previewBitmap = renderAnnotatedFrame(frame, decision)
                )
            )
        }

        // 5. Custom Rules: 4-Column Dark Tile Tapper
        run {
            val preset = DefaultRulePresets.presets.first()
            val agent = CustomRulesAgent(preset)
            val frame = SyntheticFrameGenerator.createSolidFrame(180, 320, 0xFFFAFAFA.toInt())
            SyntheticFrameGenerator.paintRect(frame, NormRect(0.51f, 0.56f, 0.74f, 0.74f), 0xFF141414.toInt())
            val t0 = System.nanoTime()
            val decision = agent.analyze(frame, null)
            val us = (System.nanoTime() - t0) / 1000L
            scenarios.add(
                SimScenarioResult(
                    title = "Custom Rules: 4-Col Tile Match",
                    subtitle = "Dark tile detected in Col 3 -> Tap Col 3",
                    decision = decision,
                    latencyUs = us,
                    previewBitmap = renderAnnotatedFrame(frame, decision)
                )
            )
        }

        _simResults.value = scenarios
    }

    private fun renderAnnotatedFrame(frame: FrameBuffer, decision: AgentDecision): Bitmap {
        val bmp = Bitmap.createBitmap(frame.pixels, frame.width, frame.height, Bitmap.Config.ARGB_8888)
            .copy(Bitmap.Config.ARGB_8888, true)
        val canvas = Canvas(bmp)
        val w = bmp.width.toFloat()
        val h = bmp.height.toFloat()

        val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 2.2f
        }
        val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
        }
        val arrowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFF38BDF8.toInt()
            style = Paint.Style.STROKE
            strokeWidth = 3.5f
            strokeCap = Paint.Cap.ROUND
        }
        val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 11f
            setShadowLayer(2f, 1f, 1f, Color.BLACK)
        }

        for (box in decision.debugBoxes) {
            val c = when (box.severity) {
                DebugSeverity.SAFE -> 0xFF10B981.toInt()
                DebugSeverity.CAUTION -> 0xFFF59E0B.toInt()
                DebugSeverity.DANGER -> 0xFFEF4444.toInt()
                DebugSeverity.ACTION -> 0xFF38BDF8.toInt()
            }
            strokePaint.color = c
            fillPaint.color = (c and 0x00FFFFFF) or 0x33000000
            val rect = RectF(
                box.rect.clampedLeft * w,
                box.rect.clampedTop * h,
                box.rect.clampedRight * w,
                box.rect.clampedBottom * h
            )
            canvas.drawRect(rect, fillPaint)
            canvas.drawRect(rect, strokePaint)
            canvas.drawText(box.label, rect.left + 2f, rect.top + 11f, textPaint)
        }

        for (arrow in decision.debugArrows) {
            val x1 = arrow.x1 * w
            val y1 = arrow.y1 * h
            val x2 = arrow.x2 * w
            val y2 = arrow.y2 * h
            canvas.drawLine(x1, y1, x2, y2, arrowPaint)
            val angle = atan2((y2 - y1).toDouble(), (x2 - x1).toDouble())
            val headLen = 10.0
            canvas.drawLine(
                x2,
                y2,
                (x2 - headLen * cos(angle - Math.PI / 6)).toFloat(),
                (y2 - headLen * sin(angle - Math.PI / 6)).toFloat(),
                arrowPaint
            )
            canvas.drawLine(
                x2,
                y2,
                (x2 - headLen * cos(angle + Math.PI / 6)).toFloat(),
                (y2 - headLen * sin(angle + Math.PI / 6)).toFloat(),
                arrowPaint
            )
        }

        return bmp
    }
}
