#!/usr/bin/env python3
"""Small ADB helper for the projector.

  tools/tv.py 'shell command'            run a shell command on the projector
  tools/tv.py --key DPAD_DOWN [...]      inject remote key presses
  tools/tv.py --screenshot shots/x.png   capture the screen and pull the PNG

The address comes from PROJECTOR_HOST / PROJECTOR_PORT, or from "host" /
"port" in local.json at the repo root (see local.example.json).
These projectors only offer Wireless debugging: pair once with
`platform-tools/adb pair <ip>:<pairing port> <code>` (README, step 1).
"""
import json
import os
import shutil
import subprocess
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent


def local_config():
    f = ROOT / "local.json"
    if f.exists():
        return json.loads(f.read_text(encoding="utf-8"))
    return {}


def find_adb():
    bundled = ROOT / "platform-tools" / ("adb.exe" if os.name == "nt" else "adb")
    if bundled.exists():
        return str(bundled)
    return shutil.which("adb") or "adb"


ADB = find_adb()
_cfg = local_config()
HOST = os.environ.get("PROJECTOR_HOST") or _cfg.get("host", "")
PORT = os.environ.get("PROJECTOR_PORT") or str(_cfg.get("port", 5555))
SERIAL = f"{HOST}:{PORT}"


def adb(*args, check=False):
    # utf-8 explícito: en Windows la consola usa cp1252 y la salida del proyector trae chino
    return subprocess.run([ADB, "-s", SERIAL, *args], capture_output=True, text=True,
                          encoding="utf-8", errors="replace", check=check)


def ensure_connected():
    if not HOST:
        sys.exit("No projector address: set PROJECTOR_HOST or put \"host\" in local.json (copy local.example.json).")
    out = subprocess.run([ADB, "devices"], capture_output=True, text=True).stdout
    if f"{SERIAL}\tdevice" not in out:
        r = subprocess.run([ADB, "connect", SERIAL], capture_output=True, text=True)
        if "connected" not in r.stdout:
            sys.exit(f"Cannot reach {SERIAL}: {r.stdout.strip()}\n"
                     "Is Wireless debugging on? It switches off whenever the projector's Wi-Fi drops.")


def shell(cmd):
    r = adb("shell", cmd)
    return r.stdout + r.stderr


def prop(name):
    return shell(f"getprop {name}").strip()


def screenshot(dest):
    dest = Path(dest)
    dest.parent.mkdir(parents=True, exist_ok=True)
    with open(dest, "wb") as f:
        subprocess.run([ADB, "-s", SERIAL, "exec-out", "screencap", "-p"], stdout=f)
    if dest.stat().st_size == 0:
        print("screenshot is empty: HDMI and DRM video cannot be captured; "
              "check `dumpsys activity activities | grep topResumedActivity` instead")
        sys.exit(1)
    print(dest)


def main():
    ensure_connected()
    args = sys.argv[1:]
    if not args:
        print(__doc__)
        return
    if args[0] == "--screenshot":
        screenshot(args[1] if len(args) > 1 else "shots/shot.png")
    elif args[0] == "--key":
        for k in args[1:]:
            shell(f"input keyevent KEYCODE_{k}" if not k.isdigit() else f"input keyevent {k}")
    else:
        sys.stdout.write(shell(" ".join(args)))


if __name__ == "__main__":
    main()
