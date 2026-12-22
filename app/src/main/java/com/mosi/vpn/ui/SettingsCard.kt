package com.mosi.vpn.ui

import android.content.Context
import android.os.Build
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.Switch
import android.widget.TextView
import com.mosi.vpn.core.Prefs
import com.mosi.vpn.core.Settings

/** Connection settings + per-app proxy entry. Exposes fields for reads. */
class SettingsCard(
    private val ctx: Context,
    private val ui: UiKit,
    private val components: Components,
    private val onChangeSplit: () -> Unit
) {
    lateinit var dnsField: EditText
        private set
    lateinit var mtuField: EditText
        private set
    lateinit var ipv6Switch: Switch
        private set
    var bypassSwitch: Switch? = null
        private set
    private lateinit var splitLabel: TextView

    fun build(): View {
        val prefs = Prefs.load(ctx)
        val card = components.card()
        card.addView(components.section("CONNECTION"))

        card.addView(components.fieldLabel("DNS servers"))
        dnsField = components.textField(
            initial = prefs.dns,
            hintText = Settings.DEFAULT_DNS,
            inputTypeFlags = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI
        )
        card.addView(dnsField, ui.lp(top = ui.dp(6)))
        card.addView(components.hint("Numeric DNS servers, comma-separated. They resolve through the tunnel."))

        val mtuRow = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val mtuLabels = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        mtuLabels.addView(components.fieldLabel("MTU"))
        mtuLabels.addView(components.hint("1280–9000. Use 1400 if large transfers stall."))
        mtuField = components.textField(
            initial = prefs.mtu.toString(),
            inputTypeFlags = InputType.TYPE_CLASS_NUMBER
        ).apply {
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(ui.dp(86), ViewGroup.LayoutParams.WRAP_CONTENT)
        }
        mtuRow.addView(mtuLabels)
        mtuRow.addView(mtuField)
        card.addView(mtuRow, ui.lp(top = ui.dp(14)))

        ipv6Switch = components.switchRow(
            card,
            "Route IPv6",
            "Keep off unless your exit server has working IPv6. IPv4-only exits stall on IPv6-first sites (Google, Speedtest).",
            prefs.ipv6
        )

        if (Build.VERSION.SDK_INT >= 33) {
            bypassSwitch = components.switchRow(
                card,
                "Bypass local network",
                "Keep LAN, printers and casting traffic outside the VPN.",
                prefs.bypassLan
            )
        }

        card.addView(components.divider(), ui.lp(height = ui.dp(1), top = ui.dp(14), bottom = ui.dp(14)))
        card.addView(components.section("PER-APP PROXY"))
        val splitRow = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        splitLabel = TextView(ctx).apply {
            text = Prefs.splitLabel(ctx)
            textSize = 14f
            setTextColor(MosiTheme.text)
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        splitRow.addView(splitLabel)
        splitRow.addView(components.smallButton("Change") { onChangeSplit() })
        card.addView(splitRow, ui.lp(top = ui.dp(4)))
        card.addView(components.hint("Send all apps, only chosen apps, or all except chosen apps through the tunnel."))
        return card
    }

    fun refreshSplitLabel() {
        splitLabel.text = Prefs.splitLabel(ctx)
    }

    /** Merge the visible fields into [current], keeping split settings. */
    fun readInto(current: Settings): Settings = current.copy(
        dns = dnsField.text.toString().trim().ifEmpty { Settings.DEFAULT_DNS },
        mtu = mtuField.text.toString().toIntOrNull() ?: Settings.DEFAULT_MTU,
        ipv6 = ipv6Switch.isChecked,
        bypassLan = bypassSwitch?.isChecked ?: false
    )
}
