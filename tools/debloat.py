#!/usr/bin/env python3
"""Disable packages one by one (pm disable-user --user 0) and log them.

  tools/debloat.py pkg1 pkg2 ...
  tools/debloat.py -f profiles/magcubic-h713.txt      every package listed in a profile

Nothing is uninstalled: `pm disable-user` is undone by tools/restore.py or a factory reset.
Every package that ends up disabled is appended to debloat/disabled.txt.

Refuses packages that keep the projector working (see NEVER below): Android's core, the
remote, the video inputs, the keystone/focus service, the stock launcher's hardware SDK host
and FreeLumenOS itself. The stock launcher is refused too unless --retire-magcubic is given,
and only once FreeLumenOS is the Home app.
"""
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
import tv  # noqa: E402

LOG = tv.ROOT / "debloat" / "disabled.txt"
MAGCUBIC = "com.htc.magcubicos"
NEVER = {
    # Android core: without these the projector may not boot again
    "android", "com.android.systemui", "com.android.shell", "com.android.phone", "com.android.settings",
    "com.android.tv.settings", "com.android.permissioncontroller", "com.android.packageinstaller",
    "com.android.providers.settings", "com.android.providers.media", "com.android.providers.media.module",
    "com.android.providers.tv", "com.android.providers.downloads", "com.android.externalstorage",
    "com.android.modulemetadata", "android.ext.services", "android.ext.shared", "com.android.networkstack",
    "com.android.inputdevices", "com.android.keychain", "com.android.location.fused", "com.android.webview",
    "com.android.bluetooth", "com.android.wifi.resources", "com.android.documentsui",
    # things you use every day
    "com.android.vending", "com.google.android.gms", "com.google.android.gsf", "com.android.inputmethod.latin",
    # this projector: remote pairing, keystone/focus sensors, video inputs, file browser for USB
    "com.htc.htcbluetoothremotecontrol", "com.hysd.vafocus", "com.softwinner.awlivetv", "com.softwinner.awsource",
    "com.softwinner.vis", "com.softwinner.awmanager", "com.hisilicon.explorer", "com.android.nfx",
    # focus button of the remote (ManualFocusService drives the lens motor), remote reconnect,
    # overheat check: all inside com.htc.closedialog
    "com.htc.closedialog",
    # never touch factory tools, not even to disable them
    "com.softwinner.tv.factorymenu", "com.htc.hyk_test",
    # ourselves
    "com.ren0x.freelumenos",
}
NEVER_PREFIXES = ("com.android.providers.", "com.google.android.overlay.modules")


def disabled_now():
    return {l.replace("package:", "").strip() for l in tv.shell("pm list packages -d").splitlines() if l.strip()}


def refused(pkg, retire):
    if pkg in NEVER or pkg.startswith(NEVER_PREFIXES):
        return "needed for the projector to work"
    if pkg == MAGCUBIC:
        if not retire:
            return "the stock launcher goes last: use --retire-magcubic"
        home = tv.shell("cmd package resolve-activity -a android.intent.action.MAIN -c android.intent.category.HOME")
        if "com.ren0x.freelumenos" not in home:
            return "FreeLumenOS is not the Home app yet"
    return None


def main():
    tv.ensure_connected()
    LOG.parent.mkdir(exist_ok=True)
    logged = set(LOG.read_text().split()) if LOG.exists() else set()
    args = sys.argv[1:]
    retire = "--retire-magcubic" in args
    args = [a for a in args if a != "--retire-magcubic"]
    if args[:1] == ["-f"]:
        lines = Path(args[1]).read_text(encoding="utf-8").splitlines()
        args = [l.split("#")[0].strip() for l in lines if l.split("#")[0].strip()]
    for pkg in args:
        why = refused(pkg, retire)
        if why:
            print(f"SKIP {pkg}  ({why})")
            continue
        # one pm call per shell invocation: chained commands can stop silently
        out = tv.shell(f"pm disable-user --user 0 {pkg}").strip()
        ok = pkg in disabled_now()  # trust the package list, not the exit code
        print(f"{'OK  ' if ok else 'FAIL'} {pkg}  {out}")
        if ok and pkg not in logged:
            with LOG.open("a") as f:
                f.write(pkg + "\n")
            logged.add(pkg)
    print("Wait ~15 s before rebooting: Android writes package state to disk about 10 s after a change.")


if __name__ == "__main__":
    main()
