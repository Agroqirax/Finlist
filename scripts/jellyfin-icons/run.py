#!/usr/bin/env python3
"""Redraw Finlist's icons from upstream Metrolist's artwork.

Finlist's glyph is Metrolist's note with a Jellyfin-style triangle head. This reads upstream's icon files from git,
converts each to the new glyph and writes the results into the working tree:

  vectors      launcher, monochrome and notification glyphs, stroked colour alternates, Aurum, Zenith, desktop logo.svg
  sources      Gradient and Train source SVGs, their WebPs and Train's monochrome vector
  variants     the raster-only alternates: Arctic Haze, Haze Dark, Static, Lavender Leap, Leap Dark, the Pride icons
  metromallow  the 3D marshmallow, rendered again around the new glyph
  desktop      desktop logo.png, logo_dark.png, logo.ico, logo.icns and the shared logo.png
  store        Play Store and F-Droid icon, Android TV banner
  preview      build/jellyfin-icons/launchers.png: every launcher icon, upstream's beside Finlist's

Usage: python3 scripts/jellyfin-icons/run.py [--ref REF] [STEP ...]

REF is the upstream commit whose artwork is converted. It defaults to the upstream artwork last merged (the merge base
of HEAD and upstream/main), or while a merge is in progress to the upstream side being merged, so during or after a
merge of upstream run it without arguments. With no STEP every step runs.

Needs python3 with numpy, rsvg-convert (librsvg) and ImageMagick 7 (magick). A full run takes about six minutes on one
core. The raster steps fit each variant's style on upstream's glyph and print how closely the fit rebuilds upstream's
image; build/jellyfin-icons/check/ shows upstream's image, the rebuild and the result side by side. Look at those and
at the launcher sheet before committing.
"""

import argparse
import io
import shutil
import subprocess
import sys
import tarfile
import tempfile
from pathlib import Path

import desktop
import metromallow
import preview
import sources
import store
import variants
import vectors

ROOT = Path(__file__).resolve().parents[2]
STEPS = {
    "vectors": vectors.run,
    "sources": sources.run,
    "variants": variants.run,
    "metromallow": metromallow.run,
    "desktop": desktop.run,
    "store": store.run,
    "preview": preview.run,
}
# Upstream files the steps read: the originals they convert, and what the preview draws upstream's icons from.
INPUTS = [
    "androidApp/src/main/res/drawable",
    "androidApp/src/main/res/drawable-nodpi",
    "androidApp/src/main/res/mipmap-anydpi-v26",
    "androidApp/src/main/res/mipmap-xhdpi/tv_banner.png",
    "androidApp/src/main/res/values/colors.xml",
    "assets/app-icons",
    "assets/ic_launcher-playstore.png",
    "desktopApp/src/desktopMain/resources/logo.icns",
]


def git(*args, binary=False):
    result = subprocess.run(["git", "-C", str(ROOT), *args], check=True, capture_output=True, text=not binary)
    return result.stdout if binary else result.stdout.strip()


def main():
    parser = argparse.ArgumentParser(description=__doc__.split("\n\n")[0])
    parser.add_argument("--ref", help="upstream commit to convert (default: merge base of HEAD and upstream/main)")
    parser.add_argument("steps", nargs="*", metavar="STEP", help=", ".join(STEPS))
    args = parser.parse_args()
    unknown = [step for step in args.steps if step not in STEPS]
    if unknown:
        parser.error(f"unknown step: {', '.join(unknown)}")

    missing = [tool for tool in ("rsvg-convert", "magick") if shutil.which(tool) is None]
    if missing:
        sys.exit(f"missing tools: {', '.join(missing)}")
    if args.ref:
        ref = git("rev-parse", "--verify", f"{args.ref}^{{commit}}")
    else:
        # During a merge, the upstream side being merged in; otherwise the upstream commit last merged.
        merging = subprocess.run(
            ["git", "-C", str(ROOT), "rev-parse", "-q", "--verify", "MERGE_HEAD"], capture_output=True
        )
        try:
            ref = git("merge-base", "MERGE_HEAD" if merging.returncode == 0 else "HEAD", "upstream/main")
        except subprocess.CalledProcessError:
            sys.exit("no upstream/main to compare with: fetch the upstream remote or pass --ref")
    print(f"converting upstream's artwork at {ref[:12]}")

    work = ROOT / "build/jellyfin-icons"
    work.mkdir(parents=True, exist_ok=True)
    with tempfile.TemporaryDirectory() as tmp:
        src = Path(tmp)
        archive = git("archive", "--format=tar", ref, "--", *INPUTS, binary=True)
        with tarfile.open(fileobj=io.BytesIO(archive)) as tar:
            tar.extractall(src, filter="data")
        for name in args.steps or STEPS:
            STEPS[name](src, ROOT, work)


if __name__ == "__main__":
    main()
