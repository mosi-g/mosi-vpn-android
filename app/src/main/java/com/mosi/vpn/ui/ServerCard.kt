package com.mosi.vpn.ui

import android.content.Context
import android.graphics.Typeface
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import com.mosi.vpn.core.ConfigVault
import com.mosi.vpn.core.ConfigCheck

/**
 * Server summary + collapsible entry-config editor.
 * The config text itself is the single source the activity reads on
 * connect; storage/validation stay in ConfigStore/ConfigValidator.
 */
class ServerCard(
    private val ctx: Context,
    private val ui: UiKit,
    private val components: Components,
    private val onImport: () -> Unit,
    private val onPaste: () -> Unit,
    private val onDelete: () -> Unit
) {
    lateinit var configEdit: EditText
        private set
    private lateinit var serverName: TextView
    private lateinit var serverMeta: TextView
    private lateinit var configContainer: LinearLayout
    private lateinit var editButton: Button
    var expanded: Boolean = false
        private set

    fun build(): View {
        val card = components.card()
        val header = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        header.addView(
            components.section("SERVER"),
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        )
        editButton = components.smallButton("Edit") { setExpanded(!expanded) }
        header.addView(editButton)
        card.addView(header)

        serverName = TextView(ctx).apply {
            text = "No config yet"
            textSize = 18f
            typeface = Typeface.MONOSPACE
            setTextColor(MosiTheme.text)
            setPadding(0, ui.dp(3), 0, 0)
        }
        serverMeta = TextView(ctx).apply {
            text = "Tap Edit to paste the entry config."
            textSize = 11.5f
            setTextColor(MosiTheme.muted)
            setPadding(0, ui.dp(4), 0, 0)
        }
        card.addView(serverName)
        card.addView(serverMeta)

        configContainer = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
        }
        configEdit = components.textField(
            initial = "",
            hintText = "Paste the entry config here",
            inputTypeFlags = InputType.TYPE_CLASS_TEXT or
                InputType.TYPE_TEXT_FLAG_MULTI_LINE or
                InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS,
            singleLine = false
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            minLines = 9
            maxLines = 16
            textSize = 12f
            typeface = Typeface.MONOSPACE
            try {
                ConfigVault.load(ctx)?.let { setText(it) }
            } catch (_: Exception) {
                // Keystore key invalidated or data corrupted: start empty
                // rather than crash; the user can paste the config again.
            }
        }
        configContainer.addView(configEdit, ui.lp(top = ui.dp(10)))

        val buttons = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL }
        buttons.addView(
            components.smallButton("Import file") { onImport() },
            LinearLayout.LayoutParams(0, ui.dp(44), 1f).apply { marginEnd = ui.dp(5) }
        )
        buttons.addView(
            components.smallButton("Paste") { onPaste() },
            LinearLayout.LayoutParams(0, ui.dp(44), 1f).apply {
                marginStart = ui.dp(5); marginEnd = ui.dp(5)
            }
        )
        buttons.addView(
            components.smallButton("Delete") { onDelete() },
            LinearLayout.LayoutParams(0, ui.dp(44), 1f).apply { marginStart = ui.dp(5) }
        )
        configContainer.addView(buttons, ui.lp(top = ui.dp(10)))
        configContainer.addView(components.hint("Must contain a mixed inbound on 127.0.0.1:1080."))
        card.addView(configContainer, ui.lp(top = ui.dp(4)))

        refreshSummary()
        setExpanded(configEdit.text.isBlank())
        return card
    }

    fun setExpanded(value: Boolean) {
        expanded = value
        configContainer.visibility = if (value) View.VISIBLE else View.GONE
        editButton.text = if (value) "Done" else "Edit"
        if (!value) refreshSummary()
    }

    fun refreshSummary() {
        val text = if (::configEdit.isInitialized) configEdit.text.toString() else ""
        if (text.isBlank()) {
            serverName.text = "No config yet"
            serverMeta.text = "Tap Edit to paste the entry config."
            return
        }
        val summary = ConfigCheck.summary(text)
        val address = summary.address
        if (address.isNullOrBlank()) {
            serverName.text = "Config loaded"
            serverMeta.text = "Tap Edit to inspect the TOML."
            return
        }
        val meta = listOfNotNull(summary.role, summary.carrier).joinToString(" · ")
        serverName.text = address
        serverMeta.text = meta.ifEmpty { "Mosi tunnel" }
    }
}
