# Mosi VPN v2 (Android)

A fresh rewrite of the Mosi VPN Android client — new UI, clean modular
codebase, same proven tunnel engine. The phone is the **entry** node and
connects to your **exit** server over the Rakhsh tunnel.

```
apps -> VpnService tun fd -> hev-socks5-tunnel (tun2socks)
     -> SOCKS5 on a random loopback port (embedded entry, via JNI)
     -> tunnel (shabdiz / carriers) -> exit server -> internet
```

## What's new in 1.4.0

- **Language selector** in Settings: فارسی (default, RTL) or English
  (LTR). All UI text is localized — tabs, connect/routes/settings
  pages, route tests, dialogs, toasts and the notification. Switching
  applies immediately and keeps your config, route selection, theme
  and test results.

## What's new in 1.3.0

- **Design B UI**: minimal light theme — white surfaces, soft
  mint-green accents, lots of whitespace, large circular connect
  button with a thin ring.
- **Adjustable theme** in تنظیمات: روشن (light mint), تیره (dark with
  red/crimson accents) or سیستم (follow the phone). Switching applies
  immediately and keeps your config, route selection and test results.

## What's new in 1.2.1

- **Compact routes page**: route cards are smaller — four result slots
  in one row and the full-test button in the card header — so all four
  routes fit on one screen without scrolling.
- **Four-route server tutorial** (Persian, below and in
  [SERVER.fa.md](SERVER.fa.md)): wss + quicv2 + kcp + tcp on one exit.

## What's new in 1.2.0

- **Four tests per route**, each with its own result slot on the route
  card (tap a slot to run just that test, or «تست کامل» for all four
  in sequence; «تست کامل همه» does every route):
  1. **TCP** — direct TCP connect time to the route's address (UDP
     carriers honestly report they have no TCP test).
  2. **Real latency** — round-trip through the tunnel (SOCKS5 + HTTP
     first byte), median of up to three samples.
  3. **Download** / 4. **Upload** — transfer a selectable volume
     (2 / 5 / 10 / 25 MB, default 2 MB) through the tunnel against
     Cloudflare's public speed-test endpoint; reports Mbps.
- Tunnel tests run the engine temporarily, engine-only (no TUN),
  with the tested route **isolated as the only link** so failover
  cannot attribute another carrier's speed to it. While the VPN is
  connected, only the effective primary route can be tunnel-tested
  (through the live connection); other routes ask you to disconnect
  first — the active VPN is never dropped silently.

## What's new in 1.1.1

- **Launch-crash fix**: the routes page was built before the server
  card, so it read the config editor (`configEdit`) before it existed
  and the app crashed on open. Build order is fixed and every UI
  accessor is now safe before its view is built.

## What's new in 1.1.0

- **Completely new look**: Persian RTL shell with three tabs
  (اتصال / راه‌ها / تنظیمات), a floating pill tab bar, an aurora-gradient
  hero and a glowing animated orb as the connect button (ripples while
  connecting, breathing teal glow while connected).
- **Routes (راه‌ها)**: every link in the config is listed by its real
  carrier name (wss, quicv2, kcp, …) with its address. Each route can
  be ping-tested manually (or all at once) and pinned by tapping it;
  the pinned route becomes primary on the next connect while the rest
  stay as automatic failover. Slots the config does not have say
  «این راه در کانفیگ موجود نیست». «خودکار» keeps the config order.
  TCP carriers are timed by TCP connect; UDP carriers get a best-effort
  datagram probe whose silence is reported honestly as «پاسخ نداد».

## What's new in v2 (1.0.0)
- **Clean modular code** instead of one 850-line activity:
  - `core/` — settings, prefs, config validation, encrypted config
    vault, IP checks, shared state (pure logic, unit-tested)
  - `tunnel/` — `TunnelService`, `PingProbe`, `TunnelNotification`
  - `ui/` — theme tokens, components, connect hero, server/settings cards
  - `MainActivity` is only lifecycle + actions.
- **Screenshots work.** The previous version set `FLAG_SECURE`; the
  owner asked for it to be removed. Trade-off: the entry config can be
  visible in the editor, so treat screenshots of that screen as
  sensitive.

## Features (kept from v0.4.0)

- One-tap connect/disconnect, foreground notification with Disconnect.
- Live ping measured through the tunnel (SOCKS5 + HTTP first byte).
- Server card with role/carrier summary; paste, import or delete the
  entry config. Clipboard is cleared after paste; imports are size-capped.
- Editable numeric DNS (resolved through the tunnel), MTU 1280–9000.
- IPv6 opt-in (off by default; IPv4-only exits stall IPv6-first apps).
- Bypass local network (Android 13+), per-app proxy
  (all / only selected / all except selected).

## Security properties

- Entry config is validated before the native engine sees it: exactly
  one loopback inbound, `route.final = "tunnel"`, encryption must stay
  on, no forwarded/listening extras, no `accept_sync`, no access log.
- Config at rest is AES-256-GCM encrypted under an Android Keystore key.
- The local proxy uses a random loopback port per session (a fixed port
  can be squatted by another app).
- Session generation guards start/stop races; disconnect can never leak
  a running tunnel.
- `allowBackup=false`, data-extraction rules, release R8 with JNI keep
  rules, signing key only from CI secrets.

## Layout

| Path | What |
|---|---|
| `app/src/main/java/com/mosi/vpn/` | App code (`core/`, `tunnel/`, `ui/`, MainActivity) |
| `app/src/main/cpp/hev-socks5-tunnel/` | Vendored tun2socks (MIT) |
| `rust/rakhsh/`, `rust/shabdiz/` | Vendored tunnel engine (AGPL-3.0-only) |
| `rust/rakhsh-jni/` | JNI bridge (`NativeBridge`) |
| `SERVER.fa.md` | Persian exit-server setup guide |
| `.github/workflows/release.yml` | CI: unit tests + release APK on `v*` tags |

## Build

Push to GitHub and tag `v1.2.1`; CI runs `testReleaseUnitTest` and
`assembleRelease` (Rust `.so`s via cargo-ndk, C library via ndk-build)
and publishes the APK to Releases. Locally, the Kotlin sources compile
against Android 35 and the unit tests pass; a full Gradle/APK build
needs the Android SDK/NDK (CI provides them).

## آموزش ساخت سرور چهارمسیره (فارسی)

با چهار مسیر، اگر فیلتر یکی را ببندد یا کند کند، تونل خودش روی مسیر
بعدی می‌رود و در اپ هم می‌توانی هر مسیر را جدا تست و دستی انتخاب کنی.
ترکیب پیشنهادی و تست‌شده:

| مسیر | carrier | پورت |
|---|---|---|
| ۱ | `wss` | 443/tcp |
| ۲ | `quicv2` | 443/udp |
| ۳ | `kcp` | 7001/udp |
| ۴ | `tcp` | 8443/tcp |

### ۱) نصب Rakhsh روی سرور

روی سرور لینوکسی خارج از ایران (Ubuntu/Debian) با کاربر دارای sudo:

```bash
ARCH=$(uname -m)
case "$ARCH" in
  x86_64|amd64)  ASSET=rakhsh-x86_64-unknown-linux-musl ;;
  aarch64|arm64) ASSET=rakhsh-aarch64-unknown-linux-musl ;;
  *) echo "معماری $ARCH؛ باینری مناسب را از Releases بگیر"; exit 1 ;;
esac
sudo curl -fsSL -o /usr/local/bin/rakhsh \
  "https://github.com/CluvexStudio/rakhsh/releases/latest/download/$ASSET"
sudo chmod 755 /usr/local/bin/rakhsh
rakhsh --version
```

### ۲) ساخت جفت کانفیگ چهارمسیره

`<SERVER_IP>` را با آی‌پی عمومی سرور عوض کن:

```bash
sudo mkdir -p /etc/rakhsh
sudo rakhsh init \
  --tunnel-addr <SERVER_IP>:443 \
  --carrier wss \
  --link quicv2 \
  --link kcp:7001 \
  --link tcp:8443 \
  --sni www.cloudflare.com \
  --direct \
  --proxy 127.0.0.1:1080 \
  --lanes 4 \
  --resume \
  > /tmp/rakhsh-init.txt
sudo chmod 600 /tmp/rakhsh-init.txt
```

- `--carrier wss` مسیر اصلی است و هر `--link` یک مسیر اضافه می‌سازد؛
  ترتیب مسیرها همان ترتیب ترجیح است.
- `--direct` لازم است تا گوشی به سرور وصل شود.
- `--proxy 127.0.0.1:1080` بخش inbound موردنیاز اپ را می‌سازد.
- `--split-iran` را اضافه نکن؛ روی گوشی کار نمی‌کند.

### ۳) جدا کردن کانفیگ سرور و گوشی

```bash
sudo awk '/^########## exit/{s=1;next} s' /tmp/rakhsh-init.txt \
  | sudo tee /etc/rakhsh/exit.toml >/dev/null
sudo awk '/^########## entry/{s=1;next} /^########## exit/{s=0} s' \
  /tmp/rakhsh-init.txt | sudo tee /root/mosi-entry.toml >/dev/null
sudo chmod 600 /etc/rakhsh/exit.toml /root/mosi-entry.toml
sudo rakhsh check -c /etc/rakhsh/exit.toml
sudo rakhsh check -c /root/mosi-entry.toml
```

هر دو باید `config OK` بدهند و خروجی باید هر چهار مسیر را فهرست کند.

### ۴) باز کردن پورت‌ها

هم در فایروال خود سرور و هم در Security Group / فایروال پنل ارائه‌دهنده
(مثلاً AWS EC2) این چهار پورت را باز کن:

- `443/tcp` برای wss
- `443/udp` برای quicv2
- `7001/udp` برای kcp
- `8443/tcp` برای tcp

```bash
sudo ufw allow 443/tcp
sudo ufw allow 443/udp
sudo ufw allow 7001/udp
sudo ufw allow 8443/tcp
```

### ۵) نصب به‌عنوان سرویس

```bash
sudo rakhsh install -c /etc/rakhsh/exit.toml --name rakhsh
systemctl status rakhsh --no-pager
sudo ss -lntup | grep -E ':443|:7001|:8443'
```

باید هر چهار مسیر در حالت گوش‌دادن دیده شوند.

### ۶) وارد کردن کانفیگ در اپ و تست مسیرها

محتوای `/root/mosi-entry.toml` را در Mosi VPN وارد کن (چسباندن یا
import فایل)، بعد در تب **راه‌ها** هر چهار مسیر با اسم واقعی‌شان
(wss، quicv2، kcp، tcp) دیده می‌شوند. با «تست کامل» هر مسیر، تست TCP،
تأخیر واقعی، دانلود و آپلود همان مسیر انجام می‌شود؛ بهترین مسیر را
با زدن روی کارتش دستی انتخاب کن یا روی «خودکار» بگذار تا تونل خودش
بین مسیرها جابه‌جا شود.

کانفیگ گوشی شامل کلید و توکن است؛ آن را جایی منتشر نکن و بعد از انتقال،
نسخهٔ موقت روی سرور را پاک کن:

```bash
sudo shred -u /root/mosi-entry.toml /tmp/rakhsh-init.txt
```

راهنمای کامل‌تر سرور: [SERVER.fa.md](SERVER.fa.md)

## License

AGPL-3.0-only, like upstream Rakhsh/shabdiz. See [LICENSE](LICENSE)
and [NOTICE.md](NOTICE.md). Independent client, not an official
CluvexStudio release. Provided "as is", without warranty.
