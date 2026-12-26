package com.screenbot.gameagent.service

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.Intent
import android.graphics.Path
import android.view.accessibility.AccessibilityEvent
import com.screenbot.gameagent.data.SettingsRepository
import com.screenbot.gameagent.model.BotAction
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.min

class GameAccessibilityService : AccessibilityService() {

    private val gestureInFlight = AtomicBoolean(false)
    private val gestureStartedAtMs = AtomicLong(0L)

    override fun onServiceConnected() {
        super.onServiceConnected()
        AgentController.attachAccessibility(this)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event?.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return
        val pkg = event.packageName?.toString()?.trim().orEmpty()
        if (pkg.isEmpty() || pkg == "com.android.systemui") return
        AgentController.onForegroundPackageChanged(
            packageName = pkg,
            ownPackage = packageName,
            repo = SettingsRepository.get(applicationContext)
        )
    }

    override fun onInterrupt() {
        AgentController.setPlaying(false, "Accessibility interrupted")
    }

    override fun onUnbind(intent: Intent?): Boolean {
        AgentController.attachAccessibility(null)
        AgentController.setPlaying(false, "Accessibility disconnected")
        return super.onUnbind(intent)
    }

    fun dispatchBotAction(
        action: BotAction,
        screenWidth: Int,
        screenHeight: Int
    ): Boolean {
        if (action is BotAction.NoOp) return false
        if (screenWidth <= 10 || screenHeight <= 10) return false

        val now = System.currentTimeMillis()
        // Safety release in case an OS gesture callback was dropped
        if (gestureInFlight.get() && (now - gestureStartedAtMs.get()) > 2500L) {
            gestureInFlight.set(false)
        }
        if (!gestureInFlight.compareAndSet(false, true)) {
            return false
        }
        gestureStartedAtMs.set(now)

        val builder = GestureDescription.Builder()

        when (action) {
            is BotAction.Tap -> {
                val px = toPxX(action.x, screenWidth)
                val py = toPxY(action.y, screenHeight)
                val path = Path().apply { moveTo(px, py) }
                builder.addStroke(GestureDescription.StrokeDescription(path, 0L, action.durationMs.coerceIn(25L, 500L)))
            }

            is BotAction.Hold -> {
                val px = toPxX(action.x, screenWidth)
                val py = toPxY(action.y, screenHeight)
                val path = Path().apply { moveTo(px, py) }
                builder.addStroke(GestureDescription.StrokeDescription(path, 0L, action.durationMs.coerceIn(80L, 3000L)))
            }

            is BotAction.Swipe -> {
                val x1 = toPxX(action.x1, screenWidth)
                val y1 = toPxY(action.y1, screenHeight)
                val x2 = toPxX(action.x2, screenWidth)
                val y2 = toPxY(action.y2, screenHeight)
                val path = Path().apply {
                    moveTo(x1, y1)
                    lineTo(x2, y2)
                }
                builder.addStroke(GestureDescription.StrokeDescription(path, 0L, action.durationMs.coerceIn(60L, 1500L)))
            }

            is BotAction.MultiStroke -> {
                val maxStrokes = min(action.strokes.size, GestureDescription.getMaxStrokeCount())
                if (maxStrokes == 0) {
                    gestureInFlight.set(false)
                    return false
                }
                for (i in 0 until maxStrokes) {
                    val s = action.strokes[i]
                    val x1 = toPxX(s.x1, screenWidth)
                    val y1 = toPxY(s.y1, screenHeight)
                    val x2 = toPxX(s.x2, screenWidth)
                    val y2 = toPxY(s.y2, screenHeight)
                    val path = Path().apply {
                        moveTo(x1, y1)
                        if (x1 != x2 || y1 != y2) {
                            lineTo(x2, y2)
                        }
                    }
                    builder.addStroke(GestureDescription.StrokeDescription(path, 0L, s.durationMs.coerceIn(30L, 3000L)))
                }
            }

            is BotAction.NoOp -> {
                gestureInFlight.set(false)
                return false
            }
        }

        val accepted = dispatchGesture(
            builder.build(),
            object : GestureResultCallback() {
                override fun onCompleted(gestureDescription: GestureDescription?) {
                    gestureInFlight.set(false)
                }

                override fun onCancelled(gestureDescription: GestureDescription?) {
                    gestureInFlight.set(false)
                }
            },
            null
        )

        if (!accepted) {
            gestureInFlight.set(false)
        }
        return accepted
    }

    private fun toPxX(normX: Float, width: Int): Float =
        (normX.coerceIn(0f, 1f) * (width - 2)).coerceIn(1f, (width - 1).toFloat())

    private fun toPxY(normY: Float, height: Int): Float =
        (normY.coerceIn(0f, 1f) * (height - 2)).coerceIn(1f, (height - 1).toFloat())
}
