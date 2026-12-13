# 🔆 FreeLumenOS

![Android 14](https://img.shields.io/badge/Android-14-3DDC84?style=flat-square&logo=android&logoColor=white) ![Java](https://img.shields.io/badge/Java-launcher-ED8B00?style=flat-square&logo=openjdk&logoColor=white) ![Python](https://img.shields.io/badge/Python-3.9%2B-3776AB?style=flat-square&logo=python&logoColor=white) ![ADB](https://img.shields.io/badge/ADB-wireless%20debugging-34A853?style=flat-square&logo=android&logoColor=white) ![No Gradle](https://img.shields.io/badge/build-aapt2%20%2B%20d8%2C%20no%20Gradle-4D4D4D?style=flat-square) ![Allwinner H713](https://img.shields.io/badge/tested%20on-Allwinner%20H713%20projector-FFC65C?style=flat-square)

> **Your cheap Chinese projector, without the Chinese telemetry.** A clean home screen that keeps every projector feature (HDMI, USB, keystone, focus, zoom, picture, power) and drops the stock launcher's Baidu tracking. Sibling of [LiquidTVOS](https://github.com/Ren0X1/LiquidTVOS). In English, Español, Deutsch and Français.

![FreeLumenOS home](docs/screenshots/home.png)

| 🔲 Apps | 🗑️ The stock launcher it replaces |
|---|---|
| ![Apps](docs/screenshots/apps.png) | ![MagCubic OS](docs/screenshots/stock-magcubic.png) |

---

## 🕵️ Why

The stock launcher (**MagCubic OS**, `com.htc.magcubicos`) runs as a system app and, decompiled, does this on every start:

| What | Where it goes | What it sends |
|------|---------------|---------------|
| **Baidu Mobile Statistics** (`StatService.autoTrace`) | `hmma.baidu.com`, `dxp.baidu.com` | Screens used, crashes, a device ID; its config turns on GPS, cell and Wi-Fi location |
| **"aodintech" app store** | `store-api.aodintech.com` (plain HTTP) | Your network **MAC address** as the device ID, model, firmware version |

The code is shown in [`design/telemetria.html`](design/telemetria.html). FreeLumenOS has no analytics and talks to none of these servers.

## 🔑 How it can replace a system app

These projectors' firmware is signed with the **public AOSP platform test key** (certificate SHA-256 `c8a2e9bc…2ab8`, the sample key from the Android source tree). An APK signed with that key and declaring `android.uid.system` runs as a system app — exactly like MagCubic — so it can drive the same projector properties (`persist.sys.tpryauto`, `persist.sys.vafocus`, `persist.sys.zoom.value`, `persist.htc.keystone.*`…). `tools/setup.py` downloads the key from `android.googlesource.com` and checks its fingerprint before using it. Nothing is rooted and nothing in the firmware is changed.

## 🗺️ Status

| Phase | What | |
|-------|------|---|
| 1 | Prove a platform-signed app runs as system | ✅ |
| 2 | Home screen: apps, inputs (HDMI, USB, screen mirroring), projector shortcuts, all-apps grid | ✅ |
| 3 | Own projector screens replacing MagCubic's: position, keystone, corners, angle, zoom, picture | ✅ |
| 3b | Own general settings (screen sleep, sleep timer, key sounds, power menu, updates, about) | ✅ |
| 4 | Debloat the Chinese services and retire MagCubic | ✅ |

**MagCubic is retired** (`pm disable-user`, so `tools/restore.py` brings it back): no more Baidu statistics or MAC-reporting store, and the remote's settings button now opens FreeLumenOS's Settings. Its APK stays on the read-only `/product` partition, which is where FreeLumenOS loads the Allwinner hardware SDK from. Also disabled by `profiles/magcubic-h713.txt`: the Chinese OTA updater, OfficeSuite, BrowseHere, Music, and the stock AppStore, memory cleaner and HiFileManager, which FreeLumenOS replaces with its own tools. All of it survives reboots, and `tools/selftest.py` passes without MagCubic.

---

## ✅ Will it work on my projector?

Built and tested on an **Allwinner H713** projector (`sun50iw15p1`, sold as HY300-style / MagCubic) that reports itself as **ADT-3**, Android 14, 1 GB RAM, 1280×720. Check yours:

```bash
python tools/tv.py getprop ro.build.fingerprint     # ADT-3/adt3/adt3:14/Projector...
python tools/tv.py pm path com.htc.magcubicos       # the stock launcher is there
```

The platform key is the real test: if `pm install` of FreeLumenOS answers `INSTALL_FAILED_SHARED_USER_INCOMPATIBLE`, your firmware uses a private key and this cannot work.

## ⚡ Easiest way: one script

Every [release](https://github.com/Ren0X1/FreeLumenOS/releases) has three extra files:

| File | For |
|------|-----|
| `freelumenos-setup.bat` | Windows |
| `freelumenos-setup.sh` | Linux and macOS (`chmod +x` it first) |
| `PROMPT.md` | Paste it into an AI coding agent (Claude Code…) and it does the whole job with you, step by step |

1. Open ADB on the projector once (step 1️⃣ below: HY300 ADB Opener and pairing).
2. Install the FreeLumenOS APK on the projector (its own "Upload APK from phone" page), **or** put
   `FreeLumenOS-vX.apk` next to the script and it installs it for you.
3. Run `freelumenos-setup.bat <projector-ip>` (or `./freelumenos-setup.sh <projector-ip>`).

The script downloads `adb` if needed, checks it is the right projector, backs it up
(`backup-<date>/`), makes FreeLumenOS the home screen, disables the stock Chinese system one package
at a time (checking each), waits for Android to save it, reboots and verifies. Undo it all with
`freelumenos-setup.bat restore <projector-ip>`. Both scripts were run end to end on the reference projector.

## 🚀 Quick start

### 1️⃣ Open ADB on the projector
These projectors have no USB debugging cable and no Wireless debugging switch in their menus.
1. **Settings → About → press OK on "Build" 7 times** to unlock developer options.
2. Install [**HY300 ADB Opener**](https://github.com/MUSTARDWOLF3/hy300-adb-opener) on the projector (it turns on Wireless debugging; its source is ~150 lines, read it). The projector's own "Upload APK from phone" page is the easy way to copy the APK over.
3. The projector shows **"Pair with device"** with a **code** and an **IP:port**. From the computer:
   ```bash
   platform-tools/adb pair <ip>:<pairing port> <code>
   platform-tools/adb mdns services     # the _adb-tls-connect line gives the port (5555 here)
   ```

> ⚠️ Wireless debugging switches off whenever the projector's Wi-Fi drops: do the whole session in one go.

> ✅ You only need the opener once. FreeLumenOS keeps ADB on by itself on the fixed port 5555 (**Ajustes → ADB por Wi-Fi**, back on after every reboot), and **Ajustes → Emparejar un ordenador** shows the pairing code for a new computer. Uninstall the opener afterwards: `python tools/tv.py pm uninstall com.lucca.hy300adb`.

### 2️⃣ Tools on the computer
You need **Python 3.9+** and a **JDK 17+** (`winget install Python.Python.3.13 EclipseAdoptium.Temurin.21.JDK` on Windows).
```bash
git clone https://github.com/Ren0X1/FreeLumenOS.git
cd FreeLumenOS
python tools/setup.py                 # adb + Android SDK + platform key
cp local.example.json local.json      # put the projector's IP in it
python tools/tv.py getprop ro.build.version.sdk   # 34 = Android 14
```

### 3️⃣ Back up, build, install
```bash
python tools/backup.py                # packages, settings, projector properties -> backup/<date>/
python tools/build_launcher.py        # build, install, set as Home
```
Press **Home** on the remote. 🎉 From now on the projector boots straight into FreeLumenOS: Android's own waiting screen shows for a moment while the projector unlocks, then FreeLumenOS opens (MagCubic's home screen component is disabled; MagCubic itself stays as a fallback until the debloat).

> 📦 Rather not build? Every [release](https://github.com/Ren0X1/FreeLumenOS/releases) has the APK: push it and `pm install -r` it from `adb shell`, then `cmd package set-home-activity com.ren0x.freelumenos/.HomeActivity`.

## 🎮 Using it

| Remote | |
|--------|---|
| ⬆️⬇️ | Exactly one row |
| ⬅️ on the first column | Back to the side menu |
| 🆗 | Open |
| ↩️ **Back** | To the side menu, then to Inicio |
| 🏠 **Home** | Inicio, first app |

| Where | What |
|-------|------|
| **Inicio** | Wi-Fi, Bluetooth and power at the top · your apps (hold OK on one to move or remove it; hold OK in Apps to add or uninstall one) · HDMI, USB, screen mirroring · keystone, focus, zoom, picture, power mode |
| **Apps** | Every app, alphabetically, plus FreeLumenOS's own **Files**, **Free up memory** and **Upload APK** |
| **Entradas** | HDMI, USB, screen mirroring |
| **Proyector** | Position, automatic keystone, corner editor, initial angle, keystone reset, zoom, picture mode, brightness, contrast, saturation, hue, sharpness |
| **Ajustes** | Wi-Fi, Bluetooth, screen sleep, sleep timer, key sounds, language, date, keyboard, Android settings, factory reset, check for updates, projector info |
| ⏻ (Inicio, top right) | Power off, restart, standby |

| Own tools | Replaces | What |
|-----------|----------|------|
| 📁 **Files** | HiFileManager (`com.hisilicon.explorer`) | Internal storage; **USB** (Inicio / Entradas) is the same explorer for USB sticks (FreeLumenOS puts the USB port in host mode and closes the stock "USB inserted" popup). Photo viewer, video and music player (OK pause, ⬅️➡️ jump 10 s, ⬆️⬇️ previous and next file), installs APKs; hold OK to open with another app, copy, move, rename or delete |
| ⚡ **Free up memory** | `com.htc.clearmemory` | One click, no screen: closes the apps open in the background, clears every app's cache and says how much it freed. Never touches the remote, keystone, inputs or Google services |
| 📲 **Upload APK** | the stock AppStore (`com.htc.storeos`) | Shows a QR; scan it with the phone (same Wi-Fi), choose one or more APKs and they install by themselves. The little web server only runs while the screen is open, and only answers on the QR's secret address |

The Allwinner TV SDK that talks to the projector hardware (`AwTvDisplayManager`, `PQControl`, over HIDL) ships inside the stock launcher's APK, not in the system. FreeLumenOS loads just those classes from `/product/app/MagcubicOS/MagcubicOS.apk` — a read-only partition, so it stays there even when MagCubic is disabled — and none of MagCubic's own code runs.

Dock apps and hidden apps: `launcher/res/values/config.xml`.

**🔄 Updates itself.** While the home screen is open it checks this repo's latest [release](https://github.com/Ren0X1/FreeLumenOS/releases) at most every 6 hours. A newer APK is downloaded, checked against the SHA-256 GitHub publishes for it, and installed without a prompt (it is a system app); the home screen restarts on the new version. Nothing else is ever downloaded.

## 🧯 Undoing it
```bash
python tools/restore.py                       # re-enables every disabled package
python tools/restore.py --stock-launcher      # FreeLumenOS gives MagCubic back its home screen and the remote's buttons
python tools/tv.py pm uninstall com.ren0x.freelumenos
```
Or `freelumenos-setup.bat restore <ip>`, which does the same. The ADB shell cannot re-enable a system
app's component, so FreeLumenOS does it itself (`RestoreStockActivity`, which only the ADB shell can open).
Then switch Wireless debugging off and check with `python tools/adb-closed.py <ip> <port>`.

## 📁 Layout
```
FreeLumenOS/
├── launcher/                       # 🔆 the home screen app (Java, no AndroidX)
│   ├── AndroidManifest.xml         #    sharedUserId android.uid.system
│   ├── src/com/ren0x/freelumenos/
│   │   ├── HomeActivity.java       #    side menu, pages, deterministic remote
│   │   ├── Tile.java               #    anything the remote can select
│   │   ├── Stock.java              #    HDMI, USB, projector screens, system properties
│   │   ├── FilesActivity.java      #    file explorer (internal + USB), MediaActivity viewer/player
│   │   ├── CleanerActivity.java    #    free up memory
│   │   ├── ApkDropActivity.java    #    upload APK: DropServer (HTTP) + Qr (own QR encoder)
│   │   └── Ui.java                 #    sizes (designed at 1280x720), colours, Outfit font
│   └── res/values/config.xml       #    dock apps, hidden apps, renamed apps
├── tools/                          # 🧰 setup, backup, build_launcher, tv, adb-closed
├── design/telemetria.html          # 🕵️ the telemetry write-up, with the decompiled code
├── install/                        # ⚡ freelumenos-setup.bat / .sh (also attached to every release)
├── PROMPT.md                       # 🤖 install guide for AI coding agents (also in every release)
└── .github/workflows/release.yml   # 📦 version, tag, release and APK on every push
```

## 📸 Credits
Font: [Outfit](https://github.com/Outfitio/Outfit-Fonts) (SIL OFL 1.1). ADB opener: [MUSTARDWOLF3/hy300-adb-opener](https://github.com/MUSTARDWOLF3/hy300-adb-opener).

> 🛠️ **FreeLumenOS** by [Ren0X1](https://github.com/Ren0X1).
