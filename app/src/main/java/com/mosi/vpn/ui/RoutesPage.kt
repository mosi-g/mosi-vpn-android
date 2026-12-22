package com.mosi.vpn.ui

import android.content.Context
import android.graphics.Typeface
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import com.mosi.vpn.core.Prefs
import com.mosi.vpn.core.Routes
import com.mosi.vpn.core.VpnState
import com.mosi.vpn.tunnel.RoutePing
import kotlin.concurrent.thread

/**
 * «راه‌ها» page: the routes (links/carriers) in the config, each with
 * its real carrier name, a manual ping test and tap-to-pin selection.
 * Always shows at least four slots; a slot the config does not have
 * says «این راه در کانفیگ موجود نیست» and is disabled.
 *
 * Selection is persisted and applied on the next connect (the runtime
 * config promotes the pinned route to primary, keeping the others as
 * failover links). «خودکار» keeps the config's own order.
 */
class RoutesPage(
    private val ctx: Context,
    private val ui: UiKit,
    private val components: Components,
    private val configText: () -> String,
    private val onSelectionChanged: () -> Unit
) {
    private lateinit var list: LinearLayout
    private lateinit var banner: TextView
    private lateinit var applyNote: TextView
    private val handler = Handler(Looper.getMainLooper())
    private val results = mutableMapOf<String, RoutePing.Result>()
    private val testing = mutableSetOf<String>()
    private var routes: List<Routes.Route> = emptyList()

    fun build(): View {
        val page = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }

        val header = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val titles = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        titles.addView(TextView(ctx).apply {
            text = "راه‌های رسیدن به سرور"
            textSize = 19f
            typeface = MosiTheme.bold
            setTextColor(MosiTheme.text)
        })
        titles.addView(TextView(ctx).apply {
            text = "هر راه رو تست کن و بهترینش رو دستی انتخاب کن"
            textSize = 12f
            setTextColor(MosiTheme.muted)
        })
        header.addView(titles)
        header.addView(components.accentButton("تست همه") { testAll() })
        page.addView(header)

        banner = TextView(ctx).apply {
            visibility = View.GONE
            textSize = 12.5f
            setTextColor(MosiTheme.amber)
            background = ui.box(MosiTheme.dangerContainer, 16f, MosiTheme.amber, 1f)
            setPadding(ui.dp(14), ui.dp(10), ui.dp(14), ui.dp(10))
        }
        page.addView(banner, ui.lp(top = ui.dp(12)))

        list = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        page.addView(list, ui.lp(top = ui.dp(12)))

        applyNote = components.hint("")
        page.addView(applyNote, ui.lp(top = ui.dp(12)))
        page.addView(
            components.hint(
                "تست پینگ برای راه‌های TCP زمان باز شدن اتصال رو می‌سنجه. " +
                    "برای راه‌های UDP مثل quicv2 و kcp یه بسته آزمایشی فرستاده می‌شه؛ " +
                    "اگه جوابی نیاد «پاسخ نداد» می‌نویسه، که لزوماً یعنی راه خراب نیست، " +
                    "شاید سرور به بسته ناشناس جواب نمی‌ده."
            )
        )
        refresh(animate = false)
        return page
    }

    /** Re-read routes from the current config and redraw the slots. */
    fun refresh(animate: Boolean = true) {
        if (!::list.isInitialized || !::banner.isInitialized ||
            !::applyNote.isInitialized
        ) return
        routes = Routes.parse(configText())

        // A pinned route that vanished from a new config falls back to
        // automatic, and the user is told.
        val selection = Prefs.routeSelection(ctx)
        if (selection != null && routes.isNotEmpty() && routes.none { it.key == selection }) {
            Prefs.setRouteSelection(ctx, null)
            banner.text = "راه انتخابی‌ات در این کانفیگ نیست؛ به حالت خودکار برگشت."
            banner.visibility = View.VISIBLE
            onSelectionChanged()
        } else if (selection != null && routes.isEmpty()) {
            banner.text = "کانفیگی نیست؛ راه‌ها بعد از وارد کردن کانفیگ میان."
            banner.visibility = View.VISIBLE
        } else {
            banner.visibility = View.GONE
        }

        list.removeAllViews()
        list.addView(autoRow(), ui.lp(bottom = ui.dp(10)))
        val slots = maxOf(4, routes.size)
        for (i in 0 until slots) {
            val row = if (i < routes.size) routeRow(i, routes[i]) else emptyRow(i)
            list.addView(row, ui.lp(bottom = ui.dp(10)))
            if (animate) {
                row.alpha = 0f
                row.translationY = ui.dp(18).toFloat()
                row.animate().alpha(1f).translationY(0f)
                    .setStartDelay((i * 70).toLong())
                    .setDuration(320)
                    .start()
            }
        }
        applyNote.text = if (VpnState.connected || VpnState.busy) {
            "انتخاب راه در اتصال بعدی اعمال می‌شه؛ برای اعمال فوری یک بار قطع و وصل کن."
        } else {
            "انتخاب راه از اتصال بعدی اعمال می‌شه و بقیه راه‌ها برای جابه‌جایی خودکار می‌مونن."
        }
    }

    fun selectionLabel(): String {
        val selection = Prefs.routeSelection(ctx) ?: return "خودکار"
        val route = Routes.parse(configText()).firstOrNull { it.key == selection }
        return route?.carrier ?: "خودکار"
    }

    // ------------------------------------------------------------- rows

    private fun autoRow(): View {
        val selected = Prefs.routeSelection(ctx) == null
        val row = rowShell(selected)
        val labels = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        labels.addView(TextView(ctx).apply {
            text = "خودکار"
            textSize = 16f
            typeface = MosiTheme.bold
            setTextColor(MosiTheme.text)
        })
        labels.addView(TextView(ctx).apply {
            text = "ترتیب خود کانفیگ و جابه‌جایی خودکار بین راه‌ها"
            textSize = 11.5f
            setTextColor(MosiTheme.muted)
        })
        row.addView(labels)
        row.addView(checkMark(selected))
        row.isClickable = true
        row.setOnClickListener {
            Prefs.setRouteSelection(ctx, null)
            onSelectionChanged()
            refresh(animate = false)
        }
        return row
    }

    private fun routeRow(index: Int, route: Routes.Route): View {
        val selected = Prefs.routeSelection(ctx) == route.key
        val row = rowShell(selected)
        val labels = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        val titleRow = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        titleRow.addView(TextView(ctx).apply {
            text = route.carrier
            textSize = 17f
            typeface = MosiTheme.bold
            setTextColor(if (selected) MosiTheme.teal else MosiTheme.text)
        })
        titleRow.addView(TextView(ctx).apply {
            text = when (route.source) {
                Routes.Source.PRIMARY -> "  ·  راه اصلی کانفیگ"
                Routes.Source.BACKUP -> "  ·  آدرس جایگزین"
                Routes.Source.LINK -> "  ·  راه ${index + 1}"
            }
            textSize = 11.5f
            setTextColor(MosiTheme.muted)
        })
        labels.addView(titleRow)
        labels.addView(TextView(ctx).apply {
            text = route.address
            textSize = 12.5f
            typeface = Typeface.MONOSPACE
            setTextColor(MosiTheme.muted)
            layoutDirection = View.LAYOUT_DIRECTION_LTR
            gravity = Gravity.START
        })
        row.addView(labels)

        val resultChip = resultChip(route)
        row.addView(resultChip)

        val testButton = components.smallButton("تست پینگ") { test(route) }
        testButton.isEnabled = route.key !in testing
        row.addView(
            testButton,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ui.dp(40)
            ).apply { marginStart = ui.dp(8) }
        )
        row.addView(checkMark(selected))

        row.isClickable = true
        row.setOnClickListener {
            Prefs.setRouteSelection(ctx, route.key)
            onSelectionChanged()
            refresh(animate = false)
        }
        return row
    }

    private fun emptyRow(index: Int): View {
        val row = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = ui.box(MosiTheme.input, 22f, MosiTheme.outline, 1f)
            setPadding(ui.dp(16), ui.dp(14), ui.dp(16), ui.dp(14))
            alpha = 0.55f
            isEnabled = false
        }
        val labels = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        labels.addView(TextView(ctx).apply {
            text = "راه ${index + 1}"
            textSize = 15f
            typeface = MosiTheme.medium
            setTextColor(MosiTheme.muted)
        })
        labels.addView(TextView(ctx).apply {
            text = "این راه در کانفیگ موجود نیست"
            textSize = 12f
            setTextColor(MosiTheme.muted)
        })
        row.addView(labels)
        row.addView(TextView(ctx).apply {
            text = "—"
            textSize = 15f
            setTextColor(MosiTheme.muted)
        })
        return row
    }

    private fun rowShell(selected: Boolean): LinearLayout =
        LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = if (selected) {
                ui.box(MosiTheme.accentContainer, 22f, MosiTheme.teal, 1.5f)
            } else {
                ui.box(MosiTheme.surface, 22f, MosiTheme.outline, 1f)
            }
            setPadding(ui.dp(16), ui.dp(14), ui.dp(16), ui.dp(14))
        }

    private fun checkMark(selected: Boolean): TextView = TextView(ctx).apply {
        text = if (selected) "✓" else ""
        textSize = 18f
        typeface = MosiTheme.bold
        setTextColor(MosiTheme.teal)
        gravity = Gravity.CENTER
        layoutParams = LinearLayout.LayoutParams(ui.dp(26), ViewGroup.LayoutParams.WRAP_CONTENT)
    }

    private fun resultChip(route: Routes.Route): View {
        if (route.key in testing) {
            val holder = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                background = ui.box(MosiTheme.input, 999f, MosiTheme.amber, 1f)
                setPadding(ui.dp(12), ui.dp(5), ui.dp(12), ui.dp(5))
            }
            holder.addView(ProgressBar(ctx).apply {
                isIndeterminate = true
                layoutParams = LinearLayout.LayoutParams(ui.dp(16), ui.dp(16))
            })
            holder.addView(TextView(ctx).apply {
                text = " در حال تست…"
                textSize = 12f
                setTextColor(MosiTheme.amber)
            })
            // Soft shimmer while the probe is out.
            holder.animate().alpha(0.55f).setDuration(450)
                .withEndAction {
                    if (route.key in testing) {
                        holder.animate().alpha(1f).setDuration(450).start()
                    }
                }.start()
            return holder
        }
        val chip = components.chip(
            when (val result = results[route.key]) {
                is RoutePing.Result.Ms ->
                    if (result.approximate) "≈ ${result.ms} ms" else "${result.ms} ms"
                is RoutePing.Result.NoReply -> "پاسخ نداد"
                is RoutePing.Result.Failed -> result.message
                null -> "تست نشده"
            }
        )
        when (val result = results[route.key]) {
            is RoutePing.Result.Ms -> chip.setTextColor(
                if (result.ms < 150) MosiTheme.teal else MosiTheme.amber
            )
            is RoutePing.Result.NoReply, is RoutePing.Result.Failed ->
                chip.setTextColor(MosiTheme.danger)
            null -> Unit
        }
        return chip
    }

    // ------------------------------------------------------------- ping

    private fun test(route: Routes.Route) {
        if (!testing.add(route.key)) return
        refresh(animate = false)
        thread(name = "mosi-route-ping") {
            val result = RoutePing.measure(route)
            handler.post {
                testing.remove(route.key)
                results[route.key] = result
                refresh(animate = false)
            }
        }
    }

    private fun testAll() {
        if (!::banner.isInitialized) return
        if (routes.isEmpty()) {
            banner.text = "کانفیگی نیست؛ اول کانفیگ رو وارد کن."
            banner.visibility = View.VISIBLE
            return
        }
        routes.forEach { test(it) }
    }
}
