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
    private val onChangeSplit: () -> Unit,
    private val onThemeChanged: (String) -> Unit = {}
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

    /** DNS field text, or "" before [build]. Never throws. */
    val dnsText: String
        get() = if (::dnsField.isInitialized) dnsField.text.toString() else ""

    fun build(): View {
        val prefs = Prefs.load(ctx)
        val card = components.card()
        card.addView(components.section("ظاهر"))
        card.addView(components.fieldLabel("حالت نمایش"))
        val themeRow = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
        }
        val currentTheme = Prefs.themeMode(ctx)
        val themeOptions = listOf(
            Prefs.THEME_LIGHT to "روشن",
            Prefs.THEME_DARK to "تیره",
            Prefs.THEME_SYSTEM to "سیستم"
        )
        themeOptions.forEachIndexed { index, (mode, label) ->
            val chip = components.chip(label).apply {
                isClickable = true
                if (mode == currentTheme) {
                    background = ui.box(MosiTheme.accent, 999f)
                    setTextColor(MosiTheme.accentInk)
                    typeface = MosiTheme.bold
                }
                setOnClickListener {
                    if (mode != Prefs.themeMode(ctx)) onThemeChanged(mode)
                }
            }
            themeRow.addView(
                chip,
                LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                    .apply { if (index > 0) marginStart = ui.dp(8) }
            )
        }
        card.addView(themeRow, ui.lp(top = ui.dp(8)))
        card.addView(components.hint("روشن: سفید و نعنایی. تیره: مشکی و قرمز. سیستم: پیروی از حالت گوشی."))
        card.addView(components.divider(), ui.lp(height = ui.dp(1), top = ui.dp(14), bottom = ui.dp(14)))

        card.addView(components.section("اتصال"))

        card.addView(components.fieldLabel("سرورهای DNS"))
        dnsField = components.textField(
            initial = prefs.dns,
            hintText = Settings.DEFAULT_DNS,
            inputTypeFlags = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI
        )
        card.addView(dnsField, ui.lp(top = ui.dp(6)))
        card.addView(components.hint("آدرس‌های عددی DNS با کاما جدا بشن؛ از داخل تونل حل می‌شن."))

        val mtuRow = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val mtuLabels = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        mtuLabels.addView(components.fieldLabel("MTU"))
        mtuLabels.addView(components.hint("بین 1280 تا 9000. اگه انتقال‌های بزرگ گیر می‌کنن 1400 بذار."))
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
            "عبور IPv6",
            "خاموش بمونه مگه سرور خروجیت IPv6 سالم داشته باشه؛ وگرنه سایت‌های IPv6-first گیر می‌کنن.",
            prefs.ipv6
        )

        if (Build.VERSION.SDK_INT >= 33) {
            bypassSwitch = components.switchRow(
                card,
                "دور زدن شبکه محلی",
                "ترافیک LAN و پرینتر و کست بیرون VPN می‌مونه.",
                prefs.bypassLan
            )
        }

        card.addView(components.divider(), ui.lp(height = ui.dp(1), top = ui.dp(14), bottom = ui.dp(14)))
        card.addView(components.section("پروکسی هر اپ"))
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
        splitRow.addView(components.smallButton("تغییر") { onChangeSplit() })
        card.addView(splitRow, ui.lp(top = ui.dp(4)))
        card.addView(components.hint("همه اپ‌ها، فقط اپ‌های انتخابی، یا همه به‌جز انتخابی‌ها از تونل رد بشن."))
        return card
    }

    fun refreshSplitLabel() {
        if (::splitLabel.isInitialized) splitLabel.text = Prefs.splitLabel(ctx)
    }

    /** Merge the visible fields into [current], keeping split settings. */
    fun readInto(current: Settings): Settings {
        if (!::dnsField.isInitialized || !::mtuField.isInitialized ||
            !::ipv6Switch.isInitialized
        ) return current
        return current.copy(
            dns = dnsField.text.toString().trim().ifEmpty { Settings.DEFAULT_DNS },
            mtu = mtuField.text.toString().toIntOrNull() ?: Settings.DEFAULT_MTU,
            ipv6 = ipv6Switch.isChecked,
            bypassLan = bypassSwitch?.isChecked ?: false
        )
    }
}
