# Mew Client B1.0 (Minecraft 1.8.9)

A Minecraft 1.8.9 client — a personally maintained fork of
[Soar-Client/Legacy-SoarClient](https://github.com/Soar-Client/Legacy-SoarClient), formerly named SoarClient-Custom.
Unofficial build, not affiliated with or endorsed by the upstream team.
Upstream copyright belongs to EldoDebug and all Soar Client contributors.

**Runtime**: vanilla Minecraft 1.8.9 + LaunchWrapper + Mixin. Forge is not required (ForgeGradle is build tooling only, not a runtime dependency).

- License: GNU LGPL v3 (inherited from upstream, see [LICENSE](LICENSE))
- 中文说明: [README.md](README.md)
- Please open issues in this repository, not upstream

## What's new in B1.0

**B1.0** (2027-01-02) is the first release with a formal client version number. Changes since the previous build (2026-12-28):

- **Main menu and accounts**: the account chip expands into a Dynamic-Island style card (avatar and name only translate during the open/close animation); saved accounts collapse into a single rounded container; account removal plays an exit animation; accounts never logged in still show their own avatar resolved by UUID; token login now works (exchanges the token for a real name and UUID before writing the session; the input limit was raised from 256 to 8192 because the token used to be silently truncated) with its own status feedback.
- **HUD and in-game visuals**: the vanilla chat is now a layer in the HUD stack and can be reordered; the Dynamic Island FPS slot keeps a fixed width per digit count; the world-panel blur now draws on the panel own 3D quad with depth testing, removing bleed outside the panel, ghosting through entities and white flashes on enter/exit; nametag scale 0.5-1.5 with far-to-near draw order; all nine HUD themes request background blur; keystroke labels are centred by glyph ink box; wallpapers can be deleted; the book screen white background is fixed.
- **Startup and stability**: the splash icon no longer flickers out; injected clients are supported (screen opening animations are field-initialised so the first draw no longer hits a null pointer); pasting an image or video into a text box no longer crashes; the intermittent crash when creating a world is fixed; the HUD layer sidebar no longer overflows.
- **Performance**: FPSBoost runs concurrently; ReachCircles uses a distance pre-filter plus a 250 ms visibility cache.
- **Version**: the client version is B1.0 everywhere (main-menu footer, mod-menu badge and sidebar, Discord presence). Minecraft stays 1.8.9.

Full per-item history: [CHANGELOG.md](CHANGELOG.md).

## Install

Download the latest `MewClient-B1.0-Lite.zip` from [Releases](https://github.com/AfterMutsumi/MewClient/releases/latest), extract it completely, then choose one:

### Option 1 — drag in manually
Drag the `.minecraft` folder you want onto `install.bat`. The installer uses exactly that folder; it will no longer silently redirect to the C: drive.

### Option 2 — double-click `install.bat` and choose
Double-clicking scans for `.minecraft` folders but **never installs automatically**. It shows a menu:

- every detected `.minecraft` is listed;
- every ready drive (C, D, E, G, …) is also listed even when no `.minecraft` was detected on it; selecting it creates `<drive>:\.minecraft`;
- `M` lets you type an explicit path, `R` rescans, `Q` quits.

After choosing, files are copied. The installer window now stays open and shows the OptiFine linking result; press any key to close it. Fully close your launcher, reopen it, select version **`1.8.9-MewClient`** and log in with your own account.

Java 8 is required (PCL2 ships a suitable `jre-legacy`). The client jar and vanilla 1.8 resources are completed by the launcher from the version manifest.

> `install.bat` is GBK (CP936); `install.ps1` and `ofadopt.ps1` are UTF-8 with BOM. Keep those encodings.

## Performance optimizations

The client batches HUD NanoVG drawing into a single frame, caches text measurements and Render2D listener order, and caches the vanilla-theme HUD frosted backdrop at about 30 Hz instead of recomputing the Kawase pipeline every frame. Nametags keep the existing 15-block limit (fade starts at 11 blocks).

## Cookie login

The account screen in the main menu now includes built-in **Cookie login**, with no Forge mod required:

- Focus the Cookie field and paste a cookie header (`Ctrl+V`), or click **Import file** to load a Netscape cookie export (including `#HttpOnly_` lines);
- Localts `M.C…` refresh tokens and Minecraft access tokens are accepted too;
- After a successful login the account is saved and can be switched in-game.

> Ported from `naczo5/Account-Switcher-with-Cookies` (LGPL-3.0). Credentials are no longer written in plaintext: they live in `soar/Account.dat`, encrypted with Windows DPAPI (the key is held by the OS per user and machine, never stored on disk); on non-Windows systems it falls back to AES-256-GCM with a separate `soar/Account.key` restricted to the owner. An old plaintext `soar/Account.json` is migrated to ciphertext on first launch and the plaintext is deleted. Still do not share either file. The imported Microsoft cookies must remain valid and unexpired.

## OptiFine

**OptiFine is not bundled, downloaded or redistributed** (its license forbids public redistribution). Get the official 1.8.9 HD U build from [optifine.net/downloads](https://optifine.net/downloads).

Putting the OptiFine installer jar into a folder is not enough on 1.8.9 — it must be patched first:

1. Double-click your downloaded OptiFine jar, press **Install**, choose the same `.minecraft`, and wait for patching to finish.
2. Run this package's `install.bat` once more.

The installer searches `libraries\optifine`, `versions` and `libraries\soar\optifine` for an **already patched** OptiFine jar:

- found: copies it to `libraries\soar\optifine\1.8.9\optifine-1.8.9.jar`, adds/updates `soar:optifine:1.8.9` in `versions\1.8.9-MewClient\1.8.9-MewClient.json`, and verifies size + SHA-1 before reporting success;
- only the unpatched OptiFine installer jar is found (`patch/` entries): clearly reports that it is not patched yet and does **not** pretend to succeed;
- none found: prints the official link and instructions.

After linking, fully restart the launcher and start `1.8.9-MewClient`; OptiFine loads through the version library entry. This project and its GitHub Releases do not host OptiFine files.

## Features

- **DangoMusic 1.8.0 cockpit lyrics** (both normal and glass modes are covered; the client Mixin enables backdrop capture for solid text as well): no blurred backdrop is drawn behind cockpit lyrics. The Dango glass-text composite shader now adapts typography per pixel from the local blurred backdrop: each sentence samples its own local luminance/chroma instead of one global value. Bright/vivid areas switch to dark neutral ink with a thin dark outline and carry karaoke progress as a bright themed colour for sung glyphs, while dark/low-saturation areas keep light themed glass text with the original progress/beat-driven halo restored. Glass mode falls back to clean solid ink on bright or vivid areas.
- **Redrawn mod menu**: island categories, header glow, icon system, Mew Client version badge, smooth scroll-boundary fades, an interruptible damped-spring transition shared by the mod settings, profiles and settings secondary pages, English/Chinese/Japanese UI strings across Home, Music and account status,  and relevance-ordered search results that reorder with fly-in transitions (best match moves to the first, highest slot; others yield; new entries stagger in).
- **HUD editor**: right-side layer panel opens on click, collapses on blank click, with slimmer styling.
- **F3 debug screen**: custom HUD, HUD backdrop blur and notifications are skipped while F3 is open so the vanilla debug overlay stays on top.
- **Stability fixes**: NanoVG state synchronization after nametag / target-info draws, HUD colour and lighting reset across perspective changes, original stock Free Look implementation.
- 135 registered mods including nametags, target info, Dango song card, script HUD and more.

## Build from source

JDK 8 is required. Gradle 4.7 does not run on JDK 9+.

```
gradlew.bat setupDecompWorkspace
gradlew.bat build --offline
```

Output: `build/libs/SoarClient-Release.jar`. Keep the seven jars under `libs/`. ForgeGradle is used only for development mappings and packaging; runtime is vanilla 1.8.9 + LaunchWrapper + Mixin and does not require Forge.

## License

Project code remains **LGPL-3.0**. Distributed builds must be accompanied by the corresponding source, which is this repository at the matching commit.

See [NOTICE.md](NOTICE.md) and [licenses/](licenses/) for third-party notices.

The main-menu footer shows `Mew Client v<version> · MiSans font © Xiaomi`.
