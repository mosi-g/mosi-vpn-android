package com.mosi.vpn.core

import android.content.Context

/** User settings, applied on the next connect. */
data class Settings(
    val dns: String = DEFAULT_DNS,
    val mtu: Int = DEFAULT_MTU,
    val ipv6: Boolean = false,
    val bypassLan: Boolean = false,
    val splitMode: String = MODE_ALL,
    val splitApps: Set<String> = emptySet()
) {
    companion object {
        const val MODE_ALL = "all"
        const val MODE_ONLY = "only"
        const val MODE_EXCLUDE = "exclude"
        const val DEFAULT_DNS = "1.1.1.1, 8.8.8.8"
        const val DEFAULT_MTU = 1500
        val MODES = setOf(MODE_ALL, MODE_ONLY, MODE_EXCLUDE)
    }
}

/** SharedPreferences persistence; values are sanitised in and out. */
object Prefs {
    private const val FILE = "mosi_settings"

    fun load(ctx: Context): Settings {
        val sp = ctx.getSharedPreferences(FILE, Context.MODE_PRIVATE)
        val clean = SettingsCheck.sanitize(
            dns = sp.getString("dns", Settings.DEFAULT_DNS) ?: Settings.DEFAULT_DNS,
            mtu = sp.getInt("mtu", Settings.DEFAULT_MTU),
            splitMode = sp.getString("split_mode", Settings.MODE_ALL) ?: Settings.MODE_ALL,
            splitApps = sp.getStringSet("split_apps", emptySet())?.toSet() ?: emptySet()
        )
        return Settings(
            dns = clean.dns,
            mtu = clean.mtu,
            ipv6 = sp.getBoolean("ipv6", false),
            bypassLan = sp.getBoolean("bypass_lan", false),
            splitMode = clean.splitMode,
            splitApps = clean.splitApps
        )
    }

    fun save(ctx: Context, settings: Settings) {
        val clean = SettingsCheck.sanitize(
            settings.dns, settings.mtu, settings.splitMode, settings.splitApps
        )
        ctx.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit()
            .putString("dns", clean.dns)
            .putInt("mtu", clean.mtu)
            .putBoolean("ipv6", settings.ipv6)
            .putBoolean("bypass_lan", settings.bypassLan)
            .putString("split_mode", clean.splitMode)
            .putStringSet("split_apps", clean.splitApps)
            // commit(): a connect followed by process death must not
            // resurrect stale settings.
            .commit()
    }

    /**
     * Manually pinned route ("carrier|address", see Routes), or null
     * for automatic (config order + engine failover).
     */
    fun routeSelection(ctx: Context): String? =
        ctx.getSharedPreferences(FILE, Context.MODE_PRIVATE)
            .getString("route_selection", null)?.takeIf { it.isNotBlank() }

    fun setRouteSelection(ctx: Context, key: String?) {
        ctx.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit()
            .apply { if (key == null) remove("route_selection") else putString("route_selection", key) }
            .commit()
    }

    /** Download/upload test volume in MB (2/5/10/25, default 2). */
    fun testVolumeMb(ctx: Context): Int {
        val value = ctx.getSharedPreferences(FILE, Context.MODE_PRIVATE)
            .getInt("test_volume_mb", 2)
        return if (value in setOf(2, 5, 10, 25)) value else 2
    }

    fun setTestVolumeMb(ctx: Context, value: Int) {
        val clean = if (value in setOf(2, 5, 10, 25)) value else 2
        ctx.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit()
            .putInt("test_volume_mb", clean)
            .commit()
    }

    /** UI theme mode: "light" (mint), "dark" (red) or "system". */
    fun themeMode(ctx: Context): String {
        val value = ctx.getSharedPreferences(FILE, Context.MODE_PRIVATE)
            .getString("theme_mode", THEME_LIGHT) ?: THEME_LIGHT
        return if (value in THEME_MODES) value else THEME_LIGHT
    }

    fun setThemeMode(ctx: Context, value: String) {
        val clean = if (value in THEME_MODES) value else THEME_LIGHT
        ctx.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit()
            .putString("theme_mode", clean)
            .commit()
    }

    const val THEME_LIGHT = "light"
    const val THEME_DARK = "dark"
    const val THEME_SYSTEM = "system"
    val THEME_MODES = setOf(THEME_LIGHT, THEME_DARK, THEME_SYSTEM)

    /** UI language: "fa" (default, RTL) or "en" (LTR). */
    fun language(ctx: Context): String {
        val value = ctx.getSharedPreferences(FILE, Context.MODE_PRIVATE)
            .getString("language", LANG_FA) ?: LANG_FA
        return if (value in LANGUAGES) value else LANG_FA
    }

    fun setLanguage(ctx: Context, value: String) {
        val clean = if (value in LANGUAGES) value else LANG_FA
        ctx.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit()
            .putString("language", clean)
            .commit()
    }

    const val LANG_FA = "fa"
    const val LANG_EN = "en"
    val LANGUAGES = setOf(LANG_FA, LANG_EN)

    fun splitLabel(ctx: Context): String {
        val s = load(ctx)
        return when (s.splitMode) {
            Settings.MODE_ONLY -> L.splitOnly(s.splitApps.size)
            Settings.MODE_EXCLUDE -> L.splitExclude(s.splitApps.size)
            else -> L.splitAll
        }
    }
}
