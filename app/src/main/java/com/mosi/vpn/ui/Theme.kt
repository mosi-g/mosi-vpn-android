package com.mosi.vpn.ui

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.ViewGroup
import android.widget.LinearLayout

/**
 * Design tokens for the v1.1 look: a deep violet night sky, a violet ->
 * teal aurora gradient for the hero, glassy tonal cards and one glowing
 * orb as the single primary action. Persian-first, RTL layout.
 */
object MosiTheme {
    val bg: Int = Color.parseColor("#0B0716")
    val surface: Int = Color.parseColor("#17102B")
    val surfaceHigh: Int = Color.parseColor("#211740")
    val outline: Int = Color.parseColor("#33255E")
    val input: Int = Color.parseColor("#100A22")
    val text: Int = Color.parseColor("#F2EEFF")
    val muted: Int = Color.parseColor("#A79BC9")
    val accent: Int = Color.parseColor("#8B7CFF")
    val accentInk: Int = Color.parseColor("#140B33")
    val teal: Int = Color.parseColor("#2DD4BF")
    val accentContainer: Int = Color.parseColor("#2A1D5E")
    val danger: Int = Color.parseColor("#FF7A90")
    val dangerContainer: Int = Color.parseColor("#38141F")
    val amber: Int = Color.parseColor("#FFC24B")
    val idle: Int = Color.parseColor("#6E6396")

    val medium: Typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
    val bold: Typeface = Typeface.create("sans-serif", Typeface.BOLD)
}

/** Small view-building helpers shared by every page. */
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

    /** Aurora gradient panel (violet -> indigo -> teal hint). */
    fun aurora(radiusDp: Float): GradientDrawable =
        GradientDrawable(
            GradientDrawable.Orientation.TL_BR,
            intArrayOf(
                Color.parseColor("#3B2A8F"),
                Color.parseColor("#1D1445"),
                Color.parseColor("#0B2E35")
            )
        ).apply { cornerRadius = dpf(radiusDp) }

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
