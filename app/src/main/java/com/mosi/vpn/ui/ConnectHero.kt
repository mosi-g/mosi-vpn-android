package com.mosi.vpn.ui

import android.content.Context
import android.graphics.Typeface
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import com.mosi.vpn.core.VpnState

/**
 * The hero of the screen: one big circular connect ring whose colour is
 * the connection state (idle grey, busy amber, protected green, error
 * red), the status line under it, and a live ping chip. One primary
 * action, one key fact — everything else on the screen stays calm.
 */
class ConnectHero(
    private val ctx: Context,
    private val ui: UiKit,
    private val components: Components,
    private val onToggle: () -> Unit
) {
    private lateinit var ring: Button
    private lateinit var statusText: TextView
    private lateinit var pingChip: TextView
    private var lastConnected: Boolean? = null
    private var lastBusy: Boolean? = null

    fun build(): View {
        val card = components.card()
        card.gravity = Gravity.CENTER_HORIZONTAL
        card.setPadding(ui.dp(18), ui.dp(22), ui.dp(18), ui.dp(20))

        ring = Button(ctx).apply {
            isAllCaps = false
            textSize = 17f
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            minHeight = 0
            minimumHeight = 0
            stateListAnimator = null
            setOnClickListener { onToggle() }
        }
        val ringSize = ui.dp(148)
        card.addView(
            ring,
            LinearLayout.LayoutParams(ringSize, ringSize).apply { gravity = Gravity.CENTER_HORIZONTAL }
        )

        statusText = TextView(ctx).apply {
            text = VpnState.status
            textSize = 17f
            gravity = Gravity.CENTER
            setTextColor(MosiTheme.text)
            typeface = Typeface.DEFAULT_BOLD
        }
        card.addView(statusText, ui.lp(top = ui.dp(16)))

        pingChip = TextView(ctx).apply {
            text = "—"
            textSize = 13f
            typeface = Typeface.MONOSPACE
            gravity = Gravity.CENTER
            setTextColor(MosiTheme.muted)
            setPadding(ui.dp(14), ui.dp(5), ui.dp(14), ui.dp(5))
            background = ui.box(MosiTheme.input, 999f, MosiTheme.outline, 1f)
        }
        card.addView(
            pingChip,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { gravity = Gravity.CENTER_HORIZONTAL; topMargin = ui.dp(10) }
        )

        applyRingStyle(connected = false, busy = false, error = false)
        return card
    }

    private fun applyRingStyle(connected: Boolean, busy: Boolean, error: Boolean) {
        ring.text = when {
            connected -> "DISCONNECT"
            busy -> "CANCEL"
            else -> "CONNECT"
        }
        when {
            connected -> {
                ring.setTextColor(MosiTheme.danger)
                ring.background = ui.oval(MosiTheme.dangerContainer, MosiTheme.danger, 2f)
            }
            busy -> {
                ring.setTextColor(MosiTheme.amber)
                ring.background = ui.oval(MosiTheme.surfaceHigh, MosiTheme.amber, 2f)
            }
            error -> {
                ring.setTextColor(MosiTheme.danger)
                ring.background = ui.oval(MosiTheme.surfaceHigh, MosiTheme.danger, 2f)
            }
            else -> {
                ring.setTextColor(MosiTheme.accentInk)
                ring.background = ui.oval(MosiTheme.accent)
            }
        }
    }

    /** Called on the activity's poll tick; cheap text/colour updates only. */
    fun render() {
        val status = VpnState.status
        val error = status.startsWith("Error")
        statusText.text = status
        statusText.setTextColor(if (error) MosiTheme.danger else MosiTheme.text)

        val ping = VpnState.pingMs
        when {
            VpnState.connected && ping != null -> {
                pingChip.text = "$ping ms"
                pingChip.setTextColor(MosiTheme.accent)
            }
            VpnState.connected || VpnState.busy -> {
                pingChip.text = "…"
                pingChip.setTextColor(MosiTheme.muted)
            }
            else -> {
                pingChip.text = "—"
                pingChip.setTextColor(MosiTheme.muted)
            }
        }

        if (lastConnected != VpnState.connected || lastBusy != VpnState.busy) {
            lastConnected = VpnState.connected
            lastBusy = VpnState.busy
            applyRingStyle(VpnState.connected, VpnState.busy, error)
        }
    }
}
