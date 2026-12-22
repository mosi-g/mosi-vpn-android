package com.mosi.vpn.ui

import android.animation.ArgbEvaluator
import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.view.View
import android.view.animation.LinearInterpolator
import kotlin.math.min

/**
 * The glowing orb: the one primary action of the connect page.
 *
 * States animate smoothly between colours. While connecting, expanding
 * ripple rings and a rotating arc show progress; while connected the
 * orb breathes with a soft teal glow; idle it sits calm violet.
 * Drawing is a handful of circles/arcs per frame — cheap.
 */
class OrbView(ctx: Context) : View(ctx) {

    enum class State { IDLE, BUSY, CONNECTED, ERROR }

    var state: State = State.IDLE
        private set

    private val density = ctx.resources.displayMetrics.density
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val label = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        typeface = MosiTheme.bold
        textSize = 19f * density
    }
    private val subLabel = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        textSize = 11.5f * density
    }

    private var coreColor: Int = colorFor(State.IDLE)
    private var phase = 0f // 0..1 looping animation phase
    private var colorAnimator: ValueAnimator? = null

    private val ticker = ValueAnimator.ofFloat(0f, 1f).apply {
        duration = 2400
        repeatCount = ValueAnimator.INFINITE
        interpolator = LinearInterpolator()
        addUpdateListener {
            phase = it.animatedValue as Float
            if (state == State.BUSY || state == State.CONNECTED) invalidate()
        }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        if (!ticker.isStarted) ticker.start()
    }

    override fun onDetachedFromWindow() {
        ticker.cancel()
        colorAnimator?.cancel()
        super.onDetachedFromWindow()
    }

    fun setState(next: State) {
        if (next == state) return
        state = next
        colorAnimator?.cancel()
        colorAnimator = ValueAnimator.ofObject(
            ArgbEvaluator(), coreColor, colorFor(next)
        ).apply {
            duration = 450
            addUpdateListener {
                coreColor = it.animatedValue as Int
                invalidate()
            }
            start()
        }
        // Little pop so the tap feels answered.
        animate().scaleX(0.94f).scaleY(0.94f).setDuration(110)
            .withEndAction {
                animate().scaleX(1f).scaleY(1f).setDuration(220).start()
            }.start()
        invalidate()
    }

    private fun colorFor(s: State): Int = when (s) {
        State.IDLE -> MosiTheme.accent
        State.BUSY -> MosiTheme.amber
        State.CONNECTED -> MosiTheme.teal
        State.ERROR -> MosiTheme.danger
    }

    private fun withAlpha(color: Int, alpha: Int): Int =
        (alpha shl 24) or (color and 0x00FFFFFF)

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val cx = width / 2f
        val cy = height / 2f
        val maxR = min(width, height) / 2f
        val coreR = maxR * 0.58f

        // Ripple rings while connecting; gentle breathing glow connected.
        when (state) {
            State.BUSY -> {
                for (i in 0..2) {
                    val t = (phase + i / 3f) % 1f
                    ring.color = withAlpha(coreColor, ((1f - t) * 150).toInt())
                    ring.strokeWidth = 2.5f * density
                    canvas.drawCircle(cx, cy, coreR + (maxR - coreR) * t, ring)
                }
            }
            State.CONNECTED -> {
                val breathe = 0.5f + 0.5f * kotlin.math.sin(phase * 2 * Math.PI).toFloat()
                for (i in 3 downTo 1) {
                    fill.color = withAlpha(coreColor, (14 + (breathe * 16).toInt()))
                    canvas.drawCircle(cx, cy, coreR + i * 11f * density, fill)
                }
            }
            else -> {
                fill.color = withAlpha(coreColor, 22)
                canvas.drawCircle(cx, cy, coreR + 14f * density, fill)
            }
        }

        // Core disc with a soft inner highlight.
        fill.color = coreColor
        canvas.drawCircle(cx, cy, coreR, fill)
        fill.color = withAlpha(0xFFFFFF, 46)
        canvas.drawCircle(cx - coreR * 0.32f, cy - coreR * 0.38f, coreR * 0.52f, fill)

        // Rotating progress arc while connecting.
        if (state == State.BUSY) {
            ring.color = withAlpha(0xFFFFFF, 220)
            ring.strokeWidth = 4f * density
            val r = coreR + 7f * density
            canvas.drawArc(
                RectF(cx - r, cy - r, cx + r, cy + r),
                phase * 360f, 110f, false, ring
            )
        }

        val ink = when (state) {
            State.CONNECTED -> 0xFF04241F.toInt()
            State.BUSY -> 0xFF33230A.toInt()
            State.ERROR -> 0xFF38060F.toInt()
            State.IDLE -> MosiTheme.accentInk
        }
        label.color = ink
        subLabel.color = withAlpha(ink, 190)
        val main = when (state) {
            State.CONNECTED -> "قطع اتصال"
            State.BUSY -> "لغو"
            else -> "اتصال"
        }
        val sub = when (state) {
            State.CONNECTED -> "محافظت فعال است"
            State.BUSY -> "در حال اتصال…"
            State.ERROR -> "دوباره تلاش کن"
            State.IDLE -> "برای اتصال بزن"
        }
        canvas.drawText(main, cx, cy + 2f * density, label)
        canvas.drawText(sub, cx, cy + 22f * density, subLabel)
    }
}
