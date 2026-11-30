# Changelog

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
