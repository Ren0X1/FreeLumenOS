#!/usr/bin/env bash
# FreeLumenOS setup for Linux and macOS.
#
#   ./freelumenos-setup.sh [projector-ip]            install / finish setup
#   ./freelumenos-setup.sh restore [projector-ip]    back to the stock system (MagCubic)
#
# Install the FreeLumenOS APK on the projector first (its "Upload APK from phone" page), or leave
# FreeLumenOS-v*.apk next to this script and it is installed over ADB. Then this script:
# backs up the projector, makes FreeLumenOS the home screen, disables the stock Chinese system
# (MagCubic launcher with Baidu statistics, Chinese OTA updater, OfficeSuite, BrowseHere, Music),
# reboots and checks everything. Nothing is uninstalled: "restore" puts it all back.
# Tested on the Allwinner H713 MagCubic projector (Android 14). Same steps as PROMPT.md.
set -u
cd "$(dirname "$0")"

FL=com.ren0x.freelumenos
STOCK=com.htc.magcubicos
DEBLOAT="com.htc.htcotaupdate com.mobisystems.office com.tcl.browser com.android.music com.htc.storeos com.htc.clearmemory com.hisilicon.explorer"

MODE=setup
if [ "${1:-}" = "restore" ]; then MODE=restore; shift; fi
IP="${1:-}"

say()  { printf '\n\033[1;33m==> %s\033[0m\n' "$*"; }
ok()   { printf '    \033[32mOK\033[0m  %s\n' "$*"; }
bad()  { printf '    \033[31m!!\033[0m  %s\n' "$*"; }
die()  { bad "$*"; exit 1; }
ask()  { local a; read -r -p "    $1 [y/N] " a; [ "$a" = "y" ] || [ "$a" = "Y" ]; }

# ------------------------------------------------------------------ adb
say "Looking for adb"
if [ -n "${ADB:-}" ]; then :     # ADB=/path/to/adb ./freelumenos-setup.sh  to use your own
elif [ -x ./platform-tools/adb ]; then ADB=./platform-tools/adb
elif command -v adb >/dev/null 2>&1; then ADB=adb
else
  case "$(uname -s)" in Darwin) OS=darwin ;; *) OS=linux ;; esac
  echo "    downloading Google's platform-tools for $OS…"
  curl -fsSL -o platform-tools.zip "https://dl.google.com/android/repository/platform-tools-latest-$OS.zip" || die "download failed"
  unzip -qo platform-tools.zip && rm -f platform-tools.zip
  ADB=./platform-tools/adb
fi
ok "$ADB"

# ------------------------------------------------------------------ connect
[ -n "$IP" ] || read -r -p "    Projector IP address (Settings → Network on the projector): " IP
[ -n "$IP" ] || die "no IP"
SERIAL="$IP:5555"
connected() { [ "$("$ADB" -s "$SERIAL" get-state 2>/dev/null)" = "device" ]; }

say "Connecting to $SERIAL"
"$ADB" connect "$SERIAL" >/dev/null 2>&1
if ! connected; then
  echo "    Not connected yet. Pair this computer once:"
  echo "      - FreeLumenOS installed: Settings → Pair a computer"
  echo "      - not yet: open HY300 ADB Opener on the projector, then Developer options → Wireless debugging"
  echo "    → 'Pair device with pairing code' shows an IP:port and a 6-digit code."
  read -r -p "    Pairing IP:port: " PAIR
  read -r -p "    Pairing code: " CODE
  "$ADB" pair "$PAIR" "$CODE" || die "pairing failed"
  "$ADB" connect "$SERIAL" >/dev/null 2>&1
  if ! connected; then
    # before FreeLumenOS fixes the port, Wireless debugging uses a random one
    PORT=$("$ADB" mdns services 2>/dev/null | grep -m1 "_adb-tls-connect" | grep -oE "[0-9.]+:[0-9]+" | cut -d: -f2)
    [ -n "$PORT" ] || read -r -p "    Connect port (Wireless debugging screen, 'IP address & Port'): " PORT
    SERIAL="$IP:$PORT"
    "$ADB" connect "$SERIAL" >/dev/null 2>&1
  fi
  connected || die "cannot connect to the projector"
fi
ok "connected to $SERIAL"
S() { "$ADB" -s "$SERIAL" shell "$@" 2>/dev/null | tr -d '\r'; }

disabled() { S pm list packages -d | grep -qx "package:$1"; }

# ------------------------------------------------------------------ restore
if [ "$MODE" = "restore" ]; then
  say "Back to the stock system"
  for p in $STOCK $DEBLOAT; do
    S pm enable --user 0 "$p" >/dev/null
    disabled "$p" && bad "$p still disabled" || ok "enabled $p"
  done
  if S pm path "$FL" | grep -q package:; then
    S am start -W -n "$FL/.RestoreStockActivity" >/dev/null
    ok "FreeLumenOS gave back MagCubic's home screen and the remote's buttons"
  fi
  S cmd package set-home-activity "$STOCK/.activity.MainActivity" >/dev/null
  if ask "Uninstall FreeLumenOS too?"; then S pm uninstall "$FL" >/dev/null && ok "FreeLumenOS uninstalled"; fi
  ask "Reboot now?" && S reboot
  say "Done: the projector is back to MagCubic OS."
  exit 0
fi

# ------------------------------------------------------------------ check the projector
say "Checking the projector"
PLATFORM=$(S getprop ro.board.platform); SDK=$(S getprop ro.build.version.sdk)
echo "    platform=$PLATFORM  android-sdk=$SDK  model=$(S getprop ro.product.model)"
if [ "$PLATFORM" != "hermes" ] || [ "$SDK" != "34" ] || ! S pm path "$STOCK" | grep -q package:; then
  bad "This is not the projector FreeLumenOS was tested on (Allwinner H713 with MagCubic OS, Android 14)."
  ask "Continue anyway?" || exit 1
else
  ok "Allwinner H713 with MagCubic OS, Android 14"
fi

# ------------------------------------------------------------------ FreeLumenOS installed?
say "FreeLumenOS"
if ! S pm path "$FL" | grep -q package:; then
  APK=$(ls -1 FreeLumenOS-v*.apk 2>/dev/null | sort -V | tail -1)
  [ -n "$APK" ] || die "FreeLumenOS is not installed. Install the APK on the projector, or put FreeLumenOS-v*.apk next to this script."
  echo "    installing $APK…"
  "$ADB" -s "$SERIAL" push "$APK" /data/local/tmp/freelumenos.apk >/dev/null || die "push failed"
  OUT=$(S pm install -r /data/local/tmp/freelumenos.apk); S rm -f /data/local/tmp/freelumenos.apk
  echo "$OUT" | grep -q Success || die "install failed: $OUT (INSTALL_FAILED_SHARED_USER_INCOMPATIBLE = this firmware is not signed with the AOSP test key)"
fi
S dumpsys package "$FL" | grep -q "appId=1000" || die "FreeLumenOS is installed but not running as a system app"
ok "FreeLumenOS $(S dumpsys package "$FL" | grep -m1 -oE 'versionName=[^ ]+' | cut -d= -f2), system app"

# ------------------------------------------------------------------ backup
BK="backup-$(date +%Y%m%d-%H%M)"
say "Backing up to $BK/"
mkdir -p "$BK"
S getprop > "$BK/getprop.txt"
S pm list packages -f > "$BK/packages-all.txt"
S pm list packages -d > "$BK/packages-disabled.txt"
for ns in global secure system; do S settings list "$ns" > "$BK/settings-$ns.txt"; done
grep -E "persist\.(htc\.|sys\.(zoom|tpry|keystone|panelvalue|vafocus))" "$BK/getprop.txt" > "$BK/projector-props.txt"
ok "$(wc -l < "$BK/getprop.txt") properties, $(wc -l < "$BK/packages-all.txt") packages"

# ------------------------------------------------------------------ home screen
say "Making FreeLumenOS the home screen"
S cmd package set-home-activity "$FL/.HomeActivity" >/dev/null
S am start -W -n "$FL/.RestoreStockActivity" --ez claim true >/dev/null   # takes over the firmware's launcher settings
S am start -W -a android.intent.action.MAIN -c android.intent.category.HOME -n "$FL/.HomeActivity" >/dev/null
sleep 3
S cmd package resolve-activity --brief -a android.intent.action.MAIN -c android.intent.category.HOME | grep -q "$FL" \
  || die "FreeLumenOS did not become the home screen"
ok "home screen, remote buttons and wireless ADB on port 5555"

# ------------------------------------------------------------------ remove the Chinese system
say "Removing the stock Chinese system"
: > "$BK/disabled-by-setup.txt"
for p in $DEBLOAT $STOCK; do
  if ! S pm path "$p" | grep -q package:; then echo "    --  $p not on this projector"; continue; fi
  S pm disable-user --user 0 "$p" >/dev/null
  if disabled "$p"; then ok "disabled $p"; echo "$p" >> "$BK/disabled-by-setup.txt"; else bad "could not disable $p"; fi
done

# ------------------------------------------------------------------ reboot and verify
say "Rebooting (Android saves package state ~10 s after a change)"
sleep 15
S reboot
"$ADB" disconnect "$SERIAL" >/dev/null 2>&1
sleep 25
SERIAL="$IP:5555"
for _ in $(seq 1 30); do "$ADB" connect "$SERIAL" >/dev/null 2>&1; connected && break; sleep 4; done
connected || die "the projector did not come back on $SERIAL; check it boots into FreeLumenOS and run this script again"
sleep 15
TOP=$(S dumpsys activity activities | grep -m1 topResumedActivity)
echo "$TOP" | grep -q "$FL" && ok "boots into FreeLumenOS" || bad "on screen after boot: $TOP"
for p in $(cat "$BK/disabled-by-setup.txt"); do disabled "$p" || bad "$p came back after the reboot"; done
ok "the stock system stays disabled"

say "Done. FreeLumenOS is installed and the Chinese system is gone."
echo "    Language: Settings → FreeLumenOS language. Updates install by themselves from GitHub."
echo "    Undo everything: ./freelumenos-setup.sh restore $IP"
