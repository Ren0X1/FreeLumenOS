#!/usr/bin/env python3
"""Build the FreeLumenOS launcher without Gradle and install it on the projector.

  tools/build_launcher.py            build + install + make it the default Home
  tools/build_launcher.py --build    build only (launcher/build/freelumenos.apk)

Needs a JDK (17+), an Android SDK with a platform >= 33 and build-tools
(ANDROID_HOME / ANDROID_SDK_ROOT, or android-sdk/ in the repo), and the platform
key in keys/ (`python tools/setup.py` downloads all of it).

The APK is signed with the public AOSP platform key and declares
android.uid.system: on these projectors that makes it a system app, the same
as the stock launcher, so it can change keystone, zoom, focus and the rest.
The version shown on screen comes from the VERSION file.
"""
import os
import re
import shutil
import subprocess
import sys
import zipfile
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
import tv  # noqa: E402

ROOT = tv.ROOT
SRC = ROOT / "launcher"
OUT = SRC / "build"
KEYS = ROOT / "keys"
EXE = ".exe" if os.name == "nt" else ""
BAT = ".bat" if os.name == "nt" else ""
PKG = "com.ren0x.freelumenos"
HOME = f"{PKG}/.HomeActivity"


def find_sdk():
    for cand in (os.environ.get("ANDROID_HOME"), os.environ.get("ANDROID_SDK_ROOT"), ROOT / "android-sdk"):
        if cand and Path(cand).is_dir():
            return Path(cand)
    sys.exit("Android SDK not found: run `python tools/setup.py` or set ANDROID_HOME.")


def newest(folder, pattern, minimum=0):
    best = None
    for d in folder.glob("*"):
        m = re.match(pattern, d.name)
        if m and d.is_dir():
            key = tuple(int(x) for x in m.groups())
            if key[0] >= minimum and (best is None or key > best[0]):
                best = (key, d)
    if not best:
        sys.exit(f"Nothing matching {pattern} in {folder}: run `python tools/setup.py`.")
    return best[1]


SDK = find_sdk()
BT = newest(SDK / "build-tools", r"(\d+)\.(\d+)\.(\d+)$", 30)
JAR = newest(SDK / "platforms", r"android-(\d+)$", 33) / "android.jar"


def jdk_tool(name):
    found = shutil.which(name)
    if found:
        return found
    home = os.environ.get("JAVA_HOME")
    if not home:
        r = subprocess.run(["java", "-XshowSettings:properties", "-version"], capture_output=True, text=True)
        for line in r.stderr.splitlines():
            if "java.home" in line:
                home = line.split("=", 1)[1].strip()
    return str(Path(home) / "bin" / (name + EXE)) if home else name


def run(*cmd):
    r = subprocess.run([str(c) for c in cmd], capture_output=True, text=True)
    if r.returncode != 0:
        sys.exit(f"FAILED: {' '.join(map(str, cmd))}\n{r.stdout}{r.stderr}")
    return r.stdout


def version():
    name = (ROOT / "VERSION").read_text(encoding="utf-8").strip() or "0.0.0.f0"
    # versionCode must grow with every release: 1.2.3.f4 -> 1 02 03 04
    nums = [int(x) for x in re.findall(r"\d+", name)][:4] + [0, 0, 0, 0]
    code = nums[0] * 1_000_000 + nums[1] * 10_000 + nums[2] * 100 + nums[3]
    return name, max(code, 1)


def build():
    import check_strings  # every language must have every text, or the build stops here
    problems = check_strings.check()[0]
    if problems:
        sys.exit("Missing or broken translations:\n" + "\n".join(problems))
    for k in ("platform.pk8", "platform.x509.pem"):
        if not (KEYS / k).exists():
            sys.exit(f"keys/{k} missing: run `python tools/setup.py --keys`.")
    shutil.rmtree(OUT, ignore_errors=True)
    (OUT / "gen").mkdir(parents=True)
    (OUT / "classes").mkdir()
    name, code = version()
    run(BT / f"aapt2{EXE}", "compile", "--dir", SRC / "res", "-o", OUT / "res.zip")
    run(BT / f"aapt2{EXE}", "link", "-I", JAR, "--manifest", SRC / "AndroidManifest.xml",
        "--version-name", name, "--version-code", str(code),
        "-A", SRC / "assets", "--java", OUT / "gen", "-o", OUT / "unsigned.apk", OUT / "res.zip")
    sources = [str(p) for p in (SRC / "src").rglob("*.java")] + [str(p) for p in (OUT / "gen").rglob("*.java")]
    run(jdk_tool("javac"), "-source", "11", "-target", "11", "-nowarn", "-Xlint:-options", "-encoding", "UTF-8",
        "-classpath", JAR, "-d", OUT / "classes", *sources)
    classes = [str(p) for p in (OUT / "classes").rglob("*.class")]
    run(BT / f"d8{BAT}", "--release", "--min-api", "26", "--lib", JAR, "--output", OUT, *classes)
    with zipfile.ZipFile(OUT / "unsigned.apk", "a") as z:
        z.write(OUT / "classes.dex", "classes.dex")
    run(BT / f"zipalign{EXE}", "-f", "-p", "4", OUT / "unsigned.apk", OUT / "aligned.apk")
    apk = OUT / "freelumenos.apk"
    run(BT / f"apksigner{BAT}", "sign", "--key", KEYS / "platform.pk8", "--cert", KEYS / "platform.x509.pem",
        "--out", apk, OUT / "aligned.apk")
    print(f"built {apk} v{name} ({apk.stat().st_size // 1024} KB)")
    return apk


def install(apk):
    tv.ensure_connected()
    # push + pm install: adb install can hang waiting for an on-screen prompt on Android 14
    tv.adb("push", str(apk), "/data/local/tmp/freelumenos.apk", check=True)
    out = tv.shell("pm install -r /data/local/tmp/freelumenos.apk").strip()
    tv.shell("rm /data/local/tmp/freelumenos.apk")
    print("install:", out)
    if "Success" not in out:
        sys.exit(1)
    m = re.search(r"(?:appId|userId)=(\d+)", tv.shell(f"dumpsys package {PKG}"))
    print("runs as uid:", m.group(1) if m else "?", "(1000 = system app)")
    # The stock launcher stays installed and enabled as a fallback; we only take the Home role.
    print("set-home:", tv.shell(f"cmd package set-home-activity {HOME}").strip())
    tv.shell("am force-stop " + PKG)
    tv.shell("input keyevent KEYCODE_HOME")


if __name__ == "__main__":
    apk = build()
    if "--build" not in sys.argv:
        install(apk)
