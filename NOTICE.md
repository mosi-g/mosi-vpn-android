# Notices and third-party licenses

Mosi VPN (Android) is licensed under the **GNU Affero General Public License, version 3
only** (AGPL-3.0-only). The full license text is in [LICENSE](LICENSE).

## Upstream projects

### Rakhsh

- Source: https://github.com/CluvexStudio/rakhsh
- License: AGPL-3.0-only (`rust/rakhsh/LICENSE`, identical to the root `LICENSE`)
- Copyright: CluvexStudio and Rakhsh contributors
- Vendored under `rust/rakhsh/`.
- Modification: on 2026-12-16 Mosi VPN added `cli::run_config_path()` in
  `rust/rakhsh/src/cli.rs` so the entry runtime can be started from an Android config
  file without parsing CLI arguments. Protocol, cryptography and runtime code are
  otherwise the upstream Rakhsh sources.

### shabdiz

- Source: https://github.com/CluvexStudio/shabdiz
- License: AGPL-3.0-only (`rust/shabdiz/LICENSE`)
- Copyright: CluvexStudio and shabdiz contributors
- Vendored under `rust/shabdiz/` as a dependency of Rakhsh.

## Bundled native components

These components are vendored under `app/src/main/cpp/hev-socks5-tunnel/` with their
original license files:

- **hev-socks5-tunnel** — Copyright (c) 2022 hev — MIT
  (`app/src/main/cpp/hev-socks5-tunnel/LICENSE`)
- **hev-task-system** — Copyright (c) 2022 hev — MIT
  (`app/src/main/cpp/hev-socks5-tunnel/third-part/hev-task-system/LICENSE`)
- **lwIP** — Copyright (c) 2001-2002 Swedish Institute of Computer Science — BSD-3-Clause
  (`app/src/main/cpp/hev-socks5-tunnel/third-part/lwip/LICENSE`)
- **yaml** — Copyright (c) 2022 hev — MIT
  (`app/src/main/cpp/hev-socks5-tunnel/third-part/yaml/LICENSE`)
- **wintun** — prebuilt Windows binaries license; not part of the Android build
  (`app/src/main/cpp/hev-socks5-tunnel/third-part/wintun/LICENSE.txt`)

Rust dependencies pulled by Cargo retain their own licenses as recorded in `Cargo.lock`
and each crate's `Cargo.toml`.

## Source availability

The complete corresponding source for the Mosi VPN Android app, including the Rakhsh
modification above, is this repository. GitHub attaches source archives to each
release, and the repository history and release workflow contain everything needed to
build the APK. Under AGPL-3.0-only, recipients of the APK are entitled to this source;
if you received an APK without access to the source, ask the distributor or obtain the
upstream projects from the links above.

## Modifications in 0.4.0 (2026-12-21)

Security review and hardening of the app layer, per AGPL-3.0-only §5(a):
config validation (`ConfigValidator`), Keystore-encrypted config storage
(`ConfigStore`), strict DNS/settings validation, random per-session local
proxy port, session-generation race fixes in `MosiVpnService`, FLAG_SECURE,
clipboard clearing, bounded config import, R8 minification with JNI keep
rules, targetSdk 35, unit tests, and CI least-privilege permissions.
`rust/rakhsh-jni/src/lib.rs` was modified to refuse a second start, handle
a null path, recover from mutex poisoning, and stop logging engine error
details. No protocol or vendored-engine behaviour was changed.

## v2 rewrite (2026-12-22)

Mosi VPN v2 is a fresh rewrite of the Android app/UI code by the project
owner's assistant, reusing the vendored engine components above
unchanged. `FLAG_SECURE` was intentionally not carried over, at the
owner's request, so screenshots work; see README for the trade-off.
