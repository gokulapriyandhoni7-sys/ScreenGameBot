package com.screenbot.gameagent.agent

import com.screenbot.gameagent.model.AgentDecision
import com.screenbot.gameagent.model.BotAction
import com.screenbot.gameagent.model.DebugArrow
import com.screenbot.gameagent.model.DebugBox
import com.screenbot.gameagent.model.DebugSeverity
import com.screenbot.gameagent.model.NormRect
import com.screenbot.gameagent.model.VisionAiConfig
import com.screenbot.gameagent.model.VisionAiProvider
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL

/**
 * Pure protocol serializer & parser for Multimodal Vision AI (Gemini & OpenAI-compatible APIs).
 * Kept Android-free so it can be thoroughly unit-tested on JVM.
 */
object VisionAiProtocol {

    fun buildSystemPrompt(gameHint: String): String {
        val safeHint = gameHint.ifBlank { "Single-player puzzle or turn-based game" }
        return """
            You are ScreenAgent, an autonomous controller for SINGLE-PLAYER and OFFLINE mobile games.
            Policy boundary: Do NOT assist with or output moves for competitive online multiplayer games (such as Chess.com or Lichess).
            Target game context: $safeHint
            
            Look at the screenshot and choose the next touch gesture using normalized coordinates (0.0 to 1.0, where (0,0) is top-left and (1,1) is bottom-right).
            Respond with ONLY valid JSON (no markdown fences) matching one of these shapes:
            1) {"action":"tap","x":0.5,"y":0.6,"duration_ms":60,"wait_ms":1000,"thought":"Tap button"}
            2) {"action":"hold","x":0.5,"y":0.6,"duration_ms":350,"wait_ms":1000,"thought":"Hold control"}
            3) {"action":"swipe","x1":0.7,"y1":0.5,"x2":0.3,"y2":0.5,"duration_ms":180,"wait_ms":1000,"thought":"Swipe left"}
            4) {"action":"wait","wait_ms":1500,"thought":"Animation playing"}
        """.trimIndent()
    }

    fun buildGeminiRequestJson(base64Jpeg: String, gameHint: String): String {
        val inlineData = JSONObject()
            .put("mime_type", "image/jpeg")
            .put("data", base64Jpeg)

        val parts = JSONArray()
            .put(JSONObject().put("text", buildSystemPrompt(gameHint)))
            .put(JSONObject().put("inline_data", inlineData))

        val contents = JSONArray()
            .put(JSONObject().put("role", "user").put("parts", parts))

        val generationConfig = JSONObject()
            .put("temperature", 0.2)
            .put("maxOutputTokens", 256)
            .put("responseMimeType", "application/json")

        return JSONObject()
            .put("contents", contents)
            .put("generationConfig", generationConfig)
            .toString()
    }

    fun buildOpenAiRequestJson(modelName: String, base64Jpeg: String, gameHint: String): String {
        val contentArray = JSONArray()
            .put(JSONObject().put("type", "text").put("text", buildSystemPrompt(gameHint)))
            .put(
                JSONObject()
                    .put("type", "image_url")
                    .put("image_url", JSONObject().put("url", "data:image/jpeg;base64,$base64Jpeg"))
            )

        val messages = JSONArray()
            .put(JSONObject().put("role", "user").put("content", contentArray))

        return JSONObject()
            .put("model", modelName)
            .put("temperature", 0.2)
            .put("max_tokens", 256)
            .put("messages", messages)
            .toString()
    }

    fun extractModelText(provider: VisionAiProvider, rawHttpBody: String): String {
        val root = JSONObject(rawHttpBody)
        return when (provider) {
            VisionAiProvider.GEMINI -> {
                val candidates = root.getJSONArray("candidates")
                val content = candidates.getJSONObject(0).getJSONObject("content")
                val parts = content.getJSONArray("parts")
                parts.getJSONObject(0).getString("text")
            }

            VisionAiProvider.OPENAI_COMPATIBLE -> {
                val choices = root.getJSONArray("choices")
                choices.getJSONObject(0)
                    .getJSONObject("message")
                    .getString("content")
            }
        }
    }

    fun parseDecisionFromText(modelText: String): AgentDecision {
        val cleanJson = extractJsonObject(modelText)
        val obj = JSONObject(cleanJson)
        val actionType = obj.optString("action", "wait").lowercase().trim()
        val thought = obj.optString("thought", actionType)
        val waitMs = obj.optLong("wait_ms", 1200L).coerceIn(300L, 10_000L)

        return when (actionType) {
            "tap" -> {
                val x = obj.optDouble("x", 0.5).toFloat().coerceIn(0f, 1f)
                val y = obj.optDouble("y", 0.5).toFloat().coerceIn(0f, 1f)
                val dur = obj.optLong("duration_ms", 60L).coerceIn(30L, 600L)
                AgentDecision(
                    action = BotAction.Tap(x, y, dur, "AI Tap"),
                    debugBoxes = listOf(
                        DebugBox(
                            NormRect(x - 0.04f, y - 0.04f, x + 0.04f, y + 0.04f),
                            "AI Tap",
                            1f,
                            DebugSeverity.ACTION
                        )
                    ),
                    statusSummary = thought,
                    waitHintMs = waitMs
                )
            }

            "hold" -> {
                val x = obj.optDouble("x", 0.5).toFloat().coerceIn(0f, 1f)
                val y = obj.optDouble("y", 0.5).toFloat().coerceIn(0f, 1f)
                val dur = obj.optLong("duration_ms", 350L).coerceIn(100L, 3000L)
                AgentDecision(
                    action = BotAction.Hold(x, y, dur, "AI Hold"),
                    debugBoxes = listOf(
                        DebugBox(
                            NormRect(x - 0.04f, y - 0.04f, x + 0.04f, y + 0.04f),
                            "AI Hold",
                            1f,
                            DebugSeverity.ACTION
                        )
                    ),
                    statusSummary = thought,
                    waitHintMs = waitMs
                )
            }

            "swipe" -> {
                val x1 = obj.optDouble("x1", 0.5).toFloat().coerceIn(0f, 1f)
                val y1 = obj.optDouble("y1", 0.5).toFloat().coerceIn(0f, 1f)
                val x2 = obj.optDouble("x2", 0.5).toFloat().coerceIn(0f, 1f)
                val y2 = obj.optDouble("y2", 0.5).toFloat().coerceIn(0f, 1f)
                val dur = obj.optLong("duration_ms", 180L).coerceIn(60L, 1200L)
                AgentDecision(
                    action = BotAction.Swipe(x1, y1, x2, y2, dur, "AI Swipe"),
                    debugArrows = listOf(DebugArrow(x1, y1, x2, y2, "AI")),
                    statusSummary = thought,
                    waitHintMs = waitMs
                )
            }

            else -> AgentDecision(
                action = BotAction.NoOp("AI Wait"),
                statusSummary = thought,
                waitHintMs = waitMs
            )
        }
    }

    internal fun extractJsonObject(raw: String): String {
        val trimmed = raw.trim()
            .removePrefix("```json")
            .removePrefix("```")
            .removeSuffix("```")
            .trim()
        val start = trimmed.indexOf('{')
        val end = trimmed.lastIndexOf('}')
        if (start >= 0 && end > start) {
            return trimmed.substring(start, end + 1)
        }
        return trimmed
    }
}

class VisionLlmClient {
    fun queryNextAction(config: VisionAiConfig, base64Jpeg: String): AgentDecision {
        if (config.apiKey.isBlank()) {
            return AgentDecision(
                action = BotAction.NoOp("Missing API Key"),
                statusSummary = "Configure API key in Profiles -> Vision AI",
                waitHintMs = 2000L
            )
        }

        val (targetUrl, bodyJson, authHeader) = when (config.provider) {
            VisionAiProvider.GEMINI -> {
                val base = config.endpointUrl.trimEnd('/')
                val url = "$base/${config.modelName}:generateContent?key=${config.apiKey.trim()}"
                Triple(url, VisionAiProtocol.buildGeminiRequestJson(base64Jpeg, config.gameHint), null)
            }

            VisionAiProvider.OPENAI_COMPATIBLE -> {
                Triple(
                    config.endpointUrl.trim(),
                    VisionAiProtocol.buildOpenAiRequestJson(config.modelName, base64Jpeg, config.gameHint),
                    "Bearer ${config.apiKey.trim()}"
                )
            }
        }

        val conn = (URL(targetUrl).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 8000
            readTimeout = 15000
            doOutput = true
            setRequestProperty("Content-Type", "application/json")
            if (authHeader != null) {
                setRequestProperty("Authorization", authHeader)
            }
        }

        return try {
            OutputStreamWriter(conn.outputStream, Charsets.UTF_8).use { writer ->
                writer.write(bodyJson)
            }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val responseText = stream?.let {
                BufferedReader(InputStreamReader(it, Charsets.UTF_8)).use { br -> br.readText() }
            }.orEmpty()

            if (code !in 200..299) {
                AgentDecision(
                    action = BotAction.NoOp("HTTP $code"),
                    statusSummary = "Vision API error HTTP $code",
                    waitHintMs = 2500L
                )
            } else {
                val text = VisionAiProtocol.extractModelText(config.provider, responseText)
                VisionAiProtocol.parseDecisionFromText(text)
            }
        } catch (e: Exception) {
            AgentDecision(
                action = BotAction.NoOp("Network error"),
                statusSummary = "Vision API failed: ${e.message ?: "unknown"}",
                waitHintMs = 2500L
            )
        } finally {
            conn.disconnect()
        }
    }
}
