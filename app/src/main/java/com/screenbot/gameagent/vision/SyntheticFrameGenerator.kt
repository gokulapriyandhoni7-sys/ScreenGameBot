package com.screenbot.gameagent.vision

import com.screenbot.gameagent.model.NormRect
import kotlin.math.max
import kotlin.math.min

/**
 * Generates deterministic synthetic game frames for JVM unit tests and the in-app CV Simulator.
 */
object SyntheticFrameGenerator {

    fun createSolidFrame(width: Int = 180, height: Int = 320, argb: Int = 0xFF555555.toInt(), ts: Long = 1000L): FrameBuffer {
        val pixels = IntArray(width * height) { argb }
        return FrameBuffer(width, height, pixels, ts)
    }

    fun paintRect(frame: FrameBuffer, rect: NormRect, argb: Int) {
        val x0 = (rect.clampedLeft * (frame.width - 1)).toInt().coerceIn(0, frame.width - 1)
        val x1 = (rect.clampedRight * (frame.width - 1)).toInt().coerceIn(x0, frame.width - 1)
        val y0 = (rect.clampedTop * (frame.height - 1)).toInt().coerceIn(0, frame.height - 1)
        val y1 = (rect.clampedBottom * (frame.height - 1)).toInt().coerceIn(y0, frame.height - 1)
        for (y in y0..y1) {
            val row = y * frame.width
            for (x in x0..x1) {
                frame.pixels[row + x] = argb
            }
        }
    }

    fun paintStripedObstacle(
        frame: FrameBuffer,
        rect: NormRect,
        colorA: Int = 0xFFE53935.toInt(),
        colorB: Int = 0xFFFFFFFF.toInt(),
        stripeHeightPx: Int = 4
    ) {
        val x0 = (rect.clampedLeft * (frame.width - 1)).toInt().coerceIn(0, frame.width - 1)
        val x1 = (rect.clampedRight * (frame.width - 1)).toInt().coerceIn(x0, frame.width - 1)
        val y0 = (rect.clampedTop * (frame.height - 1)).toInt().coerceIn(0, frame.height - 1)
        val y1 = (rect.clampedBottom * (frame.height - 1)).toInt().coerceIn(y0, frame.height - 1)
        val stripe = max(1, stripeHeightPx)
        for (y in y0..y1) {
            val row = y * frame.width
            val useA = ((y - y0) / stripe) % 2 == 0
            val c = if (useA) colorA else colorB
            for (x in x0..x1) {
                frame.pixels[row + x] = c
            }
        }
    }

    fun subwayScenario(
        blockedCenterTall: Boolean = false,
        blockedCenterLow: Boolean = false,
        blockedLeftTall: Boolean = false,
        blockedRightTall: Boolean = false,
        ts: Long = 1000L
    ): FrameBuffer {
        val frame = createSolidFrame(180, 320, 0xFF6B655E.toInt(), ts)
        // Smooth sky
        paintRect(frame, NormRect(0f, 0f, 1f, 0.30f), 0xFF4FC3F7.toInt())
        if (blockedCenterTall) {
            paintStripedObstacle(frame, NormRect(0.40f, 0.40f, 0.60f, 0.68f), 0xFFFFB300.toInt(), 0xFF1E88E5.toInt(), 5)
        } else if (blockedCenterLow) {
            paintStripedObstacle(frame, NormRect(0.40f, 0.56f, 0.60f, 0.68f), 0xFFE53935.toInt(), 0xFFFFFFFF.toInt(), 3)
        }
        if (blockedLeftTall) {
            paintStripedObstacle(frame, NormRect(0.16f, 0.40f, 0.36f, 0.68f), 0xFFE65100.toInt(), 0xFFEEEEEE.toInt(), 5)
        }
        if (blockedRightTall) {
            paintStripedObstacle(frame, NormRect(0.64f, 0.40f, 0.84f, 0.68f), 0xFF2E7D32.toInt(), 0xFFFFFFFF.toInt(), 5)
        }
        return frame
    }

    fun templeTurnScenario(turnLeft: Boolean, ts: Long = 1000L): FrameBuffer {
        // Dark jungle sides + wall ahead
        val frame = createSolidFrame(180, 320, 0xFF1B3B1A.toInt(), ts)
        // Forward horizon wall with strong horizontal stripes
        paintStripedObstacle(frame, NormRect(0.32f, 0.33f, 0.68f, 0.48f), 0xFF2A2622.toInt(), 0xFF5D5348.toInt(), 4)
        // Bright stone path in the chosen turn wing
        val openWing = if (turnLeft) NormRect(0.02f, 0.41f, 0.30f, 0.63f) else NormRect(0.70f, 0.41f, 0.98f, 0.63f)
        paintRect(frame, openWing, 0xFFC8B89A.toInt())
        return frame
    }

    fun trafficScenario(
        centerBlocked: Boolean = true,
        leftBlocked: Boolean = false,
        rightBlocked: Boolean = true,
        ts: Long = 1000L
    ): FrameBuffer {
        // Smooth dark asphalt highway
        val frame = createSolidFrame(320, 180, 0xFF3A3D42.toInt(), ts)
        // Sky
        paintRect(frame, NormRect(0f, 0f, 1f, 0.35f), 0xFF81D4FA.toInt())
        if (centerBlocked) {
            paintStripedObstacle(frame, NormRect(0.45f, 0.45f, 0.55f, 0.65f), 0xFFD32F2F.toInt(), 0xFFECEFF1.toInt(), 3)
        }
        if (leftBlocked) {
            paintStripedObstacle(frame, NormRect(0.24f, 0.45f, 0.42f, 0.65f), 0xFF1976D2.toInt(), 0xFFFF1744.toInt(), 3)
        }
        if (rightBlocked) {
            paintStripedObstacle(frame, NormRect(0.58f, 0.45f, 0.78f, 0.65f), 0xFFF57C00.toInt(), 0xFFFF1744.toInt(), 3)
        }
        return frame
    }
}
