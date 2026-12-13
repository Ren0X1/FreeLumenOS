#!/usr/bin/env python3
"""Re-enable what tools/debloat.py disabled.

  tools/restore.py              re-enable everything in debloat/disabled.txt
  tools/restore.py pkg1 ...     re-enable only these packages
  tools/restore.py --stock-launcher   give Home and the remote's special buttons back to MagCubic

If the stock launcher was disabled it is enabled again and made the Home app.
"""
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
import tv  # noqa: E402

LOG = tv.ROOT / "debloat" / "disabled.txt"
STOCK_HOME = "com.htc.magcubicos/.activity.MainActivity"
_S = "com.htc.magcubicos.activity.settings."
STOCK_PROPS = {   # values on the projector as shipped (backup/<date>/getprop.txt)
    "persist.sys.homePackage": "com.htc.magcubicos",
    "persist.sys.initPackage": "com.htc.magcubicos",
    "persist.sys.initActivity": _S + "InitAngleActivity",
    "persist.sys.bt_class": _S + "BluetoothActivity",
    "persist.sys.wifi_class": _S + "WifiActivity",
    "persist.sys.manualkeystone_package": "com.htc.magcubicos",
    "persist.sys.manualkeystone_class": _S + "CorrectionActivity",
    "persist.sys.settings_package": "com.htc.magcubicos",
    "persist.sys.settings_class": _S + "MainSettingActivity",
    "persist.sys.power_package": "com.htc.closedialog",
    "persist.sys.power_class": "com.htc.closedialog.WeiMiMainActivity",
    "persist.sys.usb0device": "1",   # USB port back to device mode (FreeLumenOS sets host)
}


def main():
    tv.ensure_connected()
    args = [a for a in sys.argv[1:] if not a.startswith("--")]
    pkgs = args or (LOG.read_text().split() if LOG.exists() else [])
    for pkg in pkgs:
        out = tv.shell(f"pm enable --user 0 {pkg}").strip()
        print(f"{pkg}  {out}")
    if "com.htc.magcubicos" in pkgs:
        print("set-home:", tv.shell(f"cmd package set-home-activity {STOCK_HOME}").strip())
    if "--stock-launcher" in sys.argv:
        # FreeLumenOS gives back MagCubic's home component and the firmware properties itself:
        # the ADB shell cannot re-enable a system app's component (RestoreStockActivity).
        tv.shell("pm enable --user 0 com.htc.magcubicos")
        out = tv.shell("am start -W -n com.ren0x.freelumenos/.RestoreStockActivity")
        if "Error" in out:
            # FreeLumenOS already uninstalled: at least the properties
            for key, value in STOCK_PROPS.items():
                tv.shell(f"setprop {key} {value}")
        print("set-home:", tv.shell(f"cmd package set-home-activity {STOCK_HOME}").strip())
        print("MagCubic is the launcher again. Uninstall FreeLumenOS with: python tools/tv.py pm uninstall com.ren0x.freelumenos")
        return
    if not args:
        LOG.write_text("")
        print("All packages re-enabled. Reboot the projector: python tools/tv.py reboot")


if __name__ == "__main__":
    main()
