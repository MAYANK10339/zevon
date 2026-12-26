package com.mayankmandrai.zevon.ui

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.util.AttributeSet
import android.view.View
import android.view.animation.LinearInterpolator
import kotlin.math.sin

class ZevonOrbView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    enum class OrbMode { IDLE, LISTENING, THINKING, SPEAKING }

    var mode: OrbMode = OrbMode.IDLE
        set(value) {
            field = value
            invalidate()
        }

    private var phase = 0f
    private val animator = ValueAnimator.ofFloat(0f, 360f).apply {
        duration = 6000L
        repeatCount = ValueAnimator.INFINITE
        interpolator = LinearInterpolator()
        addUpdateListener {
            phase = it.animatedValue as Float
            invalidate()
        }
    }

    private val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val corePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val zPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val oval = RectF()

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        animator.start()
    }

    override fun onDetachedFromWindow() {
        animator.cancel()
        super.onDetachedFromWindow()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val cx = width / 2f
        val cy = height / 2f
        val r = (minOf(width, height) / 2f) * 0.88f

        val primaryColor = when (mode) {
            OrbMode.IDLE -> Color.parseColor("#00E5FF")
            OrbMode.LISTENING -> Color.parseColor("#10B981")
            OrbMode.THINKING -> Color.parseColor("#F59E0B")
            OrbMode.SPEAKING -> Color.parseColor("#8B5CF6")
        }
        val secondaryColor = when (mode) {
            OrbMode.LISTENING -> Color.parseColor("#00E5FF")
            OrbMode.SPEAKING -> Color.parseColor("#00E5FF")
            else -> Color.parseColor("#8B5CF6")
        }

        val speedMult = when (mode) {
            OrbMode.IDLE -> 1f
            OrbMode.LISTENING -> 2.8f
            OrbMode.THINKING -> 4.0f
            OrbMode.SPEAKING -> 2.2f
        }

        val pulse = 1f + (sin(Math.toRadians((phase * 2f).toDouble())).toFloat() *
            if (mode == OrbMode.IDLE) 0.03f else 0.08f)

        // Ambient radial glow
        glowPaint.shader = RadialGradient(
            cx, cy, r * pulse,
            intArrayOf(
                Color.argb(120, Color.red(primaryColor), Color.green(primaryColor), Color.blue(primaryColor)),
                Color.argb(30, Color.red(secondaryColor), Color.green(secondaryColor), Color.blue(secondaryColor)),
                Color.TRANSPARENT
            ),
            floatArrayOf(0f, 0.55f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawCircle(cx, cy, r * pulse, glowPaint)

        // Outer rotating arc segments
        val outerR = r * 0.86f
        oval.set(cx - outerR, cy - outerR, cx + outerR, cy + outerR)
        ringPaint.color = primaryColor
        ringPaint.strokeWidth = 6f
        val baseAngle = (phase * speedMult) % 360f
        canvas.drawArc(oval, baseAngle, 95f, false, ringPaint)
        canvas.drawArc(oval, baseAngle + 140f, 70f, false, ringPaint)
        canvas.drawArc(oval, baseAngle + 250f, 80f, false, ringPaint)

        // Inner counter-rotating ring
        val innerR = r * 0.66f
        oval.set(cx - innerR, cy - innerR, cx + innerR, cy + innerR)
        ringPaint.color = secondaryColor
        ringPaint.strokeWidth = 4f
        canvas.drawArc(oval, -baseAngle * 1.3f, 130f, false, ringPaint)
        canvas.drawArc(oval, -baseAngle * 1.3f + 180f, 130f, false, ringPaint)

        // Dark reactor core circle
        corePaint.color = Color.parseColor("#0A1629")
        canvas.drawCircle(cx, cy, r * 0.48f * pulse, corePaint)

        // Core rim
        ringPaint.color = primaryColor
        ringPaint.strokeWidth = 3f
        canvas.drawCircle(cx, cy, r * 0.48f * pulse, ringPaint)

        // Stylized Z emblem
        val zSize = r * 0.22f * pulse
        zPaint.color = primaryColor
        zPaint.strokeWidth = 8f
        canvas.drawLine(cx - zSize, cy - zSize, cx + zSize, cy - zSize, zPaint)
        canvas.drawLine(cx + zSize, cy - zSize, cx - zSize, cy + zSize, zPaint)
        canvas.drawLine(cx - zSize, cy + zSize, cx + zSize, cy + zSize, zPaint)
    }
}
