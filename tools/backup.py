#!/usr/bin/env python3
"""Save the projector's state before changing anything.

  tools/backup.py        writes backup/<date-time>/

Package lists, getprop, every settings namespace, display size and density,
the apps that answer Home, the projector's own picture properties (keystone,
zoom, focus, install mode...) and a screenshot of the current home screen.
"""
import re
import sys
from datetime import datetime
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
import tv  # noqa: E402

FILES = {
    "packages-all.txt": "pm list packages -f",
    "packages-disabled.txt": "pm list packages -d",
    "packages-system.txt": "pm list packages -s",
    "packages-thirdparty.txt": "pm list packages -3",
    "getprop.txt": "getprop",
    "settings-system.txt": "settings list system",
    "settings-secure.txt": "settings list secure",
    "settings-global.txt": "settings list global",
    "display.txt": "wm size; wm density; settings get secure display_density_forced",
    "home-activities.txt": "cmd package query-activities -a android.intent.action.MAIN -c android.intent.category.HOME",
}
# Properties the stock launcher writes: keystone corners, zoom, focus, install mode...
PROJECTOR_PROPS = re.compile(r"^\[(persist\.htc\.|persist\.sys\.(zoom|vafocus|tpry|obstacle|mbrecognize|default_source|"
                             r"keystone|panelvalue|focus|usb0device|camok)|hotack\.|persist\.vendor\.overscan)")


def main():
    tv.ensure_connected()
    out = tv.ROOT / "backup" / datetime.now().strftime("%Y%m%d-%H%M")
    out.mkdir(parents=True, exist_ok=True)
    for name, cmd in FILES.items():
        # one command per call: chained shell commands can stop silently on some firmware
        parts = [c.strip() for c in cmd.split(";")]
        (out / name).write_text("\n".join(tv.shell(c) for c in parts), encoding="utf-8")
    props = [l for l in (out / "getprop.txt").read_text(encoding="utf-8").splitlines() if PROJECTOR_PROPS.match(l)]
    (out / "projector-props.txt").write_text("\n".join(props) + "\n", encoding="utf-8")
    try:
        tv.screenshot(out / "00-home.png")
    except SystemExit:
        pass
    print(f"backup saved to {out}")


if __name__ == "__main__":
    main()
