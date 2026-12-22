package com.mosi.vpn

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.content.ClipboardManager
import android.content.Intent
import android.content.pm.PackageManager
import android.net.VpnService
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import com.mosi.vpn.ui.Components
import com.mosi.vpn.ui.ConnectHero
import com.mosi.vpn.ui.MosiTheme
import com.mosi.vpn.ui.ServerCard
import com.mosi.vpn.ui.SettingsCard
import com.mosi.vpn.core.ConfigCheck
import com.mosi.vpn.core.ConfigVault
import com.mosi.vpn.core.IpCheck
import com.mosi.vpn.core.Prefs
import com.mosi.vpn.core.Settings
import com.mosi.vpn.core.VpnState
import com.mosi.vpn.tunnel.TunnelService
import com.mosi.vpn.ui.UiKit
import kotlin.concurrent.thread

/**
 * Single-screen shell: header, connect hero, server card, settings card.
 * All view construction lives in com.mosi.vpn.ui; this activity owns
 * lifecycle, permissions and the connect/disconnect/import actions.
 *
 * Screenshots are allowed (no FLAG_SECURE) at the owner's request: the
 * entry config can be visible in the editor, so treat screenshots of
 * that screen as sensitive.
 */
class MainActivity : Activity() {

    private lateinit var ui: UiKit
    private lateinit var hero: ConnectHero
    private lateinit var serverCard: ServerCard
    private lateinit var settingsCard: SettingsCard

    private val handler = Handler(Looper.getMainLooper())
    private val poll = object : Runnable {
        override fun run() {
            hero.render()
            handler.postDelayed(this, 500)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ui = UiKit(this)
        val components = Components(this, ui)

        hero = ConnectHero(this, ui, components) {
            if (VpnState.connected || VpnState.busy) disconnect() else connect()
        }
        serverCard = ServerCard(
            this, ui, components,
            onImport = { importConfig() },
            onPaste = { pasteConfig() },
            onDelete = { deleteConfig() }
        )
        settingsCard = SettingsCard(this, ui, components) { showSplitDialog() }

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(MosiTheme.bg)
            setPadding(ui.dp(18), ui.dp(20), ui.dp(18), ui.dp(28))
        }
        root.addView(buildHeader(components))
        root.addView(hero.build(), ui.lp(top = ui.dp(18)))
        root.addView(serverCard.build(), ui.lp(top = ui.dp(14)))
        root.addView(settingsCard.build(), ui.lp(top = ui.dp(14)))
        root.addView(
            TextView(this).apply {
                text = "Settings apply on the next connect.\nMosi VPN " + BuildConfig.VERSION_NAME
                textSize = 11.5f
                setTextColor(MosiTheme.muted)
                gravity = Gravity.CENTER
            },
            ui.lp(top = ui.dp(18))
        )

        setContentView(
            ScrollView(this).apply {
                isFillViewport = true
                fitsSystemWindows = true
                setBackgroundColor(MosiTheme.bg)
                addView(root)
            }
        )

        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), REQ_NOTIF)
        }
    }

    private fun buildHeader(components: Components): View {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val logo = ImageView(this).apply {
            setImageResource(R.drawable.ic_launcher_foreground)
            background = ui.box(MosiTheme.surface, 16f, MosiTheme.outline, 1f)
            setPadding(ui.dp(7), ui.dp(7), ui.dp(7), ui.dp(7))
            layoutParams = LinearLayout.LayoutParams(ui.dp(48), ui.dp(48))
        }
        val titles = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                .apply { marginStart = ui.dp(12) }
        }
        titles.addView(TextView(this).apply {
            text = "Mosi VPN"
            textSize = 23f
            setTextColor(MosiTheme.text)
            typeface = MosiTheme.medium
        })
        titles.addView(TextView(this).apply {
            text = "Encrypted tunnel client"
            textSize = 12f
            setTextColor(MosiTheme.muted)
        })
        row.addView(logo)
        row.addView(titles)
        return row
    }

    // ------------------------------------------------------------- actions

    private fun connect() {
        val text = serverCard.configEdit.text.toString().trim()
        if (text.isEmpty()) {
            toast("Paste or import the entry config first")
            return
        }
        val configErrors = ConfigCheck.validate(text)
        if (configErrors.isNotEmpty()) {
            toast(configErrors.first())
            return
        }
        val dnsInput = settingsCard.dnsField.text.toString().trim()
        val dnsList = IpCheck.parseDnsList(dnsInput)
        if (dnsInput.isNotEmpty() && dnsList.isEmpty()) {
            toast("DNS must be numeric IP addresses, comma-separated")
            return
        }
        if (dnsList.isNotEmpty() && dnsList.none { IpCheck.isIpv4(it) }) {
            toast("Add at least one IPv4 DNS server")
            return
        }
        val bypassLan = settingsCard.bypassSwitch?.isChecked ?: false
        if (bypassLan && dnsList.any { IpCheck.isPrivateOrReserved(it) }) {
            // With LAN bypassed, a LAN resolver would receive queries
            // outside the tunnel.
            toast("LAN DNS would leak with Bypass local network on; use a public DNS")
            return
        }
        val settings = settingsCard.readInto(Prefs.load(this))
        if (settings.splitMode == Settings.MODE_ONLY && settings.splitApps.isEmpty()) {
            toast("Select at least one app for per-app proxy")
            return
        }
        Prefs.save(this, settings)
        try {
            ConfigVault.save(this, text + "\n")
        } catch (e: Exception) {
            toast("Could not store config securely: ${e.message}")
            return
        }
        if (serverCard.expanded) serverCard.setExpanded(false)

        val prep = VpnService.prepare(this)
        if (prep != null) {
            startActivityForResult(prep, REQ_VPN)
        } else {
            startVpnService()
        }
    }

    private fun startVpnService() {
        // No config path in the intent: the service reads the encrypted
        // store itself, so no other component can point it at a file.
        startForegroundService(Intent(this, TunnelService::class.java))
    }

    private fun disconnect() {
        VpnState.status = "Disconnecting…"
        VpnState.busy = true
        startService(
            Intent(this, TunnelService::class.java)
                .setAction(TunnelService.ACTION_STOP)
        )
    }

    private fun deleteConfig() {
        ConfigVault.clear(this)
        serverCard.configEdit.setText("")
        serverCard.refreshSummary()
        toast("Config deleted")
    }

    private fun importConfig() {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "*/*"
        }
        startActivityForResult(intent, REQ_IMPORT)
    }

    private fun pasteConfig() {
        val manager = getSystemService(ClipboardManager::class.java)
        val clip = manager?.primaryClip
        if (clip == null || clip.itemCount == 0) {
            toast("Clipboard is empty")
            return
        }
        val text = clip.getItemAt(0).coerceToText(this)?.toString().orEmpty()
        if (text.isBlank()) {
            toast("Clipboard is empty")
            return
        }
        if (text.toByteArray(Charsets.UTF_8).size > ConfigCheck.MAX_CONFIG_BYTES) {
            toast("Clipboard content is too large for a config")
            return
        }
        serverCard.configEdit.setText(text)
        // The config contains secrets; do not leave them on the clipboard
        // for every other app to read.
        if (Build.VERSION.SDK_INT >= 28) {
            try {
                manager.clearPrimaryClip()
            } catch (_: Exception) {
            }
        }
        toast("Pasted; clipboard cleared")
    }

    // -------------------------------------------------------- per-app proxy

    private fun showSplitDialog() {
        val current = Prefs.load(this)
        val modes = arrayOf<CharSequence>("All apps", "Only selected apps", "All apps except selected")
        var chosen = when (current.splitMode) {
            Settings.MODE_ONLY -> 1
            Settings.MODE_EXCLUDE -> 2
            else -> 0
        }
        AlertDialog.Builder(this)
            .setTitle("Per-app proxy")
            .setSingleChoiceItems(modes, chosen) { _, which -> chosen = which }
            .setPositiveButton("Continue") { _, _ ->
                when (chosen) {
                    0 -> {
                        Prefs.save(this, current.copy(splitMode = Settings.MODE_ALL))
                        settingsCard.refreshSplitLabel()
                    }
                    1 -> pickApps(Settings.MODE_ONLY, current)
                    else -> pickApps(Settings.MODE_EXCLUDE, current)
                }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun pickApps(mode: String, current: Settings) {
        toast("Loading apps…")
        thread(name = "mosi-app-list") {
            val apps = loadLaunchableApps()
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                if (apps.isEmpty()) {
                    toast("No launchable apps found")
                    return@runOnUiThread
                }
                val labels = Array<CharSequence>(apps.size) { apps[it].label }
                val selected = BooleanArray(apps.size) { apps[it].pkg in current.splitApps }
                AlertDialog.Builder(this)
                    .setTitle(
                        if (mode == Settings.MODE_ONLY) "Apps that use the VPN"
                        else "Apps that bypass the VPN"
                    )
                    .setMultiChoiceItems(labels, selected) { _, index, value ->
                        selected[index] = value
                    }
                    .setPositiveButton("Save") { _, _ ->
                        val picked = apps.filterIndexed { index, _ -> selected[index] }
                            .map { it.pkg }
                            .toSet()
                        if (mode == Settings.MODE_ONLY && picked.isEmpty()) {
                            toast("Select at least one app")
                        } else {
                            Prefs.save(this, current.copy(splitMode = mode, splitApps = picked))
                            settingsCard.refreshSplitLabel()
                        }
                    }
                    .setNegativeButton("Cancel", null)
                    .show()
            }
        }
    }

    private fun loadLaunchableApps(): List<AppEntry> {
        val pm = packageManager
        val launcher = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        return pm.queryIntentActivities(launcher, 0)
            .asSequence()
            .mapNotNull { it.activityInfo?.applicationInfo }
            .distinctBy { it.packageName }
            .filter { it.packageName != packageName }
            .map { AppEntry(it.packageName, pm.getApplicationLabel(it).toString()) }
            .sortedBy { it.label.lowercase() }
            .toList()
    }

    // ------------------------------------------------------------- helpers

    private fun toast(message: String) {
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        when (requestCode) {
            REQ_VPN -> {
                if (resultCode == RESULT_OK) {
                    startVpnService()
                } else {
                    VpnState.status = "VPN permission denied"
                    VpnState.busy = false
                }
            }
            REQ_IMPORT -> {
                if (resultCode == RESULT_OK) {
                    data?.data?.let { uri ->
                        try {
                            val bytes = contentResolver.openInputStream(uri)?.use { input ->
                                // Bounded read: a config is a few KB; never
                                // pull an unbounded file into memory.
                                val buffer = ByteArray(ConfigCheck.MAX_CONFIG_BYTES + 1)
                                var total = 0
                                while (total < buffer.size) {
                                    val read = input.read(buffer, total, buffer.size - total)
                                    if (read < 0) break
                                    total += read
                                }
                                buffer.copyOf(total)
                            } ?: throw IllegalStateException("Could not open file")
                            if (bytes.size > ConfigCheck.MAX_CONFIG_BYTES) {
                                toast("File is too large for a config")
                                return@let
                            }
                            serverCard.configEdit.setText(String(bytes, Charsets.UTF_8))
                            toast("Config imported")
                        } catch (e: Exception) {
                            toast("Import failed: ${e.message}")
                        }
                    }
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        handler.removeCallbacks(poll)
        hero.render()
        handler.post(poll)
    }

    override fun onPause() {
        super.onPause()
        handler.removeCallbacks(poll)
    }

    private data class AppEntry(val pkg: String, val label: String)

    companion object {
        private const val REQ_VPN = 1
        private const val REQ_IMPORT = 2
        private const val REQ_NOTIF = 3
    }
}
