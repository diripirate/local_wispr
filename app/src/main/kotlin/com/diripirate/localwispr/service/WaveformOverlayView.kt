package com.diripirate.localwispr.service

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.view.View
import kotlin.math.sin

/**
 * Lightweight, silky-smooth Wispr-style live voice waveform visualizer.
 * Reacts in real time to microphone RMS levels without allocating objects during draw.
 */
class WaveformOverlayView(context: Context) : View(context) {
    private val barCount = 9
    private val barHeights = FloatArray(barCount) { 0.16f }
    private val targetHeights = FloatArray(barCount) { 0.16f }
    private var phase = 0f
    private var activeLevel = 0f

    private val barPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = 0xFF818CF8.toInt()
    }
    private val centerBarPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = 0xFFFFFFFF.toInt()
    }
    private val rect = RectF()

    fun updateLevel(normalizedLevel: Float) {
        activeLevel = normalizedLevel.coerceIn(0f, 1f)
        phase += 0.55f
        val mid = barCount / 2f
        for (i in 0 until barCount) {
            val distFromCenter = kotlin.math.abs(i - mid) / mid
            val envelope = 1f - distFromCenter * 0.55f
            val wave = 0.55f + 0.45f * sin(phase + i * 0.85f)
            val base = 0.16f + activeLevel * 0.84f * envelope * wave
            targetHeights[i] = base.coerceIn(0.14f, 1f)
        }
        invalidate()
    }

    fun reset() {
        activeLevel = 0f
        for (i in 0 until barCount) {
            barHeights[i] = 0.16f
            targetHeights[i] = 0.16f
        }
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        val slotW = w / barCount
        val barW = (slotW * 0.48f).coerceAtLeast(3f)
        val radius = barW / 2f
        val cy = h / 2f
        var needsNextFrame = false

        for (i in 0 until barCount) {
            val diff = targetHeights[i] - barHeights[i]
            if (kotlin.math.abs(diff) > 0.01f) {
                barHeights[i] += diff * 0.35f
                needsNextFrame = true
            } else {
                barHeights[i] = targetHeights[i]
            }

            val barH = (h * barHeights[i]).coerceAtLeast(barW)
            val cx = slotW * i + slotW / 2f
            rect.set(cx - barW / 2f, cy - barH / 2f, cx + barW / 2f, cy + barH / 2f)
            val paint = if (i in 3..5) centerBarPaint else barPaint
            canvas.drawRoundRect(rect, radius, radius, paint)
        }

        if (needsNextFrame) {
            postInvalidateOnAnimation()
        }
    }
}
