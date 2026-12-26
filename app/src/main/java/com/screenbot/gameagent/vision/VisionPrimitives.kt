package com.screenbot.gameagent.vision

import com.screenbot.gameagent.model.NormRect
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * Lightweight ARGB pixel buffer (0xAARRGGBB) safe for both Android runtime and JVM unit tests.
 */
data class FrameBuffer(
    val width: Int,
    val height: Int,
    val pixels: IntArray,
    val timestampMs: Long,
    val deviceScreenWidth: Int = width,
    val deviceScreenHeight: Int = height
) {
    init {
        require(width > 0 && height > 0) { "Frame dimensions must be positive" }
        require(pixels.size >= width * height) { "Pixel buffer too small for ${width}x${height}" }
    }
}

data class RoiStats(
    val sampleCount: Int,
    val meanLuminance: Float,
    val luminanceStdDev: Float,
    val edgeDensity: Float,
    val horizontalEdgeDensity: Float,
    val meanSaturation: Float,
    val warmTailLightRatio: Float,
    val meanRed: Float,
    val meanGreen: Float,
    val meanBlue: Float
)

object VisionPrimitives {

    fun parseHexColor(hex: String, fallback: Int = 0xFF000000.toInt()): Int {
        val clean = hex.trim().removePrefix("#")
        return try {
            when (clean.length) {
                6 -> (0xFF shl 24) or clean.toInt(16)
                8 -> clean.toLong(16).toInt()
                else -> fallback
            }
        } catch (_: NumberFormatException) {
            fallback
        }
    }

    fun luminance(argb: Int): Float {
        val r = (argb ushr 16) and 0xFF
        val g = (argb ushr 8) and 0xFF
        val b = argb and 0xFF
        return (0.299f * r + 0.587f * g + 0.114f * b) / 255f
    }

    fun sampleRoiStats(
        frame: FrameBuffer,
        roi: NormRect,
        stride: Int = 2
    ): RoiStats {
        val xStart = (roi.clampedLeft * (frame.width - 1)).toInt().coerceIn(1, max(1, frame.width - 2))
        val xEnd = (roi.clampedRight * (frame.width - 1)).toInt().coerceIn(xStart, max(xStart, frame.width - 2))
        val yStart = (roi.clampedTop * (frame.height - 1)).toInt().coerceIn(1, max(1, frame.height - 2))
        val yEnd = (roi.clampedBottom * (frame.height - 1)).toInt().coerceIn(yStart, max(yStart, frame.height - 2))

        val step = max(1, stride)
        val pixels = frame.pixels
        val w = frame.width

        var count = 0
        var sumL = 0.0
        var sumL2 = 0.0
        var sumEdge = 0.0
        var sumHorizEdge = 0.0
        var sumSat = 0.0
        var sumR = 0.0
        var sumG = 0.0
        var sumB = 0.0
        var warmTailCount = 0

        var y = yStart
        while (y <= yEnd) {
            val rowOffset = y * w
            val upOffset = (y - 1) * w
            var x = xStart
            while (x <= xEnd) {
                val c = pixels[rowOffset + x]
                val r = (c ushr 16) and 0xFF
                val g = (c ushr 8) and 0xFF
                val b = c and 0xFF

                val l = (0.299f * r + 0.587f * g + 0.114f * b) / 255f
                sumL += l
                sumL2 += l * l
                sumR += r
                sumG += g
                sumB += b

                val maxC = max(r, max(g, b))
                val minC = min(r, min(g, b))
                val sat = if (maxC == 0) 0f else (maxC - minC).toFloat() / maxC.toFloat()
                sumSat += sat

                // Red tail-light / bright amber marker detection
                if (r > 165 && r - g > 55 && r - b > 65) {
                    warmTailCount++
                }

                // Fast gradient magnitude using left & top neighbors
                val leftL = luminance(pixels[rowOffset + x - 1])
                val upL = luminance(pixels[upOffset + x])
                val gx = abs(l - leftL)
                val gy = abs(l - upL)
                sumEdge += (gx + gy) * 0.5f
                sumHorizEdge += gy

                count++
                x += step
            }
            y += step
        }

        if (count == 0) {
            return RoiStats(0, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f)
        }

        val meanL = (sumL / count).toFloat()
        val variance = max(0.0, (sumL2 / count) - (meanL * meanL))
        return RoiStats(
            sampleCount = count,
            meanLuminance = meanL,
            luminanceStdDev = sqrt(variance).toFloat(),
            edgeDensity = (sumEdge / count).toFloat().coerceIn(0f, 1f),
            horizontalEdgeDensity = (sumHorizEdge / count).toFloat().coerceIn(0f, 1f),
            meanSaturation = (sumSat / count).toFloat(),
            warmTailLightRatio = warmTailCount.toFloat() / count.toFloat(),
            meanRed = (sumR / count).toFloat(),
            meanGreen = (sumG / count).toFloat(),
            meanBlue = (sumB / count).toFloat()
        )
    }

    fun computeMotionEnergy(
        prev: FrameBuffer?,
        curr: FrameBuffer,
        roi: NormRect,
        stride: Int = 2
    ): Float {
        if (prev == null || prev.width != curr.width || prev.height != curr.height) {
            return 0f
        }
        val xStart = (roi.clampedLeft * (curr.width - 1)).toInt().coerceIn(0, curr.width - 1)
        val xEnd = (roi.clampedRight * (curr.width - 1)).toInt().coerceIn(xStart, curr.width - 1)
        val yStart = (roi.clampedTop * (curr.height - 1)).toInt().coerceIn(0, curr.height - 1)
        val yEnd = (roi.clampedBottom * (curr.height - 1)).toInt().coerceIn(yStart, curr.height - 1)

        val step = max(1, stride)
        var diffSum = 0.0
        var count = 0
        val w = curr.width

        var y = yStart
        while (y <= yEnd) {
            val row = y * w
            var x = xStart
            while (x <= xEnd) {
                val c1 = prev.pixels[row + x]
                val c2 = curr.pixels[row + x]
                val dr = abs(((c1 ushr 16) and 0xFF) - ((c2 ushr 16) and 0xFF))
                val dg = abs(((c1 ushr 8) and 0xFF) - ((c2 ushr 8) and 0xFF))
                val db = abs((c1 and 0xFF) - (c2 and 0xFF))
                diffSum += (dr + dg + db) / (3.0 * 255.0)
                count++
                x += step
            }
            y += step
        }
        return if (count == 0) 0f else (diffSum / count).toFloat().coerceIn(0f, 1f)
    }

    fun detectColorMatchRatio(
        frame: FrameBuffer,
        roi: NormRect,
        targetColor: Int,
        tolerance: Int,
        stride: Int = 2
    ): Float {
        val xStart = (roi.clampedLeft * (frame.width - 1)).toInt().coerceIn(0, frame.width - 1)
        val xEnd = (roi.clampedRight * (frame.width - 1)).toInt().coerceIn(xStart, frame.width - 1)
        val yStart = (roi.clampedTop * (frame.height - 1)).toInt().coerceIn(0, frame.height - 1)
        val yEnd = (roi.clampedBottom * (frame.height - 1)).toInt().coerceIn(yStart, frame.height - 1)

        val tr = (targetColor ushr 16) and 0xFF
        val tg = (targetColor ushr 8) and 0xFF
        val tb = targetColor and 0xFF
        val tol = max(1, tolerance)
        val step = max(1, stride)
        val w = frame.width

        var matches = 0
        var count = 0
        var y = yStart
        while (y <= yEnd) {
            val row = y * w
            var x = xStart
            while (x <= xEnd) {
                val c = frame.pixels[row + x]
                val r = (c ushr 16) and 0xFF
                val g = (c ushr 8) and 0xFF
                val b = c and 0xFF
                if (abs(r - tr) <= tol && abs(g - tg) <= tol && abs(b - tb) <= tol) {
                    matches++
                }
                count++
                x += step
            }
            y += step
        }
        return if (count == 0) 0f else matches.toFloat() / count.toFloat()
    }
}
