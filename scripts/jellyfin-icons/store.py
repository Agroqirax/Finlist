"""The Play Store and F-Droid icon and the Android TV banner: a white glyph on black. The glyph's placement in each is
fitted on upstream's image, then the new glyph is drawn in the same place."""

import itertools
import subprocess

import numpy as np

from glyph import NEW, OLD, WIDTH, fmt, read_image

STORE = "assets/ic_launcher-playstore.png"
FASTLANE = "fastlane/metadata/android/en-US/images/icon.png"
BANNER = "androidApp/src/main/res/mipmap-xhdpi/tv_banner.png"


def draw(segs, w, h, scale, ox, oy):
    svg = (
        f'<svg xmlns="http://www.w3.org/2000/svg" width="{w}" height="{h}" viewBox="0 0 {w} {h}">'
        f'<rect width="{w}" height="{h}" fill="#000"/>'
        f'<path d="{fmt(segs, scale, ox, oy, digits=4)}" fill="none" stroke="#fff" '
        f'stroke-width="{WIDTH * scale}"/></svg>'
    )
    return subprocess.run(["rsvg-convert", "-"], input=svg.encode(), check=True, capture_output=True).stdout


def luminance(png, w, h):
    raw = subprocess.run(
        ["magick", "png:-", "-colorspace", "gray", "-depth", "8", "gray:-"], input=png, check=True, capture_output=True
    ).stdout
    return np.frombuffer(raw, np.uint8).reshape(h, w) / 255


def fit(target, start):
    h, w = target.shape

    def err(p):
        return ((luminance(draw(OLD, w, h, *p), w, h) - target) ** 2).sum()

    params, best = list(start), err(start)
    for step in (2.0, 1.0, 0.5, 0.25, 0.1):
        improved = True
        while improved:
            improved = False
            for i, sign in itertools.product(range(3), (-1, 1)):
                trial = list(params)
                trial[i] += sign * step * (0.05 if i == 0 else 1)
                e = err(trial)
                if e < best - 1e-9:
                    params, best, improved = trial, e, True
    return params, np.sqrt(best / target.size)


# Bare PNGs like upstream's: no timestamps or colour metadata, so a rerun on the same artwork changes nothing.
BARE = ["-strip", "-define", "png:exclude-chunks=date,time,bKGD,cHRM"]


def run(src, dest, work):
    for rel, out_args in (
        (STORE, ["-alpha", "on", "-define", "png:color-type=6", *BARE]),
        (BANNER, ["-colorspace", "gray", "-define", "png:color-type=0", *BARE]),
    ):
        img = read_image(src / rel)
        h, w = img.shape[:2]
        target = img[..., :3].mean(-1)
        if rel == BANNER:
            # Start from a glyph of the right size centred on the bright pixels.
            ys, xs = np.nonzero(target > 0.5)
            scale = (ys.max() - ys.min()) / 30.5
            start = (scale, xs.mean() - 15.5 * scale, ys.mean() - 16.5 * scale)
        else:
            start = (10.7, 96.15, 82.1)
        params, rms = fit(target, start)
        print(f"store: {rel} placement {tuple(round(float(v), 3) for v in params)}, fit rms {rms:.4f}", flush=True)
        subprocess.run(["magick", "png:-", *out_args, str(dest / rel)], input=draw(NEW, w, h, *params), check=True)
    (dest / FASTLANE).write_bytes((dest / STORE).read_bytes())
