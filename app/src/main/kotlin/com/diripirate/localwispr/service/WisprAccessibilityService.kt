package com.diripirate.localwispr.service

import android.Manifest
import android.accessibilityservice.AccessibilityService
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.util.Log
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.core.content.ContextCompat
import com.diripirate.localwispr.R
import com.diripirate.localwispr.asr.LocalTranscriber
import com.diripirate.localwispr.audio.PauseSegmenter
import com.diripirate.localwispr.audio.PcmWavFileRecorder
import com.diripirate.localwispr.audio.WavCodec
import com.diripirate.localwispr.cloud.GeminiLiveClient
import com.diripirate.localwispr.cloud.GeminiPostProcessor
import com.diripirate.localwispr.data.AppSettings
import com.diripirate.localwispr.data.BubbleIconStyle
import com.diripirate.localwispr.data.BubbleShape
import com.diripirate.localwispr.data.DictationEntry
import com.diripirate.localwispr.data.DictationHistory
import com.diripirate.localwispr.data.GeminiCloudMode
import com.diripirate.localwispr.data.InsertionTimingMode
import com.diripirate.localwispr.data.PolishStyle
import com.diripirate.localwispr.data.TranscriptionMode
import com.diripirate.localwispr.data.WisprSettings
import com.diripirate.localwispr.data.WritingStyle
import com.diripirate.localwispr.ui.MainActivity
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import okhttp3.Call
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import kotlin.concurrent.thread
import kotlin.math.hypot

class WisprAccessibilityService : AccessibilityService() {

    companion object {
        private const val TAG = "LocalWisprService"
        private const val SAMPLE_RATE = 16000
        private const val CHUNK_BYTES = 3200 // 100 ms of 16 kHz mono 16-bit PCM
        private const val LONG_PRESS_OPEN_APP_MS = 1600L

        private const val COLOR_BG_IDLE = 0xEB131620.toInt()
        private const val COLOR_BG_RECORDING = 0xF0E11D48.toInt()
        private const val COLOR_BG_BUSY = 0xEB4F46E5.toInt()
        private const val COLOR_CAPSULE_BG = 0xF511141E.toInt()
        private const val COLOR_CAPSULE_STROKE = 0x2EFFFFFF
        private const val COLOR_ACCENT = 0xFF6366F1.toInt()
        private const val COLOR_TEXT_PRIMARY = 0xFFF8FAFC.toInt()
        private const val COLOR_TEXT_MUTED = 0xFF94A3B8.toInt()
        private const val COLOR_TEXT_INTERIM = 0x99C7D2FE.toInt()
        private const val COLOR_CORAL = 0xFFFB7185.toInt()

        @Volatile
        var instance: WisprAccessibilityService? = null
            private set

        @Volatile
        private var sandboxFocused: Boolean = false

        @Volatile
        private var sandboxInsertHandler: ((String) -> Unit)? = null

        @Volatile
        private var sandboxReplaceHandler: ((String, String) -> Unit)? = null

        private val _isServiceRunning = MutableStateFlow(false)
        val isServiceRunning: StateFlow<Boolean> = _isServiceRunning.asStateFlow()

        private val _localModelStatus = MutableStateFlow("Sin modelo cargado")
        val localModelStatus: StateFlow<String> = _localModelStatus.asStateFlow()

        fun notifySettingsChanged() {
            instance?.onSettingsUpdated()
        }

        fun setSandboxTarget(
            focused: Boolean,
            onInsert: ((String) -> Unit)? = null,
            onReplaceLast: ((String, String) -> Unit)? = null,
        ) {
            sandboxFocused = focused
            sandboxInsertHandler = if (focused) onInsert else null
            sandboxReplaceHandler = if (focused) onReplaceLast else null
            instance?.evaluateFocusVisibility()
        }
    }

    private enum class SessionState { IDLE, RECORDING, PROCESSING }

    private var sessionState = SessionState.IDLE
    private val sessionGen = AtomicLong(0L)
    private val recordingActive = AtomicBoolean(false)

    // Overlay views
    private var wm: WindowManager? = null
    private var bubbleContainer: FrameLayout? = null
    private var bubbleParams: WindowManager.LayoutParams? = null
    private var micCircle: ImageView? = null
    private var micSpinner: ProgressBar? = null
    private var langBadge: TextView? = null
    private var currentWrapPx: Int = 0

    private var capsuleView: LinearLayout? = null
    private var capsuleParams: WindowManager.LayoutParams? = null
    private var capsuleDot: View? = null
    private var capsuleStatus: TextView? = null
    private var capsuleEngineChip: TextView? = null
    private var capsuleTimer: TextView? = null
    private var waveformView: WaveformOverlayView? = null
    private var transcriptScroll: ScrollView? = null
    private var transcriptText: TextView? = null
    private var capsuleCancelBtn: TextView? = null
    private var capsuleDoneBtn: TextView? = null

    private var toastPill: LinearLayout? = null
    private var toastParams: WindowManager.LayoutParams? = null
    private var toastMessage: TextView? = null
    private var toastUndoBtn: TextView? = null

    // Focus tracking
    private var lastFocusedEditableNode: AccessibilityNodeInfo? = null
    private var bubbleVisible = false
    private val mainHandler = Handler(Looper.getMainLooper())
    private val pendingHideRunnable = Runnable { setBubbleVisible(false) }
    private val pendingHideToastRunnable = Runnable { hideToastPill() }

    // Active recording & engine state
    @Volatile
    private var localTranscriber: LocalTranscriber? = null
    private val localModelLock = Any()

    private val segmentExecutor = Executors.newSingleThreadExecutor { r ->
        Thread(r, "wispr-segment-worker").apply { isDaemon = true }
    }

    private var audioRecord: AudioRecord? = null
    private var wavRecorder: PcmWavFileRecorder? = null
    private var pauseSegmenter: PauseSegmenter? = null
    private var geminiSession: GeminiLiveClient.LiveSession? = null
    private var activeHttpCall: Call? = null
    private var activeScreenContext: ScreenContext? = null
    private var activeSettingsSnapshot: WisprSettings = WisprSettings()
    private var activeWritingStyle: WritingStyle = WritingStyle.NORMAL
    private var recordingStartMs = 0L
    private var streamErrorDuringRecording = false
    private var lastRawUndoText: String? = null
    private var lastInsertedPolishedText: String? = null

    // Continuous on-pause dictation accumulators (guarded by continuousLock)
    private val continuousLock = Any()
    private val continuousInsertedSegments = mutableListOf<String>()
    private val continuousRawSegments = mutableListOf<String>()
    private var continuousPolishError: String? = null

    private val timerRunnable = object : Runnable {
        override fun run() {
            if (sessionState == SessionState.RECORDING) {
                val sec = ((System.currentTimeMillis() - recordingStartMs) / 1000L).toInt().coerceAtLeast(0)
                capsuleTimer?.text = String.format("%d:%02d", sec / 60, sec % 60)
                mainHandler.postDelayed(this, 500L)
            }
        }
    }

    private val dp: Float get() = resources.displayMetrics.density
    private val screenW: Int get() = resources.displayMetrics.widthPixels
    private val screenH: Int get() = resources.displayMetrics.heightPixels

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        _isServiceRunning.value = true
        AppSettings.load(this)
        DictationHistory.load(this)
        wm = getSystemService(WINDOW_SERVICE) as WindowManager

        createOverlays()
        onSettingsUpdated()
        evaluateFocusVisibility()
    }

    override fun onDestroy() {
        cancelCurrentSession(silent = true)
        segmentExecutor.shutdownNow()
        synchronized(localModelLock) {
            localTranscriber?.release()
            localTranscriber = null
        }
        removeOverlays()
        instance = null
        _isServiceRunning.value = false
        super.onDestroy()
    }

    override fun onInterrupt() {}

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null) return
        if (event.eventType == AccessibilityEvent.TYPE_VIEW_FOCUSED ||
            event.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED ||
            event.eventType == AccessibilityEvent.TYPE_WINDOWS_CHANGED
        ) {
            evaluateFocusVisibility()
        }
    }

    // --- Settings & Local Engine Lifecycle ---

    fun onSettingsUpdated() {
        val settings = AppSettings.current(this)
        mainHandler.post {
            applyBubbleStyle(settings)
            evaluateFocusVisibility()
        }
        reloadLocalEngineIfNeeded(settings)
    }

    private fun reloadLocalEngineIfNeeded(settings: WisprSettings) {
        thread(name = "local-asr-loader") {
            synchronized(localModelLock) {
                val targetModel = LocalTranscriber.resolveActiveModel(this, settings.selectedLocalModelId)
                if (targetModel == null) {
                    localTranscriber?.release()
                    localTranscriber = null
                    _localModelStatus.value = "Sin modelo local descargado"
                    return@synchronized
                }
                val current = localTranscriber
                val needsReload = current == null ||
                    current.modelArchive != targetModel.archive ||
                    (targetModel.supportsExplicitLanguage && current.language != settings.language)

                if (!needsReload) {
                    _localModelStatus.value = "${targetModel.name} (${settings.language.shortBadge})"
                    return@synchronized
                }

                _localModelStatus.value = "Cargando ${targetModel.name}…"
                current?.release()
                localTranscriber = null

                val created = LocalTranscriber.create(this, targetModel, settings.language)
                localTranscriber = created
                _localModelStatus.value = if (created != null) {
                    "${targetModel.name} (${settings.language.shortBadge})"
                } else {
                    "Error al cargar ${targetModel.name}"
                }
            }
        }
    }

    // --- Smart Text-Focus Detection ---

    private fun evaluateFocusVisibility() {
        val settings = AppSettings.current(this)
        val signal = inspectCurrentFocusSignal()
        val decision = TextFocusTracker.evaluate(
            signal = signal,
            showOnlyWhenEditing = settings.showOnlyWhenEditing,
            isSessionActive = sessionState != SessionState.IDLE,
        )

        mainHandler.post {
            when (decision) {
                BubbleVisibilityDecision.SHOW_IMMEDIATELY -> {
                    mainHandler.removeCallbacks(pendingHideRunnable)
                    setBubbleVisible(true)
                }
                BubbleVisibilityDecision.HIDE_IMMEDIATELY -> {
                    mainHandler.removeCallbacks(pendingHideRunnable)
                    setBubbleVisible(false)
                }
                BubbleVisibilityDecision.SCHEDULE_HIDE -> {
                    mainHandler.removeCallbacks(pendingHideRunnable)
                    mainHandler.postDelayed(pendingHideRunnable, TextFocusTracker.HIDE_DEBOUNCE_MS)
                }
            }
        }
    }

    private fun inspectCurrentFocusSignal(): FocusSignal {
        var hasEditable = sandboxFocused
        var isPassword = false
        var imeVisible = false

        try {
            val focused = findFocus(AccessibilityNodeInfo.FOCUS_INPUT)
            if (focused != null) {
                if (focused.isPassword) {
                    isPassword = true
                } else if (focused.isEditable) {
                    hasEditable = true
                    lastFocusedEditableNode = focused
                }
            }

            val winList = windows
            if (winList != null) {
                for (w in winList) {
                    if (w.type == AccessibilityWindowInfo.TYPE_INPUT_METHOD) {
                        imeVisible = true
                    }
                    if (!hasEditable && !isPassword && w.type == AccessibilityWindowInfo.TYPE_APPLICATION) {
                        val root = w.root
                        val innerFocused = root?.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)
                        if (innerFocused != null) {
                            if (innerFocused.isPassword) {
                                isPassword = true
                            } else if (innerFocused.isEditable) {
                                hasEditable = true
                                lastFocusedEditableNode = innerFocused
                            }
                        }
                    }
                }
            }
        } catch (e: Exception) {
            Log.d(TAG, "Focus inspection error: ${e.message}")
        }

        return FocusSignal(
            hasEditableFocus = hasEditable,
            isPasswordFocused = isPassword,
            isImeVisible = imeVisible,
        )
    }

    private fun targetBubbleAlpha(): Float {
        if (sessionState != SessionState.IDLE) return 1f
        return AppSettings.current(this).bubbleAlpha
    }

    private fun setBubbleVisible(visible: Boolean) {
        val container = bubbleContainer ?: return
        if (bubbleVisible == visible) return
        bubbleVisible = visible
        if (visible) {
            container.visibility = View.VISIBLE
            container.animate().cancel()
            container.alpha = 0f
            container.scaleX = 0.8f
            container.scaleY = 0.8f
            container.animate()
                .alpha(targetBubbleAlpha())
                .scaleX(1f)
                .scaleY(1f)
                .setDuration(170L)
                .start()
        } else {
            container.animate().cancel()
            container.animate()
                .alpha(0f)
                .scaleX(0.8f)
                .scaleY(0.8f)
                .setDuration(140L)
                .withEndAction {
                    if (!bubbleVisible) container.visibility = View.GONE
                }
                .start()
        }
    }

    // --- Overlays Construction ---

    private fun createOverlays() {
        val manager = wm ?: return
        createBubbleOverlay(manager)
        createCapsuleOverlay(manager)
        createToastOverlay(manager)
    }

    private fun iconResFor(style: BubbleIconStyle): Int = when (style) {
        BubbleIconStyle.MICROPHONE -> R.drawable.ic_mic
        BubbleIconStyle.APP_LOGO -> R.drawable.ic_wave
    }

    private fun createBubbleOverlay(manager: WindowManager) {
        val settings = AppSettings.current(this)
        val circlePx = (settings.bubbleSizeDp * dp).toInt()
        val wrapPx = ((settings.bubbleSizeDp + 10) * dp).toInt()
        val padPx = (circlePx * 0.25f).toInt()
        currentWrapPx = wrapPx

        val img = ImageView(this).apply {
            setImageResource(iconResFor(settings.bubbleIconStyle))
            scaleType = ImageView.ScaleType.CENTER_INSIDE
            setPadding(padPx, padPx, padPx, padPx)
            background = bubbleBackgroundDrawable(COLOR_BG_IDLE, 0x33FFFFFF, settings)
            elevation = 8 * dp
        }

        val spin = ProgressBar(this).apply {
            isIndeterminate = true
            indeterminateTintList = ColorStateList.valueOf(0xFFFFFFFF.toInt())
            visibility = View.GONE
        }

        val badge = TextView(this).apply {
            text = settings.language.shortBadge
            textSize = 9f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(0xFFFFFFFF.toInt())
            setPadding((5 * dp).toInt(), (1 * dp).toInt(), (5 * dp).toInt(), (1 * dp).toInt())
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = 7 * dp
                setColor(COLOR_ACCENT)
                setStroke((1.5f * dp).toInt(), 0xFF0B0D12.toInt())
            }
            elevation = 10 * dp
        }

        val container = FrameLayout(this).apply {
            addView(img, FrameLayout.LayoutParams(circlePx, circlePx, Gravity.CENTER))
            addView(spin, FrameLayout.LayoutParams((circlePx * 0.56f).toInt(), (circlePx * 0.56f).toInt(), Gravity.CENTER))
            addView(
                badge,
                FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.WRAP_CONTENT,
                    FrameLayout.LayoutParams.WRAP_CONTENT,
                    Gravity.BOTTOM or Gravity.END,
                ).apply {
                    bottomMargin = (2 * dp).toInt()
                    marginEnd = (1 * dp).toInt()
                },
            )
            alpha = settings.bubbleAlpha
            visibility = View.GONE
        }

        val margin = (10 * dp).toInt()
        val initX = if (settings.bubbleOnRightEdge) screenW - wrapPx - margin else margin
        val initY = (screenH * settings.bubbleYFraction).toInt()
            .coerceIn((80 * dp).toInt(), (screenH - wrapPx - (80 * dp).toInt()).coerceAtLeast((80 * dp).toInt()))

        val params = WindowManager.LayoutParams(
            wrapPx,
            wrapPx,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = initX
            y = initY
        }

        attachBubbleTouchHandler(container, params, margin)

        micCircle = img
        micSpinner = spin
        langBadge = badge
        bubbleContainer = container
        bubbleParams = params

        try {
            manager.addView(container, params)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to add bubble overlay: ${e.message}")
        }
    }

    private fun applyBubbleStyle(settings: WisprSettings) {
        langBadge?.text = settings.language.shortBadge

        val circlePx = (settings.bubbleSizeDp * dp).toInt()
        val wrapPx = ((settings.bubbleSizeDp + 10) * dp).toInt()
        val padPx = (circlePx * 0.25f).toInt()
        currentWrapPx = wrapPx

        micCircle?.let { img ->
            if (sessionState != SessionState.PROCESSING) {
                img.setImageResource(iconResFor(settings.bubbleIconStyle))
            }
            val bgColor = when (sessionState) {
                SessionState.IDLE -> COLOR_BG_IDLE
                SessionState.RECORDING -> COLOR_BG_RECORDING
                SessionState.PROCESSING -> COLOR_BG_BUSY
            }
            val stroke = when (sessionState) {
                SessionState.IDLE -> 0x33FFFFFF
                SessionState.RECORDING -> 0x66FFFFFF
                SessionState.PROCESSING -> 0x44FFFFFF
            }
            img.background = bubbleBackgroundDrawable(bgColor, stroke, settings)
            img.setPadding(padPx, padPx, padPx, padPx)
            img.layoutParams = FrameLayout.LayoutParams(circlePx, circlePx, Gravity.CENTER)
        }

        micSpinner?.let { spin ->
            val spPx = (circlePx * 0.56f).toInt().coerceAtLeast((20 * dp).toInt())
            spin.layoutParams = FrameLayout.LayoutParams(spPx, spPx, Gravity.CENTER)
        }

        val container = bubbleContainer ?: return
        val params = bubbleParams ?: return
        val margin = (10 * dp).toInt()
        params.width = wrapPx
        params.height = wrapPx
        params.x = if (settings.bubbleOnRightEdge) {
            (screenW - wrapPx - margin).coerceAtLeast(0)
        } else {
            margin
        }
        params.y = params.y.coerceIn((40 * dp).toInt(), (screenH - wrapPx - (40 * dp).toInt()).coerceAtLeast((40 * dp).toInt()))

        if (bubbleVisible) {
            container.alpha = targetBubbleAlpha()
        }

        try {
            wm?.updateViewLayout(container, params)
        } catch (_: Exception) {
        }
    }

    private fun attachBubbleTouchHandler(
        view: View,
        params: WindowManager.LayoutParams,
        margin: Int,
    ) {
        var downRawX = 0f
        var downRawY = 0f
        var startX = 0
        var startY = 0
        var dragging = false
        var longPressTriggered = false
        val slopPx = 10 * dp

        val longPressRunnable = Runnable {
            if (!dragging && sessionState == SessionState.IDLE) {
                longPressTriggered = true
                if (AppSettings.current(this).hapticFeedback) {
                    view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                }
                view.animate().scaleX(1f).scaleY(1f).setDuration(100L).start()
                openMainActivity()
            }
        }

        view.setOnTouchListener { v, event ->
            val wrapPx = currentWrapPx.coerceAtLeast(1)
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downRawX = event.rawX
                    downRawY = event.rawY
                    startX = params.x
                    startY = params.y
                    dragging = false
                    longPressTriggered = false
                    v.animate().scaleX(0.92f).scaleY(0.92f).setDuration(80L).start()
                    mainHandler.removeCallbacks(longPressRunnable)
                    if (sessionState == SessionState.IDLE) {
                        mainHandler.postDelayed(longPressRunnable, LONG_PRESS_OPEN_APP_MS)
                    }
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = event.rawX - downRawX
                    val dy = event.rawY - downRawY
                    if (!dragging && hypot(dx, dy) > slopPx) {
                        dragging = true
                        mainHandler.removeCallbacks(longPressRunnable)
                        v.animate().scaleX(1.04f).scaleY(1.04f).setDuration(80L).start()
                    }
                    if (dragging) {
                        params.x = (startX + dx).toInt().coerceIn(0, (screenW - wrapPx).coerceAtLeast(0))
                        params.y = (startY + dy).toInt().coerceIn((40 * dp).toInt(), (screenH - wrapPx - (40 * dp).toInt()).coerceAtLeast((40 * dp).toInt()))
                        try { wm?.updateViewLayout(v, params) } catch (_: Exception) {}
                    }
                    true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    mainHandler.removeCallbacks(longPressRunnable)
                    v.animate().scaleX(1f).scaleY(1f).setDuration(100L).start()
                    if (dragging) {
                        val snapRight = (params.x + wrapPx / 2) > (screenW / 2)
                        params.x = if (snapRight) (screenW - wrapPx - margin).coerceAtLeast(0) else margin
                        try { wm?.updateViewLayout(v, params) } catch (_: Exception) {}
                        val yFrac = (params.y.toFloat() / screenH.coerceAtLeast(1)).coerceIn(0.12f, 0.88f)
                        AppSettings.update(this) {
                            it.copy(bubbleOnRightEdge = snapRight, bubbleYFraction = yFrac)
                        }
                    } else if (event.actionMasked == MotionEvent.ACTION_UP && !longPressTriggered) {
                        onBubbleTapped()
                    }
                    true
                }
                else -> false
            }
        }
    }

    private fun openMainActivity() {
        try {
            val intent = Intent(this, MainActivity::class.java).apply {
                addFlags(
                    Intent.FLAG_ACTIVITY_NEW_TASK or
                        Intent.FLAG_ACTIVITY_SINGLE_TOP or
                        Intent.FLAG_ACTIVITY_REORDER_TO_FRONT,
                )
            }
            startActivity(intent)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to launch MainActivity: ${e.message}")
        }
    }

    private fun createCapsuleOverlay(manager: WindowManager) {
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding((16 * dp).toInt(), (12 * dp).toInt(), (16 * dp).toInt(), (12 * dp).toInt())
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = 22 * dp
                setColor(COLOR_CAPSULE_BG)
                setStroke((1 * dp).toInt(), COLOR_CAPSULE_STROKE)
            }
            elevation = 14 * dp
            visibility = View.GONE
        }

        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        val dot = View(this).apply {
            background = circleDrawable(COLOR_CORAL)
        }
        header.addView(dot, LinearLayout.LayoutParams((9 * dp).toInt(), (9 * dp).toInt()).apply {
            marginEnd = (8 * dp).toInt()
        })

        val statusTv = TextView(this).apply {
            text = "Escuchando…"
            textSize = 13f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(COLOR_TEXT_PRIMARY)
        }
        header.addView(statusTv, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))

        val engineChip = TextView(this).apply {
            text = "ES · Local"
            textSize = 11f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(0xFFC7D2FE.toInt())
            setPadding((8 * dp).toInt(), (2 * dp).toInt(), (8 * dp).toInt(), (2 * dp).toInt())
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = 10 * dp
                setColor(0x336366F1)
            }
        }
        header.addView(
            engineChip,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ).apply { marginEnd = (8 * dp).toInt() },
        )

        val timerTv = TextView(this).apply {
            text = "0:00"
            textSize = 12f
            setTextColor(COLOR_TEXT_MUTED)
        }
        header.addView(timerTv)
        card.addView(header)

        val wave = WaveformOverlayView(this)
        card.addView(
            wave,
            LinearLayout.LayoutParams(
                (120 * dp).toInt(),
                (28 * dp).toInt(),
            ).apply {
                gravity = Gravity.CENTER_HORIZONTAL
                topMargin = (10 * dp).toInt()
                bottomMargin = (6 * dp).toInt()
            },
        )

        val tv = TextView(this).apply {
            textSize = 14.5f
            setTextColor(COLOR_TEXT_PRIMARY)
            setLineSpacing(0f, 1.2f)
            text = ""
        }
        val scroll = ScrollView(this).apply {
            addView(tv)
            visibility = View.GONE
        }
        card.addView(
            scroll,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ).apply {
                bottomMargin = (8 * dp).toInt()
            },
        )

        val actions = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.END
        }

        val cancelBtn = TextView(this).apply {
            text = "Cancelar"
            textSize = 12.5f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(COLOR_TEXT_MUTED)
            setPadding((14 * dp).toInt(), (7 * dp).toInt(), (14 * dp).toInt(), (7 * dp).toInt())
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = 16 * dp
                setColor(0x1AFFFFFF)
            }
            setOnClickListener { cancelCurrentSession(silent = false) }
        }
        actions.addView(
            cancelBtn,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ).apply { marginEnd = (8 * dp).toInt() },
        )

        val doneBtn = TextView(this).apply {
            text = "Listo ✓"
            textSize = 12.5f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(0xFFFFFFFF.toInt())
            setPadding((16 * dp).toInt(), (7 * dp).toInt(), (16 * dp).toInt(), (7 * dp).toInt())
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = 16 * dp
                setColor(COLOR_ACCENT)
            }
            setOnClickListener {
                if (sessionState == SessionState.RECORDING) stopRecordingAndFinish()
            }
        }
        actions.addView(doneBtn)
        card.addView(
            actions,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ).apply { topMargin = (4 * dp).toInt() },
        )

        val maxW = (screenW - (32 * dp).toInt()).coerceAtMost((360 * dp).toInt())
        val params = WindowManager.LayoutParams(
            maxW,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            y = (44 * dp).toInt()
        }

        capsuleView = card
        capsuleParams = params
        capsuleDot = dot
        capsuleStatus = statusTv
        capsuleEngineChip = engineChip
        capsuleTimer = timerTv
        waveformView = wave
        transcriptScroll = scroll
        transcriptText = tv
        capsuleCancelBtn = cancelBtn
        capsuleDoneBtn = doneBtn

        try {
            manager.addView(card, params)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to add capsule overlay: ${e.message}")
        }
    }

    private fun createToastOverlay(manager: WindowManager) {
        val pill = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding((14 * dp).toInt(), (9 * dp).toInt(), (14 * dp).toInt(), (9 * dp).toInt())
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = 20 * dp
                setColor(COLOR_CAPSULE_BG)
                setStroke((1 * dp).toInt(), 0x3310B981)
            }
            elevation = 10 * dp
            visibility = View.GONE
        }

        val msg = TextView(this).apply {
            textSize = 12.5f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(COLOR_TEXT_PRIMARY)
        }
        pill.addView(msg)

        val undo = TextView(this).apply {
            text = "Usar original"
            textSize = 12f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(0xFFA5B4FC.toInt())
            setPadding((12 * dp).toInt(), (2 * dp).toInt(), (2 * dp).toInt(), (2 * dp).toInt())
            visibility = View.GONE
            setOnClickListener { undoPolishToRaw() }
        }
        pill.addView(undo)

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            y = (48 * dp).toInt()
        }

        toastPill = pill
        toastParams = params
        toastMessage = msg
        toastUndoBtn = undo

        try {
            manager.addView(pill, params)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to add toast pill: ${e.message}")
        }
    }

    private fun removeOverlays() {
        val manager = wm ?: return
        listOf(bubbleContainer, capsuleView, toastPill).forEach { v ->
            if (v != null) {
                try { manager.removeView(v) } catch (_: Exception) {}
            }
        }
        bubbleContainer = null
        capsuleView = null
        toastPill = null
    }

    // --- Dictation Lifecycle ---

    private fun onBubbleTapped() {
        val settings = AppSettings.current(this)
        if (settings.hapticFeedback) {
            bubbleContainer?.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
        }
        when (sessionState) {
            SessionState.IDLE -> startRecordingSession()
            SessionState.RECORDING -> stopRecordingAndFinish()
            SessionState.PROCESSING -> cancelCurrentSession(silent = false)
        }
    }

    private fun startRecordingSession() {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            Toast.makeText(this, "Activa el permiso de micrófono en Local Wispr", Toast.LENGTH_LONG).show()
            return
        }

        val settings = AppSettings.current(this)
        val useGeminiCloud = settings.transcriptionMode == TranscriptionMode.GEMINI_CLOUD && settings.geminiApiKey.isNotBlank()

        if (!useGeminiCloud) {
            val activeModel = LocalTranscriber.resolveActiveModel(this, settings.selectedLocalModelId)
            if (activeModel == null) {
                Toast.makeText(this, "Descarga un modelo local o añade tu clave de Google Gemini en Local Wispr", Toast.LENGTH_LONG).show()
                return
            }
        }

        val focused = findFocus(AccessibilityNodeInfo.FOCUS_INPUT)
        if (focused != null && focused.isEditable && !focused.isPassword) {
            lastFocusedEditableNode = focused
        }
        val targetPackage = lastFocusedEditableNode?.packageName?.toString()
            ?: rootInActiveWindow?.packageName?.toString()
        val resolvedStyle = settings.writingStyleForPackage(targetPackage)
        activeWritingStyle = resolvedStyle

        activeScreenContext = if (settings.useScreenContext) {
            ScreenContextCapture.capture(this, lastFocusedEditableNode)
        } else {
            null
        }

        val gen = sessionGen.incrementAndGet()
        activeSettingsSnapshot = settings
        streamErrorDuringRecording = false
        synchronized(continuousLock) {
            continuousInsertedSegments.clear()
            continuousRawSegments.clear()
            continuousPolishError = null
        }
        sessionState = SessionState.RECORDING
        recordingStartMs = System.currentTimeMillis()

        val isOnPauseMode = settings.insertionTimingMode == InsertionTimingMode.ON_PAUSE
        val engineTag = when {
            useGeminiCloud && settings.geminiCloudMode == GeminiCloudMode.LIVE_STREAM -> "Gemini Live"
            useGeminiCloud -> "Gemini REST"
            else -> "Local"
        }
        val styleSuffix = if (resolvedStyle == WritingStyle.INFORMAL) " · Informal" else ""
        val statusText = if (isOnPauseMode) "Dictado en vivo (por pausas)…" else "Escuchando…"

        hideToastPill()
        updateBubbleAppearance(SessionState.RECORDING)
        showCapsule(
            status = statusText,
            engineChip = "${settings.language.shortBadge} · $engineTag$styleSuffix",
            showDone = true,
            showWave = true,
        )
        mainHandler.removeCallbacks(timerRunnable)
        mainHandler.post(timerRunnable)

        val minBuf = AudioRecord.getMinBufferSize(
            SAMPLE_RATE,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT,
        ).coerceAtLeast(CHUNK_BYTES * 2)

        val recorder = try {
            AudioRecord(
                MediaRecorder.AudioSource.VOICE_RECOGNITION,
                SAMPLE_RATE,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
                minBuf,
            )
        } catch (e: SecurityException) {
            failAndReset("Permiso de micrófono denegado")
            return
        }

        if (recorder.state != AudioRecord.STATE_INITIALIZED) {
            recorder.release()
            failAndReset("No se pudo iniciar el micrófono")
            return
        }

        val wavFile = File(cacheDir, "last_dictation.wav")
        val wav = PcmWavFileRecorder(wavFile, SAMPLE_RATE).apply { start() }
        audioRecord = recorder
        wavRecorder = wav
        recordingActive.set(true)

        val useGeminiLive = useGeminiCloud && settings.geminiCloudMode == GeminiCloudMode.LIVE_STREAM
        pauseSegmenter = if (isOnPauseMode && !useGeminiLive) {
            PauseSegmenter(sampleRate = SAMPLE_RATE, pauseDurationMs = settings.pauseDurationMs)
        } else {
            null
        }

        if (useGeminiLive) {
            geminiSession = GeminiLiveClient.startStream(
                apiKey = settings.geminiApiKey,
                model = settings.geminiLiveModel,
                language = settings.language,
                smartMode = settings.geminiSmartTranscription,
                customVocabulary = settings.parsedVocabulary(),
                listener = object : GeminiLiveClient.StreamListener {
                    override fun onTranscriptUpdate(committed: String, interim: String) {
                        if (sessionGen.get() != gen) return
                        mainHandler.post { renderLiveTranscript(committed, interim) }
                    }

                    override fun onSegmentCommitted(newSegment: String) {
                        if (sessionGen.get() != gen) return
                        if (isOnPauseMode && newSegment.isNotBlank()) {
                            val formattedSeg = WritingStyleFormatter.format(newSegment, activeWritingStyle)
                            if (formattedSeg.isEmpty()) return
                            synchronized(continuousLock) {
                                continuousInsertedSegments.add(formattedSeg)
                                continuousRawSegments.add(newSegment)
                            }
                            mainHandler.post {
                                if (sessionGen.get() == gen) {
                                    insertTextIntoFocusedField(formattedSeg)
                                }
                            }
                        }
                    }

                    override fun onFinalized(fullText: String) {
                        if (sessionGen.get() != gen) return
                        if (isOnPauseMode) {
                            finalizeContinuousSession(
                                gen = gen,
                                engineLabel = "Gemini Live",
                                trailingUninserted = computeTrailingDelta(fullText),
                            )
                        } else {
                            handleRawTranscriptReady(
                                gen = gen,
                                rawText = fullText,
                                engineLabel = "Gemini Live",
                                alreadySmartFormatted = settings.geminiSmartTranscription,
                            )
                        }
                    }

                    override fun onError(message: String, partialCommitted: String) {
                        if (sessionGen.get() != gen) return
                        Log.w(TAG, "Gemini Live stream error: $message")
                        streamErrorDuringRecording = true
                        if (sessionState == SessionState.PROCESSING) {
                            fallbackAfterCloudError(gen, message, partialCommitted)
                        } else {
                            mainHandler.post {
                                capsuleStatus?.text = "Grabando offline (respaldo)…"
                                capsuleDot?.background = circleDrawable(0xFFF59E0B.toInt())
                            }
                        }
                    }
                },
            )
        }

        recorder.startRecording()

        thread(name = "wispr-audio-capture") {
            val buf = ByteArray(CHUNK_BYTES)
            while (recordingActive.get() && sessionGen.get() == gen) {
                val read = recorder.read(buf, 0, buf.size)
                if (read > 0) {
                    wav.writePcm(buf, read)
                    if (!streamErrorDuringRecording) {
                        geminiSession?.sendPcm(buf, read)
                    }
                    pauseSegmenter?.feed(buf, read)?.let { segmentPcm ->
                        enqueueContinuousSegment(gen, segmentPcm, settings)
                    }
                    val level = WavCodec.computeNormalizedLevel(buf, read)
                    mainHandler.post { waveformView?.updateLevel(level) }
                }
            }
        }
    }

    private fun stopRecordingAndFinish() {
        val gen = sessionGen.get()
        recordingActive.set(false)
        mainHandler.removeCallbacks(timerRunnable)

        try { audioRecord?.stop() } catch (_: Exception) {}
        try { audioRecord?.release() } catch (_: Exception) {}
        audioRecord = null

        val bytesRecorded = wavRecorder?.finish() ?: 0L
        val settings = activeSettingsSnapshot
        val isOnPauseMode = settings.insertionTimingMode == InsertionTimingMode.ON_PAUSE
        val hasAlreadyInserted = synchronized(continuousLock) { continuousInsertedSegments.isNotEmpty() }

        if (bytesRecorded < SAMPLE_RATE / 4 && !hasAlreadyInserted) {
            cancelCurrentSession(silent = true)
            return
        }

        sessionState = SessionState.PROCESSING
        updateBubbleAppearance(SessionState.PROCESSING)
        waveformView?.reset()
        mainHandler.post {
            capsuleStatus?.text = if (isOnPauseMode) "Finalizando…" else "Transcribiendo…"
            capsuleDot?.background = circleDrawable(COLOR_ACCENT)
            capsuleDoneBtn?.visibility = View.GONE
            waveformView?.visibility = View.GONE
        }

        val useGeminiCloud = settings.transcriptionMode == TranscriptionMode.GEMINI_CLOUD && settings.geminiApiKey.isNotBlank()
        val useGeminiLive = useGeminiCloud && settings.geminiCloudMode == GeminiCloudMode.LIVE_STREAM

        if (isOnPauseMode && !useGeminiLive) {
            val tailPcm = pauseSegmenter?.flushRemaining()
            pauseSegmenter = null
            if (tailPcm != null && tailPcm.isNotEmpty()) {
                enqueueContinuousSegment(gen, tailPcm, settings)
            }
            val label = if (useGeminiCloud) "Gemini" else "Local"
            segmentExecutor.execute {
                if (sessionGen.get() != gen) return@execute
                finalizeContinuousSession(gen = gen, engineLabel = label, trailingUninserted = null)
            }
            return
        }

        when {
            useGeminiLive && !streamErrorDuringRecording && geminiSession != null -> {
                geminiSession?.finish()
            }
            useGeminiCloud && settings.geminiCloudMode == GeminiCloudMode.BATCH_REST -> {
                transcribeViaGeminiRest(gen, settings)
            }
            useGeminiCloud && streamErrorDuringRecording -> {
                fallbackAfterCloudError(gen, "Conexión interrumpida", geminiSession?.currentFullText().orEmpty())
            }
            else -> {
                transcribeLocally(gen, settings)
            }
        }
    }

    // --- Continuous On-Pause Segment Worker ---

    private fun enqueueContinuousSegment(gen: Long, segmentPcm: ByteArray, settings: WisprSettings) {
        segmentExecutor.execute {
            if (sessionGen.get() != gen) return@execute
            val useGeminiRest = settings.transcriptionMode == TranscriptionMode.GEMINI_CLOUD &&
                settings.geminiApiKey.isNotBlank()

            val rawText = if (useGeminiRest) {
                transcribePcmSyncViaGeminiRest(segmentPcm, settings)
                    ?: if (settings.autoFallbackToLocal) transcribePcmSyncLocally(segmentPcm, settings) else ""
            } else {
                transcribePcmSyncLocally(segmentPcm, settings)
            }.trim()

            if (sessionGen.get() != gen || rawText.isEmpty()) return@execute

            val polishResult = if (settings.enableGeminiPolish &&
                settings.polishStyle != PolishStyle.VERBATIM &&
                settings.geminiApiKey.isNotBlank() &&
                !useGeminiRest
            ) {
                polishSyncWithGemini(rawText, settings)
            } else {
                null
            }
            if (polishResult != null && polishResult.text.isNullOrBlank()) {
                val err = polishResult.error ?: "timeout"
                Log.w(TAG, "Continuous Gemini polish failed: $err")
                synchronized(continuousLock) { continuousPolishError = err }
            }
            val polishedOrRaw = polishResult?.text?.takeIf { it.isNotBlank() } ?: rawText
            val finalPiece = WritingStyleFormatter.format(polishedOrRaw, activeWritingStyle)

            if (sessionGen.get() != gen || finalPiece.isEmpty()) return@execute

            val previewAll = synchronized(continuousLock) {
                continuousRawSegments.add(rawText)
                continuousInsertedSegments.add(finalPiece)
                continuousInsertedSegments.joinToString(" ")
            }

            mainHandler.post {
                if (sessionGen.get() != gen) return@post
                insertTextIntoFocusedField(finalPiece)
                renderLiveTranscript(previewAll, "")
            }
        }
    }

    private fun computeTrailingDelta(fullText: String): String? {
        val cleanFull = WritingStyleFormatter.format(fullText, activeWritingStyle)
        if (cleanFull.isEmpty()) return null
        val already = synchronized(continuousLock) { continuousInsertedSegments.joinToString(" ").trim() }
        if (already.isEmpty()) return cleanFull
        if (cleanFull.equals(already, ignoreCase = true)) return null
        if (cleanFull.startsWith(already)) {
            return cleanFull.substring(already.length).trim().takeIf { it.isNotEmpty() }
        }
        return null
    }

    private fun finalizeContinuousSession(gen: Long, engineLabel: String, trailingUninserted: String?) {
        if (sessionGen.get() != gen) return
        val settings = activeSettingsSnapshot
        val formattedTrailing = trailingUninserted
            ?.let { WritingStyleFormatter.format(it, activeWritingStyle) }
            ?.takeIf { it.isNotEmpty() }

        if (formattedTrailing != null) {
            synchronized(continuousLock) {
                continuousInsertedSegments.add(formattedTrailing)
                continuousRawSegments.add(trailingUninserted.trim())
            }
        }

        val combinedFinal: String
        val combinedRaw: String
        val polishErr: String?
        synchronized(continuousLock) {
            combinedFinal = continuousInsertedSegments.joinToString(" ").trim()
            combinedRaw = continuousRawSegments.joinToString(" ").trim()
            polishErr = continuousPolishError
        }

        if (combinedFinal.isEmpty()) {
            failAndReset("No se reconoció voz")
            return
        }

        DictationHistory.add(
            this,
            DictationEntry(
                finalText = combinedFinal,
                rawText = combinedRaw.ifEmpty { combinedFinal },
                engineLabel = "$engineLabel (continuo)",
                languageCode = settings.language.code,
                polished = combinedFinal != combinedRaw,
            ),
        )

        mainHandler.post {
            if (sessionGen.get() != gen) return@post
            if (formattedTrailing != null) {
                insertTextIntoFocusedField(formattedTrailing)
            }
            if (settings.alwaysCopyToClipboard) {
                copyToClipboard(combinedFinal)
            }
            resetToIdle()
            val msg = when {
                polishErr != null -> "✓ Insertado (pulido falló: ${summarizeError(polishErr)})"
                settings.alwaysCopyToClipboard -> "✓ Dictado completo (copiado)"
                else -> "✓ Dictado completado"
            }
            showToastPill(msg, showUndo = false)
        }
    }

    private fun transcribePcmSyncLocally(pcm: ByteArray, settings: WisprSettings): String {
        val samples = WavCodec.pcm16ToFloatArray(pcm)
        if (samples.isEmpty()) return ""
        val engine = getOrLoadLocalEngine(settings) ?: return ""
        return engine.transcribe(samples, SAMPLE_RATE).trim()
    }

    private fun transcribePcmSyncViaGeminiRest(pcm: ByteArray, settings: WisprSettings): String? {
        val wavBytes = ByteArrayOutputStream(WavCodec.WAV_HEADER_BYTES + pcm.size).apply {
            write(WavCodec.buildHeader(pcm.size, SAMPLE_RATE))
            write(pcm)
        }.toByteArray()

        val latch = CountDownLatch(1)
        var textOut: String? = null
        val call = GeminiLiveClient.transcribeWavRest(
            wavBytes = wavBytes,
            apiKey = settings.geminiApiKey,
            model = settings.geminiRestModel,
            language = settings.language,
            smartMode = settings.geminiSmartTranscription,
            customVocabulary = settings.parsedVocabulary(),
        ) { res ->
            textOut = res.text?.trim()
            latch.countDown()
        }
        activeHttpCall = call
        latch.await(25, TimeUnit.SECONDS)
        return textOut
    }

    private fun polishSyncWithGemini(rawText: String, settings: WisprSettings): GeminiPostProcessor.Result {
        val latch = CountDownLatch(1)
        var resultOut = GeminiPostProcessor.Result(null, "timeout")
        val call = GeminiPostProcessor.polish(
            rawText = rawText,
            apiKey = settings.geminiApiKey,
            style = settings.polishStyle,
            language = settings.language,
            model = settings.geminiRestModel,
            context = activeScreenContext,
            vocabulary = settings.parsedVocabulary(),
        ) { res ->
            resultOut = res.copy(text = res.text?.trim())
            latch.countDown()
        }
        activeHttpCall = call
        latch.await(16, TimeUnit.SECONDS)
        return resultOut
    }

    private fun getOrLoadLocalEngine(settings: WisprSettings): LocalTranscriber? =
        synchronized(localModelLock) {
            val targetModel = LocalTranscriber.resolveActiveModel(this, settings.selectedLocalModelId)
            if (targetModel == null) {
                null
            } else {
                val cur = localTranscriber
                if (cur == null ||
                    cur.modelArchive != targetModel.archive ||
                    (targetModel.supportsExplicitLanguage && cur.language != settings.language)
                ) {
                    cur?.release()
                    localTranscriber = LocalTranscriber.create(this, targetModel, settings.language)
                }
                localTranscriber
            }
        }

    // --- On-Stop (Batch) Flow ---

    private fun transcribeViaGeminiRest(gen: Long, settings: WisprSettings) {
        val wavFile = wavRecorder?.file ?: run {
            failAndReset("Audio no disponible")
            return
        }
        thread(name = "gemini-rest-asr") {
            val wavBytes = try { wavFile.readBytes() } catch (e: Exception) {
                failAndReset("Error leyendo audio")
                return@thread
            }
            activeHttpCall = GeminiLiveClient.transcribeWavRest(
                wavBytes = wavBytes,
                apiKey = settings.geminiApiKey,
                model = settings.geminiRestModel,
                language = settings.language,
                smartMode = settings.geminiSmartTranscription,
                customVocabulary = settings.parsedVocabulary(),
            ) { result ->
                if (sessionGen.get() != gen) return@transcribeWavRest
                if (!result.text.isNullOrBlank()) {
                    handleRawTranscriptReady(
                        gen = gen,
                        rawText = result.text,
                        engineLabel = "Gemini",
                        alreadySmartFormatted = settings.geminiSmartTranscription,
                    )
                } else {
                    fallbackAfterCloudError(gen, result.error ?: "Error Gemini", "")
                }
            }
        }
    }

    private fun fallbackAfterCloudError(gen: Long, errorMsg: String, partial: String) {
        val settings = activeSettingsSnapshot
        val hasLocal = LocalTranscriber.resolveActiveModel(this, settings.selectedLocalModelId) != null
        if (settings.autoFallbackToLocal && hasLocal) {
            Log.w(TAG, "Cloud error ($errorMsg); falling back to local model")
            mainHandler.post {
                capsuleStatus?.text = "Usando modelo local…"
            }
            transcribeLocally(gen, settings, engineLabel = "Local (respaldo)")
            return
        }
        if (partial.isNotBlank()) {
            handleRawTranscriptReady(gen, partial, "Gemini (parcial)", alreadySmartFormatted = false)
        } else {
            failAndReset("Gemini: $errorMsg")
        }
    }

    private fun transcribeLocally(
        gen: Long,
        settings: WisprSettings,
        engineLabel: String = "Local",
    ) {
        val wavFile = wavRecorder?.file ?: run {
            failAndReset("Audio no disponible")
            return
        }
        thread(name = "local-asr-decode") {
            val samples = try { WavCodec.readWavToFloatArray(wavFile) } catch (e: Exception) {
                failAndReset("Error leyendo grabación")
                return@thread
            }
            if (samples.isEmpty()) {
                failAndReset("No se detectó voz")
                return@thread
            }

            val engine = getOrLoadLocalEngine(settings)
            if (sessionGen.get() != gen) return@thread
            if (engine == null) {
                failAndReset("Descarga un modelo local en la app")
                return@thread
            }

            val text = engine.transcribe(samples, SAMPLE_RATE)
            if (sessionGen.get() != gen) return@thread

            if (text.isBlank()) {
                failAndReset("No se reconoció voz")
            } else {
                handleRawTranscriptReady(
                    gen = gen,
                    rawText = text,
                    engineLabel = engineLabel,
                    alreadySmartFormatted = false,
                )
            }
        }
    }

    private fun handleRawTranscriptReady(
        gen: Long,
        rawText: String,
        engineLabel: String,
        alreadySmartFormatted: Boolean,
    ) {
        val cleanedRaw = rawText.trim()
        if (cleanedRaw.isEmpty()) {
            failAndReset("No se reconoció texto")
            return
        }

        val settings = activeSettingsSnapshot
        val shouldPolish = settings.enableGeminiPolish &&
            settings.polishStyle != PolishStyle.VERBATIM &&
            settings.geminiApiKey.isNotBlank() &&
            (!alreadySmartFormatted || settings.polishStyle != PolishStyle.NATURAL || settings.useScreenContext)

        if (!shouldPolish) {
            finishWithFinalText(gen, finalText = cleanedRaw, rawText = cleanedRaw, engineLabel = engineLabel, polished = false)
            return
        }

        mainHandler.post {
            capsuleStatus?.text = "Puliendo con Gemini…"
            renderLiveTranscript(cleanedRaw, "")
        }

        activeHttpCall = GeminiPostProcessor.polish(
            rawText = cleanedRaw,
            apiKey = settings.geminiApiKey,
            style = settings.polishStyle,
            language = settings.language,
            model = settings.geminiRestModel,
            context = activeScreenContext,
            vocabulary = settings.parsedVocabulary(),
        ) { res ->
            if (sessionGen.get() != gen) return@polish
            if (!res.text.isNullOrBlank()) {
                finishWithFinalText(gen, finalText = res.text, rawText = cleanedRaw, engineLabel = "$engineLabel + Gemini", polished = true)
            } else {
                Log.w(TAG, "Gemini polish failed: ${res.error}")
                finishWithFinalText(
                    gen = gen,
                    finalText = cleanedRaw,
                    rawText = cleanedRaw,
                    engineLabel = engineLabel,
                    polished = false,
                    polishError = res.error ?: "sin respuesta",
                )
            }
        }
    }

    private fun finishWithFinalText(
        gen: Long,
        finalText: String,
        rawText: String,
        engineLabel: String,
        polished: Boolean,
        polishError: String? = null,
    ) {
        if (sessionGen.get() != gen) return
        val settings = activeSettingsSnapshot
        val styledFinal = WritingStyleFormatter.format(finalText, activeWritingStyle)
        val styledRaw = WritingStyleFormatter.format(rawText, activeWritingStyle)
        if (styledFinal.isEmpty()) {
            failAndReset("No se reconoció texto")
            return
        }

        DictationHistory.add(
            this,
            DictationEntry(
                finalText = styledFinal,
                rawText = styledRaw,
                engineLabel = engineLabel,
                languageCode = settings.language.code,
                polished = polished,
            ),
        )

        mainHandler.post {
            if (sessionGen.get() != gen) return@post
            val inserted = insertTextIntoFocusedField(styledFinal)
            if (settings.alwaysCopyToClipboard) {
                copyToClipboard(styledFinal)
            }
            lastRawUndoText = if (polished && styledRaw != styledFinal) styledRaw else null
            lastInsertedPolishedText = if (polished && styledRaw != styledFinal) styledFinal else null

            resetToIdle()
            val msg = when {
                inserted && polishError != null -> "✓ Insertado (pulido falló: ${summarizeError(polishError)})"
                inserted && polished && settings.alwaysCopyToClipboard -> "✓ Pulido, insertado y copiado"
                inserted && polished -> "✓ Pulido e insertado"
                inserted && engineLabel.contains("respaldo") -> "✓ Insertado (respaldo local)"
                inserted && settings.alwaysCopyToClipboard -> "✓ Insertado y copiado"
                inserted -> "✓ Insertado"
                else -> "Copiado al portapapeles"
            }
            showToastPill(msg, showUndo = inserted && lastRawUndoText != null)
        }
    }

    private fun summarizeError(error: String): String {
        val e = error.lowercase()
        return when {
            "429" in e || "quota" in e || "resource_exhausted" in e -> "límite cuota"
            "401" in e || "403" in e || "api key" in e || "permission" in e -> "clave API"
            "400" in e || "invalid" in e -> "petición 400"
            "timeout" in e || "timed out" in e -> "tiempo agotado"
            "unable to resolve" in e || "network" in e || "failed to connect" in e || "red" in e -> "sin red"
            else -> error.take(26).trim()
        }
    }

    private fun cancelCurrentSession(silent: Boolean) {
        sessionGen.incrementAndGet()
        recordingActive.set(false)
        mainHandler.removeCallbacks(timerRunnable)

        try { audioRecord?.stop() } catch (_: Exception) {}
        try { audioRecord?.release() } catch (_: Exception) {}
        audioRecord = null

        wavRecorder?.discard()
        wavRecorder = null

        pauseSegmenter?.reset()
        pauseSegmenter = null

        geminiSession?.cancel()
        geminiSession = null

        activeHttpCall?.cancel()
        activeHttpCall = null

        mainHandler.post {
            resetToIdle()
            if (!silent) showToastPill("Dictado cancelado", showUndo = false)
        }
    }

    private fun failAndReset(reason: String) {
        mainHandler.post {
            resetToIdle()
            Toast.makeText(this, reason, Toast.LENGTH_SHORT).show()
        }
    }

    private fun resetToIdle() {
        sessionState = SessionState.IDLE
        geminiSession = null
        activeHttpCall = null
        pauseSegmenter = null
        updateBubbleAppearance(SessionState.IDLE)
        hideCapsule()
        evaluateFocusVisibility()
    }

    // --- Reliable Cross-App Text Insertion (with WhatsApp hint-text protection) ---

    private fun insertTextIntoFocusedField(textToInsert: String): Boolean {
        val cleanText = textToInsert.trim()
        if (cleanText.isEmpty()) return false

        // Direct in-app insertion for the Quick Test box (Compose OutlinedTextField) — never touches clipboard
        val sandboxHandler = if (sandboxFocused) sandboxInsertHandler else null
        if (sandboxHandler != null) {
            sandboxHandler.invoke(cleanText)
            return true
        }

        val target = resolveEditableTarget()
        if (target == null) {
            copyToClipboard(cleanText)
            return false
        }

        val showingHint = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && target.isShowingHintText
        val hint = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) target.hintText?.toString() else null
        val existing = TextInsertionHelper.resolveExistingText(
            rawText = target.text?.toString(),
            hintText = hint,
            isShowingHintText = showingHint,
            selectionStart = target.textSelectionStart,
            selectionEnd = target.textSelectionEnd,
        )

        val plan = TextInsertionHelper.buildInsertPlan(
            existingText = existing,
            rawSelectionStart = target.textSelectionStart,
            rawSelectionEnd = target.textSelectionEnd,
            textToInsert = cleanText,
        )

        val setArgs = Bundle().apply {
            putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, plan.newText)
        }
        val setOk = target.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, setArgs)
        if (setOk) {
            val selArgs = Bundle().apply {
                putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_START_INT, plan.newCursorPos)
                putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_END_INT, plan.newCursorPos)
            }
            target.performAction(AccessibilityNodeInfo.ACTION_SET_SELECTION, selArgs)
            return true
        }

        // Fallback: temporary clipboard + ACTION_PASTE; restore previous clipboard if alwaysCopyToClipboard is off
        val keepClipboard = AppSettings.current(this).alwaysCopyToClipboard
        val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        val previousClip = if (!keepClipboard) {
            try { cm.primaryClip } catch (_: Exception) { null }
        } else {
            null
        }
        copyToClipboard(cleanText)
        val pasted = target.performAction(AccessibilityNodeInfo.ACTION_PASTE)
        if (pasted && !keepClipboard) {
            mainHandler.postDelayed({
                try {
                    if (previousClip != null) {
                        cm.setPrimaryClip(previousClip)
                    } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                        cm.clearPrimaryClip()
                    }
                } catch (_: Exception) {
                }
            }, 300L)
        }
        return pasted
    }

    private fun undoPolishToRaw() {
        val raw = lastRawUndoText ?: return
        val polished = lastInsertedPolishedText ?: return
        lastRawUndoText = null
        lastInsertedPolishedText = null
        hideToastPill()

        val sandboxUndo = if (sandboxFocused) sandboxReplaceHandler else null
        if (sandboxUndo != null) {
            sandboxUndo.invoke(polished, raw)
            if (AppSettings.current(this).alwaysCopyToClipboard) {
                copyToClipboard(raw)
            }
            showToastPill("Restaurado original", showUndo = false)
            return
        }

        val target = resolveEditableTarget() ?: return
        val current = target.text?.toString() ?: return
        val idx = current.lastIndexOf(polished)
        if (idx >= 0) {
            val replaced = current.substring(0, idx) + raw + current.substring(idx + polished.length)
            val args = Bundle().apply {
                putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, replaced)
            }
            target.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
            if (AppSettings.current(this).alwaysCopyToClipboard) {
                copyToClipboard(raw)
            }
            showToastPill("Restaurado original", showUndo = false)
        }
    }

    private fun resolveEditableTarget(): AccessibilityNodeInfo? {
        val direct = try { findFocus(AccessibilityNodeInfo.FOCUS_INPUT) } catch (_: Exception) { null }
        if (direct != null && direct.isEditable && !direct.isPassword) {
            lastFocusedEditableNode = direct
            return direct
        }
        try {
            val winList = windows
            if (winList != null) {
                for (w in winList) {
                    if (w.type == AccessibilityWindowInfo.TYPE_APPLICATION) {
                        val innerFocused = w.root?.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)
                        if (innerFocused != null && innerFocused.isEditable && !innerFocused.isPassword) {
                            lastFocusedEditableNode = innerFocused
                            return innerFocused
                        }
                    }
                }
            }
        } catch (_: Exception) {
        }
        val cached = lastFocusedEditableNode
        if (cached != null) {
            return try {
                if (cached.refresh() && cached.isEditable && !cached.isPassword) cached else null
            } catch (_: Exception) {
                null
            }
        }
        return null
    }

    private fun copyToClipboard(text: String) {
        val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText("Local Wispr", text))
    }

    // --- UI Helpers ---

    private fun updateBubbleAppearance(state: SessionState) {
        val settings = AppSettings.current(this)
        val iconRes = iconResFor(settings.bubbleIconStyle)
        when (state) {
            SessionState.IDLE -> {
                micCircle?.background = bubbleBackgroundDrawable(COLOR_BG_IDLE, 0x33FFFFFF, settings)
                micCircle?.setImageResource(iconRes)
                micSpinner?.visibility = View.GONE
                langBadge?.visibility = View.VISIBLE
                if (bubbleVisible) bubbleContainer?.alpha = settings.bubbleAlpha
            }
            SessionState.RECORDING -> {
                micCircle?.background = bubbleBackgroundDrawable(COLOR_BG_RECORDING, 0x66FFFFFF, settings)
                micCircle?.setImageResource(iconRes)
                micSpinner?.visibility = View.GONE
                langBadge?.visibility = View.GONE
                bubbleContainer?.alpha = 1f
            }
            SessionState.PROCESSING -> {
                micCircle?.background = bubbleBackgroundDrawable(COLOR_BG_BUSY, 0x44FFFFFF, settings)
                micCircle?.setImageDrawable(null)
                micSpinner?.visibility = View.VISIBLE
                langBadge?.visibility = View.GONE
                bubbleContainer?.alpha = 1f
            }
        }
    }

    private fun showCapsule(status: String, engineChip: String, showDone: Boolean, showWave: Boolean) {
        capsuleStatus?.text = status
        capsuleEngineChip?.text = engineChip
        capsuleTimer?.text = "0:00"
        capsuleDot?.background = circleDrawable(COLOR_CORAL)
        capsuleDoneBtn?.visibility = if (showDone) View.VISIBLE else View.GONE
        waveformView?.visibility = if (showWave) View.VISIBLE else View.GONE
        waveformView?.reset()
        transcriptText?.text = ""
        transcriptScroll?.visibility = View.GONE

        val card = capsuleView ?: return
        card.visibility = View.VISIBLE
        card.alpha = 0f
        card.translationY = -18 * dp
        card.animate().alpha(1f).translationY(0f).setDuration(180L).start()
    }

    private fun hideCapsule() {
        val card = capsuleView ?: return
        if (card.visibility != View.VISIBLE) return
        card.animate()
            .alpha(0f)
            .translationY(-14 * dp)
            .setDuration(140L)
            .withEndAction { card.visibility = View.GONE }
            .start()
    }

    private fun renderLiveTranscript(committed: String, interim: String) {
        val tv = transcriptText ?: return
        val scroll = transcriptScroll ?: return
        if (committed.isBlank() && interim.isBlank()) {
            scroll.visibility = View.GONE
            return
        }
        val sb = SpannableStringBuilder()
        if (committed.isNotBlank()) {
            sb.append(committed.trim())
        }
        if (interim.isNotBlank()) {
            if (sb.isNotEmpty()) sb.append(" ")
            val start = sb.length
            sb.append(interim.trim())
            sb.setSpan(ForegroundColorSpan(COLOR_TEXT_INTERIM), start, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
        tv.text = sb
        scroll.visibility = View.VISIBLE
        scroll.post { scroll.fullScroll(View.FOCUS_DOWN) }
    }

    private fun showToastPill(message: String, showUndo: Boolean) {
        mainHandler.removeCallbacks(pendingHideToastRunnable)
        toastMessage?.text = message
        toastUndoBtn?.visibility = if (showUndo) View.VISIBLE else View.GONE
        val pill = toastPill ?: return
        pill.visibility = View.VISIBLE
        pill.alpha = 0f
        pill.animate().alpha(1f).setDuration(150L).start()
        mainHandler.postDelayed(pendingHideToastRunnable, if (showUndo) 4200L else 2400L)
    }

    private fun hideToastPill() {
        mainHandler.removeCallbacks(pendingHideToastRunnable)
        val pill = toastPill ?: return
        if (pill.visibility != View.VISIBLE) return
        pill.animate().alpha(0f).setDuration(140L).withEndAction {
            pill.visibility = View.GONE
        }.start()
    }

    private fun bubbleBackgroundDrawable(fillColor: Int, strokeColor: Int, settings: WisprSettings): GradientDrawable =
        GradientDrawable().apply {
            if (settings.bubbleShape == BubbleShape.ROUNDED_SQUARE) {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = (settings.bubbleSizeDp * dp) * 0.28f
            } else {
                shape = GradientDrawable.OVAL
            }
            setColor(fillColor)
            if (strokeColor != 0) {
                setStroke((1.5f * dp).toInt(), strokeColor)
            }
        }

    private fun circleDrawable(fillColor: Int, strokeColor: Int = 0): GradientDrawable =
        GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(fillColor)
            if (strokeColor != 0) {
                setStroke((1.5f * dp).toInt(), strokeColor)
            }
        }
}
