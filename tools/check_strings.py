#!/usr/bin/env python3
"""Check that every language has every text.

  tools/check_strings.py        exit 1 and list the problems if anything is missing

- every translatable string in values/ (English) exists in values-es, values-de, values-fr
- no language has strings English doesn't have
- format placeholders (%1$d, %2$s...) match in every language
- every R.string.x used in the Java code exists
tools/build_launcher.py runs this before building, so a missing translation fails the build.
"""
import re
import sys
import xml.etree.ElementTree as ET
from pathlib import Path

RES = Path(__file__).resolve().parent.parent / "launcher" / "res"
SRC = Path(__file__).resolve().parent.parent / "launcher" / "src"
LANGS = ["es", "de", "fr"]
PLACEHOLDER = re.compile(r"%\d+\$[sd]")


def load(folder):
    out, fixed = {}, set()
    f = RES / folder / "strings.xml"
    if not f.exists():
        return None, fixed
    for e in ET.parse(f).getroot().iter("string"):
        out[e.get("name")] = "".join(e.itertext())
        if e.get("translatable") == "false":
            fixed.add(e.get("name"))
    return out, fixed


def check():
    problems = []
    base, fixed = load("values")
    want = {k: v for k, v in base.items() if k not in fixed}
    for lang in LANGS:
        tr, _ = load(f"values-{lang}")
        if tr is None:
            problems.append(f"values-{lang}/strings.xml missing")
            continue
        for k in sorted(set(want) - set(tr)):
            problems.append(f"[{lang}] missing: {k}")
        for k in sorted(set(tr) - set(base)):
            problems.append(f"[{lang}] not in English: {k}")
        for k in sorted(set(tr) & fixed):
            problems.append(f"[{lang}] {k} is translatable=false in English, remove it here")
        for k in sorted(set(want) & set(tr)):
            if sorted(PLACEHOLDER.findall(want[k])) != sorted(PLACEHOLDER.findall(tr[k])):
                problems.append(f"[{lang}] placeholders differ in {k}: {want[k]!r} vs {tr[k]!r}")
    used = set()
    for f in SRC.rglob("*.java"):
        used |= set(re.findall(r"R\.string\.(\w+)", f.read_text(encoding="utf-8")))
    for k in sorted(used - set(base)):
        problems.append(f"code uses R.string.{k}, which does not exist")
    return problems, len(want), len(used)


if __name__ == "__main__":
    problems, n, used = check()
    if problems:
        print("\n".join(problems))
        sys.exit(1)
    print(f"strings: {n} texts in English, Spanish, German and French; {used} used in the code, all present")
