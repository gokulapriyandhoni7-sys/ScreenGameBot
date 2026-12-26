package com.screenbot.gameagent.data

import android.content.Context
import android.content.SharedPreferences
import com.screenbot.gameagent.agent.DefaultRulePresets
import com.screenbot.gameagent.model.CustomRuleProfile
import com.screenbot.gameagent.model.GameProfileId
import com.screenbot.gameagent.model.NormPoint
import com.screenbot.gameagent.model.NormRect
import com.screenbot.gameagent.model.RuleActionType
import com.screenbot.gameagent.model.RuleConditionType
import com.screenbot.gameagent.model.SubwaySurfersConfig
import com.screenbot.gameagent.model.TempleRunConfig
import com.screenbot.gameagent.model.TrafficRiderConfig
import com.screenbot.gameagent.model.VisionAiConfig
import com.screenbot.gameagent.model.VisionAiProvider
import com.screenbot.gameagent.model.VisionRule
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject

data class AppSettingsSnapshot(
    val selectedProfile: GameProfileId = GameProfileId.SUBWAY_SURFERS,
    val selectedCustomProfileId: String = DefaultRulePresets.presets.first().id,
    val autoSwitchByPackage: Boolean = true,
    val subwayConfig: SubwaySurfersConfig = SubwaySurfersConfig(),
    val templeConfig: TempleRunConfig = TempleRunConfig(),
    val trafficConfig: TrafficRiderConfig = TrafficRiderConfig(),
    val customProfiles: List<CustomRuleProfile> = DefaultRulePresets.presets,
    val visionAiConfig: VisionAiConfig = VisionAiConfig()
)

class SettingsRepository private constructor(context: Context) {

    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private val _settings = MutableStateFlow(loadSnapshot())
    val settings: StateFlow<AppSettingsSnapshot> = _settings.asStateFlow()

    fun current(): AppSettingsSnapshot = _settings.value

    fun setSelectedProfile(profileId: GameProfileId) {
        prefs.edit().putString(KEY_SELECTED_PROFILE, profileId.name).apply()
        _settings.value = _settings.value.copy(selectedProfile = profileId)
    }

    fun setSelectedCustomProfileId(id: String) {
        prefs.edit().putString(KEY_SELECTED_CUSTOM_ID, id).apply()
        _settings.value = _settings.value.copy(selectedCustomProfileId = id)
    }

    fun setAutoSwitchByPackage(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_AUTO_SWITCH, enabled).apply()
        _settings.value = _settings.value.copy(autoSwitchByPackage = enabled)
    }

    fun updateSubwayConfig(config: SubwaySurfersConfig) {
        val json = JSONObject()
            .put("sensitivity", config.sensitivity.toDouble())
            .put("lookaheadTop", config.lookaheadTop.toDouble())
            .put("lookaheadBottom", config.lookaheadBottom.toDouble())
            .put("actionCooldownMs", config.actionCooldownMs)
            .put("autoRestart", config.autoRestart)
        prefs.edit().putString(KEY_SUBWAY_CFG, json.toString()).apply()
        _settings.value = _settings.value.copy(subwayConfig = config)
    }

    fun updateTempleConfig(config: TempleRunConfig) {
        val json = JSONObject()
            .put("turnSensitivity", config.turnSensitivity.toDouble())
            .put("obstacleSensitivity", config.obstacleSensitivity.toDouble())
            .put("actionCooldownMs", config.actionCooldownMs)
        prefs.edit().putString(KEY_TEMPLE_CFG, json.toString()).apply()
        _settings.value = _settings.value.copy(templeConfig = config)
    }

    fun updateTrafficConfig(config: TrafficRiderConfig) {
        val json = JSONObject()
            .put("threatSensitivity", config.threatSensitivity.toDouble())
            .put("steerHoldMs", config.steerHoldMs)
            .put("throttleHoldMs", config.throttleHoldMs)
            .put("actionCooldownMs", config.actionCooldownMs)
            .put("autoThrottle", config.autoThrottle)
            .put("leftX", config.leftBtn.x.toDouble())
            .put("leftY", config.leftBtn.y.toDouble())
            .put("rightX", config.rightBtn.x.toDouble())
            .put("rightY", config.rightBtn.y.toDouble())
            .put("brakeX", config.brakeBtn.x.toDouble())
            .put("brakeY", config.brakeBtn.y.toDouble())
            .put("throttleX", config.throttleBtn.x.toDouble())
            .put("throttleY", config.throttleBtn.y.toDouble())
        prefs.edit().putString(KEY_TRAFFIC_CFG, json.toString()).apply()
        _settings.value = _settings.value.copy(trafficConfig = config)
    }

    fun saveCustomProfiles(profiles: List<CustomRuleProfile>) {
        val safeList = profiles.ifEmpty { DefaultRulePresets.presets }
        val arr = JSONArray()
        for (p in safeList) {
            val rulesArr = JSONArray()
            for (r in p.rules) {
                rulesArr.put(
                    JSONObject()
                        .put("id", r.id)
                        .put("name", r.name)
                        .put("enabled", r.enabled)
                        .put("left", r.roi.left.toDouble())
                        .put("top", r.roi.top.toDouble())
                        .put("right", r.roi.right.toDouble())
                        .put("bottom", r.roi.bottom.toDouble())
                        .put("condition", r.condition.name)
                        .put("colorHex", r.targetColorHex)
                        .put("tolerance", r.colorTolerance)
                        .put("threshold", r.threshold.toDouble())
                        .put("actionType", r.actionType.name)
                        .put("targetX", r.targetPoint.x.toDouble())
                        .put("targetY", r.targetPoint.y.toDouble())
                        .put("swipeEndX", r.swipeEndPoint.x.toDouble())
                        .put("swipeEndY", r.swipeEndPoint.y.toDouble())
                        .put("durationMs", r.durationMs)
                        .put("cooldownMs", r.cooldownMs)
                )
            }
            arr.put(
                JSONObject()
                    .put("id", p.id)
                    .put("name", p.name)
                    .put("targetPackage", p.targetPackage)
                    .put("rules", rulesArr)
            )
        }
        prefs.edit().putString(KEY_CUSTOM_PROFILES, arr.toString()).apply()
        val selectedId = if (safeList.any { it.id == _settings.value.selectedCustomProfileId }) {
            _settings.value.selectedCustomProfileId
        } else {
            safeList.first().id
        }
        prefs.edit().putString(KEY_SELECTED_CUSTOM_ID, selectedId).apply()
        _settings.value = _settings.value.copy(
            customProfiles = safeList,
            selectedCustomProfileId = selectedId
        )
    }

    fun updateVisionAiConfig(config: VisionAiConfig) {
        val json = JSONObject()
            .put("provider", config.provider.name)
            .put("endpointUrl", config.endpointUrl)
            .put("modelName", config.modelName)
            .put("apiKey", config.apiKey)
            .put("intervalMs", config.intervalMs)
            .put("gameHint", config.gameHint)
        prefs.edit().putString(KEY_VISION_AI_CFG, json.toString()).apply()
        _settings.value = _settings.value.copy(visionAiConfig = config)
    }

    private fun loadSnapshot(): AppSettingsSnapshot {
        val profile = runCatching {
            GameProfileId.valueOf(prefs.getString(KEY_SELECTED_PROFILE, GameProfileId.SUBWAY_SURFERS.name)!!)
        }.getOrDefault(GameProfileId.SUBWAY_SURFERS)

        val customList = parseCustomProfiles(prefs.getString(KEY_CUSTOM_PROFILES, null))
        val customId = prefs.getString(KEY_SELECTED_CUSTOM_ID, customList.first().id) ?: customList.first().id

        return AppSettingsSnapshot(
            selectedProfile = profile,
            selectedCustomProfileId = if (customList.any { it.id == customId }) customId else customList.first().id,
            autoSwitchByPackage = prefs.getBoolean(KEY_AUTO_SWITCH, true),
            subwayConfig = parseSubwayConfig(prefs.getString(KEY_SUBWAY_CFG, null)),
            templeConfig = parseTempleConfig(prefs.getString(KEY_TEMPLE_CFG, null)),
            trafficConfig = parseTrafficConfig(prefs.getString(KEY_TRAFFIC_CFG, null)),
            customProfiles = customList,
            visionAiConfig = parseVisionAiConfig(prefs.getString(KEY_VISION_AI_CFG, null))
        )
    }

    private fun parseSubwayConfig(raw: String?): SubwaySurfersConfig {
        if (raw.isNullOrBlank()) return SubwaySurfersConfig()
        return runCatching {
            val j = JSONObject(raw)
            SubwaySurfersConfig(
                sensitivity = j.optDouble("sensitivity", 0.55).toFloat(),
                lookaheadTop = j.optDouble("lookaheadTop", 0.40).toFloat(),
                lookaheadBottom = j.optDouble("lookaheadBottom", 0.70).toFloat(),
                actionCooldownMs = j.optLong("actionCooldownMs", 240L),
                autoRestart = j.optBoolean("autoRestart", false)
            )
        }.getOrDefault(SubwaySurfersConfig())
    }

    private fun parseTempleConfig(raw: String?): TempleRunConfig {
        if (raw.isNullOrBlank()) return TempleRunConfig()
        return runCatching {
            val j = JSONObject(raw)
            TempleRunConfig(
                turnSensitivity = j.optDouble("turnSensitivity", 0.55).toFloat(),
                obstacleSensitivity = j.optDouble("obstacleSensitivity", 0.55).toFloat(),
                actionCooldownMs = j.optLong("actionCooldownMs", 280L)
            )
        }.getOrDefault(TempleRunConfig())
    }

    private fun parseTrafficConfig(raw: String?): TrafficRiderConfig {
        if (raw.isNullOrBlank()) return TrafficRiderConfig()
        return runCatching {
            val j = JSONObject(raw)
            TrafficRiderConfig(
                threatSensitivity = j.optDouble("threatSensitivity", 0.52).toFloat(),
                steerHoldMs = j.optLong("steerHoldMs", 200L),
                throttleHoldMs = j.optLong("throttleHoldMs", 220L),
                actionCooldownMs = j.optLong("actionCooldownMs", 170L),
                autoThrottle = j.optBoolean("autoThrottle", true),
                leftBtn = NormPoint(j.optDouble("leftX", 0.11).toFloat(), j.optDouble("leftY", 0.79).toFloat()),
                rightBtn = NormPoint(j.optDouble("rightX", 0.24).toFloat(), j.optDouble("rightY", 0.79).toFloat()),
                brakeBtn = NormPoint(j.optDouble("brakeX", 0.76).toFloat(), j.optDouble("brakeY", 0.79).toFloat()),
                throttleBtn = NormPoint(j.optDouble("throttleX", 0.89).toFloat(), j.optDouble("throttleY", 0.79).toFloat())
            )
        }.getOrDefault(TrafficRiderConfig())
    }

    private fun parseCustomProfiles(raw: String?): List<CustomRuleProfile> {
        if (raw.isNullOrBlank()) return DefaultRulePresets.presets
        return runCatching {
            val arr = JSONArray(raw)
            val result = mutableListOf<CustomRuleProfile>()
            for (i in 0 until arr.length()) {
                val p = arr.getJSONObject(i)
                val rArr = p.optJSONArray("rules") ?: JSONArray()
                val rules = mutableListOf<VisionRule>()
                for (k in 0 until rArr.length()) {
                    val r = rArr.getJSONObject(k)
                    rules.add(
                        VisionRule(
                            id = r.optString("id", "rule_$k"),
                            name = r.optString("name", "Rule ${k + 1}"),
                            enabled = r.optBoolean("enabled", true),
                            roi = NormRect(
                                r.optDouble("left", 0.35).toFloat(),
                                r.optDouble("top", 0.45).toFloat(),
                                r.optDouble("right", 0.65).toFloat(),
                                r.optDouble("bottom", 0.60).toFloat()
                            ),
                            condition = runCatching {
                                RuleConditionType.valueOf(r.optString("condition", RuleConditionType.HIGH_CONTRAST_EDGE.name))
                            }.getOrDefault(RuleConditionType.HIGH_CONTRAST_EDGE),
                            targetColorHex = r.optString("colorHex", "#111111"),
                            colorTolerance = r.optInt("tolerance", 45),
                            threshold = r.optDouble("threshold", 0.45).toFloat(),
                            actionType = runCatching {
                                RuleActionType.valueOf(r.optString("actionType", RuleActionType.TAP_ROI_CENTER.name))
                            }.getOrDefault(RuleActionType.TAP_ROI_CENTER),
                            targetPoint = NormPoint(
                                r.optDouble("targetX", 0.5).toFloat(),
                                r.optDouble("targetY", 0.75).toFloat()
                            ),
                            swipeEndPoint = NormPoint(
                                r.optDouble("swipeEndX", 0.5).toFloat(),
                                r.optDouble("swipeEndY", 0.45).toFloat()
                            ),
                            durationMs = r.optLong("durationMs", 60L),
                            cooldownMs = r.optLong("cooldownMs", 250L)
                        )
                    )
                }
                result.add(
                    CustomRuleProfile(
                        id = p.optString("id", "custom_$i"),
                        name = p.optString("name", "Custom ${i + 1}"),
                        targetPackage = p.optString("targetPackage", ""),
                        rules = rules
                    )
                )
            }
            result.ifEmpty { DefaultRulePresets.presets }
        }.getOrDefault(DefaultRulePresets.presets)
    }

    private fun parseVisionAiConfig(raw: String?): VisionAiConfig {
        if (raw.isNullOrBlank()) return VisionAiConfig()
        return runCatching {
            val j = JSONObject(raw)
            val provider = runCatching {
                VisionAiProvider.valueOf(j.optString("provider", VisionAiProvider.GEMINI.name))
            }.getOrDefault(VisionAiProvider.GEMINI)
            VisionAiConfig(
                provider = provider,
                endpointUrl = j.optString("endpointUrl", provider.defaultEndpoint),
                modelName = j.optString("modelName", provider.defaultModel),
                apiKey = j.optString("apiKey", ""),
                intervalMs = j.optLong("intervalMs", 1600L),
                gameHint = j.optString("gameHint", "Single-player puzzle or turn-based game")
            )
        }.getOrDefault(VisionAiConfig())
    }

    companion object {
        private const val PREFS_NAME = "screen_agent_prefs"
        private const val KEY_SELECTED_PROFILE = "selected_profile"
        private const val KEY_SELECTED_CUSTOM_ID = "selected_custom_id"
        private const val KEY_AUTO_SWITCH = "auto_switch_pkg"
        private const val KEY_SUBWAY_CFG = "subway_cfg"
        private const val KEY_TEMPLE_CFG = "temple_cfg"
        private const val KEY_TRAFFIC_CFG = "traffic_cfg"
        private const val KEY_CUSTOM_PROFILES = "custom_profiles"
        private const val KEY_VISION_AI_CFG = "vision_ai_cfg"

        @Volatile
        private var instance: SettingsRepository? = null

        fun get(context: Context): SettingsRepository {
            return instance ?: synchronized(this) {
                instance ?: SettingsRepository(context).also { instance = it }
            }
        }
    }
}
