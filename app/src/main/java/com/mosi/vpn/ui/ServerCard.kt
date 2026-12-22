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
import com.mosi.vpn.core.L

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
    private lateinit var configEdit: EditText

    /** Config text, or "" before [build] created the editor. Never throws. */
    val configTextOrEmpty: String
        get() = if (::configEdit.isInitialized) configEdit.text.toString() else ""

    /** Set editor text if built; a no-op before [build]. Never throws. */
    fun setConfigText(text: String) {
        if (::configEdit.isInitialized) configEdit.setText(text)
    }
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
            components.section(L.serverConfigSection),
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        )
        editButton = components.smallButton(L.edit) { setExpanded(!expanded) }
        header.addView(editButton)
        card.addView(header)

        serverName = TextView(ctx).apply {
            text = L.noConfigYet
            textSize = 18f
            typeface = Typeface.MONOSPACE
            setTextColor(MosiTheme.text)
            setPadding(0, ui.dp(3), 0, 0)
        }
        serverMeta = TextView(ctx).apply {
            text = L.tapEditPaste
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
            hintText = L.pasteConfigHint,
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
            components.smallButton(L.importFile) { onImport() },
            LinearLayout.LayoutParams(0, ui.dp(44), 1f).apply { marginEnd = ui.dp(5) }
        )
        buttons.addView(
            components.smallButton(L.paste) { onPaste() },
            LinearLayout.LayoutParams(0, ui.dp(44), 1f).apply {
                marginStart = ui.dp(5); marginEnd = ui.dp(5)
            }
        )
        buttons.addView(
            components.smallButton(L.delete) { onDelete() },
            LinearLayout.LayoutParams(0, ui.dp(44), 1f).apply { marginStart = ui.dp(5) }
        )
        configContainer.addView(buttons, ui.lp(top = ui.dp(10)))
        configContainer.addView(components.hint(L.configHint))
        card.addView(configContainer, ui.lp(top = ui.dp(4)))

        refreshSummary()
        setExpanded(configEdit.text.isBlank())
        return card
    }

    fun setExpanded(value: Boolean) {
        expanded = value
        if (!::configContainer.isInitialized || !::editButton.isInitialized) return
        configContainer.visibility = if (value) View.VISIBLE else View.GONE
        editButton.text = if (value) L.done else L.edit
        if (!value) refreshSummary()
    }

    fun refreshSummary() {
        if (!::serverName.isInitialized || !::serverMeta.isInitialized) return
        val text = configTextOrEmpty
        if (text.isBlank()) {
            serverName.text = L.noConfigYet
            serverMeta.text = L.tapEditPaste
            return
        }
        val summary = ConfigCheck.summary(text)
        val address = summary.address
        if (address.isNullOrBlank()) {
            serverName.text = L.configLoaded
            serverMeta.text = L.viewConfigHint
            return
        }
        val meta = listOfNotNull(summary.role, summary.carrier).joinToString(" · ")
        serverName.text = address
        serverMeta.text = meta.ifEmpty { L.mosiTunnel }
    }
}
