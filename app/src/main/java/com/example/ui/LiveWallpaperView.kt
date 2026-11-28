package com.example.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Shader
import android.os.SystemClock
import android.util.AttributeSet
import android.view.View
import com.example.model.WallpaperPresets
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

class LiveWallpaperView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    private var mode: String = WallpaperPresets.ID_LIVE_AURORA
    private var isAnimating: Boolean = false
    private val startTimeMs: Long = SystemClock.uptimeMillis()

    private val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val wavePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val starPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
    private val latticePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 2f
    }
    private val wavePath = Path()

    private data class Star(val xNorm: Float, val yNorm: Float, val radius: Float, val phase: Float)

    private val stars = List(64) { idx ->
        val seed = (idx * 73 + 19) % 997
        val seed2 = (idx * 137 + 43) % 991
        Star(
            xNorm = seed / 997f,
            yNorm = seed2 / 991f,
            radius = 1.2f + (idx % 4) * 0.65f,
            phase = idx * 0.45f
        )
    }

    fun setMode(newMode: String) {
        mode = newMode
        invalidate()
    }

    fun setRunning(running: Boolean) {
        if (isAnimating == running) return
        isAnimating = running
        if (running) {
            postInvalidateOnAnimation()
        }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        if (visibility == VISIBLE) {
            isAnimating = true
            postInvalidateOnAnimation()
        }
    }

    override fun onDetachedFromWindow() {
        isAnimating = false
        super.onDetachedFromWindow()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        val t = (SystemClock.uptimeMillis() - startTimeMs) / 1000f

        when (mode) {
            WallpaperPresets.ID_LIVE_COSMOS -> drawCosmos(canvas, w, h, t)
            WallpaperPresets.ID_LIVE_HARAMAIN -> drawHaramainGold(canvas, w, h, t)
            WallpaperPresets.ID_LIVE_WAVE -> drawOceanWaves(canvas, w, h, t)
            else -> drawAurora(canvas, w, h, t)
        }

        if (isAnimating && visibility == VISIBLE) {
            postInvalidateOnAnimation()
        }
    }

    private fun drawAurora(canvas: Canvas, w: Float, h: Float, t: Float) {
        bgPaint.shader = LinearGradient(
            0f, 0f, 0f, h,
            intArrayOf(Color.parseColor("#040814"), Color.parseColor("#081B2E"), Color.parseColor("#050B16")),
            null,
            Shader.TileMode.CLAMP
        )
        canvas.drawRect(0f, 0f, w, h, bgPaint)
        drawStars(canvas, w, h, t, driftSpeed = 0.004f)

        drawWaveRibbon(canvas, w, h, t * 0.45f, h * 0.38f, h * 0.10f, Color.parseColor("#3322D3EE"))
        drawWaveRibbon(canvas, w, h, t * 0.32f + 1.8f, h * 0.48f, h * 0.12f, Color.parseColor("#2B34D399"))
        drawWaveRibbon(canvas, w, h, t * 0.25f + 3.2f, h * 0.56f, h * 0.08f, Color.parseColor("#2638BDF8"))
    }

    private fun drawCosmos(canvas: Canvas, w: Float, h: Float, t: Float) {
        bgPaint.shader = LinearGradient(
            0f, 0f, w, h,
            intArrayOf(Color.parseColor("#050714"), Color.parseColor("#111330"), Color.parseColor("#060916")),
            null,
            Shader.TileMode.CLAMP
        )
        canvas.drawRect(0f, 0f, w, h, bgPaint)

        val orb1X = w * (0.3f + 0.12f * sin(t * 0.25f))
        val orb1Y = h * (0.4f + 0.10f * cos(t * 0.20f))
        glowPaint.shader = RadialGradient(
            orb1X, orb1Y, w * 0.42f,
            Color.parseColor("#4038BDF8"), Color.TRANSPARENT, Shader.TileMode.CLAMP
        )
        canvas.drawCircle(orb1X, orb1Y, w * 0.42f, glowPaint)

        val orb2X = w * (0.72f + 0.10f * cos(t * 0.22f))
        val orb2Y = h * (0.62f + 0.12f * sin(t * 0.18f))
        glowPaint.shader = RadialGradient(
            orb2X, orb2Y, w * 0.38f,
            Color.parseColor("#38818CF8"), Color.TRANSPARENT, Shader.TileMode.CLAMP
        )
        canvas.drawCircle(orb2X, orb2Y, w * 0.38f, glowPaint)

        drawStars(canvas, w, h, t, driftSpeed = 0.015f)
    }

    private fun drawHaramainGold(canvas: Canvas, w: Float, h: Float, t: Float) {
        bgPaint.shader = LinearGradient(
            0f, 0f, w, h,
            intArrayOf(Color.parseColor("#061714"), Color.parseColor("#0B2A24"), Color.parseColor("#040D0B")),
            null,
            Shader.TileMode.CLAMP
        )
        canvas.drawRect(0f, 0f, w, h, bgPaint)

        val pulseAlpha = (36 + (18 * sin(t * 0.8f)).toInt()).coerceIn(15, 65)
        val glowX = w * 0.5f + w * 0.15f * sin(t * 0.2f)
        val glowY = h * 0.45f
        glowPaint.shader = RadialGradient(
            glowX, glowY, w * 0.48f,
            Color.argb(pulseAlpha + 25, 251, 191, 36),
            Color.TRANSPARENT,
            Shader.TileMode.CLAMP
        )
        canvas.drawCircle(glowX, glowY, w * 0.48f, glowPaint)

        latticePaint.color = Color.argb(pulseAlpha, 251, 191, 36)
        val step = 110f
        val shift = (t * 8f) % step
        var x = -step + shift
        while (x < w + step) {
            var y = -step + shift
            while (y < h + step) {
                canvas.drawCircle(x, y, 42f, latticePaint)
                y += step
            }
            x += step
        }
    }

    private fun drawOceanWaves(canvas: Canvas, w: Float, h: Float, t: Float) {
        bgPaint.shader = LinearGradient(
            0f, 0f, 0f, h,
            intArrayOf(Color.parseColor("#061224"), Color.parseColor("#0B2847"), Color.parseColor("#050E1C")),
            null,
            Shader.TileMode.CLAMP
        )
        canvas.drawRect(0f, 0f, w, h, bgPaint)

        drawWaveRibbon(canvas, w, h, t * 0.7f, h * 0.55f, h * 0.08f, Color.parseColor("#3038BDF8"))
        drawWaveRibbon(canvas, w, h, t * 0.5f + 2.1f, h * 0.65f, h * 0.07f, Color.parseColor("#380EA5E9"))
        drawWaveRibbon(canvas, w, h, t * 0.38f + 4.0f, h * 0.76f, h * 0.06f, Color.parseColor("#440284C7"))
    }

    private fun drawStars(canvas: Canvas, w: Float, h: Float, t: Float, driftSpeed: Float) {
        for (star in stars) {
            val x = ((star.xNorm + t * driftSpeed) % 1.0f) * w
            val y = star.yNorm * h
            val twinkle = 0.45f + 0.55f * (0.5f + 0.5f * sin(t * 2.2f + star.phase))
            starPaint.alpha = (twinkle * 210).toInt().coerceIn(30, 230)
            canvas.drawCircle(x, y, star.radius, starPaint)
        }
    }

    private fun drawWaveRibbon(
        canvas: Canvas,
        w: Float,
        h: Float,
        phase: Float,
        baseY: Float,
        amplitude: Float,
        color: Int
    ) {
        wavePath.reset()
        wavePath.moveTo(0f, h)
        wavePath.lineTo(0f, baseY)
        val segments = 24
        for (i in 0..segments) {
            val frac = i.toFloat() / segments
            val x = frac * w
            val angle = frac * (2f * PI.toFloat()) + phase
            val y = baseY + sin(angle) * amplitude + cos(angle * 0.6f) * (amplitude * 0.4f)
            wavePath.lineTo(x, y)
        }
        wavePath.lineTo(w, h)
        wavePath.close()
        wavePaint.color = color
        canvas.drawPath(wavePath, wavePaint)
    }
}
