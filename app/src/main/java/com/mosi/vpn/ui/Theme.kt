package com.mosi.vpn.ui

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.ViewGroup
import android.widget.LinearLayout

/**
 * Design tokens, proposal B: minimal light theme — white surfaces,
 * soft mint-green accents, lots of whitespace — with a matching dark
 * theme built on deep red/crimson accents. [dark] is resolved once in
 * MainActivity.onCreate from the persisted theme mode
 * (روشن / تیره / پیروی از سیستم); switching recreates the activity,
 * so every token below is a getter over the active palette.
 * Persian-first, RTL layout.
 */
object MosiTheme {
    /** True when the dark (red) palette is active. Set before building UI. */
    var dark: Boolean = false

    private fun c(light: String, darkColor: String): Int =
        Color.parseColor(if (dark) darkColor else light)

    val bg: Int get() = c("#F7FAF8", "#120607")
    val surface: Int get() = c("#FFFFFF", "#1D0B0D")
    val surfaceHigh: Int get() = c("#EAF5EF", "#2A1114")
    val outline: Int get() = c("#DCE9E1", "#472025")
    val input: Int get() = c("#F1F7F3", "#17090B")
    val text: Int get() = c("#14201A", "#FFF1F1")
    val muted: Int get() = c("#64766B", "#C4A3A6")
    /** Primary accent: mint green in light, crimson red in dark. */
    val accent: Int get() = c("#0E9F6E", "#E53935")
    val accentInk: Int get() = Color.WHITE
    /** Positive/selected state: mint in light, bright red in dark. */
    val teal: Int get() = c("#0B8A5F", "#FF5252")
    val accentContainer: Int get() = c("#DFF5EA", "#3D1216")
    val danger: Int get() = c("#D92D20", "#FF8A65")
    val dangerContainer: Int get() = c("#FDECEA", "#3A1A12")
    val amber: Int get() = c("#B7791F", "#FFC24B")
    val idle: Int get() = c("#9DB4A8", "#8A6B6E")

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

    /** Hero panel: white -> soft mint in light, deep red-black in dark. */
    fun hero(radiusDp: Float): GradientDrawable =
        GradientDrawable(
            GradientDrawable.Orientation.TL_BR,
            if (MosiTheme.dark) intArrayOf(
                Color.parseColor("#2B0D10"),
                Color.parseColor("#1A0709"),
                Color.parseColor("#120607")
            ) else intArrayOf(
                Color.parseColor("#FFFFFF"),
                Color.parseColor("#EFF8F2"),
                Color.parseColor("#DFF5EA")
            )
        ).apply {
            cornerRadius = dpf(radiusDp)
            setStroke(dpf(1f).toInt().coerceAtLeast(1), MosiTheme.outline)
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
