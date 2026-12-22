package com.mosi.vpn.ui

import android.content.Context
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import com.mosi.vpn.core.VpnState

/**
 * «اتصال» page: an aurora hero panel holding the animated orb, the
 * status line, live ping and the currently chosen route; below it a
 * slim server summary. Nothing else competes with the orb.
 */
class ConnectPage(
    private val ctx: Context,
    private val ui: UiKit,
    private val components: Components,
    private val onToggle: () -> Unit,
    private val onOpenRoutes: () -> Unit
) {
    private lateinit var orb: OrbView
    private lateinit var statusText: TextView
    private lateinit var pingChip: TextView
    private lateinit var routeChip: TextView
    private lateinit var serverLine: TextView

    fun build(): View {
        val page = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }

        val hero = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            background = ui.aurora(34f)
            setPadding(ui.dp(20), ui.dp(26), ui.dp(20), ui.dp(24))
        }

        orb = OrbView(ctx).apply {
            isClickable = true
            isFocusable = true
            contentDescription = "دکمه اتصال"
            setOnClickListener { onToggle() }
        }
        val orbSize = ui.dp(232)
        hero.addView(
            orb,
            LinearLayout.LayoutParams(orbSize, orbSize).apply {
                gravity = Gravity.CENTER_HORIZONTAL
            }
        )

        statusText = TextView(ctx).apply {
            textSize = 19f
            gravity = Gravity.CENTER
            setTextColor(MosiTheme.text)
            typeface = MosiTheme.bold
        }
        hero.addView(statusText, ui.lp(top = ui.dp(14)))

        val chips = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }
        pingChip = components.chip("پینگ —")
        routeChip = components.chip("راه: خودکار").apply {
            isClickable = true
            setOnClickListener { onOpenRoutes() }
        }
        chips.addView(pingChip)
        chips.addView(routeChip, ui.lp(width = ViewGroup.LayoutParams.WRAP_CONTENT, start = ui.dp(8)))
        hero.addView(chips, ui.lp(top = ui.dp(12)))
        page.addView(hero)

        val server = components.card()
        server.addView(components.section("سرور"))
        serverLine = TextView(ctx).apply {
            textSize = 14f
            setTextColor(MosiTheme.muted)
            setLineSpacing(ui.dp(3).toFloat(), 1f)
        }
        server.addView(serverLine, ui.lp(top = ui.dp(4)))
        page.addView(server, ui.lp(top = ui.dp(14)))
        return page
    }

    fun setServerLine(text: String) {
        if (::serverLine.isInitialized) serverLine.text = text
    }

    fun setRouteLabel(label: String) {
        if (::routeChip.isInitialized) routeChip.text = "راه: $label"
    }

    /** Called on the activity's poll tick; cheap updates only. */
    fun render() {
        if (!::orb.isInitialized || !::statusText.isInitialized ||
            !::pingChip.isInitialized
        ) return
        val status = VpnState.status
        val error = status.startsWith("Error")
        orb.setState(
            when {
                VpnState.connected -> OrbView.State.CONNECTED
                VpnState.busy -> OrbView.State.BUSY
                error -> OrbView.State.ERROR
                else -> OrbView.State.IDLE
            }
        )
        statusText.text = persianStatus(status)
        statusText.setTextColor(if (error) MosiTheme.danger else MosiTheme.text)

        val ping = VpnState.pingMs
        when {
            VpnState.connected && ping != null -> {
                pingChip.text = "پینگ $ping ms"
                pingChip.setTextColor(MosiTheme.teal)
            }
            VpnState.connected || VpnState.busy -> {
                pingChip.text = "پینگ …"
                pingChip.setTextColor(MosiTheme.muted)
            }
            else -> {
                pingChip.text = "پینگ —"
                pingChip.setTextColor(MosiTheme.muted)
            }
        }
    }

    private fun persianStatus(status: String): String = when {
        status == "Connected" -> "وصل شدی، در امانی 🛡️"
        status == "Disconnected" -> "قطع است"
        status == "Disconnecting…" -> "در حال قطع…"
        status == "Starting tunnel…" -> "در حال راه‌اندازی تونل…"
        status == "Waiting for local proxy…" -> "منتظر پروکسی محلی…"
        status == "Opening VPN interface…" -> "در حال باز کردن رابط VPN…"
        status == "VPN permission denied" -> "اجازه VPN داده نشد"
        status == "VPN permission revoked" -> "اجازه VPN پس گرفته شد"
        status.startsWith("Error") -> "خطا: " + status.removePrefix("Error:").trim()
        else -> status
    }
}
