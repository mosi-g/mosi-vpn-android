package com.mosi.vpn.ui

import android.content.Context
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import com.mosi.vpn.core.VpnState
import com.mosi.vpn.core.L

/**
 * «اتصال» page: a minimal hero panel holding the animated orb, the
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
            background = ui.hero(34f)
            setPadding(ui.dp(20), ui.dp(26), ui.dp(20), ui.dp(24))
        }

        orb = OrbView(ctx).apply {
            isClickable = true
            isFocusable = true
            contentDescription = L.connectButtonDesc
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
        pingChip = components.chip(L.pingDash)
        routeChip = components.chip(L.routeChip(L.routeAuto)).apply {
            isClickable = true
            setOnClickListener { onOpenRoutes() }
        }
        chips.addView(pingChip)
        chips.addView(routeChip, ui.lp(width = ViewGroup.LayoutParams.WRAP_CONTENT, start = ui.dp(8)))
        hero.addView(chips, ui.lp(top = ui.dp(12)))
        page.addView(hero)

        val server = components.card()
        server.addView(components.section(L.serverSection))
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
        if (::routeChip.isInitialized) routeChip.text = L.routeChip(label)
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
        statusText.text = L.status(status)
        statusText.setTextColor(if (error) MosiTheme.danger else MosiTheme.text)

        val ping = VpnState.pingMs
        when {
            VpnState.connected && ping != null -> {
                pingChip.text = L.pingMs(ping)
                pingChip.setTextColor(MosiTheme.teal)
            }
            VpnState.connected || VpnState.busy -> {
                pingChip.text = L.pingDots
                pingChip.setTextColor(MosiTheme.muted)
            }
            else -> {
                pingChip.text = L.pingDash
                pingChip.setTextColor(MosiTheme.muted)
            }
        }
    }
}
