package com.screenbot.gameagent.service

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.RectF
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView
import com.screenbot.gameagent.data.SettingsRepository
import com.screenbot.gameagent.model.BotRuntimeState
import com.screenbot.gameagent.model.DebugArrow
import com.screenbot.gameagent.model.DebugBox
import com.screenbot.gameagent.model.DebugSeverity
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

class FloatingOverlayManager(
    private val context: Context,
    private val onStopRequested: () -> Unit
) {
    private val windowManager = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private val mainHandler = Handler(Looper.getMainLooper())
    private val settingsRepo = SettingsRepository.get(context)

    private var debugView: DebugOverlayView? = null
    private var pillContainer: LinearLayout? = null
    private var pillParams: WindowManager.LayoutParams? = null

    private var playPauseBtn: TextView? = null
    private var profileChip: TextView? = null
    private var debugBtn: TextView? = null
    private var statusLine: TextView? = null

    private var attached = false

    @SuppressLint("ClickableViewAccessibility")
    fun show() {
        mainHandler.post {
            if (attached) return@post

            // 1. Fullscreen pass-through debug overlay
            val dbg = DebugOverlayView(context)
            val dbgParams = WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT
            )

            // 2. Draggable floating control pill
            val pill = buildControlPill()
            val pParams = WindowManager.LayoutParams(
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT
            ).apply {
                gravity = Gravity.TOP or Gravity.START
                x = dp(16)
                y = dp(90)
            }

            runCatching {
                windowManager.addView(dbg, dbgParams)
                windowManager.addView(pill, pParams)
                debugView = dbg
                pillContainer = pill
                pillParams = pParams
                attached = true
            }
        }
    }

    fun updateState(state: BotRuntimeState) {
        mainHandler.post {
            if (!attached) return@post
            debugView?.render(
                show = state.showDebugOverlay,
                boxes = state.debugBoxes,
                arrows = state.debugArrows
            )

            playPauseBtn?.apply {
                if (state.isPlaying) {
                    text = "PAUSE"
                    setBackgroundDrawableColor(0xFFF59E0B.toInt())
                    setTextColor(0xFF0B0F17.toInt())
                } else {
                    text = "PLAY"
                    setBackgroundDrawableColor(0xFF00E5A3.toInt())
                    setTextColor(0xFF0B0F17.toInt())
                }
            }

            profileChip?.text = shortProfileName(state.activeProfile.displayName)
            debugBtn?.apply {
                text = if (state.showDebugOverlay) "HUD ON" else "HUD OFF"
                setBackgroundDrawableColor(if (state.showDebugOverlay) 0xFF1E3A5F.toInt() else 0xFF1F2937.toInt())
                setTextColor(if (state.showDebugOverlay) 0xFF38BDF8.toInt() else 0xFF9CA3AF.toInt())
            }
            statusLine?.text = "${state.fps.toInt()} fps • ${state.lastActionLabel}"
        }
    }

    fun dismiss() {
        mainHandler.post {
            if (!attached) return@post
            debugView?.let { runCatching { windowManager.removeView(it) } }
            pillContainer?.let { runCatching { windowManager.removeView(it) } }
            debugView = null
            pillContainer = null
            pillParams = null
            attached = false
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun buildControlPill(): LinearLayout {
        val outer = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(10), dp(8), dp(10), dp(8))
            background = GradientDrawable().apply {
                setColor(0xEA0F172A.toInt())
                cornerRadius = dp(18).toFloat()
                setStroke(dp(1), 0xFF334155.toInt())
            }
        }

        val row = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        val dragHandle = TextView(context).apply {
            text = "⋮⋮"
            setTextColor(0xFF94A3B8.toInt())
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            setPadding(dp(4), dp(4), dp(8), dp(4))
        }

        var initialX = 0
        var initialY = 0
        var touchStartX = 0f
        var touchStartY = 0f
        dragHandle.setOnTouchListener { _, event ->
            val lp = pillParams ?: return@setOnTouchListener false
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    initialX = lp.x
                    initialY = lp.y
                    touchStartX = event.rawX
                    touchStartY = event.rawY
                    true
                }

                MotionEvent.ACTION_MOVE -> {
                    lp.x = initialX + (event.rawX - touchStartX).toInt()
                    lp.y = initialY + (event.rawY - touchStartY).toInt()
                    runCatching { windowManager.updateViewLayout(outer, lp) }
                    true
                }

                else -> false
            }
        }

        val playBtn = makeChip("PLAY", 0xFF00E5A3.toInt(), 0xFF0B0F17.toInt()).apply {
            setOnClickListener { AgentController.togglePlaying() }
        }

        val pChip = makeChip("Subway", 0xFF1E293B.toInt(), 0xFFE2E8F0.toInt()).apply {
            setOnClickListener { AgentController.cycleActiveProfile(settingsRepo) }
        }

        val dbgBtn = makeChip("HUD ON", 0xFF1E3A5F.toInt(), 0xFF38BDF8.toInt()).apply {
            setOnClickListener {
                AgentController.setShowDebugOverlay(!AgentController.state.value.showDebugOverlay)
            }
        }

        val closeBtn = makeChip("✕", 0xFF3F1D2B.toInt(), 0xFFFDA4AF.toInt()).apply {
            setOnClickListener { onStopRequested() }
        }

        row.addView(dragHandle)
        row.addView(playBtn, chipMargins())
        row.addView(pChip, chipMargins())
        row.addView(dbgBtn, chipMargins())
        row.addView(closeBtn)

        val status = TextView(context).apply {
            text = "0 fps • Idle"
            setTextColor(0xFF94A3B8.toInt())
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            setPadding(dp(4), dp(4), dp(4), 0)
        }

        outer.addView(row)
        outer.addView(status)

        playPauseBtn = playBtn
        profileChip = pChip
        debugBtn = dbgBtn
        statusLine = status
        return outer
    }

    private fun makeChip(label: String, bgColor: Int, textColor: Int): TextView {
        return TextView(context).apply {
            text = label
            setTextColor(textColor)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
            setPadding(dp(9), dp(5), dp(9), dp(5))
            background = GradientDrawable().apply {
                setColor(bgColor)
                cornerRadius = dp(10).toFloat()
            }
        }
    }

    private fun TextView.setBackgroundDrawableColor(color: Int) {
        (background as? GradientDrawable)?.setColor(color)
    }

    private fun chipMargins(): LinearLayout.LayoutParams {
        return LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply {
            marginEnd = dp(6)
        }
    }

    private fun shortProfileName(name: String): String = when {
        name.startsWith("Subway") -> "Subway"
        name.startsWith("Temple") -> "Temple"
        name.startsWith("Traffic") -> "Traffic"
        name.startsWith("Custom") -> "Rules"
        else -> "VisionAI"
    }

    private fun dp(value: Int): Int =
        TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP,
            value.toFloat(),
            context.resources.displayMetrics
        ).toInt()

    private class DebugOverlayView(context: Context) : View(context) {
        private var boxes: List<DebugBox> = emptyList()
        private var arrows: List<DebugArrow> = emptyList()
        private var showHud: Boolean = true

        private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 4f
        }
        private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
        }
        private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 26f
            setShadowLayer(4f, 1f, 1f, Color.BLACK)
        }
        private val arrowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFF38BDF8.toInt()
            style = Paint.Style.STROKE
            strokeWidth = 8f
            strokeCap = Paint.Cap.ROUND
        }

        fun render(show: Boolean, boxes: List<DebugBox>, arrows: List<DebugArrow>) {
            this.showHud = show
            this.boxes = boxes
            this.arrows = arrows
            invalidate()
        }

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            if (!showHud) return
            val w = width.toFloat()
            val h = height.toFloat()
            if (w <= 0f || h <= 0f) return

            for (box in boxes) {
                val color = when (box.severity) {
                    DebugSeverity.SAFE -> 0xFF10B981.toInt()
                    DebugSeverity.CAUTION -> 0xFFF59E0B.toInt()
                    DebugSeverity.DANGER -> 0xFFEF4444.toInt()
                    DebugSeverity.ACTION -> 0xFF38BDF8.toInt()
                }
                strokePaint.color = color
                fillPaint.color = (color and 0x00FFFFFF) or 0x26000000

                val rect = RectF(
                    box.rect.clampedLeft * w,
                    box.rect.clampedTop * h,
                    box.rect.clampedRight * w,
                    box.rect.clampedBottom * h
                )
                canvas.drawRect(rect, fillPaint)
                canvas.drawRect(rect, strokePaint)
                val caption = if (box.score > 0f) "${box.label} ${(box.score * 100).toInt()}%" else box.label
                canvas.drawText(caption, rect.left + 8f, rect.top + 28f, textPaint)
            }

            for (arrow in arrows) {
                val x1 = arrow.x1 * w
                val y1 = arrow.y1 * h
                val x2 = arrow.x2 * w
                val y2 = arrow.y2 * h
                canvas.drawLine(x1, y1, x2, y2, arrowPaint)
                val angle = atan2((y2 - y1).toDouble(), (x2 - x1).toDouble())
                val headLen = 28.0
                val ax1 = (x2 - headLen * cos(angle - Math.PI / 6)).toFloat()
                val ay1 = (y2 - headLen * sin(angle - Math.PI / 6)).toFloat()
                val ax2 = (x2 - headLen * cos(angle + Math.PI / 6)).toFloat()
                val ay2 = (y2 - headLen * sin(angle + Math.PI / 6)).toFloat()
                canvas.drawLine(x2, y2, ax1, ay1, arrowPaint)
                canvas.drawLine(x2, y2, ax2, ay2, arrowPaint)
                canvas.drawText(arrow.label, x2 + 10f, y2, textPaint)
            }
        }
    }
}
