# Changelog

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
