# Mosi VPN v2 (Android)

A fresh rewrite of the Mosi VPN Android client — new UI, clean modular
codebase, same proven tunnel engine. The phone is the **entry** node and
connects to your **exit** server over the Rakhsh tunnel.

```
apps -> VpnService tun fd -> hev-socks5-tunnel (tun2socks)
     -> SOCKS5 on a random loopback port (embedded entry, via JNI)
     -> tunnel (shabdiz / carriers) -> exit server -> internet
```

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

Push to GitHub and tag `v1.2.0`; CI runs `testReleaseUnitTest` and
`assembleRelease` (Rust `.so`s via cargo-ndk, C library via ndk-build)
and publishes the APK to Releases. Locally, the Kotlin sources compile
against Android 35 and the 24 unit tests pass; a full Gradle/APK build
needs the Android SDK/NDK (CI provides them).

## License

AGPL-3.0-only, like upstream Rakhsh/shabdiz. See [LICENSE](LICENSE)
and [NOTICE.md](NOTICE.md). Independent client, not an official
CluvexStudio release. Provided "as is", without warranty.
