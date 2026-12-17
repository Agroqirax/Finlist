#!/usr/bin/env python3
"""Lists upstream strings that may still show YouTube wording in Finlist.

A string is reported when its English text mentions YouTube, Google, channels or uploads, the shipped Android app
references it, and it is neither overridden in shared/jellyfin-string-overrides.xml nor listed in reviewed.txt.
Desktop and iOS references don't count: neither is shipped. Run it after every upstream merge, from any directory,
with only the standard library. It exits with 1 while anything is reported, and also reports reviewed entries that
no longer apply, so both lists stay current.

For each reported string, either add an override with Jellyfin wording, or add it to reviewed.txt with the reason
Finlist never shows it, or why its text is right as is.
"""

import re
import subprocess
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
CATALOG = ROOT / "shared/src/commonMain/composeResources/values/strings.xml"
OVERRIDES = ROOT / "shared/jellyfin-string-overrides.xml"
REVIEWED = Path(__file__).resolve().parent / "reviewed.txt"
SHIPPED_SOURCES = [
    "androidApp/src/main",
    "shared/src/commonMain/kotlin",
    "shared/src/androidMain",
    "shared/src/jvmSharedMain",
]
YOUTUBE_WORDING = re.compile(r"youtube|google|\byt\b|channel|premium|innertube|uploads?\b", re.IGNORECASE)
STRING = re.compile(r'<string name="([^"]+)"[^>]*>(.*?)</string>')
PLURALS = re.compile(r'<plurals name="([^"]+)"[^>]*>(.*?)</plurals>', re.DOTALL)
REFERENCE = re.compile(r"(?:\b(?:Res|R)\.(?:string|plurals)\.|@string/|generated\.resources\.)([A-Za-z0-9_]+)")


def catalog_texts():
    text = CATALOG.read_text(encoding="utf-8")
    texts = {m.group(1): m.group(2) for m in STRING.finditer(text)}
    texts.update({m.group(1): " ".join(m.group(2).split()) for m in PLURALS.finditer(text)})
    return texts


def references():
    found = {}
    grep = ["git", "-C", str(ROOT), "grep", "-n", "-E", r"(Res|R)\.(string|plurals)\.|@string/|generated\.resources\."]
    output = subprocess.run([*grep, "--", *SHIPPED_SOURCES], capture_output=True, text=True, check=False).stdout
    for line in output.splitlines():
        path = line.split(":", 1)[0]
        if "/test/" in path or "Test/" in path:
            continue
        for key in REFERENCE.findall(line):
            found.setdefault(key, set()).add(path)
    return found


def reviewed_keys():
    keys = {}
    for number, line in enumerate(REVIEWED.read_text(encoding="utf-8").splitlines(), 1):
        line = line.strip()
        if not line or line.startswith("#"):
            continue
        key, _, reason = line.partition(" ")
        if not reason.strip():
            sys.exit(f"{REVIEWED.name}:{number}: {key} has no reason")
        keys[key] = reason.strip()
    return keys


def main():
    texts = catalog_texts()
    refs = references()
    overridden = {key for key, _ in STRING.findall(OVERRIDES.read_text(encoding="utf-8"))}
    reviewed = reviewed_keys()
    suspect = {key for key, text in texts.items() if YOUTUBE_WORDING.search(text) and key in refs}

    problems = 0
    for key in sorted(suspect - overridden - reviewed.keys()):
        problems += 1
        print(f"{key}: {texts[key]}")
        for path in sorted(refs[key]):
            print(f"    {path}")
    for key in sorted(reviewed.keys() & overridden):
        problems += 1
        print(f"{key}: both overridden and in {REVIEWED.name}; remove it from {REVIEWED.name}")
    for key in sorted(reviewed.keys() - suspect):
        problems += 1
        state = "gone from the catalog" if key not in texts else "no longer shipped or no longer mentions YouTube"
        print(f"{key}: in {REVIEWED.name} but {state}; remove it")
    if problems:
        print(f"\n{problems} to resolve. See the docstring at the top of {Path(__file__).name}.")
    return 1 if problems else 0


if __name__ == "__main__":
    sys.exit(main())
