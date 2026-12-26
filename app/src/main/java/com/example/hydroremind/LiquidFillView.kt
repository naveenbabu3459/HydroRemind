package com.example.hydroremind

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.util.AttributeSet
import android.view.View
import kotlin.math.PI
import kotlin.math.sin

class LiquidFillView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    private var targetProgress = 0f // 0f..1f
    private var currentProgress = 0f
    private var phaseShift = 0f

    private val circlePath = Path()
    private val wavePath = Path()
    private val backWavePath = Path()

    private val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#1D2520")
        style = Paint.Style.FILL
    }

    private val backWavePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#167938")
        style = Paint.Style.FILL
        alpha = 180
    }

    private val frontWavePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#1DB954")
        style = Paint.Style.FILL
    }

    private val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#1DB954")
        style = Paint.Style.STROKE
        strokeWidth = 6f
    }

    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        textSize = 72f
        textAlign = Paint.Align.CENTER
        isFakeBoldText = true
    }

    private val subTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#E0F7E9")
        textSize = 30f
        textAlign = Paint.Align.CENTER
    }

    private var labelText = "0%"
    private var subLabelText = "0 / 3000 mL"

    fun setProgress(consumed: Int, goal: Int) {
        val safeGoal = goal.coerceAtLeast(1)
        targetProgress = (consumed.toFloat() / safeGoal).coerceIn(0f, 1f)
        val pct = ((consumed.toFloat() / safeGoal) * 100).toInt().coerceAtMost(100)
        labelText = "$pct%"
        subLabelText = "$consumed / $safeGoal mL"
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        val cx = w / 2f
        val cy = h / 2f
        val radius = (minOf(w, h) / 2f) - 10f

        // Smoothly interpolate liquid height toward target
        currentProgress += (targetProgress - currentProgress) * 0.08f

        // Clip to circle
        canvas.save()
        circlePath.reset()
        circlePath.addCircle(cx, cy, radius, Path.Direction.CW)
        canvas.clipPath(circlePath)

        // Tank background
        canvas.drawCircle(cx, cy, radius, bgPaint)

        val waterLevelY = (cy + radius) - (currentProgress * radius * 2f)
        val waveHeight = (radius * 0.08f).coerceAtLeast(8f)

        // Back wave (slightly out of phase for depth)
        drawWave(backWavePath, w, h, waterLevelY, waveHeight * 0.9f, phaseShift + 1.8f, 1.15f)
        canvas.drawPath(backWavePath, backWavePaint)

        // Front wave
        drawWave(wavePath, w, h, waterLevelY, waveHeight, phaseShift, 1.0f)
        canvas.drawPath(wavePath, frontWavePaint)

        canvas.restore()

        // Outer ring
        canvas.drawCircle(cx, cy, radius, borderPaint)

        // Centered labels
        textPaint.textSize = radius * 0.42f
        subTextPaint.textSize = radius * 0.16f
        canvas.drawText(labelText, cx, cy + (textPaint.textSize * 0.1f), textPaint)
        canvas.drawText(subLabelText, cx, cy + (textPaint.textSize * 0.55f), subTextPaint)

        // Keep wave animating smoothly
        phaseShift += 0.09f
        postInvalidateOnAnimation()
    }

    private fun drawWave(
        path: Path,
        w: Float,
        h: Float,
        baseY: Float,
        amplitude: Float,
        phase: Float,
        freqMultiplier: Float
    ) {
        path.reset()
        path.moveTo(0f, h)
        var x = 0f
        while (x <= w) {
            val angle = (x / w) * (2.0 * PI * freqMultiplier) + phase
            val y = baseY + (sin(angle) * amplitude).toFloat()
            path.lineTo(x, y)
            x += 8f
        }
        path.lineTo(w, h)
        path.close()
    }
}
