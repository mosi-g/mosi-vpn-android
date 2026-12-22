package com.mosi.vpn

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.content.ClipboardManager
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.net.VpnService
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import com.mosi.vpn.core.ConfigCheck
import com.mosi.vpn.core.ConfigVault
import com.mosi.vpn.core.IpCheck
import com.mosi.vpn.core.Prefs
import com.mosi.vpn.core.Routes
import com.mosi.vpn.core.Settings
import com.mosi.vpn.core.VpnState
import com.mosi.vpn.tunnel.TunnelService
import com.mosi.vpn.ui.Components
import com.mosi.vpn.ui.ConnectPage
import com.mosi.vpn.ui.MosiTheme
import com.mosi.vpn.ui.RoutesPage
import com.mosi.vpn.ui.ServerCard
import com.mosi.vpn.ui.SettingsCard
import com.mosi.vpn.ui.UiKit
import kotlin.concurrent.thread
import com.mosi.vpn.core.L

/**
 * Persian RTL shell with two tabs — اتصال (connect card + routes on
 * one page, v1.5.0) / تنظیمات — and a floating pill tab bar. All view
 * construction lives in com.mosi.vpn.ui; this activity owns lifecycle,
 * permissions and the actions.
 *
 * Screenshots are allowed (no FLAG_SECURE) at the owner's request: the
 * entry config can be visible in the editor, so treat screenshots of
 * that screen as sensitive.
 */
class MainActivity : Activity() {

    private lateinit var ui: UiKit
    private lateinit var connectPage: ConnectPage
    private lateinit var routesPage: RoutesPage
    private lateinit var serverCard: ServerCard
    private lateinit var settingsCard: SettingsCard
    private lateinit var pages: List<View>
    private lateinit var tabLabels: List<TextView>
    private var currentTab = 0

    private val handler = Handler(Looper.getMainLooper())
    private val poll = object : Runnable {
        override fun run() {
            if (::connectPage.isInitialized) connectPage.render()
            handler.postDelayed(this, 500)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Resolve language (fa RTL default / en LTR) before any view.
        L.en = Prefs.language(this) == Prefs.LANG_EN
        // Resolve the palette before any view is built: روشن (mint),
        // تیره (red), or follow the system night mode.
        MosiTheme.dark = when (Prefs.themeMode(this)) {
            Prefs.THEME_DARK -> true
            Prefs.THEME_SYSTEM ->
                (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
                    Configuration.UI_MODE_NIGHT_YES
            else -> false
        }
        window.statusBarColor = MosiTheme.bg
        window.navigationBarColor = MosiTheme.bg
        if (Build.VERSION.SDK_INT >= 23) {
            @Suppress("DEPRECATION")
            window.decorView.systemUiVisibility =
                if (MosiTheme.dark) 0 else View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR
        }
        currentTab = (savedInstanceState?.getInt(KEY_TAB, 0) ?: 0).coerceIn(0, 1)
        ui = UiKit(this)
        val components = Components(this, ui)

        connectPage = ConnectPage(
            this, ui, components,
            onToggle = {
                if (VpnState.connected || VpnState.busy) disconnect() else connect()
            }
        )
        serverCard = ServerCard(
            this, ui, components,
            onImport = { importConfig() },
            onPaste = { pasteConfig() },
            onDelete = { deleteConfig() }
        )
        settingsCard = SettingsCard(
            this, ui, components,
            onChangeSplit = { showSplitDialog() },
            onThemeChanged = { mode ->
                // Persist first, then rebuild with the new palette.
                // Config/selection live in Prefs + vault and route test
                // results in RoutesPage's companion, so nothing is lost.
                Prefs.save(this, settingsCard.readInto(Prefs.load(this)))
                Prefs.setThemeMode(this, mode)
                recreate()
            },
            onLanguageChanged = { lang ->
                Prefs.save(this, settingsCard.readInto(Prefs.load(this)))
                Prefs.setLanguage(this, lang)
                recreate()
            }
        )
        routesPage = RoutesPage(
            this, ui, components,
            configText = { currentConfigText() },
            onSelectionChanged = { refreshRouteChip() },
            onRequestDisconnect = { disconnect() }
        )

        // Build order matters: routesPage.build() reads the config via
        // currentConfigText() -> serverCard, so the server/settings cards
        // must be built before the routes page. (v1.1.0 crashed on launch
        // because routes were built first, before configEdit existed.)
        val connectCard = connectPage.build()
        val settingsView = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(serverCard.build())
            addView(settingsCard.build(), ui.lp(top = ui.dp(14)))
            addView(
                TextView(this@MainActivity).apply {
                    text = L.settingsApplyNote + "\nMosi VPN " +
                        BuildConfig.VERSION_NAME
                    textSize = 11.5f
                    setTextColor(MosiTheme.muted)
                    gravity = Gravity.CENTER
                },
                ui.lp(top = ui.dp(18))
            )
        }
        // One home page: compact connect card on top, routes below,
        // sized to fit a single screen without scrolling.
        val homeView = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(connectCard)
            addView(routesPage.build(), ui.lp(top = ui.dp(10)))
        }
        pages = listOf(homeView, settingsView)

        val content = FrameLayout(this)
        pages.forEachIndexed { index, page ->
            val scroll = ScrollView(this).apply {
                isFillViewport = true
                setBackgroundColor(MosiTheme.bg)
                visibility = if (index == currentTab) View.VISIBLE else View.GONE
                addView(LinearLayout(this@MainActivity).apply {
                    orientation = LinearLayout.VERTICAL
                    setPadding(ui.dp(16), ui.dp(10), ui.dp(16), ui.dp(96))
                    addView(page)
                })
            }
            content.addView(
                scroll,
                FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT
                )
            )
        }
        // Keep references to the scroll wrappers for tab switching.
        pageWrappers = (0 until content.childCount).map { content.getChildAt(it) }

        val root = FrameLayout(this).apply {
            setBackgroundColor(MosiTheme.bg)
            layoutDirection = if (L.en) View.LAYOUT_DIRECTION_LTR else View.LAYOUT_DIRECTION_RTL
            fitsSystemWindows = true
        }
        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }
        column.addView(buildHeader(), ui.lp(top = ui.dp(10), start = ui.dp(16), end = ui.dp(16)))
        column.addView(
            content,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f
            )
        )
        root.addView(
            column,
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        )
        root.addView(buildTabBar(), FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT,
            Gravity.BOTTOM
        ).apply {
            marginStart = ui.dp(16); marginEnd = ui.dp(16); bottomMargin = ui.dp(12)
        })
        setContentView(root)

        refreshServerLine()
        refreshRouteChip()
        connectPage.render()

        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), REQ_NOTIF)
        }
    }

    private var pageWrappers: List<View> = emptyList()

    private fun buildHeader(): View {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val logo = ImageView(this).apply {
            setImageResource(R.drawable.ic_launcher_foreground)
            background = ui.hero(16f)
            setPadding(ui.dp(7), ui.dp(7), ui.dp(7), ui.dp(7))
            layoutParams = LinearLayout.LayoutParams(ui.dp(40), ui.dp(40))
        }
        val titles = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                .apply { marginStart = ui.dp(12) }
        }
        titles.addView(TextView(this).apply {
            text = L.appTitle
            textSize = 20f
            setTextColor(MosiTheme.text)
            typeface = MosiTheme.bold
        })
        titles.addView(TextView(this).apply {
            text = L.appSubtitle
            textSize = 11f
            setTextColor(MosiTheme.muted)
        })
        row.addView(logo)
        row.addView(titles)
        return row
    }

    private fun buildTabBar(): View {
        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            background = ui.box(MosiTheme.surfaceHigh, 999f, MosiTheme.outline, 1f)
            setPadding(ui.dp(6), ui.dp(6), ui.dp(6), ui.dp(6))
            elevation = ui.dp(10).toFloat()
        }
        val names = listOf(L.tabConnect, L.tabSettings)
        tabLabels = names.mapIndexed { index, name ->
            TextView(this).apply {
                text = name
                textSize = 14.5f
                gravity = Gravity.CENTER
                typeface = MosiTheme.bold
                setPadding(0, ui.dp(9), 0, ui.dp(9))
                isClickable = true
                setOnClickListener { showTab(index) }
                layoutParams = LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f
                )
            }.also { bar.addView(it) }
        }
        paintTabs()
        return bar
    }

    private fun paintTabs() {
        if (!::tabLabels.isInitialized) return
        tabLabels.forEachIndexed { index, label ->
            if (index == currentTab) {
                label.background = ui.box(MosiTheme.accent, 999f)
                label.setTextColor(MosiTheme.accentInk)
            } else {
                label.background = null
                label.setTextColor(MosiTheme.muted)
            }
        }
    }

    private fun showTab(index: Int) {
        if (index == currentTab) return
        currentTab = index
        paintTabs()
        pageWrappers.forEachIndexed { i, wrapper ->
            if (i == index) {
                wrapper.visibility = View.VISIBLE
                wrapper.alpha = 0f
                wrapper.translationY = ui.dp(16).toFloat()
                wrapper.animate().alpha(1f).translationY(0f).setDuration(280).start()
            } else {
                wrapper.visibility = View.GONE
            }
        }
        if (index == 0) {
            if (::routesPage.isInitialized) routesPage.refresh()
            if (::connectPage.isInitialized) {
                refreshServerLine()
                refreshRouteChip()
                connectPage.render()
            }
        }
    }

    // ------------------------------------------------------------- helpers

    private fun currentConfigText(): String {
        // Safe even before serverCard.build(): configTextOrEmpty is ""
        // until the editor exists, then we fall back to the vault.
        val edited = if (::serverCard.isInitialized) serverCard.configTextOrEmpty else ""
        if (edited.isNotBlank()) return edited
        return try {
            ConfigVault.load(this) ?: ""
        } catch (_: Exception) {
            ""
        }
    }

    private fun refreshServerLine() {
        val text = currentConfigText()
        if (text.isBlank()) {
            connectPage.setServerLine(L.noConfigYetLine)
            return
        }
        val routes = Routes.parse(text)
        val summary = ConfigCheck.summary(text)
        val address = summary.address ?: L.configLoaded
        connectPage.setServerLine(
            L.serverSection + ": " + address + "\n" + L.routesInConfig(routes.size)
        )
    }

    private fun refreshRouteChip() {
        if (!::connectPage.isInitialized || !::routesPage.isInitialized) return
        connectPage.setRouteLabel(routesPage.selectionLabel())
    }

    // ------------------------------------------------------------- actions

    private fun connect() {
        // Single native engine: a route test may own it right now.
        if (VpnState.routeTestRunning ||
            (::routesPage.isInitialized && routesPage.isTesting())
        ) {
            toast(L.routeTestRunningToast)
            return
        }
        val text = serverCard.configTextOrEmpty.trim()
        if (text.isEmpty()) {
            toast(L.pasteConfigFirst)
            showTab(1)
            return
        }
        val configErrors = ConfigCheck.validate(text)
        if (configErrors.isNotEmpty()) {
            toast(configErrors.first())
            return
        }
        val dnsInput = settingsCard.dnsText.trim()
        val dnsList = IpCheck.parseDnsList(dnsInput)
        if (dnsInput.isNotEmpty() && dnsList.isEmpty()) {
            toast(L.dnsNumeric)
            return
        }
        if (dnsList.isNotEmpty() && dnsList.none { IpCheck.isIpv4(it) }) {
            toast(L.dnsNeedIpv4)
            return
        }
        val bypassLan = settingsCard.bypassSwitch?.isChecked ?: false
        if (bypassLan && dnsList.any { IpCheck.isPrivateOrReserved(it) }) {
            toast(L.dnsLocalLeak)
            return
        }
        val settings = settingsCard.readInto(Prefs.load(this))
        if (settings.splitMode == Settings.MODE_ONLY && settings.splitApps.isEmpty()) {
            toast(L.pickOneApp)
            return
        }
        Prefs.save(this, settings)
        try {
            ConfigVault.save(this, text + "\n")
        } catch (e: Exception) {
            toast(L.configNotSaved(e.message))
            return
        }
        if (serverCard.expanded) serverCard.setExpanded(false)
        refreshServerLine()
        refreshRouteChip()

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
        serverCard.setConfigText("")
        serverCard.refreshSummary()
        routesPage.refresh(animate = false)
        refreshServerLine()
        refreshRouteChip()
        toast(L.configDeleted)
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
            toast(L.clipboardEmpty)
            return
        }
        val text = clip.getItemAt(0).coerceToText(this)?.toString().orEmpty()
        if (text.isBlank()) {
            toast(L.clipboardEmpty)
            return
        }
        if (text.toByteArray(Charsets.UTF_8).size > ConfigCheck.MAX_CONFIG_BYTES) {
            toast(L.clipboardTooBig)
            return
        }
        serverCard.setConfigText(text)
        serverCard.refreshSummary()
        routesPage.refresh(animate = false)
        refreshServerLine()
        refreshRouteChip()
        // The config contains secrets; do not leave them on the clipboard.
        if (Build.VERSION.SDK_INT >= 28) {
            try {
                manager.clearPrimaryClip()
            } catch (_: Exception) {
            }
        }
        toast(L.pastedClipboardCleared)
    }

    // -------------------------------------------------------- per-app proxy

    private fun showSplitDialog() {
        val current = Prefs.load(this)
        val modes = arrayOf<CharSequence>(L.splitAllApps, L.splitOnlySelected, L.splitExceptSelected)
        var chosen = when (current.splitMode) {
            Settings.MODE_ONLY -> 1
            Settings.MODE_EXCLUDE -> 2
            else -> 0
        }
        AlertDialog.Builder(this)
            .setTitle(L.perAppSection)
            .setSingleChoiceItems(modes, chosen) { _, which -> chosen = which }
            .setPositiveButton(L.continueAction) { _, _ ->
                when (chosen) {
                    0 -> {
                        Prefs.save(this, current.copy(splitMode = Settings.MODE_ALL))
                        settingsCard.refreshSplitLabel()
                    }
                    1 -> pickApps(Settings.MODE_ONLY, current)
                    else -> pickApps(Settings.MODE_EXCLUDE, current)
                }
            }
            .setNegativeButton(L.cancel, null)
            .show()
    }

    private fun pickApps(mode: String, current: Settings) {
        toast(L.loadingApps)
        thread(name = "mosi-app-list") {
            val apps = loadLaunchableApps()
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                if (apps.isEmpty()) {
                    toast(L.noAppsFound)
                    return@runOnUiThread
                }
                val labels = Array<CharSequence>(apps.size) { apps[it].label }
                val selected = BooleanArray(apps.size) { apps[it].pkg in current.splitApps }
                AlertDialog.Builder(this)
                    .setTitle(
                        if (mode == Settings.MODE_ONLY) L.appsThroughVpn
                        else L.appsBypassVpn
                    )
                    .setMultiChoiceItems(labels, selected) { _, index, value ->
                        selected[index] = value
                    }
                    .setPositiveButton(L.save) { _, _ ->
                        val picked = apps.filterIndexed { index, _ -> selected[index] }
                            .map { it.pkg }
                            .toSet()
                        if (mode == Settings.MODE_ONLY && picked.isEmpty()) {
                            toast(L.pickAtLeastOne)
                        } else {
                            Prefs.save(this, current.copy(splitMode = mode, splitApps = picked))
                            settingsCard.refreshSplitLabel()
                        }
                    }
                    .setNegativeButton(L.cancel, null)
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
                                val buffer = ByteArray(ConfigCheck.MAX_CONFIG_BYTES + 1)
                                var total = 0
                                while (total < buffer.size) {
                                    val read = input.read(buffer, total, buffer.size - total)
                                    if (read < 0) break
                                    total += read
                                }
                                buffer.copyOf(total)
                            } ?: throw IllegalStateException(L.fileNotOpened)
                            if (bytes.size > ConfigCheck.MAX_CONFIG_BYTES) {
                                toast(L.fileTooBig)
                                return@let
                            }
                            serverCard.setConfigText(String(bytes, Charsets.UTF_8))
                            serverCard.refreshSummary()
                            routesPage.refresh(animate = false)
                            refreshServerLine()
                            refreshRouteChip()
                            toast(L.configImported)
                        } catch (e: Exception) {
                            toast(L.importFailed(e.message))
                        }
                    }
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        handler.removeCallbacks(poll)
        if (::connectPage.isInitialized) connectPage.render()
        handler.post(poll)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putInt(KEY_TAB, currentTab)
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
        private const val KEY_TAB = "current_tab"
    }
}
