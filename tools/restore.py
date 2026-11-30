#!/usr/bin/env python3
"""Re-enable what tools/debloat.py disabled.

  tools/restore.py              re-enable everything in debloat/disabled.txt
  tools/restore.py pkg1 ...     re-enable only these packages

If the stock launcher was disabled it is enabled again and made the Home app.
"""
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
import tv  # noqa: E402

LOG = tv.ROOT / "debloat" / "disabled.txt"
STOCK_HOME = "com.htc.magcubicos/.activity.MainActivity"


def main():
    tv.ensure_connected()
    pkgs = sys.argv[1:] or (LOG.read_text().split() if LOG.exists() else [])
    for pkg in pkgs:
        out = tv.shell(f"pm enable --user 0 {pkg}").strip()
        print(f"{pkg}  {out}")
    if "com.htc.magcubicos" in pkgs:
        print("set-home:", tv.shell(f"cmd package set-home-activity {STOCK_HOME}").strip())
    if not sys.argv[1:]:
        LOG.write_text("")
        print("All packages re-enabled. Reboot the projector: python tools/tv.py reboot")


if __name__ == "__main__":
    main()
