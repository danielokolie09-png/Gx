package com.example.overlay

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.os.Handler
import android.os.Looper
import android.view.View

/**
 * Lightweight native Android View drawing the same GMX green blocky character
 * with the GMX logo on its chest, peeking out from the overlay edge every ~12 seconds.
 *
 * Animation sequence (12s total cycle):
 * - 0.0s .. 0.9s: Peeks out from the right edge of the overlay
 * - 0.9s .. 1.7s: Looks left
 * - 1.7s .. 2.5s: Looks right
 * - 2.5s .. 3.1s: Tilts head and blinks
 * - 3.1s .. 3.8s: Slides back inside
 * - 3.8s .. 12.0s: Hidden cleanly inside (sleeps with zero redraws to save battery)
 */
class GmxOverlayCharacterView(context: Context) : View(context) {

    private val handler = Handler(Looper.getMainLooper())
    private var isAnimating = false
    private var cycleStartMs = 0L

    private val cycleTotalMs = 12_000L
    private val activeWindowMs = 3_800L
    private val frameDelayMs = 40L // ~25 fps only while peeking

    private val paintFill = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val paintStroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        color = Color.parseColor("#0A2013")
        strokeWidth = 2.5f
    }
    private val paintLogo = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#D8F3DC")
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        textAlign = Paint.Align.CENTER
    }

    private val rect = RectF()

    private val tickRunnable = object : Runnable {
        override fun run() {
            if (!isAnimating) return
            val elapsed = (System.currentTimeMillis() - cycleStartMs) % cycleTotalMs
            if (elapsed <= activeWindowMs) {
                visibility = VISIBLE
                invalidate()
                handler.postDelayed(this, frameDelayMs)
            } else {
                visibility = INVISIBLE
                val sleepMs = (cycleTotalMs - elapsed).coerceAtLeast(250L)
                handler.postDelayed(this, sleepMs)
            }
        }
    }

    init {
        isClickable = false
        isFocusable = false
        visibility = INVISIBLE
    }

    fun setAnimationEnabled(enabled: Boolean) {
        if (enabled && !isAnimating) {
            isAnimating = true
            cycleStartMs = System.currentTimeMillis()
            handler.removeCallbacks(tickRunnable)
            handler.post(tickRunnable)
        } else if (!enabled && isAnimating) {
            isAnimating = false
            handler.removeCallbacks(tickRunnable)
            visibility = GONE
        } else if (!enabled) {
            visibility = GONE
        }
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        isAnimating = false
        handler.removeCallbacks(tickRunnable)
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (!isAnimating) return
        val elapsed = (System.currentTimeMillis() - cycleStartMs) % cycleTotalMs
        if (elapsed > activeWindowMs) return

        val t = elapsed.toFloat() / activeWindowMs.toFloat()
        val peekProgress: Float
        var lookOffsetX = 0f
        var headTiltDeg = 0f
        var isBlinking = false

        when {
            t < 0.24f -> {
                // Slide out from right edge
                val p = t / 0.24f
                peekProgress = p
                lookOffsetX = 0f
            }
            t < 0.45f -> {
                // Look left
                peekProgress = 1f
                lookOffsetX = -1f
                headTiltDeg = -4f
            }
            t < 0.66f -> {
                // Look right
                peekProgress = 1f
                lookOffsetX = 1f
                headTiltDeg = 4f
            }
            t < 0.82f -> {
                // Blink and tilt head
                val p = (t - 0.66f) / 0.16f
                peekProgress = 1f
                lookOffsetX = 0f
                headTiltDeg = if (p < 0.5f) -6f else 3f
                isBlinking = p in 0.25f..0.7f
            }
            else -> {
                // Slide back inside
                val p = (t - 0.82f) / 0.18f
                peekProgress = (1f - p).coerceIn(0f, 1f)
            }
        }

        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        val slideX = w * (1f - peekProgress)
        canvas.save()
        canvas.translate(slideX, 0f)

        val unit = minOf(w / 5.5f, h / 8.5f)
        val cx = w * 0.52f
        val headSize = unit * 3.3f
        val bodyW = unit * 3.3f
        val bodyH = unit * 3.4f
        val headTop = h * 0.10f
        val bodyTop = headTop + headSize

        // Torso with GMX chest emblem
        paintFill.color = Color.parseColor("#1B4D2E")
        rect.set(cx - bodyW * 0.5f, bodyTop, cx + bodyW * 0.5f, bodyTop + bodyH)
        canvas.drawRect(rect, paintFill)
        canvas.drawRect(rect, paintStroke)

        paintLogo.textSize = unit * 1.15f
        val textY = bodyTop + bodyH * 0.5f - (paintLogo.descent() + paintLogo.ascent()) * 0.5f
        canvas.drawText("GMX", cx, textY, paintLogo)

        // Arms peeking on sides
        paintFill.color = Color.parseColor("#52B788")
        val armW = unit * 0.9f
        rect.set(cx - bodyW * 0.5f - armW, bodyTop, cx - bodyW * 0.5f, bodyTop + bodyH * 0.85f)
        canvas.drawRect(rect, paintFill)
        canvas.drawRect(rect, paintStroke)

        // Head with subtle tilt
        canvas.save()
        canvas.rotate(headTiltDeg, cx, bodyTop)

        paintFill.color = Color.parseColor("#3E9C5C")
        rect.set(cx - headSize * 0.5f, headTop, cx + headSize * 0.5f, headTop + headSize)
        canvas.drawRect(rect, paintFill)

        // Hair cap
        paintFill.color = Color.parseColor("#143A22")
        rect.set(cx - headSize * 0.5f, headTop, cx + headSize * 0.5f, headTop + headSize * 0.28f)
        canvas.drawRect(rect, paintFill)

        rect.set(cx - headSize * 0.5f, headTop, cx + headSize * 0.5f, headTop + headSize)
        canvas.drawRect(rect, paintStroke)

        // Eyes
        val eyeY = headTop + headSize * 0.46f
        val eyeW = unit * 0.72f
        val eyeH = if (isBlinking) unit * 0.16f else unit * 0.65f
        val shift = lookOffsetX * unit * 0.2f
        val leftEyeX = cx - headSize * 0.30f + shift
        val rightEyeX = cx + headSize * 0.08f + shift

        if (isBlinking) {
            paintFill.color = Color.parseColor("#0A2013")
            canvas.drawRect(leftEyeX, eyeY + unit * 0.25f, leftEyeX + eyeW, eyeY + unit * 0.25f + eyeH, paintFill)
            canvas.drawRect(rightEyeX, eyeY + unit * 0.25f, rightEyeX + eyeW, eyeY + unit * 0.25f + eyeH, paintFill)
        } else {
            paintFill.color = Color.parseColor("#F6FBF8")
            canvas.drawRect(leftEyeX, eyeY, leftEyeX + eyeW, eyeY + eyeH, paintFill)
            canvas.drawRect(rightEyeX, eyeY, rightEyeX + eyeW, eyeY + eyeH, paintFill)

            paintFill.color = Color.parseColor("#0D1E14")
            val pupilW = eyeW * 0.55f
            val pupilOffset = when {
                lookOffsetX < 0f -> 0f
                lookOffsetX > 0f -> eyeW - pupilW
                else -> (eyeW - pupilW) * 0.5f
            }
            canvas.drawRect(leftEyeX + pupilOffset, eyeY, leftEyeX + pupilOffset + pupilW, eyeY + eyeH, paintFill)
            canvas.drawRect(rightEyeX + pupilOffset, eyeY, rightEyeX + pupilOffset + pupilW, eyeY + eyeH, paintFill)
        }

        canvas.restore()
        canvas.restore()
    }
}
