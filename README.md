# McRevivePersian

All-in-one **Persian (Farsi) typography, shaping, BiDi, bold, and chat spacing fix** for Minecraft Java Edition. One universal JAR for clients, servers, and proxies — no resource pack needed on modded clients.

[![Release](https://img.shields.io/github/v/release/Code-Leafy/McRevivePersian)](https://github.com/Code-Leafy/McRevivePersian/releases)
[![License: MIT](https://img.shields.io/badge/License-MIT-blue.svg)](LICENSE)
[![Minecraft: Java Edition](https://img.shields.io/badge/Minecraft-Java%20Edition-brightgreen.svg)](#supported-platforms)

---

## Features

- **Smooth Persian fonts included** — bundles anti-aliased Vazirmatn-Bold and Vazirmatn-Black, Persian glyph normalization, zero-width character support, and legacy bitmap fonts for older clients.
- **Correct Persian shaping everywhere** — fixes Minecraft's Arabic shaping (MC-188274) in chat, menus, Server Links, signs, books, scoreboards, bossbars, and custom server GUIs.
- **Natural RTL chat** — left-anchored usernames with right-to-left Persian messages, while English UI and fonts stay untouched.
- **Polished typing and readability** — RTL text shaping in input fields, crisp bold rendering, and comfortable Persian chat line spacing on modern clients.
- **Automatic pack hosting** — servers build and serve the font pack to vanilla players with no setup, with a safe fallback if the pack is declined or unreachable.
- **Optional integrations** — works alongside PacketEvents and ViaVersion for extended server packet coverage and legacy client support.

---

## Supported Platforms

| Platform | Support |
| --- | --- |
| Paper / Purpur / Folia / Spigot / Bukkit | Server shaping and automatic pack hosting |
| Velocity / BungeeCord / Waterfall | Proxy chat shaping and automatic pack hosting |
| Sponge (API 8+) | Server shaping and automatic pack hosting |
| Fabric / Quilt / Forge / NeoForge | Client fonts, shaping, BiDi, and UI fixes |
| Geyser | Extension for Bedrock players |

---

## Installation

Download `SmoothPersianUniversal.jar` and `SmoothPersianFont.zip` from the [latest release](https://github.com/Code-Leafy/McRevivePersian/releases/latest).

- **Client:** place `SmoothPersianUniversal.jar` in your instance's `mods/` folder (Fabric, Quilt, Forge, NeoForge) and launch Minecraft. No resource pack required.
- **Server / Proxy:** place `SmoothPersianUniversal.jar` in `plugins/` (or `extensions/` for Geyser) and restart. The font pack is hosted automatically for vanilla players.
- **Standalone resource pack (optional):** add it to your client's resource packs, or set in `server.properties`:
  ```properties
  resource-pack=https://github.com/Code-Leafy/McRevivePersian/releases/latest/download/SmoothPersianFont.zip
  ```
  For a pinned version, use the `v1.0` URL and `resource-pack-sha1` listed on the [release page](https://github.com/Code-Leafy/McRevivePersian/releases/tag/v1.0).

If your server host blocks additional HTTP ports, set `pack-public-url` or serve `SmoothPersianFont.zip` via `server.properties`.

*(Optional)* Install **PacketEvents** for full server GUI and Server Links rewriting, and **ViaVersion** for mixed legacy clients.

---

## Configuration

Generated at `plugins/SmoothPersianUniversal/config.yml`:

```yaml
shield-mode: AUTO        # AUTO | ALWAYS | NEVER
persian-bold-font: true
legacy-bidi: true
auto-host-pack: true
pack-host: "0.0.0.0"
pack-port: 25580
pack-public-url: ""      # Set when behind NAT or a reverse proxy
debug: false
```

Command: `/smoothpersian [reload]` (permission: `smoothpersian.admin`).

---

## License

- **McRevivePersian** — [MIT](LICENSE), Copyright (c) 2026 [Code-Leafy](https://github.com/Code-Leafy).
- **Vazirmatn** fonts by Saber Rastikerdar — [SIL Open Font License 1.1](FONT-LICENSES.txt).
