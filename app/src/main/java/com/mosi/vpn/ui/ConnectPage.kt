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
 * Compact «اتصال» card at the top of the single home page (v1.5.0):
 * a smaller animated orb beside the status line, live ping / chosen
 * route chips and a one-line server summary, so the routes section
 * below it fits on the same screen without scrolling.
 */
class ConnectPage(
    private val ctx: Context,
    private val ui: UiKit,
    private val components: Components,
    private val onToggle: () -> Unit
) {
    private lateinit var orb: OrbView
    private lateinit var statusText: TextView
    private lateinit var pingChip: TextView
    private lateinit var routeChip: TextView
    private lateinit var serverLine: TextView

    fun build(): View {
        val hero = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = ui.hero(26f)
            setPadding(ui.dp(14), ui.dp(10), ui.dp(14), ui.dp(10))
        }

        orb = OrbView(ctx).apply {
            isClickable = true
            isFocusable = true
            contentDescription = L.connectButtonDesc
            setOnClickListener { onToggle() }
        }
        val orbSize = ui.dp(124)
        hero.addView(orb, LinearLayout.LayoutParams(orbSize, orbSize))

        val side = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f
            ).apply { marginStart = ui.dp(12) }
        }

        statusText = TextView(ctx).apply {
            textSize = 17f
            setTextColor(MosiTheme.text)
            typeface = MosiTheme.bold
        }
        side.addView(statusText)

        val chips = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        pingChip = components.chip(L.pingDash)
        routeChip = components.chip(L.routeChip(L.routeAuto))
        chips.addView(pingChip)
        chips.addView(
            routeChip,
            ui.lp(width = ViewGroup.LayoutParams.WRAP_CONTENT, start = ui.dp(6))
        )
        side.addView(chips, ui.lp(top = ui.dp(8)))

        serverLine = TextView(ctx).apply {
            textSize = 12f
            setTextColor(MosiTheme.muted)
            setLineSpacing(ui.dp(2).toFloat(), 1f)
        }
        side.addView(serverLine, ui.lp(top = ui.dp(8)))

        hero.addView(side)
        return hero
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
