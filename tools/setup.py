#!/usr/bin/env python3
"""Download what this repo needs into the repo folder (Windows, macOS, Linux).

  tools/setup.py           adb + Android SDK + platform key
  tools/setup.py --keys    only the platform key (used by CI)

- platform-tools/  adb, from Google
- android-sdk/     command-line tools + platforms;android-35 + build-tools;35.0.0
                   (skipped when ANDROID_HOME already points at an SDK)
- keys/            the public AOSP platform test key, from android.googlesource.com.
                   These projectors' firmware is signed with it, so an APK signed
                   with it can run as a system app. The certificate is checked
                   against the fingerprint below before it is used.

A JDK 17+ must be installed separately (java on PATH or JAVA_HOME).
"""
import base64
import hashlib
import os
import platform
import shutil
import stat
import subprocess
import sys
import time
import urllib.request
import zipfile
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
OS = {"Windows": "windows", "Darwin": "darwin", "Linux": "linux"}[platform.system()]
CMDLINE = {"windows": "win", "darwin": "mac", "linux": "linux"}[OS]
BASE = "https://dl.google.com/android/repository/"
PLATFORM_TOOLS = f"{BASE}platform-tools-latest-{OS}.zip"
CMDLINE_TOOLS = f"{BASE}commandlinetools-{CMDLINE}-13114758_latest.zip"
PACKAGES = ["platforms;android-35", "build-tools;35.0.0"]
KEY_URL = "https://android.googlesource.com/platform/build/+/refs/heads/main/target/product/security/{}?format=TEXT"
# SHA-256 of the AOSP platform certificate, as printed by `apksigner verify --print-certs`
# for the projector's own framework-res.apk.
PLATFORM_CERT_SHA256 = "c8a2e9bccf597c2fb6dc66bee293fc13f2fc47ec77bc6b2b0d52c11f51192ab8"


def fetch_zip(url, dest):
    tmp = ROOT / "download.zip"
    print("downloading", url)
    urllib.request.urlretrieve(url, tmp)
    with zipfile.ZipFile(tmp) as z:
        z.extractall(dest)
        # zipfile drops the executable bit
        for info in z.infolist():
            mode = info.external_attr >> 16
            if mode & stat.S_IXUSR:
                p = Path(dest) / info.filename
                p.chmod(p.stat().st_mode | stat.S_IXUSR | stat.S_IXGRP | stat.S_IXOTH)
    tmp.unlink()


def pem_to_der(pem):
    body = "".join(l for l in pem.splitlines() if l and not l.startswith("-----"))
    return base64.b64decode(body)


def fetch_keys():
    keys = ROOT / "keys"
    keys.mkdir(exist_ok=True)
    for name in ("platform.x509.pem", "platform.pk8"):
        dest = keys / name
        if not dest.exists():
            print("downloading", name)
            # android.googlesource.com answers 503 now and then (seen in CI): retry with backoff
            for attempt in range(5):
                try:
                    with urllib.request.urlopen(KEY_URL.format(name), timeout=30) as r:
                        dest.write_bytes(base64.b64decode(r.read()))
                    break
                except OSError as e:
                    if attempt == 4:
                        raise
                    wait = 10 * (attempt + 1)
                    print(f"  {e}; retrying in {wait}s")
                    time.sleep(wait)
    der = pem_to_der((keys / "platform.x509.pem").read_text())
    digest = hashlib.sha256(der).hexdigest()
    if digest != PLATFORM_CERT_SHA256:
        sys.exit(f"keys/platform.x509.pem has fingerprint {digest}, expected {PLATFORM_CERT_SHA256}. "
                 "Delete keys/ and run again.")
    print("platform key: ok (", digest[:16], "...)")


def main():
    fetch_keys()
    if "--keys" in sys.argv:
        return

    if not (ROOT / "platform-tools").exists():
        fetch_zip(PLATFORM_TOOLS, ROOT)
    else:
        print("platform-tools: already there")

    if os.environ.get("ANDROID_HOME") and Path(os.environ["ANDROID_HOME"]).is_dir():
        print("android sdk: using ANDROID_HOME =", os.environ["ANDROID_HOME"])
    else:
        sdk = ROOT / "android-sdk"
        latest = sdk / "cmdline-tools" / "latest"
        if not latest.exists():
            fetch_zip(CMDLINE_TOOLS, sdk / "cmdline-tools")
            shutil.move(str(sdk / "cmdline-tools" / "cmdline-tools"), str(latest))
        manager = latest / "bin" / ("sdkmanager.bat" if OS == "windows" else "sdkmanager")
        print("installing", ", ".join(PACKAGES), "(accepting the SDK licences)")
        subprocess.run([str(manager), f"--sdk_root={sdk}", *PACKAGES],
                       input="y\n" * 20, text=True, check=True, shell=(OS == "windows"))

    if not shutil.which("java") and not os.environ.get("JAVA_HOME"):
        print("\n! No JDK found. Install a JDK 17+ (for example Temurin) before building.")
    print("\nDone. Next: copy local.example.json to local.json and set your projector's IP.")


if __name__ == "__main__":
    sys.exit(main())
