# Changelog

## [3.1.0.f0]

### 🔌 USB sticks work, and the tools open properly
- 🔌 **USB sticks are read now**: the projector's only USB port shipped in *device* mode (`persist.sys.usb0device=1`, for a PC cable), so no stick was ever detected. FreeLumenOS switches it to *host* mode on every start; ADB keeps working over Wi-Fi, and `tools/restore.py` puts it back.
- 🚫 **No more blue Chinese "USB inserted, open it?" popup**: it comes from `com.htc.closedialog` (which can't be disabled: it holds the remote's focus button and the overheat check) and is switched on by the read-only `/oem/config.ini`; FreeLumenOS closes it on its own with the app's own `com.htc.hideUsbDialog`.
- 📁 **Files opens from Apps** (the tools shared the home screen's task, so opening them only brought Home to the front) and shows the internal storage; **USB** (Inicio / Entradas) is its own explorer with only the USB sticks, says so if none is plugged in, and hides `LOST.DIR` and `System Volume Information`. Copy in one, paste in the other.
- ⚡ **Free up memory is one click**: no screen, it closes the background apps, clears the caches and says how much it freed.

## [3.0.0.f0]

### 📁 Own Files, Free up memory and Upload APK: the last Chinese apps are gone
- 📁 **Files**: FreeLumenOS's own file explorer, for internal storage and **USB sticks** (USB in Entradas opens it straight on the stick; it notices a stick being plugged in or pulled out). Folders first, details panel with a picture or app-icon preview, Back goes up a folder and comes back to where you were.
  - 🖼️ Photos open in a built-in viewer (⬅️➡️ previous and next); 🎬 video and 🎵 music in a built-in player (OK pause, ⬅️➡️ jump 10 s and more when held, ⬆️⬇️ previous and next file, media keys, plays the next file at the end).
  - 📦 OK on an APK installs it, no Android prompt.
  - Hold OK (or Menu): open with another app, **copy**, **move** (go to a folder, choose *Paste here*), **rename**, **delete** (asks first). Copies show their progress.
- ⚡ **Free up memory**: RAM and storage bars, the apps open in the background with how much each takes, and **Free up**: closes them, clears every app's cache and says how much it freed. It never touches the remote, keystone, focus, video inputs, keyboard, Google services or the stock casting services.
- 📲 **Upload APK**: the projector shows a QR; the phone (same Wi-Fi) opens a small page in its language, chooses one or more APKs, sees the upload progress and the result, and the projector installs them by itself. The web server only runs while the screen is open and only answers on the QR's random address; anything that isn't an APK is refused. The QR is drawn by FreeLumenOS's own encoder (no libraries).
- 🧹 The stock **AppStore** (`com.htc.storeos`), **memory cleaner** (`com.htc.clearmemory`) and **HiFileManager** (`com.hisilicon.explorer`) are now in `profiles/magcubic-h713.txt` and the setup scripts, and Android's own *Files* is hidden from Apps.

### 🗑️ Uninstall apps from the home screen
- 🗑️ **Hold OK on an app** (in Apps or in Your apps) → **Uninstall**. FreeLumenOS asks first, with *Cancel* selected, then removes the app and its data without Android's extra confirmation screen (it holds `DELETE_PACKAGES` as a system app). Apps that came with the projector don't offer it.
- ➖ Removing an app from Your apps now has its own icon, so it can't be confused with uninstalling.
- 🖥️ `tools/checklist_server.py`: new **En directo** tab with the projector's screen live.

## [2.1.0.f0]

### ⭐ Choose your own apps, and the remote's power button opens FreeLumenOS
- ⏻ **The remote's power button opens FreeLumenOS's power menu** (Power off, Restart, Standby) instead of the stock Chinese dialog: the firmware opens whatever `persist.sys.power_package/_class` name, and FreeLumenOS now claims them like the other remote buttons. Pressing it again closes the menu; holding it still powers off, as before.
- 🌙 **Standby from the remote**: in standby (lamp and sound off) the power button brings the light back instead of opening the menu.
- ⭐ **Your apps is yours**: hold OK on an app (or press Menu, or long-click with the mouse) to change it. On Home: move left, move right or remove. In Apps: add it to Your apps; if the row is full, pick which one it replaces. Empty slots show a **+** that takes you to Apps. The choice is kept across restarts and updates.
- 🐞 An app no longer opens by itself when OK is released after choosing something in a menu (apps now open when OK is released, so holding it can show their options).
- 🔁 `tools/restore.py --stock-launcher` also gives the power button back to the stock dialog.

## [2.0.0.f0]

### ⚡ One-script install, and a guide for AI agents
- ⚡ **`freelumenos-setup.bat` (Windows) and `freelumenos-setup.sh` (Linux/macOS)**, attached to every release: download adb if needed, check the projector model, back it up, make FreeLumenOS the home screen, disable the stock Chinese system one package at a time, wait for Android to save it, reboot and verify. `restore` puts everything back. Both were run end to end, install and restore, on the reference projector.
- 🤖 **`PROMPT.md`**, attached to every release: the whole tested procedure for an AI coding agent, with the rules learned on the way (packages that must never be touched, the keystone fine-tune mode, the 15 s wait before rebooting…).
- 🔁 **`RestoreStockActivity`**: the ADB shell cannot re-enable a system app's component, so FreeLumenOS gives MagCubic back its home screen and the remote's buttons itself; only the ADB shell can open it (it needs `WRITE_SECURE_SETTINGS`). `tools/restore.py --stock-launcher` uses it.
- 🧹 Removed the design mockups and the old screenshot gallery script.

## [1.7.1.f0]

### 🧹 Phase 4 done: the Chinese system is retired
- 🗑️ **MagCubic OS disabled** on the test projector, with its Baidu statistics and its MAC-reporting app store; also the Chinese OTA updater, OfficeSuite, BrowseHere and Music. Nothing is uninstalled: `tools/restore.py` re-enables it all.
- 🎛️ The remote's **settings button now opens FreeLumenOS's Settings** (the framework only falls back to `persist.sys.settings_*` once MagCubic is disabled).
- ✅ After a reboot: boots straight into FreeLumenOS, every disabled package stays disabled, the hardware controls keep working through the Allwinner SDK in MagCubic's APK on `/product`, and `tools/selftest.py` passes 24/24.

## [1.7.0.f0]

### 🌍 English, Spanish, German and French
- 🌍 **FreeLumenOS speaks four languages**, in this order: English (default), Español, Deutsch, Français. Change it in **Settings → FreeLumenOS language**; the choice is kept across restarts and updates, and is separate from Android's own language.
- 📅 Dates, greetings and every screen (Home, Apps, Inputs, Projector, Settings, power menu, sleep timer notice, update notices) follow the chosen language.
- ✅ **`tools/check_strings.py`** checks that every language has every text with matching placeholders, and that every text the code uses exists; `build_launcher.py` runs it, so a missing translation stops the build (also in CI).

## [1.4.1.f0]

### 🌙 Standby that works on this projector, and the remote's mouse mode
- 🌙 **Reposo is back in the power menu, done the projector's way**: this firmware ignores Android's sleep, so FreeLumenOS switches the **lamp** off (`PrjScreen.set_led_power`, the call the stock Bluetooth speaker mode uses) and mutes the sound. Any key brings both back; the lamp is switched on again whenever that screen stops being in front, so you are never left in the dark.
- 🖱️ **Mouse mode**: hovering selects and clicking opens, and on selectors and sliders a click moves the value one step.
- 📋 The checklist is served by `tools/checklist_server.py`, which saves every tick to `docs/checklist-state.json` (Chrome does not keep the page's storage when it is opened from disk).

## [1.4.0.f0]

### ✅ Tested on the projector, end to end
- 🤖 **`tools/selftest.py`**: drives FreeLumenOS with remote key presses over ADB and checks 25 things (apps, inputs, every projector and settings control, updates, reboot), putting every value back as it was. `docs/panel.html (python tools/checklist_server.py)` shows its results next to your own ticks.
- 📷 Position, corner editor, picture mode and brightness also checked **on the wall** through a webcam.
- ⏻ **Standby removed** from the power menu: this firmware ignores Android's sleep request and the picture stays on, so only Power off and Restart are offered.
- 🔙 Back closes the corner editor and the power menu without also sending the focus to the side menu.
- ℹ️ The automatic keystone help now says that, once enabled, ↑ ↓ fine-tune the correction until you press Back (a firmware feature).

## [1.3.1.f0]

### 🚀 FreeLumenOS starts at power-on, and the remote's special buttons are ours
- 🔌 **Boots straight into FreeLumenOS.** Android starts the home screen before the user's storage is unlocked, and at that moment it only accepts launchers on the system partition, so MagCubic always won. FreeLumenOS now disables just MagCubic's home screen component (the rest of MagCubic stays as a fallback): Android's waiting screen shows for a moment and FreeLumenOS opens as soon as the projector unlocks, ~4 s later.
- 🎛️ **Remote buttons**: the Allwinner framework opens the screens named in firmware properties for the initial-angle, Bluetooth, Wi-Fi and manual keystone keys. FreeLumenOS points them at itself (`persist.sys.initPackage`, `bt_class`, `wifi_class`, `manualkeystone_*`, `settings_*`, `homePackage`). `tools/restore.py --stock-launcher` gives them back.
- 🛰️ Wireless ADB is switched back on when Wi-Fi connects, not only at start; ADB also comes back by itself after a reboot on the fixed port 5555, so **HY300 ADB Opener can be uninstalled** once FreeLumenOS is in.
- 🔍 Checked by decompiling: `com.htc.closedialog` holds the **remote's focus button** (drives the lens motor), the Bluetooth remote reconnect and the overheat check, so `tools/debloat.py` now refuses it; `com.htc.hyk_test` is a factory test app and is never touched.

## [1.3.0.f0]

### 🔌 Built-in wireless ADB, and the debloat kit (phase 4, nothing disabled yet)
- 🛰️ **ADB over Wi-Fi in Ajustes**: FreeLumenOS turns wireless debugging on by itself on a fixed port (5555) and again after every reboot, so HY300 ADB Opener is no longer needed. Only computers paired once with a code can connect.
- 🤝 **Pair a computer**: opens Android's developer options, where the pairing code is.
- 🧹 **`tools/debloat.py`** refuses anything the projector needs (Android core, remote, video inputs, keystone/focus, USB browser, factory menu); MagCubic only with `--retire-magcubic` once FreeLumenOS is Home. **`tools/restore.py`** undoes it.
- 📋 **`profiles/magcubic-h713.txt`**: Chinese OTA, OfficeSuite, BrowseHere and Music; kept AppStore (APK upload), Google voice search, screen mirroring and Ib Player.
- ✅ **`docs/panel.html (python tools/checklist_server.py)`**: 37 checks to run before the debloat.
- ⚠️ Found: this firmware runs **SELinux in permissive mode** (`permissive=1`), so it does not enforce its own security policy.

## [1.2.0.f0]

### ⚙️ Own settings (phase 3b) — no MagCubic screen is used any more
- 🧭 **New Ajustes page** with the same side help as Proyector.
- 📶 **Wi-Fi and Bluetooth** open Android TV's own settings (also from the Inicio chips), not MagCubic's.
- 🌙 **Screen sleep** (5, 10, 20, 60 min or never) and **key click sound**.
- ⏲️ **Sleep timer** (15 min to 2 h): a minute before, a warning appears over whatever you are watching; OK cancels it and you stay where you were.
- ⏻ **Own power menu** on the Inicio power chip: power off, restart, standby. No countdown that switches the projector off by itself.
- 🌐 Language, date and time, keyboard, all Android settings and factory reset open Android TV's own screens.
- 🔄 **Check for updates** button, which says when you already have the latest version.
- ℹ️ **Projector info**: FreeLumenOS version, Android, chip, resolution, free memory and storage, Wi-Fi MAC, serial number.

## [1.1.0.f0]

### 🎛️ Own projector settings (phase 3, first part)
- 🔆 **New Proyector page** replacing MagCubic's projection and picture menus, with an explanation of every setting beside the list.
- 📐 **Shape**: mounting position (front, rear, ceiling front, ceiling rear), automatic keystone, **full-screen corner editor** (OK changes corner, arrows move it, Back saves), initial angle calibration and keystone reset with a second-press confirmation.
- 🔍 **Zoom** from 100 % down in 20 steps, applied by the projector's own keystone service.
- 🎨 **Picture**: mode (Standard, Cinema, Vivid, Custom), brightness, contrast, saturation, hue and sharpness, read live from the projector.
- 🏠 Inicio shortcuts show the real values (keystone, corners, zoom, position, picture mode) and jump straight to the setting.
- 🧹 Only features this model has: the stock config (`/oem/shortcuts.config`) turns off autofocus menus, obstacle avoidance and power modes, so they are gone from Inicio.
- 🔌 HDMI now opens **HDMI2**, the port this model actually uses.
- 🧩 The Allwinner TV SDK is loaded straight from the stock APK on the read-only `/product` partition instead of being copied: none of MagCubic's own code or telemetry runs.

## [1.0.0.f0]

### ✨ First release — the home screen (phase 2)
- 🔆 **New home screen** for Allwinner H713 projectors, replacing MagCubic OS: side menu (Inicio, Apps, Entradas, Proyector, Ajustes), clock, greeting and the version under the logo.
- 🔑 **Runs as a system app**: signed with the public AOSP platform key the firmware uses, like the stock launcher, so it can drive the projector's own settings.
- 📺 **Inputs kept**: HDMI (through the same `awlivetv` call as the stock launcher), USB file browser and screen mirroring, with the USB drive's name when one is plugged in.
- 🎛️ **Projector shortcuts** on Inicio: keystone and focus (showing Automatic/Manual from the real properties), zoom, picture and power mode.
- 🔲 **Apps grid** with Android TV banners; Play Store as the main store, the stock AppStore as one more app; badly translated stock apps renamed ("limpio" → "Liberar memoria").
- 🧭 **Deterministic remote**: one row per press, every row remembers its column, Back and Home never leave you stranded.
- 🔄 **Self-updating** from this repo's GitHub releases: checked at most every 6 hours, SHA-256 verified against GitHub's digest, installed silently.
- 🕵️ **No telemetry**: the stock launcher's Baidu statistics and its MAC-reporting app store are documented in `design/telemetria.html`; none of it is in FreeLumenOS.
- 🧰 **Tools**: `setup.py` (adb, SDK, verified platform key), `backup.py` (including keystone/zoom/focus properties), `build_launcher.py` (no Gradle), `tv.py`, `adb-closed.py`.
- 🛟 MagCubic OS stays installed as a fallback until the last phase.
