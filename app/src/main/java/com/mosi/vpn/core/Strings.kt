package com.mosi.vpn.core

/**
 * UI strings, Persian (default) / English. [en] is resolved once in
 * MainActivity.onCreate (and TunnelService) from the persisted
 * language; switching recreates the activity, so every string below
 * is a getter over the active language. Carrier names, addresses and
 * numbers stay Latin in both languages.
 */
object L {
    /** True when English is active. Set before building UI. */
    var en: Boolean = false

    fun t(fa: String, enText: String): String = if (en) enText else fa

    // Shell
    val appTitle get() = t("موسی VPN", "Mosi VPN")
    val appSubtitle get() = t("تونل رمزنگاری‌شده‌ات، با راه دلخواه خودت", "Your encrypted tunnel, your chosen route")
    val tabConnect get() = t("اتصال", "Connect")
    val tabRoutes get() = t("راه‌ها", "Routes")
    val tabSettings get() = t("تنظیمات", "Settings")
    val settingsApplyNote get() = t("تنظیمات از اتصال بعدی اعمال می‌شن.", "Settings apply from the next connection.")

    // Connect page
    val connectButtonDesc get() = t("دکمه اتصال", "Connect button")
    val serverSection get() = t("سرور", "Server")
    val pingDash get() = t("پینگ —", "Ping —")
    val pingDots get() = t("پینگ …", "Ping …")
    fun pingMs(ms: Int) = t("پینگ $ms ms", "Ping $ms ms")
    val routeAuto get() = t("خودکار", "Automatic")
    fun routeChip(label: String) = t("راه: $label", "Route: $label")
    val noConfigYetLine get() = t("هنوز کانفیگی نیست؛ از تب تنظیمات واردش کن.", "No config yet; add one in the Settings tab.")
    val configLoaded get() = t("کانفیگ بارگذاری شده", "Config loaded")
    fun routesInConfig(n: Int) = t(
        "$n راه در کانفیگ هست؛ از تب راه‌ها تست و انتخابشون کن.",
        "$n route(s) in the config; test and pick one in the Routes tab."
    )

    // Orb
    val orbDisconnect get() = t("قطع اتصال", "Disconnect")
    val orbCancel get() = t("لغو", "Cancel")
    val orbConnect get() = t("اتصال", "Connect")
    val orbProtected get() = t("محافظت فعال است", "Protection is on")
    val orbConnecting get() = t("در حال اتصال…", "Connecting…")
    val orbRetry get() = t("دوباره تلاش کن", "Tap to retry")
    val orbTapToConnect get() = t("برای اتصال بزن", "Tap to connect")

    // Status line (VpnState.status is an English code)
    fun status(status: String): String = when {
        status == "Connected" -> t("وصل شدی، در امانی 🛡️", "Connected, you're safe 🛡️")
        status == "Disconnected" -> t("قطع است", "Disconnected")
        status == "Disconnecting…" -> t("در حال قطع…", "Disconnecting…")
        status == "Starting tunnel…" -> t("در حال راه‌اندازی تونل…", "Starting tunnel…")
        status == "Waiting for local proxy…" -> t("منتظر پروکسی محلی…", "Waiting for local proxy…")
        status == "Opening VPN interface…" -> t("در حال باز کردن رابط VPN…", "Opening VPN interface…")
        status == "Connecting…" -> t("در حال اتصال…", "Connecting…")
        status == "VPN permission denied" -> t("اجازه VPN داده نشد", "VPN permission denied")
        status == "VPN permission revoked" -> t("اجازه VPN پس گرفته شد", "VPN permission revoked")
        status == "Route test running" -> t(
            "تست راه در حال انجامه؛ بعد از تست وصل شو",
            "A route test is running; connect after it finishes"
        )
        status.startsWith("Error") -> t("خطا: ", "Error: ") + status.removePrefix("Error:").trim()
        else -> status
    }

    // Routes page
    val routesTitle get() = t("راه‌های رسیدن به سرور", "Routes to the server")
    val testAllFull get() = t("تست کامل همه", "Full test all")
    val testVolume get() = t("حجم تست:", "Test volume:")
    val routesHint get() = t(
        "روی هر خانه بزن تا همون تست انجام بشه. تست TCP بدون تونله؛ " +
            "بقیه از داخل تونل و فقط با همون راهن. سرعت با Cloudflare سنجیده می‌شه و تقریبیه؛ " +
            "تست کامل هر راه حدود دو برابر حجم انتخابی مصرف می‌کنه.",
        "Tap a slot to run just that test. The TCP test runs without the tunnel; " +
            "the rest go through the tunnel on that route only. Speed is measured " +
            "against Cloudflare and is approximate; a full test uses about twice " +
            "the selected volume."
    )
    val pinnedRouteGone get() = t(
        "راه انتخابی‌ات در این کانفیگ نیست؛ به حالت خودکار برگشت.",
        "Your selected route is not in this config; back to automatic."
    )
    val noConfigRoutesLater get() = t(
        "کانفیگی نیست؛ راه‌ها بعد از وارد کردن کانفیگ میان.",
        "No config; routes appear after you add a config."
    )
    val applyNoteConnected get() = t(
        "VPN وصله: تست تأخیر/دانلود/آپلود فقط برای راه اصلی فعلی و روی همین اتصال " +
            "انجام می‌شه؛ برای بقیه راه‌ها اول قطع کن. انتخاب راه هم در اتصال بعدی اعمال می‌شه.",
        "VPN is connected: latency/download/upload tests run only for the current " +
            "primary route, through this connection; disconnect first for other " +
            "routes. Route selection applies from the next connection."
    )
    val applyNoteIdle get() = t(
        "انتخاب راه از اتصال بعدی اعمال می‌شه و بقیه راه‌ها برای جابه‌جایی خودکار می‌مونن.",
        "Route selection applies from the next connection; the other routes stay for automatic failover."
    )
    val autoOrderNote get() = t("  ·  ترتیب کانفیگ و جابه‌جایی خودکار", "  ·  config order + automatic failover")
    val sourcePrimary get() = t("  ·  اصلی", "  ·  primary")
    val sourceBackup get() = t("  ·  جایگزین", "  ·  backup")
    fun sourceLink(n: Int) = t("  ·  راه $n", "  ·  route $n")
    val fullTest get() = t("تست کامل", "Full test")
    val notTested get() = t("تست نشده", "Not tested")
    fun routeN(n: Int) = t("راه $n", "Route $n")
    val routeNotInConfig get() = t("این راه در کانفیگ موجود نیست", "This route is not in the config")
    val noConfigFirst get() = t("کانفیگی نیست؛ اول کانفیگ رو وارد کن.", "No config; add a config first.")
    val vpnConnectingWait get() = t(
        "VPN در حال وصله؛ صبر کن و دوباره تست کن",
        "VPN is connecting; wait and test again"
    )
    val disconnectFirstForRoute get() = t(
        "برای تست این راه اول VPN رو قطع کن",
        "Disconnect the VPN first to test this route"
    )
    val vpnConnectedTitle get() = t("VPN وصله", "VPN is connected")
    fun vpnConnectedMessage(carrier: String) = t(
        "اتصال فعلی رو خودم قطع نمی‌کنم. برای تست تأخیر، دانلود و آپلود راه " +
            "$carrier اول VPN رو قطع کن، بعد تست رو بزن. " +
            "تست TCP رو همین حالا هم می‌تونم انجام بدم.",
        "I won't drop your current connection. To test latency, download and " +
            "upload on route $carrier, disconnect the VPN first, then run the " +
            "test. I can run the TCP test right now."
    )
    val disconnectAction get() = t("قطع کن", "Disconnect")
    val disconnectedTestAgain get() = t(
        "VPN قطع شد؛ حالا تست رو دوباره بزن.",
        "VPN disconnected; run the test again now."
    )
    val onlyTcpTest get() = t("فقط تست TCP", "TCP test only")
    val cancel get() = t("لغو", "Cancel")
    val testFailed get() = t("تست انجام نشد", "Test failed")
    val percentSign get() = t("٪", "%")

    // Test kinds + results
    val kindTcp get() = t("تست TCP", "TCP test")
    val kindLatency get() = t("تأخیر واقعی", "Real latency")
    val kindDownload get() = t("دانلود", "Download")
    val kindUpload get() = t("آپلود", "Upload")
    val udpNoTcp get() = t("این راه UDP هست؛ تست TCP نداره", "UDP route; no TCP test")
    val noReply get() = t("پاسخ نداد", "No reply")
    val invalidAddress get() = t("آدرس نامعتبر", "Invalid address")
    val noTunnelReply get() = t("از داخل تونل پاسخ نیومد", "No reply through the tunnel")
    fun testServerStatus(code: Int) = t("سرور تست جواب $code داد", "Test server replied $code")
    val downloadIncomplete get() = t("دانلود کامل نشد", "Download did not complete")
    val downloadFailed get() = t("دانلود از داخل تونل انجام نشد", "Download through the tunnel failed")
    val uploadTooLong get() = t("آپلود خیلی طول کشید", "Upload took too long")
    val uploadFailed get() = t("آپلود از داخل تونل انجام نشد", "Upload through the tunnel failed")
    val testEngineVpnConnected get() = t(
        "VPN وصله؛ تست این راه با قطع VPN ممکنه",
        "VPN is connected; disconnect to test this route"
    )
    val testConfigNotReady get() = t("کانفیگ برای تست آماده نشد", "Config could not be prepared for the test")
    val testEngineNotStarted get() = t("موتور تست شروع نشد", "Test engine did not start")
    val testProxyNotOpened get() = t("پروکسی محلی موتور باز نشد", "Engine local proxy did not open")
    val testTunnelNotConnected get() = t("تونل این راه وصل نشد", "This route's tunnel did not connect")

    // Server card
    val serverConfigSection get() = t("کانفیگ سرور", "Server config")
    val edit get() = t("ویرایش", "Edit")
    val done get() = t("تمام", "Done")
    val noConfigYet get() = t("هنوز کانفیگی نیست", "No config yet")
    val tapEditPaste get() = t("ویرایش رو بزن و کانفیگ رو بچسبون.", "Tap Edit and paste your config.")
    val pasteConfigHint get() = t("کانفیگ رو اینجا بچسبون", "Paste the config here")
    val importFile get() = t("وارد کردن فایل", "Import file")
    val paste get() = t("چسباندن", "Paste")
    val delete get() = t("حذف", "Delete")
    val configHint get() = t(
        "باید inbound از نوع mixed روی 127.0.0.1:1080 داشته باشه. اسکرین‌شات از این صفحه توکن رو نشون می‌ده، حواست باشه.",
        "Needs a mixed inbound on 127.0.0.1:1080. A screenshot of this screen shows your token — careful."
    )
    val viewConfigHint get() = t("برای دیدن متن کانفیگ ویرایش رو بزن.", "Tap Edit to view the config text.")
    val mosiTunnel get() = t("تونل موسی", "Mosi tunnel")

    // Settings card
    val appearanceSection get() = t("ظاهر", "Appearance")
    val displayMode get() = t("حالت نمایش", "Display mode")
    val themeLight get() = t("روشن", "Light")
    val themeDark get() = t("تیره", "Dark")
    val themeSystem get() = t("سیستم", "System")
    val themeHint get() = t(
        "روشن: سفید و نعنایی. تیره: مشکی و قرمز. سیستم: پیروی از حالت گوشی.",
        "Light: white and mint. Dark: black and red. System: follow the phone."
    )
    val languageLabel get() = t("زبان", "Language")
    val connectionSection get() = t("اتصال", "Connection")
    val dnsServers get() = t("سرورهای DNS", "DNS servers")
    val dnsHint get() = t(
        "آدرس‌های عددی DNS با کاما جدا بشن؛ از داخل تونل حل می‌شن.",
        "Numeric DNS addresses, comma-separated; resolved through the tunnel."
    )
    val mtuHint get() = t(
        "بین 1280 تا 9000. اگه انتقال‌های بزرگ گیر می‌کنن 1400 بذار.",
        "Between 1280 and 9000. Use 1400 if large transfers stall."
    )
    val ipv6Title get() = t("عبور IPv6", "Route IPv6")
    val ipv6Subtitle get() = t(
        "خاموش بمونه مگه سرور خروجیت IPv6 سالم داشته باشه؛ وگرنه سایت‌های IPv6-first گیر می‌کنن.",
        "Leave off unless your exit server has working IPv6; otherwise IPv6-first sites stall."
    )
    val bypassLanTitle get() = t("دور زدن شبکه محلی", "Bypass local network")
    val bypassLanSubtitle get() = t(
        "ترافیک LAN و پرینتر و کست بیرون VPN می‌مونه.",
        "LAN, printer and cast traffic stays outside the VPN."
    )
    val perAppSection get() = t("پروکسی هر اپ", "Per-app proxy")
    val change get() = t("تغییر", "Change")
    val perAppHint get() = t(
        "همه اپ‌ها، فقط اپ‌های انتخابی، یا همه به‌جز انتخابی‌ها از تونل رد بشن.",
        "All apps, only selected apps, or all except selected go through the tunnel."
    )
    fun splitOnly(n: Int) = t("فقط $n اپ انتخابی", "Only $n selected app(s)")
    fun splitExclude(n: Int) = t("همه اپ‌ها به‌جز $n تا", "All apps except $n")
    val splitAll get() = t("همه اپ‌ها", "All apps")

    // Main activity toasts/dialogs
    val routeTestRunningToast get() = t(
        "تست راه در حال انجامه؛ تموم که شد وصل شو",
        "A route test is running; connect when it finishes"
    )
    val pasteConfigFirst get() = t("اول کانفیگ رو بچسبون یا وارد کن", "Paste or import a config first")
    val dnsNumeric get() = t("DNS باید آدرس عددی باشه، با کاما جدا شده", "DNS must be numeric addresses, comma-separated")
    val dnsNeedIpv4 get() = t("حداقل یه DNS نسخه IPv4 بذار", "Add at least one IPv4 DNS")
    val dnsLocalLeak get() = t(
        "با دور زدن شبکه محلی، DNS محلی لو می‌ره؛ DNS عمومی بذار",
        "With LAN bypass, a local DNS would leak; use a public DNS"
    )
    val pickOneApp get() = t("برای پروکسی هر اپ حداقل یه اپ انتخاب کن", "Pick at least one app for per-app proxy")
    fun configNotSaved(msg: String?) = t("کانفیگ امن ذخیره نشد: $msg", "Config was not saved securely: $msg")
    val configDeleted get() = t("کانفیگ حذف شد", "Config deleted")
    val clipboardEmpty get() = t("کلیپ‌بورد خالیه", "Clipboard is empty")
    val clipboardTooBig get() = t("محتوای کلیپ‌بورد برای کانفیگ زیادی بزرگه", "Clipboard content is too large for a config")
    val pastedClipboardCleared get() = t("چسبونده شد؛ کلیپ‌بورد پاک شد", "Pasted; clipboard cleared")
    val splitAllApps get() = t("همه اپ‌ها", "All apps")
    val splitOnlySelected get() = t("فقط اپ‌های انتخابی", "Only selected apps")
    val splitExceptSelected get() = t("همه به‌جز انتخابی‌ها", "All except selected")
    val continueAction get() = t("ادامه", "Continue")
    val loadingApps get() = t("در حال بارگذاری اپ‌ها…", "Loading apps…")
    val noAppsFound get() = t("اپی پیدا نشد", "No apps found")
    val appsThroughVpn get() = t("اپ‌هایی که از VPN رد می‌شن", "Apps that go through the VPN")
    val appsBypassVpn get() = t("اپ‌هایی که VPN رو دور می‌زنن", "Apps that bypass the VPN")
    val save get() = t("ذخیره", "Save")
    val pickAtLeastOne get() = t("حداقل یه اپ انتخاب کن", "Pick at least one app")
    val fileNotOpened get() = t("فایل باز نشد", "Could not open the file")
    val fileTooBig get() = t("فایل برای کانفیگ زیادی بزرگه", "File is too large for a config")
    val configImported get() = t("کانفیگ وارد شد", "Config imported")
    fun importFailed(msg: String?) = t("وارد کردن نشد: $msg", "Import failed: $msg")

    // Notification
    val notifConnecting get() = t("در حال اتصال…", "Connecting…")
    val notifConnected get() = t("وصل است", "Connected")
    fun notifConnectedMs(ms: Int) = t("وصل است · $ms ms", "Connected · $ms ms")
    val notifDisconnect get() = t("قطع اتصال", "Disconnect")
}
