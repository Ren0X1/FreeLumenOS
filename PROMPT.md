# FreeLumenOS · install prompt for AI coding agents

Paste everything below the line into Claude Code (or another coding agent with shell access) on a
computer on the **same Wi-Fi as the projector**. It installs FreeLumenOS and retires the stock
Chinese system, exactly as it was done and tested end to end on the reference projector. Nothing
here is experimental: follow it as written and do not improvise on the projector.

Prefer a script? `freelumenos-setup.bat` (Windows) or `freelumenos-setup.sh` (Linux/macOS), in every
[release](https://github.com/Ren0X1/FreeLumenOS/releases), do steps 2–5 of this guide without an AI
(after step 1, opening ADB, which is always manual).

---

I want to install **FreeLumenOS** on my projector and remove its stock Chinese launcher and services.
Work on the real device, one step at a time, check every result, and stop and ask me if anything
does not match what this guide says. Talk to me in my language. Repository:
https://github.com/Ren0X1/FreeLumenOS — clone it and work from it (`tools/` has every script this
guide uses).

## What this projector is (check it before doing anything)

FreeLumenOS was built and tested on an **Allwinner H713** projector sold as HY300-style / **MagCubic**:

| Property | Expected |
|---|---|
| `getprop ro.board.platform` | `hermes` |
| `getprop ro.hardware` | `sun50iw15p1` |
| `getprop ro.build.version.sdk` | `34` (Android 14) |
| `getprop ro.product.model` | `ADT-3` (it impersonates Google's dev box) |
| `pm path com.htc.magcubicos` | the stock launcher exists, `/product/app/MagcubicOS/MagcubicOS.apk` |
| platform certificate | `apksigner verify --print-certs` on the projector's `/system/framework/framework-res.apk` shows SHA-256 `c8a2e9bccf597c2fb6dc66bee293fc13f2fc47ec77bc6b2b0d52c11f51192ab8` (the public AOSP test key) |

If the certificate differs, **stop**: FreeLumenOS is a system app signed with that public key and
cannot install on a firmware signed with a private one. If other values differ, tell me and ask
before going on.

## Rules — never break these

- **Never open, launch or disable** `com.softwinner.tv.factorymenu`, `com.htc.hyk_test` (factory
  test app) or anything named factory / fac menu / AT. `dumpsys package <name>` says what a package
  is without starting it.
- **Never disable**: `com.htc.closedialog` (it holds the remote's **focus button**, Bluetooth remote
  reconnect and the overheat check), `com.hysd.vafocus` (automatic keystone: camera and tilt
  sensor), `com.htc.htcbluetoothremotecontrol` (remote pairing), `com.softwinner.awlivetv`,
  `com.softwinner.awsource`, `com.softwinner.vis` (video inputs),
  `com.android.vending`, `com.google.android.gms`, `com.google.android.gsf`, the keyboard, or any
  Android core package. `tools/debloat.py` refuses all of them on its own: use it, not raw `pm`.
- **HDMI crashes after a soft reboot**: if only Android restarted (a system_server watchdog, e.g.
  after ADB pairing) the native `tvserver` keeps running and the HDMI inputs are not registered
  again (`dumpsys tv_input` shows an empty `mInputMap`), so `com.softwinner.awlivetv` crashes on
  open. A full `adb reboot` fixes it; it is not caused by FreeLumenOS.
- **Never send blind key presses into the stock MagCubic menus** to explore them: Right/Left on its
  rows change projector settings (zoom, keystone) without asking.
- **Automatic keystone has a fine-tune mode**: right after it is switched on, the firmware takes
  ↑ ↓ to fine-tune the correction until Back is pressed. Press Back before sending more arrows, or
  you change `persist.sys.keystone_offset` (it must stay as it was; `tools/backup.py` saves it).
- Run `pm` commands **one per shell call**; trust `pm list packages -d`, not exit codes.
- After disabling packages, **wait ~15 s before rebooting** (Android writes package state to disk
  about 10 s later).
- Screenshots of HDMI or DRM video come out empty: that is the projector, not a fault. Use
  `dumpsys activity activities | grep topResumedActivity`.
- Don't change the user's projector settings (zoom, keystone, position, picture). If a check needs
  to change one, put it back exactly and say so.

## 1. Developer mode and first ADB connection

These projectors have **no Wireless debugging switch in their menus**:

1. On the projector: **Settings → About** → press OK on **Build** 7 times.
2. Have me install **HY300 ADB Opener** (https://github.com/MUSTARDWOLF3/hy300-adb-opener, read
   its ~150 lines of source first if you want to show me what it does). The projector's own
   "Upload APK from phone" page (opened from its file manager / AppStore) is the easy way to copy an
   APK over. When opened, the app turns on Wireless debugging.
3. The projector shows **"Pair with device"** with a code and an IP:port (or I open Developer
   options → Wireless debugging → Pair device with pairing code). Ask me for both, then:
   ```bash
   platform-tools/adb pair <ip>:<pairing port> <code>
   platform-tools/adb mdns services      # the _adb-tls-connect line gives the port
   platform-tools/adb connect <ip>:<port>
   ```
   `python tools/setup.py` downloads `platform-tools/`, the Android SDK and the platform key.
4. Put the projector's IP in `local.json` (copy `local.example.json`), then check every value of the
   table above with `python tools/tv.py getprop …`.

## 2. Back up

```bash
python tools/backup.py
```
Writes `backup/<date>/`: package lists, every settings namespace, getprop and
`projector-props.txt` (keystone, zoom, focus, position, keystone offset). Keep it.

## 3. Install FreeLumenOS

Either the APK from the latest [release](https://github.com/Ren0X1/FreeLumenOS/releases) or build it:
```bash
python tools/build_launcher.py      # builds, installs with pm install, makes it the Home app
```
With the release APK: `adb push FreeLumenOS-vX.apk /data/local/tmp/fl.apk`, then
`adb shell pm install -r /data/local/tmp/fl.apk` (never plain `adb install`: on Android 14 it waits
for an on-screen prompt) and `adb shell cmd package set-home-activity com.ren0x.freelumenos/.HomeActivity`.

Check: `dumpsys package com.ren0x.freelumenos | grep -E "appId|versionName"` → `appId=1000`
(it runs as a system app). Press Home: FreeLumenOS opens. On its first start it, by itself:
- disables **only MagCubic's home screen component** (Android starts the launcher before the user
  storage is unlocked and then only accepts system-partition launchers; without this MagCubic comes
  back at every boot),
- points the firmware's remote-button properties at itself (`persist.sys.homePackage`,
  `initPackage`, `bt_class`, `wifi_class`, `manualkeystone_*`, `settings_*`, `power_*`: the
  power button then opens FreeLumenOS's power menu with Standby, not the stock dialog),
- turns on Wireless debugging on the fixed port 5555 (`persist.adb.tcp.port`), and does it again
  after every reboot. From now on ADB comes back by itself; the opener is no longer needed:
  `adb shell pm uninstall com.lucca.hy300adb`.

## 4. Remove the Chinese system

```bash
python tools/debloat.py -f profiles/magcubic-h713.txt
python tools/debloat.py --retire-magcubic com.htc.magcubicos
```
The profile disables `com.htc.htcotaupdate` (Chinese OTA, also started by the framework itself),
`com.mobisystems.office`, `com.tcl.browser` and `com.android.music`, plus the three stock tools
FreeLumenOS replaces with its own: the AppStore `com.htc.storeos` (→ **Upload APK**, a QR the phone
scans to send an APK), `com.htc.clearmemory` (→ **Free up memory**) and the HiFileManager
`com.hisilicon.explorer` (→ **Files**, internal storage and USB sticks). Ask me first whether I want
to keep OfficeSuite, the browser or the music player; keep Google voice search and screen
mirroring unless I say otherwise.
MagCubic goes last: it runs **Baidu Mobile Statistics** on every start and its app store sends the
network **MAC address** as a device ID. Its APK stays on the read-only `/product` partition, where
FreeLumenOS loads the Allwinner hardware SDK from, so disabling it does not break any projector control.
Everything is `pm disable-user` and logged in `debloat/disabled.txt`; `python tools/restore.py` undoes it.

## 5. Reboot and verify

Wait 15 s, `python tools/tv.py reboot`, reconnect (`adb connect <ip>:5555`; it comes back by itself
in ~30 s). Then check:
- `logcat -d | grep "START u0.*HOME"`: Android's `FallbackHome` for a moment, then
  `com.ren0x.freelumenos/.HomeActivity` a few seconds later.
- `pm list packages -d` still lists every disabled package (this firmware does not re-enable them).
- `projector-props.txt` values unchanged (`getprop persist.sys.zoom_value`, `tpryauto`,
  `panelvalue`, `keystone_offset`).
- `python tools/selftest.py`: drives FreeLumenOS with key presses and checks 24 things, putting
  every value back. All must be OK.
- The remote's **settings button** (keycode 176) opens FreeLumenOS's Settings, not MagCubic's.
- The remote's **power button** (a short press) opens FreeLumenOS's power menu; pressing it again closes it.

## 6. Hand over

Tell me: the projector boots into FreeLumenOS; the language is in **Settings → FreeLumenOS
language** (English, Español, Deutsch, Français; the choice is kept); holding OK on an app
adds it to, moves it in or removes it from **Your apps**, or uninstalls it; it updates itself from GitHub
(**Settings → Check for updates**); `tools/checklist_server.py` opens a local panel with the manual
checks (HDMI with a source plugged in, USB drive, screen mirroring from a phone, sleep timer notice,
the remote's focus button) for me to tick.

## Undo (only if I ask)

```bash
python tools/restore.py                    # re-enable every package in debloat/disabled.txt
python tools/restore.py --stock-launcher   # FreeLumenOS gives MagCubic back its home screen and the remote's buttons
adb shell pm uninstall com.ren0x.freelumenos
```
The ADB shell cannot re-enable a system app's component; `--stock-launcher` opens
`com.ren0x.freelumenos/.RestoreStockActivity`, which does it (only the ADB shell may open it).
`freelumenos-setup.bat restore <ip>` / `./freelumenos-setup.sh restore <ip>` do the same.

## Known facts about this firmware (don't re-investigate)

- `goToSleep` is ignored: FreeLumenOS's Standby switches the **lamp** off with
  `PrjScreen.set_led_power(3, 0)` instead.
- The HDMI port is **HDMI2** (`/oem/shortcuts.config`: `sourceList "HDMI2,USB"`).
- Autofocus, obstacle avoidance and power modes have no menu on this model (`autoFocus`,
  `intelligentObstacle`, `powerMode` are false in `/oem/shortcuts.config`), but the remote's focus
  button works (through `com.htc.closedialog`).
- SELinux runs in **permissive** mode on this firmware.
- `directBootAware` is ignored for apps in `/data`: that is why MagCubic's home component is disabled.
