package com.mosi.vpn.ui

import android.app.AlertDialog
import android.content.Context
import android.graphics.Typeface
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import com.mosi.vpn.core.Prefs
import com.mosi.vpn.core.Routes
import com.mosi.vpn.core.VpnState
import com.mosi.vpn.tunnel.RouteTests
import com.mosi.vpn.tunnel.TestEngine
import java.util.Locale
import java.util.concurrent.Executors
import kotlin.concurrent.thread

/**
 * «راه‌ها» page: the routes (links/carriers) in the config, each with
 * its real carrier name, tap-to-pin selection, and four test slots:
 * TCP connect, real latency through the tunnel, download and upload
 * (volume selectable, minimum 2 MB). «تست کامل» runs all four in
 * sequence; tapping a slot runs just that test. Always shows at
 * least four route slots; a slot the config does not have says
 * «این راه در کانفیگ موجود نیست» and is disabled.
 *
 * Tunnel tests (latency/download/upload) need the engine. While the
 * VPN is disconnected the engine runs temporarily, engine-only, with
 * the tested route isolated as the only link (see TestEngine). While
 * connected, only the effective primary route can be tunnel-tested,
 * through the live connection; other routes ask the user to
 * disconnect first — the active VPN is never dropped silently.
 *
 * Selection is persisted and applied on the next connect (the runtime
 * config promotes the pinned route to primary, keeping the others as
 * failover links). «خودکار» keeps the config's own order. Results are
 * kept in memory, so they survive tab switches.
 */
class RoutesPage(
    private val ctx: Context,
    private val ui: UiKit,
    private val components: Components,
    private val configText: () -> String,
    private val onSelectionChanged: () -> Unit,
    private val onRequestDisconnect: () -> Unit
) {
    private lateinit var list: LinearLayout
    private lateinit var banner: TextView
    private lateinit var applyNote: TextView
    private lateinit var volumeRow: LinearLayout
    private val handler = Handler(Looper.getMainLooper())

    /** route key -> kind -> last result. */
    private val results =
        mutableMapOf<String, MutableMap<RouteTests.Kind, RouteTests.Result>>()

    /** (route key, kind) pairs queued or running right now. */
    private val running = mutableSetOf<Pair<String, RouteTests.Kind>>()

    /** Download/upload progress percent per running slot. */
    private val progress = mutableMapOf<Pair<String, RouteTests.Kind>, Int>()

    private var routes: List<Routes.Route> = emptyList()

    /** Tunnel tests serialise: one engine, one test session at a time. */
    private val executor = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "mosi-route-tests").apply { isDaemon = true }
    }

    /** True while any test is queued/running (VPN start must wait). */
    fun isTesting(): Boolean = running.isNotEmpty()

    fun build(): View {
        val page = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }

        val header = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val titles = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        titles.addView(TextView(ctx).apply {
            text = "راه‌های رسیدن به سرور"
            textSize = 19f
            typeface = MosiTheme.bold
            setTextColor(MosiTheme.text)
        })
        titles.addView(TextView(ctx).apply {
            text = "هر راه رو تست کن و بهترینش رو دستی انتخاب کن"
            textSize = 12f
            setTextColor(MosiTheme.muted)
        })
        header.addView(titles)
        header.addView(components.accentButton("تست کامل همه") { testAllFull() })
        page.addView(header)

        // Download/upload volume selector (2 MB floor).
        val volumeCard = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = ui.box(MosiTheme.surface, 22f, MosiTheme.outline, 1f)
            setPadding(ui.dp(16), ui.dp(12), ui.dp(16), ui.dp(12))
        }
        volumeCard.addView(TextView(ctx).apply {
            text = "حجم تست دانلود و آپلود:"
            textSize = 13f
            typeface = MosiTheme.medium
            setTextColor(MosiTheme.text)
            layoutParams = LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f
            )
        })
        volumeRow = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        volumeCard.addView(volumeRow)
        page.addView(volumeCard, ui.lp(top = ui.dp(12)))
        paintVolumeChips()

        banner = TextView(ctx).apply {
            visibility = View.GONE
            textSize = 12.5f
            setTextColor(MosiTheme.amber)
            background = ui.box(MosiTheme.dangerContainer, 16f, MosiTheme.amber, 1f)
            setPadding(ui.dp(14), ui.dp(10), ui.dp(14), ui.dp(10))
        }
        page.addView(banner, ui.lp(top = ui.dp(12)))

        list = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        page.addView(list, ui.lp(top = ui.dp(12)))

        applyNote = components.hint("")
        page.addView(applyNote, ui.lp(top = ui.dp(12)))
        page.addView(
            components.hint(
                "روی هر جای نتیجه بزن تا همون تست انجام بشه؛ «تست کامل» هر چهار تا رو " +
                    "به‌ترتیب انجام می‌ده. تست TCP مستقیم و بدون تونله (راه‌های UDP تست TCP ندارن). " +
                    "تأخیر واقعی، دانلود و آپلود از داخل تونل و فقط با همون راه انجام می‌شن؛ " +
                    "اگه VPN قطع باشه موتور موقتاً فقط برای تست روشن می‌شه. دانلود و آپلود با " +
                    "سرور تست Cloudflare سنجیده می‌شن و تقریبی‌ان. تست کامل هر راه حدود دو برابر " +
                    "حجم انتخابی اینترنت مصرف می‌کنه."
            )
        )
        refresh(animate = false)
        return page
    }

    private fun paintVolumeChips() {
        if (!::volumeRow.isInitialized) return
        volumeRow.removeAllViews()
        val selected = Prefs.testVolumeMb(ctx)
        for (mb in RouteTests.VOLUMES_MB) {
            val chip = components.smallButton("$mb MB") {
                Prefs.setTestVolumeMb(ctx, mb)
                paintVolumeChips()
            }
            if (mb == selected) {
                chip.background = ui.box(MosiTheme.accent, 999f)
                chip.setTextColor(MosiTheme.accentInk)
                chip.typeface = MosiTheme.bold
            }
            volumeRow.addView(
                chip,
                LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ui.dp(38)
                ).apply { marginStart = ui.dp(6) }
            )
        }
    }

    /** Re-read routes from the current config and redraw the slots. */
    fun refresh(animate: Boolean = true) {
        if (!::list.isInitialized || !::banner.isInitialized ||
            !::applyNote.isInitialized
        ) return
        routes = Routes.parse(configText())

        // A pinned route that vanished from a new config falls back to
        // automatic, and the user is told.
        val selection = Prefs.routeSelection(ctx)
        if (selection != null && routes.isNotEmpty() && routes.none { it.key == selection }) {
            Prefs.setRouteSelection(ctx, null)
            banner.text = "راه انتخابی‌ات در این کانفیگ نیست؛ به حالت خودکار برگشت."
            banner.visibility = View.VISIBLE
            onSelectionChanged()
        } else if (selection != null && routes.isEmpty()) {
            banner.text = "کانفیگی نیست؛ راه‌ها بعد از وارد کردن کانفیگ میان."
            banner.visibility = View.VISIBLE
        } else {
            banner.visibility = View.GONE
        }

        list.removeAllViews()
        list.addView(autoRow(), ui.lp(bottom = ui.dp(10)))
        val slots = maxOf(4, routes.size)
        for (i in 0 until slots) {
            val row = if (i < routes.size) routeRow(i, routes[i]) else emptyRow(i)
            list.addView(row, ui.lp(bottom = ui.dp(10)))
            if (animate) {
                row.alpha = 0f
                row.translationY = ui.dp(18).toFloat()
                row.animate().alpha(1f).translationY(0f)
                    .setStartDelay((i * 70).toLong())
                    .setDuration(320)
                    .start()
            }
        }
        applyNote.text = if (VpnState.connected || VpnState.busy) {
            "VPN وصله: تست تأخیر/دانلود/آپلود فقط برای راه اصلی فعلی و روی همین اتصال " +
                "انجام می‌شه؛ برای بقیه راه‌ها اول قطع کن. انتخاب راه هم در اتصال بعدی اعمال می‌شه."
        } else {
            "انتخاب راه از اتصال بعدی اعمال می‌شه و بقیه راه‌ها برای جابه‌جایی خودکار می‌مونن."
        }
    }

    fun selectionLabel(): String {
        val selection = Prefs.routeSelection(ctx) ?: return "خودکار"
        val route = Routes.parse(configText()).firstOrNull { it.key == selection }
        return route?.carrier ?: "خودکار"
    }

    // ------------------------------------------------------------- rows

    private fun autoRow(): View {
        val selected = Prefs.routeSelection(ctx) == null
        val row = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = if (selected) {
                ui.box(MosiTheme.accentContainer, 22f, MosiTheme.teal, 1.5f)
            } else {
                ui.box(MosiTheme.surface, 22f, MosiTheme.outline, 1f)
            }
            setPadding(ui.dp(16), ui.dp(14), ui.dp(16), ui.dp(14))
        }
        val labels = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        labels.addView(TextView(ctx).apply {
            text = "خودکار"
            textSize = 16f
            typeface = MosiTheme.bold
            setTextColor(MosiTheme.text)
        })
        labels.addView(TextView(ctx).apply {
            text = "ترتیب خود کانفیگ و جابه‌جایی خودکار بین راه‌ها"
            textSize = 11.5f
            setTextColor(MosiTheme.muted)
        })
        row.addView(labels)
        row.addView(checkMark(selected))
        row.isClickable = true
        row.setOnClickListener {
            Prefs.setRouteSelection(ctx, null)
            onSelectionChanged()
            refresh(animate = false)
        }
        return row
    }

    private fun routeRow(index: Int, route: Routes.Route): View {
        val selected = Prefs.routeSelection(ctx) == route.key
        val card = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            background = if (selected) {
                ui.box(MosiTheme.accentContainer, 22f, MosiTheme.teal, 1.5f)
            } else {
                ui.box(MosiTheme.surface, 22f, MosiTheme.outline, 1f)
            }
            setPadding(ui.dp(16), ui.dp(14), ui.dp(16), ui.dp(14))
            isClickable = true
            setOnClickListener {
                Prefs.setRouteSelection(ctx, route.key)
                onSelectionChanged()
                refresh(animate = false)
            }
        }

        val header = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val labels = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        val titleRow = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        titleRow.addView(TextView(ctx).apply {
            text = route.carrier
            textSize = 17f
            typeface = MosiTheme.bold
            setTextColor(if (selected) MosiTheme.teal else MosiTheme.text)
        })
        titleRow.addView(TextView(ctx).apply {
            text = when (route.source) {
                Routes.Source.PRIMARY -> "  ·  راه اصلی کانفیگ"
                Routes.Source.BACKUP -> "  ·  آدرس جایگزین"
                Routes.Source.LINK -> "  ·  راه ${index + 1}"
            }
            textSize = 11.5f
            setTextColor(MosiTheme.muted)
        })
        labels.addView(titleRow)
        labels.addView(TextView(ctx).apply {
            text = route.address
            textSize = 12.5f
            typeface = Typeface.MONOSPACE
            setTextColor(MosiTheme.muted)
            layoutDirection = View.LAYOUT_DIRECTION_LTR
            gravity = Gravity.START
        })
        header.addView(labels)
        header.addView(checkMark(selected))
        card.addView(header)

        // Four result slots, 2x2: TCP / real latency, download / upload.
        val kinds = RouteTests.Kind.values().toList()
        for (r in 0 until 2) {
            val slotRow = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
            }
            for (c in 0 until 2) {
                val kind = kinds[r * 2 + c]
                slotRow.addView(
                    resultSlot(route, kind),
                    LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                        .apply {
                            if (c == 0) marginEnd = ui.dp(5) else marginStart = ui.dp(5)
                        }
                )
            }
            card.addView(slotRow, ui.lp(top = ui.dp(8)))
        }

        val fullButton = components.accentButton("تست کامل") {
            runTests(route, kinds)
        }
        fullButton.isEnabled = kinds.none { (route.key to it) in running }
        card.addView(
            fullButton,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ui.dp(44)
            ).apply { topMargin = ui.dp(10) }
        )
        return card
    }

    /** One tappable result slot for a single test kind. */
    private fun resultSlot(route: Routes.Route, kind: RouteTests.Kind): View {
        val slotKey = route.key to kind
        val isRunning = slotKey in running
        val result = results[route.key]?.get(kind)
        val slot = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            background = ui.box(
                MosiTheme.input, 16f,
                if (isRunning) MosiTheme.amber else MosiTheme.outline, 1f
            )
            setPadding(ui.dp(12), ui.dp(9), ui.dp(12), ui.dp(9))
            minimumHeight = ui.dp(66)
            isClickable = true
            setOnClickListener { runTests(route, listOf(kind)) }
        }
        slot.addView(TextView(ctx).apply {
            text = kind.labelFa
            textSize = 11.5f
            typeface = MosiTheme.medium
            setTextColor(MosiTheme.muted)
        })
        if (isRunning) {
            val valueRow = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, ui.dp(4), 0, 0)
            }
            valueRow.addView(ProgressBar(ctx).apply {
                isIndeterminate = true
                layoutParams = LinearLayout.LayoutParams(ui.dp(16), ui.dp(16))
            })
            val pct = progress[slotKey]
            valueRow.addView(TextView(ctx).apply {
                text = if (pct != null) "  $pct٪" else "  در حال تست…"
                textSize = 12.5f
                setTextColor(MosiTheme.amber)
            })
            slot.addView(valueRow)
            // Soft pulse while the test is out.
            slot.animate().alpha(0.65f).setDuration(500)
                .withEndAction {
                    if (slotKey in running) {
                        slot.animate().alpha(1f).setDuration(500).start()
                    }
                }.start()
        } else {
            slot.addView(TextView(ctx).apply {
                text = resultText(result)
                textSize = 13f
                typeface = MosiTheme.bold
                setTextColor(resultColor(result))
                setPadding(0, ui.dp(3), 0, 0)
            })
        }
        return slot
    }

    private fun resultText(result: RouteTests.Result?): String = when (result) {
        null -> "تست نشده"
        is RouteTests.Result.Ms ->
            if (result.approximate) "≈ ${result.ms} ms" else "${result.ms} ms"
        is RouteTests.Result.Speed -> {
            val mb = result.bytes / (1024.0 * 1024.0)
            val seconds = result.elapsedMs / 1000.0
            RouteTests.formatMbps(result.mbps) + "\n" +
                String.format(Locale.US, "%.0f MB · %.1f s", mb, seconds)
        }
        is RouteTests.Result.NotApplicable -> result.message
        is RouteTests.Result.Failed -> result.message
    }

    private fun resultColor(result: RouteTests.Result?): Int = when (result) {
        null, is RouteTests.Result.NotApplicable -> MosiTheme.muted
        is RouteTests.Result.Ms ->
            if (result.ms < 150) MosiTheme.teal else MosiTheme.amber
        is RouteTests.Result.Speed -> MosiTheme.teal
        is RouteTests.Result.Failed -> MosiTheme.danger
    }

    private fun emptyRow(index: Int): View {
        val row = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = ui.box(MosiTheme.input, 22f, MosiTheme.outline, 1f)
            setPadding(ui.dp(16), ui.dp(14), ui.dp(16), ui.dp(14))
            alpha = 0.55f
            isEnabled = false
        }
        val labels = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        labels.addView(TextView(ctx).apply {
            text = "راه ${index + 1}"
            textSize = 15f
            typeface = MosiTheme.medium
            setTextColor(MosiTheme.muted)
        })
        labels.addView(TextView(ctx).apply {
            text = "این راه در کانفیگ موجود نیست"
            textSize = 12f
            setTextColor(MosiTheme.muted)
        })
        row.addView(labels)
        row.addView(TextView(ctx).apply {
            text = "—"
            textSize = 15f
            setTextColor(MosiTheme.muted)
        })
        return row
    }

    private fun checkMark(selected: Boolean): TextView = TextView(ctx).apply {
        text = if (selected) "✓" else ""
        textSize = 18f
        typeface = MosiTheme.bold
        setTextColor(MosiTheme.teal)
        gravity = Gravity.CENTER
        layoutParams = LinearLayout.LayoutParams(ui.dp(26), ViewGroup.LayoutParams.WRAP_CONTENT)
    }

    // ------------------------------------------------------------- tests

    private fun testAllFull() {
        if (!::banner.isInitialized) return
        if (routes.isEmpty()) {
            banner.text = "کانفیگی نیست؛ اول کانفیگ رو وارد کن."
            banner.visibility = View.VISIBLE
            return
        }
        // Sequential via the single-thread executor; no dialog spam
        // while connected (non-primary routes get an honest note in
        // their tunnel slots instead).
        routes.forEach { runTests(it, RouteTests.Kind.values().toList(), fromTestAll = true) }
    }

    private fun runTests(
        route: Routes.Route,
        kinds: List<RouteTests.Kind>,
        fromTestAll: Boolean = false
    ) {
        val pending = kinds.filter { (route.key to it) !in running }
        if (pending.isEmpty()) return
        val tunnelKinds = pending.filter { it != RouteTests.Kind.TCP }

        if (tunnelKinds.isEmpty()) {
            runTcp(route)
            return
        }
        when {
            VpnState.busy -> {
                if (RouteTests.Kind.TCP in pending) runTcp(route)
                setResults(
                    route, tunnelKinds,
                    RouteTests.Result.Failed("VPN در حال وصله؛ صبر کن و دوباره تست کن")
                )
            }
            VpnState.connected -> {
                val livePort = VpnState.socksPort
                if (route.key == effectivePrimaryKey() && livePort != 0) {
                    queueTests(route, pending, liveSocksPort = livePort)
                } else if (fromTestAll) {
                    if (RouteTests.Kind.TCP in pending) runTcp(route)
                    setResults(
                        route, tunnelKinds,
                        RouteTests.Result.Failed("برای تست این راه اول VPN رو قطع کن")
                    )
                } else {
                    showConnectedDialog(route, pending)
                }
            }
            else -> queueTests(route, pending, liveSocksPort = null)
        }
    }

    /** The route the live connection was started with. */
    private fun effectivePrimaryKey(): String? {
        val selection = Prefs.routeSelection(ctx)
        if (selection != null && routes.any { it.key == selection }) return selection
        return routes.firstOrNull()?.key
    }

    private fun showConnectedDialog(route: Routes.Route, kinds: List<RouteTests.Kind>) {
        AlertDialog.Builder(ctx)
            .setTitle("VPN وصله")
            .setMessage(
                "اتصال فعلی رو خودم قطع نمی‌کنم. برای تست تأخیر، دانلود و آپلود راه " +
                    "${route.carrier} اول VPN رو قطع کن، بعد تست رو بزن. " +
                    "تست TCP رو همین حالا هم می‌تونم انجام بدم."
            )
            .setPositiveButton("قطع کن") { _, _ ->
                onRequestDisconnect()
                if (::banner.isInitialized) {
                    banner.text = "VPN قطع شد؛ حالا تست رو دوباره بزن."
                    banner.visibility = View.VISIBLE
                }
            }
            .setNeutralButton("فقط تست TCP") { _, _ ->
                if (RouteTests.Kind.TCP in kinds ||
                    (route.key to RouteTests.Kind.TCP) !in running
                ) {
                    runTcp(route)
                }
            }
            .setNegativeButton("لغو", null)
            .show()
    }

    private fun runTcp(route: Routes.Route) {
        val slotKey = route.key to RouteTests.Kind.TCP
        if (!running.add(slotKey)) return
        refresh(animate = false)
        thread(name = "mosi-route-tcp") {
            val result = RouteTests.tcp(route)
            handler.post {
                running.remove(slotKey)
                storeResult(route, RouteTests.Kind.TCP, result)
                refresh(animate = false)
            }
        }
    }

    /**
     * Queue [kinds] on the single test thread. With [liveSocksPort]
     * the tunnel tests run through the live VPN connection; without
     * it a temporary engine-only session isolates this route.
     */
    private fun queueTests(
        route: Routes.Route,
        kinds: List<RouteTests.Kind>,
        liveSocksPort: Int?
    ) {
        kinds.forEach { running.add(route.key to it) }
        refresh(animate = false)
        val volumeMb = Prefs.testVolumeMb(ctx)
        val config = configText()
        executor.execute {
            val tunnelKinds = kinds.filter { it != RouteTests.Kind.TCP }
            try {
                if (RouteTests.Kind.TCP in kinds) {
                    publishResult(route, RouteTests.Kind.TCP, RouteTests.tcp(route))
                }
                if (tunnelKinds.isNotEmpty()) {
                    if (liveSocksPort != null) {
                        runTunnelKinds(route, tunnelKinds, liveSocksPort, volumeMb)
                    } else {
                        TestEngine.withRoute(ctx, config, route) { port ->
                            runTunnelKinds(route, tunnelKinds, port, volumeMb)
                        }
                    }
                }
            } catch (e: TestEngine.Unavailable) {
                tunnelKinds.forEach { kind ->
                    publishResult(
                        route, kind,
                        RouteTests.Result.Failed(e.message ?: "تست انجام نشد")
                    )
                }
            } catch (_: Exception) {
                tunnelKinds.forEach { kind ->
                    publishResult(route, kind, RouteTests.Result.Failed("تست انجام نشد"))
                }
            } finally {
                handler.post {
                    kinds.forEach {
                        running.remove(route.key to it)
                        progress.remove(route.key to it)
                    }
                    refresh(animate = false)
                }
            }
        }
    }

    private fun runTunnelKinds(
        route: Routes.Route,
        kinds: List<RouteTests.Kind>,
        socksPort: Int,
        volumeMb: Int
    ) {
        for (kind in kinds) {
            val result = when (kind) {
                RouteTests.Kind.LATENCY -> RouteTests.latency(socksPort)
                RouteTests.Kind.DOWNLOAD -> RouteTests.download(socksPort, volumeMb) { done, total ->
                    publishProgress(route, kind, done, total)
                }
                RouteTests.Kind.UPLOAD -> RouteTests.upload(socksPort, volumeMb) { done, total ->
                    publishProgress(route, kind, done, total)
                }
                RouteTests.Kind.TCP -> continue
            }
            publishResult(route, kind, result)
        }
    }

    private fun publishResult(
        route: Routes.Route,
        kind: RouteTests.Kind,
        result: RouteTests.Result
    ) {
        handler.post {
            storeResult(route, kind, result)
            running.remove(route.key to kind)
            progress.remove(route.key to kind)
            refresh(animate = false)
        }
    }

    private fun publishProgress(
        route: Routes.Route,
        kind: RouteTests.Kind,
        done: Long,
        total: Long
    ) {
        if (total <= 0) return
        val pct = (done * 100 / total).toInt().coerceIn(0, 100)
        val slotKey = route.key to kind
        val previous = progress[slotKey] ?: -100
        if (pct - previous < 5 && pct != 100) return
        progress[slotKey] = pct
        handler.post { refresh(animate = false) }
    }

    private fun storeResult(
        route: Routes.Route,
        kind: RouteTests.Kind,
        result: RouteTests.Result
    ) {
        results.getOrPut(route.key) { mutableMapOf() }[kind] = result
    }

    private fun setResults(
        route: Routes.Route,
        kinds: List<RouteTests.Kind>,
        result: RouteTests.Result
    ) {
        kinds.forEach { storeResult(route, it, result) }
        refresh(animate = false)
    }
}
