package com.mosi.vpn.ui

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.Switch
import android.widget.TextView

/** Reusable building blocks: cards, labels, fields, switches, buttons. */
class Components(private val ctx: Context, private val ui: UiKit) {

    fun card(): LinearLayout = LinearLayout(ctx).apply {
        orientation = LinearLayout.VERTICAL
        background = ui.box(MosiTheme.surface, 26f, MosiTheme.outline, 1f)
        setPadding(ui.dp(18), ui.dp(16), ui.dp(18), ui.dp(16))
    }

    fun section(title: String): TextView = TextView(ctx).apply {
        text = title
        textSize = 13f
        setTextColor(MosiTheme.accent)
        typeface = MosiTheme.bold
        setPadding(0, 0, 0, ui.dp(2))
    }

    fun fieldLabel(title: String): TextView = TextView(ctx).apply {
        text = title
        textSize = 14f
        setTextColor(MosiTheme.text)
        typeface = MosiTheme.medium
    }

    fun hint(title: String): TextView = TextView(ctx).apply {
        text = title
        textSize = 11.5f
        setTextColor(MosiTheme.muted)
        setLineSpacing(ui.dp(2).toFloat(), 1f)
        setPadding(0, ui.dp(5), 0, 0)
    }

    fun divider(): View = View(ctx).apply { setBackgroundColor(MosiTheme.outline) }

    fun chip(label: String): TextView = TextView(ctx).apply {
        text = label
        textSize = 12.5f
        gravity = Gravity.CENTER
        setTextColor(MosiTheme.muted)
        setPadding(ui.dp(14), ui.dp(6), ui.dp(14), ui.dp(6))
        background = ui.box(MosiTheme.input, 999f, MosiTheme.outline, 1f)
    }

    fun textField(
        initial: String,
        hintText: String? = null,
        inputTypeFlags: Int = InputType.TYPE_CLASS_TEXT,
        singleLine: Boolean = true
    ): EditText = EditText(ctx).apply {
        setText(initial)
        hint = hintText
        textSize = 14f
        setSingleLine(singleLine)
        inputType = inputTypeFlags
        setTextColor(MosiTheme.text)
        setHintTextColor(MosiTheme.muted)
        background = ui.box(MosiTheme.input, 16f, MosiTheme.outline, 1f)
        setPadding(ui.dp(12), ui.dp(10), ui.dp(12), ui.dp(10))
    }

    fun smallButton(title: String, click: () -> Unit): Button = Button(ctx).apply {
        text = title
        isAllCaps = false
        textSize = 13f
        minHeight = 0
        minimumHeight = 0
        stateListAnimator = null
        setTextColor(MosiTheme.text)
        background = ui.box(MosiTheme.surfaceHigh, 999f, MosiTheme.outline, 1f)
        setPadding(ui.dp(14), ui.dp(8), ui.dp(14), ui.dp(8))
        setOnClickListener { click() }
    }

    fun accentButton(title: String, click: () -> Unit): Button = Button(ctx).apply {
        text = title
        isAllCaps = false
        textSize = 13.5f
        typeface = MosiTheme.bold
        minHeight = 0
        minimumHeight = 0
        stateListAnimator = null
        setTextColor(MosiTheme.accentInk)
        background = ui.box(MosiTheme.accent, 999f)
        setPadding(ui.dp(16), ui.dp(9), ui.dp(16), ui.dp(9))
        setOnClickListener { click() }
    }

    /** Label + subtitle + switch row; returns the switch for state reads. */
    fun switchRow(
        parent: LinearLayout,
        title: String,
        subtitle: String,
        checked: Boolean
    ): Switch {
        val row = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, ui.dp(10), 0, ui.dp(2))
        }
        val labels = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        labels.addView(TextView(ctx).apply {
            text = title
            textSize = 14f
            setTextColor(MosiTheme.text)
            typeface = MosiTheme.medium
        })
        labels.addView(TextView(ctx).apply {
            text = subtitle
            textSize = 11.5f
            setTextColor(MosiTheme.muted)
            setLineSpacing(ui.dp(2).toFloat(), 1f)
        })
        val sw = Switch(ctx).apply {
            isChecked = checked
            thumbTintList = ColorStateList(
                arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()),
                intArrayOf(MosiTheme.teal, MosiTheme.idle)
            )
            trackTintList = ColorStateList(
                arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()),
                intArrayOf(Color.parseColor("#14524A"), Color.parseColor("#2A2145"))
            )
        }
        row.addView(labels)
        row.addView(sw)
        parent.addView(row)
        return sw
    }
}
