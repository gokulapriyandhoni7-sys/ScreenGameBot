package com.screenbot.gameagent.service

import android.app.Activity
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.Image
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder
import android.util.Base64
import android.util.DisplayMetrics
import android.view.WindowManager
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import com.screenbot.gameagent.R
import com.screenbot.gameagent.agent.CustomRulesAgent
import com.screenbot.gameagent.agent.SubwaySurfersAgent
import com.screenbot.gameagent.agent.TempleRunAgent
import com.screenbot.gameagent.agent.TrafficRiderAgent
import com.screenbot.gameagent.agent.VisionLlmClient
import com.screenbot.gameagent.data.SettingsRepository
import com.screenbot.gameagent.model.GameProfileId
import com.screenbot.gameagent.ui.MainActivity
import com.screenbot.gameagent.vision.FrameBuffer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import java.io.ByteArrayOutputStream
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.max
import kotlin.math.roundToInt

class ScreenVisionService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    private lateinit var settingsRepo: SettingsRepository
    private lateinit var overlayManager: FloatingOverlayManager

    private var mediaProjection: MediaProjection? = null
    private var virtualDisplay: VirtualDisplay? = null
    private var imageReader: ImageReader? = null
    private var displayManager: DisplayManager? = null

    private var visionThread: HandlerThread? = null
    private var visionHandler: Handler? = null

    private var screenWidth: Int = 1080
    private var screenHeight: Int = 2400
    private var screenDensity: Int = 420
    private var captureWidth: Int = 216
    private var captureHeight: Int = 480

    private var pixelBufferA: IntArray = IntArray(0)
    private var pixelBufferB: IntArray = IntArray(0)
    private var useBufferA = true
    private var prevFrameBuffer: FrameBuffer? = null

    private val subwayAgent = SubwaySurfersAgent()
    private val templeAgent = TempleRunAgent()
    private val trafficAgent = TrafficRiderAgent()
    private val customRulesAgent = CustomRulesAgent()
    private val visionLlmClient = VisionLlmClient()

    private val vlmInFlight = AtomicBoolean(false)
    @Volatile
    private var nextVlmAllowedAtMs: Long = 0L

    private var lastFrameTickMs: Long = 0L
    private var smoothedFps: Float = 0f

    private val screenOffReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == Intent.ACTION_SCREEN_OFF) {
                AgentController.setPlaying(false, "Paused (screen locked)")
            }
        }
    }

    private val displayListener = object : DisplayManager.DisplayListener {
        override fun onDisplayAdded(displayId: Int) {}
        override fun onDisplayRemoved(displayId: Int) {}
        override fun onDisplayChanged(displayId: Int) {
            val prevW = screenWidth
            val prevH = screenHeight
            refreshScreenMetrics()
            if (prevW != screenWidth || prevH != screenHeight) {
                visionHandler?.post { recreateVirtualDisplay() }
            }
        }
    }

    private val projectionCallback = object : MediaProjection.Callback() {
        override fun onStop() {
            stopSelfSafely()
        }
    }

    override fun onCreate() {
        super.onCreate()
        settingsRepo = SettingsRepository.get(this)
        overlayManager = FloatingOverlayManager(this) { stopSelfSafely() }
        displayManager = getSystemService(Context.DISPLAY_SERVICE) as DisplayManager
        displayManager?.registerDisplayListener(displayListener, null)
        registerReceiver(screenOffReceiver, IntentFilter(Intent.ACTION_SCREEN_OFF))

        createNotificationChannel()
        refreshScreenMetrics()

        visionThread = HandlerThread("ScreenVisionLoop").apply { start() }
        visionHandler = Handler(visionThread!!.looper)

        serviceScope.launch {
            settingsRepo.settings.collectLatest { snap ->
                subwayAgent.updateConfig(snap.subwayConfig)
                templeAgent.updateConfig(snap.templeConfig)
                trafficAgent.updateConfig(snap.trafficConfig)
                val customProf = snap.customProfiles.firstOrNull { it.id == snap.selectedCustomProfileId }
                    ?: snap.customProfiles.first()
                customRulesAgent.updateProfile(customProf)
            }
        }

        serviceScope.launch {
            AgentController.state.collectLatest { state ->
                overlayManager.updateState(state)
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopSelfSafely()
            return START_NOT_STICKY
        }

        startForegroundProjection()

        val resultCode = intent?.getIntExtra(EXTRA_RESULT_CODE, Activity.RESULT_CANCELED)
            ?: Activity.RESULT_CANCELED
        val resultData: Intent? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent?.getParcelableExtra(EXTRA_RESULT_DATA, Intent::class.java)
        } else {
            @Suppress("DEPRECATION")
            intent?.getParcelableExtra(EXTRA_RESULT_DATA)
        }

        if (mediaProjection == null) {
            if (resultCode != Activity.RESULT_OK || resultData == null) {
                stopSelfSafely()
                return START_NOT_STICKY
            }
            val projMgr = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
            val projection = projMgr.getMediaProjection(resultCode, resultData)
            if (projection == null) {
                stopSelfSafely()
                return START_NOT_STICKY
            }
            projection.registerCallback(projectionCallback, visionHandler)
            mediaProjection = projection
            recreateVirtualDisplay()
            overlayManager.show()
            AgentController.setServiceRunning(true)
        }

        return START_NOT_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        AgentController.setServiceRunning(false)
        runCatching { unregisterReceiver(screenOffReceiver) }
        displayManager?.unregisterDisplayListener(displayListener)
        overlayManager.dismiss()
        releaseVirtualDisplay()
        mediaProjection?.unregisterCallback(projectionCallback)
        mediaProjection?.stop()
        mediaProjection = null
        visionThread?.quitSafely()
        serviceScope.cancel()
        super.onDestroy()
    }

    private fun stopSelfSafely() {
        AgentController.setPlaying(false, "Stopped")
        stopSelf()
    }

    private fun startForegroundProjection() {
        val openAppIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE
        )
        val stopIntent = PendingIntent.getService(
            this,
            1,
            Intent(this, ScreenVisionService::class.java).apply { action = ACTION_STOP },
            PendingIntent.FLAG_IMMUTABLE
        )

        val notification: Notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher_vector)
            .setContentTitle("ScreenAgent Vision Active")
            .setContentText("Floating controller & screen analysis ready")
            .setOngoing(true)
            .setContentIntent(openAppIntent)
            .addAction(0, "Stop", stopIntent)
            .build()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ServiceCompat.startForeground(
                this,
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun createNotificationChannel() {
        val channel = NotificationChannel(
            CHANNEL_ID,
            getString(R.string.notification_channel_name),
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = getString(R.string.notification_channel_description)
        }
        val mgr = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        mgr.createNotificationChannel(channel)
    }

    private fun refreshScreenMetrics() {
        val wm = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val bounds = wm.currentWindowMetrics.bounds
            screenWidth = bounds.width().coerceAtLeast(360)
            screenHeight = bounds.height().coerceAtLeast(360)
            screenDensity = resources.configuration.densityDpi
        } else {
            val metrics = DisplayMetrics()
            @Suppress("DEPRECATION")
            wm.defaultDisplay.getRealMetrics(metrics)
            screenWidth = metrics.widthPixels.coerceAtLeast(360)
            screenHeight = metrics.heightPixels.coerceAtLeast(360)
            screenDensity = metrics.densityDpi
        }

        val maxSide = 480f
        val scale = maxSide / max(screenWidth, screenHeight).toFloat()
        captureWidth = (screenWidth * scale).roundToInt().coerceAtLeast(120)
        captureHeight = (screenHeight * scale).roundToInt().coerceAtLeast(120)
    }

    private fun recreateVirtualDisplay() {
        val projection = mediaProjection ?: return

        pixelBufferA = IntArray(captureWidth * captureHeight)
        pixelBufferB = IntArray(captureWidth * captureHeight)
        prevFrameBuffer = null

        val newReader = ImageReader.newInstance(
            captureWidth,
            captureHeight,
            PixelFormat.RGBA_8888,
            2
        )
        newReader.setOnImageAvailableListener({ ir ->
            val image = try {
                ir.acquireLatestImage()
            } catch (_: Exception) {
                null
            } ?: return@setOnImageAvailableListener

            try {
                processCapturedImage(image)
            } finally {
                image.close()
            }
        }, visionHandler)

        val oldReader = imageReader
        imageReader = newReader

        val existingDisplay = virtualDisplay
        if (existingDisplay != null) {
            existingDisplay.resize(captureWidth, captureHeight, screenDensity)
            existingDisplay.setSurface(newReader.surface)
            oldReader?.close()
        } else {
            virtualDisplay = projection.createVirtualDisplay(
                "ScreenAgentCapture",
                captureWidth,
                captureHeight,
                screenDensity,
                DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
                newReader.surface,
                null,
                visionHandler
            )
            oldReader?.close()
        }
    }

    private fun releaseVirtualDisplay() {
        virtualDisplay?.release()
        virtualDisplay = null
        imageReader?.close()
        imageReader = null
    }

    private fun processCapturedImage(image: Image) {
        val nowMs = System.currentTimeMillis()
        if (lastFrameTickMs > 0L) {
            val delta = (nowMs - lastFrameTickMs).coerceAtLeast(1L)
            val instFps = 1000f / delta.toFloat()
            smoothedFps = if (smoothedFps == 0f) instFps else (smoothedFps * 0.85f + instFps * 0.15f)
        }
        lastFrameTickMs = nowMs

        val state = AgentController.state.value
        if (!state.isPlaying && !state.showDebugOverlay) {
            return
        }
        if (state.isBlockedPackageActive) {
            return
        }

        val planes = image.planes
        if (planes.isEmpty()) return
        val plane = planes[0]
        val buffer = plane.buffer
        val rowStride = plane.rowStride
        val pixelStride = plane.pixelStride
        val w = image.width
        val h = image.height
        val needed = w * h
        if (w <= 0 || h <= 0 || (h - 1) * rowStride + (w - 1) * pixelStride + 3 >= buffer.limit()) {
            return
        }

        val dstPixels = if (useBufferA) {
            if (pixelBufferA.size < needed) pixelBufferA = IntArray(needed)
            pixelBufferA
        } else {
            if (pixelBufferB.size < needed) pixelBufferB = IntArray(needed)
            pixelBufferB
        }
        useBufferA = !useBufferA

        var outIdx = 0
        for (y in 0 until h) {
            val rowBase = y * rowStride
            for (x in 0 until w) {
                val pIdx = rowBase + x * pixelStride
                val r = buffer.get(pIdx).toInt() and 0xFF
                val g = buffer.get(pIdx + 1).toInt() and 0xFF
                val b = buffer.get(pIdx + 2).toInt() and 0xFF
                val a = buffer.get(pIdx + 3).toInt() and 0xFF
                dstPixels[outIdx++] = (a shl 24) or (r shl 16) or (g shl 8) or b
            }
        }

        val frame = FrameBuffer(
            width = w,
            height = h,
            pixels = dstPixels,
            timestampMs = nowMs,
            deviceScreenWidth = screenWidth,
            deviceScreenHeight = screenHeight
        )

        val tStart = System.nanoTime()
        val profile = state.activeProfile

        if (profile == GameProfileId.VISION_AI) {
            if (state.isPlaying && nowMs >= nextVlmAllowedAtMs && vlmInFlight.compareAndSet(false, true)) {
                val vlmConfig = settingsRepo.current().visionAiConfig
                val jpegCopy = encodeFrameToBase64Jpeg(frame)
                serviceScope.launch(Dispatchers.IO) {
                    try {
                        val vlmStart = System.nanoTime()
                        val decision = visionLlmClient.queryNextAction(vlmConfig, jpegCopy)
                        val vlmLatency = (System.nanoTime() - vlmStart) / 1_000_000L
                        val waitMs = max(vlmConfig.intervalMs, decision.waitHintMs)
                        nextVlmAllowedAtMs = System.currentTimeMillis() + waitMs
                        val latest = AgentController.state.value
                        AgentController.dispatchDecision(
                            decision = decision,
                            screenWidth = screenWidth,
                            screenHeight = screenHeight,
                            fps = smoothedFps,
                            latencyMs = vlmLatency,
                            executeGestures = latest.isPlaying && !latest.isBlockedPackageActive
                        )
                    } finally {
                        vlmInFlight.set(false)
                    }
                }
            }
            prevFrameBuffer = frame
            return
        }

        val decision = when (profile) {
            GameProfileId.SUBWAY_SURFERS -> subwayAgent.analyze(frame, prevFrameBuffer)
            GameProfileId.TEMPLE_RUN -> templeAgent.analyze(frame, prevFrameBuffer)
            GameProfileId.TRAFFIC_RIDER -> trafficAgent.analyze(frame, prevFrameBuffer)
            GameProfileId.CUSTOM_RULES -> customRulesAgent.analyze(frame, prevFrameBuffer)
            GameProfileId.VISION_AI -> return
        }

        val latencyMs = (System.nanoTime() - tStart) / 1_000_000L
        AgentController.dispatchDecision(
            decision = decision,
            screenWidth = screenWidth,
            screenHeight = screenHeight,
            fps = smoothedFps,
            latencyMs = latencyMs,
            executeGestures = state.isPlaying && !state.isBlockedPackageActive
        )

        prevFrameBuffer = frame
    }

    private fun encodeFrameToBase64Jpeg(frame: FrameBuffer): String {
        val bmp = Bitmap.createBitmap(frame.pixels, frame.width, frame.height, Bitmap.Config.ARGB_8888)
        return try {
            val out = ByteArrayOutputStream()
            bmp.compress(Bitmap.CompressFormat.JPEG, 72, out)
            Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
        } finally {
            bmp.recycle()
        }
    }

    companion object {
        private const val CHANNEL_ID = "screen_agent_vision_channel"
        private const val NOTIFICATION_ID = 4102
        const val EXTRA_RESULT_CODE = "extra_result_code"
        const val EXTRA_RESULT_DATA = "extra_result_data"
        const val ACTION_STOP = "com.screenbot.gameagent.ACTION_STOP"
    }
}
