# McRevivePersian

All-in-one **Persian (Farsi) typography, shaping, BiDi, bold, and chat spacing fix** for Minecraft Java Edition — built as a single universal `.jar` for clients, servers, and proxies (plus an optional standalone resource pack for unmodded vanilla clients).

[![Release](https://img.shields.io/github/v/release/Code-Leafy/McRevivePersian)](https://github.com/Code-Leafy/McRevivePersian/releases)
[![License: MIT](https://img.shields.io/badge/License-MIT-blue.svg)](LICENSE)
[![Minecraft](https://img.shields.io/badge/Minecraft-1.7.10%20--%2026.4.2%2B-brightgreen.svg)](#platform-support)

---

## Features

- **Zero resource pack required on modded clients** — bundles smooth, anti-aliased **Vazirmatn-Bold** and **Vazirmatn-Black** (`minecraft:persian_bold`), baseline joining bridges, zero-width space definitions (`ZWSP`, `ZWNJ`, `ZWJ`, `LRM`, `RLM`), pre-shaped `fa_ir.json` (8,653 keys), and legacy bitmap sheets (`1.7–1.12.2`).
- **Fixes MC-188274 & ICU4J 73+ globally** — intercepts `com.ibm.icu.text.ArabicShaping` (`remap=false`) so Persian letters (`پ چ ژ ک گ ی ۀ`) and adjacent Arabic-block letters connect properly in menus, live chat, Server Links (`سایت` / `تلگرام`), custom server GUIs, scoreboards, bossbars, signs, books, and third-party mods.
- **True Persian letterforms, not Arabic** — normalizes `ي/ى → ی`, `ك → ک`, `ة → ه`, and `٠–٩ → ۰–۹` dynamically and in bundled assets.
- **Left-anchored chat usernames** — `BidiMixin` and server-side `LRM` (`U+200E`) anchoring keep chat formatted naturally (`✦ P Player: سلام`) while the Persian message after `:` reads right-to-left.
- **Crisp bold rendering** — tightens TTF bold double-stamp offset from `1.0px` to `0.45px` on `26.1–26.4.2+` clients, and rewrites bold Persian server packets to `font: "minecraft:persian_bold"` with `bold: false` for vanilla players with the pack.
- **EditBox RTL shaping (`26.1–26.4.2+`)** — shapes and visually reorders Persian while typing in World Name, Server Name, Chat, Anvil, and Search inputs while preserving formatting styles and mid-word joining across the cursor.
- **+40% Persian-only chat line spacing (`26.1–26.4.2+`)** — adds `+4px` top and `+4px` bottom padding exclusively to chat lines containing Persian/Arabic (leaving English lines at exact vanilla `9px`), shifting backgrounds, tag bars, icons, and hover/click hitboxes together.
- **Zero-config server pack hosting** — on Paper/Purpur/Spigot/Bukkit/Folia/Velocity/BungeeCord/Waterfall/Sponge, automatically builds `SmoothPersianFont.zip` in memory from bundled `assets/`, picks a free port, detects public IPv4 asynchronously, and pushes the pack to joining vanilla players (skipped if `server.properties` already sets `resource-pack=`).
- **English UI preserved** — never touches `en_us.json` and skips printable ASCII so English menus and pixelated English fonts remain completely untouched.
- **Safe server-only fallback** — with `shield-mode: AUTO`, vanilla players who decline or cannot reach the pack host still receive normalized Persian and `LRM` username anchoring with zero `U+FCxx` tofu boxes.
- **PacketEvents & ViaVersion ready** — automatically hooks **PacketEvents** (16 outgoing packet types including `SERVER_LINKS` in Play + Configuration, signed-chat-safe `unsignedChatContent`, and custom GUI `WINDOW_ITEMS`/`SET_SLOT` when `windowId != 0`) and **ViaVersion** (`MiniBidi` visual reordering for legacy `<1.16.2` clients).

---

## Platform Support

| Platform | Status | Notes |
| --- | --- | --- |
| **Paper / Purpur / Folia / Spigot / Bukkit** | Full | `plugin.yml` (`folia-supported: true`, `1.7.10–26.4.2+`), embedded pack host (`25580+`), 16-packet PacketEvents hook, `ViaVersion` `MiniBidi` |
| **Velocity** | Full | `velocity-plugin.json`, embedded pack host (`25581+`), pack offer & status tracking, 16-packet PacketEvents hook |
| **BungeeCord / Waterfall** | Full | `bungee.yml`, embedded pack host (`25582+`), 16-packet PacketEvents hook |
| **Sponge (API 8+)** | Full | `META-INF/sponge_plugins.json`, embedded pack host (`25583+`), pack status tracking, `PlayerChatEvent` shaping |
| **Fabric / Quilt** | Full (`26.1–26.4.2+`) / Core (`1.16.2–1.21.11`) | Bundled fonts + `ArabicShapingMixin` + `BidiMixin`; `EditBox`, `0.45px` bold, and `+40%` Persian chat spacing on unobfuscated `26.1+` |
| **Forge / NeoForge** | Full (`26.1–26.4.2+`) / Core (`1.16.2–1.21.11`) | `META-INF/mods.toml` + `MANIFEST.MF` / `META-INF/neoforge.mods.toml` `[[mixins]]` + root `pack.mcmeta` |
| **Geyser Extension** | Extension (Java 17) | `extension.yml` + `unshieldForBedrock()` helper; Bedrock shapes Persian natively (pair with `shield-mode: AUTO` on Java backend) |

### Honest Limits
- **Legacy `1.7–1.15.2` clients** do not bundle ICU4J, so client-side Mixins do not run there; use the server plugin (`MiniBidi`) + legacy bitmap pack.
- **`1.16.2–1.21.11` client Mixins** for `EditBox`, `boldOffset`, and `+40%` chat spacing are safely skipped by `SmoothPersianMixinPlugin` because those versions use per-loader obfuscated names (`Intermediary` / `SRG` / `Mojmap`).
- **Auto-hosted HTTP pack** requires its port (`25580–25583+` free fallback) to be reachable externally. Behind strict NAT/firewalls that only allow `25565`, configure `pack-public-url` or host `SmoothPersianFont.zip` via `server.properties`.

---

## Downloads & Installation

Grab both assets from the [**v1.0 Release**](https://github.com/Code-Leafy/McRevivePersian/releases/tag/v1.0):

- **`SmoothPersianUniversal.jar`** (424.7 KB) — universal mod/plugin/extension
- **`SmoothPersianFont.zip`** (353.1 KB) — optional standalone resource pack for unmodded vanilla players

### Client (Fabric / Quilt / Forge / NeoForge)
1. Drop `SmoothPersianUniversal.jar` into your instance's `mods/` folder.
2. Launch Minecraft — no resource pack required.

### Server (Paper / Purpur / Folia / Spigot / Bukkit / Velocity / BungeeCord / Waterfall / Sponge)
1. Drop `SmoothPersianUniversal.jar` into `plugins/` (or `extensions/` for Geyser).
2. *(Optional, recommended)* Install **PacketEvents** for full 16-packet rewriting (`ServerLinks`, bossbars, scoreboards, titles, tablist, chest GUI items/lore) and **ViaVersion** for mixed `<1.16.2` clients.
3. Restart — the embedded HTTP server starts automatically and pushes the font pack to vanilla players if `server.properties` does not already set `resource-pack=`.

### Optional Standalone Resource Pack (`server.properties` or vanilla client)
```properties
resource-pack=https://github.com/Code-Leafy/McRevivePersian/releases/download/v1.0/SmoothPersianFont.zip
resource-pack-sha1=007ce9925f6e80f55ea63efd9fc4c2ecc66bf22a
```

---

## Configuration (`plugins/SmoothPersianUniversal/config.yml`)

```yaml
shield-mode: AUTO        # AUTO | ALWAYS | NEVER
persian-bold-font: true  # Rewrite bold Persian to true vector Vazirmatn-Black
legacy-bidi: true        # Enable MiniBidi visual reordering for <1.16.2 clients
auto-host-pack: true     # Auto-build and serve SmoothPersianFont.zip from bundled assets
pack-host: "0.0.0.0"
pack-port: 25580
pack-public-url: ""      # Optional override when behind NAT / reverse proxy
debug: false
```

Command: `/smoothpersian [reload]` (permission: `smoothpersian.admin`).

Velocity / BungeeCord / Sponge JVM flags:
`-Dsmoothpersian.autoHostPack=false` · `-Dsmoothpersian.packPort=25581` · `-Dsmoothpersian.packPublicUrl=...` · `-Dsmoothpersian.proxyChat=true`

---

## Repository Structure

```text
McRevivePersian/
├── src/main/java/ir/smoothpersian/   # Core shaper, BiDi, JSON processor, Mixins, and platform adapters
├── src/main/resources/               # Multi-loader manifests, Mixin config, config.yml, pack.mcmeta
├── test/PersianShaperTest.java       # 37 automated unit tests
├── resource-pack/                    # Standalone SmoothPersianFont_MC source assets & Python tools
├── build.py                          # Portable JDK + stdlib Python builder
├── LICENSE                           # MIT + Vazirmatn OFL-1.1 notice
└── README.md
```

---

## Credits & Licenses

- **McRevivePersian:** MIT License — Copyright (c) 2026 [Code-Leafy](https://github.com/Code-Leafy).
- **Vazirmatn** (`Bold` & `Black`, v33.003): by Saber Rastikerdar, licensed under [SIL Open Font License 1.1](https://github.com/rastikerdar/vazirmatn).
