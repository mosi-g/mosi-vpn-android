package com.mosi.vpn.ui

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.ViewGroup
import android.widget.LinearLayout

/**
 * Design tokens for the Mosi VPN UI, following Material 3 principles:
 * colour roles instead of ad-hoc hex values, tonal surface containers,
 * full-round shapes for the primary action, and one hero element per
 * screen (the connect ring). Dark, phone-first, RTL-safe (start/end
 * margins everywhere, no left/right assumptions).
 */
object MosiTheme {
    val bg: Int = Color.parseColor("#0A0E13")
    val surface: Int = Color.parseColor("#121922")
    val surfaceHigh: Int = Color.parseColor("#182130")
    val outline: Int = Color.parseColor("#243041")
    val input: Int = Color.parseColor("#0D131C")
    val text: Int = Color.parseColor("#E8EEF5")
    val muted: Int = Color.parseColor("#93A2B5")
    val accent: Int = Color.parseColor("#3DDC84")
    val accentInk: Int = Color.parseColor("#06130C")
    val accentContainer: Int = Color.parseColor("#123524")
    val danger: Int = Color.parseColor("#FF6B6B")
    val dangerContainer: Int = Color.parseColor("#2A1418")
    val amber: Int = Color.parseColor("#F2B84B")
    val idle: Int = Color.parseColor("#5A6675")

    val medium: Typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
}

/** Small view-building helpers shared by every card. */
class UiKit(private val ctx: Context) {

    fun dp(value: Int): Int = (value * ctx.resources.displayMetrics.density).toInt()

    private fun dpf(value: Float): Float = value * ctx.resources.displayMetrics.density

    fun box(fill: Int, radiusDp: Float, stroke: Int? = null, strokeDp: Float = 0f): GradientDrawable =
        GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dpf(radiusDp)
            setColor(fill)
            if (stroke != null) setStroke(dpf(strokeDp).toInt().coerceAtLeast(1), stroke)
        }

    fun oval(fill: Int, stroke: Int? = null, strokeDp: Float = 0f): GradientDrawable =
        GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(fill)
            if (stroke != null) setStroke(dpf(strokeDp).toInt().coerceAtLeast(1), stroke)
        }

    fun lp(
        width: Int = ViewGroup.LayoutParams.MATCH_PARENT,
        height: Int = ViewGroup.LayoutParams.WRAP_CONTENT,
        top: Int = 0,
        bottom: Int = 0,
        start: Int = 0,
        end: Int = 0
    ): LinearLayout.LayoutParams = LinearLayout.LayoutParams(width, height).apply {
        topMargin = top
        bottomMargin = bottom
        marginStart = start
        marginEnd = end
    }
}
