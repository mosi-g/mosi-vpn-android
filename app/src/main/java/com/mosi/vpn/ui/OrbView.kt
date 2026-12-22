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
import com.mosi.vpn.core.L

/**
 * The connect button, proposal B style: a large minimal circle with a
 * thin ring. Idle it is a calm white/dark disc outlined in the accent
 * (mint in light theme, red in dark); while connecting, ripple rings
 * and a rotating thin arc show progress; connected, the disc fills
 * with the accent and breathes softly. States animate between
 * colours. Drawing is a handful of circles/arcs per frame — cheap.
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
        State.BUSY -> MosiTheme.accent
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

        // Core disc: minimal surface when idle, accent-filled when
        // connected/busy, with a thin accent ring around it (design B).
        val filled = state == State.CONNECTED || state == State.BUSY
        fill.color = if (filled) coreColor else MosiTheme.surface
        canvas.drawCircle(cx, cy, coreR, fill)
        ring.color = coreColor
        ring.strokeWidth = 3f * density
        canvas.drawCircle(cx, cy, coreR - 1.5f * density, ring)
        // Thin outer track ring.
        ring.color = MosiTheme.outline
        ring.strokeWidth = 1.5f * density
        canvas.drawCircle(cx, cy, coreR + 12f * density, ring)

        // Rotating progress arc while connecting, on the outer track.
        if (state == State.BUSY) {
            ring.color = coreColor
            ring.strokeWidth = 3f * density
            val r = coreR + 12f * density
            canvas.drawArc(
                RectF(cx - r, cy - r, cx + r, cy + r),
                phase * 360f, 110f, false, ring
            )
        }

        val ink = when {
            filled -> MosiTheme.accentInk
            state == State.ERROR -> MosiTheme.danger
            else -> MosiTheme.text
        }
        label.color = ink
        subLabel.color = withAlpha(ink, 190)
        val main = when (state) {
            State.CONNECTED -> L.orbDisconnect
            State.BUSY -> L.orbCancel
            else -> L.orbConnect
        }
        val sub = when (state) {
            State.CONNECTED -> L.orbProtected
            State.BUSY -> L.orbConnecting
            State.ERROR -> L.orbRetry
            State.IDLE -> L.orbTapToConnect
        }
        // Scale text with the orb so the compact one-page layout fits.
        val sizeDp = min(width, height) / density
        label.textSize = minOf(19f, sizeDp * 0.125f) * density
        subLabel.textSize = minOf(11.5f, sizeDp * 0.075f) * density
        canvas.drawText(main, cx, cy + 2f * density, label)
        canvas.drawText(sub, cx, cy + sizeDp * 0.16f * density, subLabel)
    }
}
