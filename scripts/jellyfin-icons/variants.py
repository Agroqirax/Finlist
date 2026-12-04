"""The raster-only alternate icons: each one's style is fitted on upstream's glyph, checked by rebuilding upstream's
image from it, then rendered on the new glyph."""

import itertools
import subprocess

import numpy as np

from glyph import NEW, OLD, iou, mask, read_image, write_image, write_webp
from restyle import Style, premultiply

NODPI = "androidApp/src/main/res/drawable-nodpi"
# Where each image draws the glyph at 512 px (scale, offset x, offset y), fitted on upstream's artwork.
GRADIENT = (10.7, 96.15, 82.1)  # the Gradient sources' placement
LEAP = (10.65, 97.15, 75.6)
PLACEMENT = {
    "arctic_haze": GRADIENT,
    "haze_dark": GRADIENT,
    "lavender_leap": LEAP,
    "leap_dark": LEAP,
    "pride_special": GRADIENT,
    "pride_spectrum": GRADIENT,
    "static": GRADIENT,
}
# The Leap variants stack hard echoes of the glyph below it.
ECHOES = {"lavender_leap": 3, "leap_dark": 3}


def placement(image, start):
    """The stored placement, or a refit if upstream's glyph no longer sits there."""
    a = image[..., 3]
    core = a > 0.8 * np.percentile(a[a > 0.01], 99)

    def score(p):
        return iou(mask(OLD, 512, *p) > 0.5, core)

    best = (score(start), *start)
    if best[0] >= 0.95:
        return start, best[0]
    for step in (4, 2, 1, 0.5, 0.25):
        improved = True
        while improved:
            improved = False
            _, s, ox, oy = best
            for ds, dx, dy in itertools.product((-0.05 * step, 0, 0.05 * step), (-step, 0, step), (-step, 0, step)):
                if ds == dx == dy == 0:
                    continue
                c = score((s + ds, ox + dx, oy + dy))
                if c > best[0] + 1e-6:
                    best, improved = (c, s + ds, ox + dx, oy + dy), True
    return tuple(best[1:]), best[0]


def compare(work, name, images, background):
    """Original, rebuilt and new side by side on the variant's background."""
    tiles = []
    for label, img in images:
        png = work / f"{name}_{label}.png"
        write_image(img, png)
        base = [str(background)] if background.exists() else ["-size", "512x512", "xc:#808080"]
        tile = work / f"{name}_{label}_bg.png"
        subprocess.run(["magick", *base, str(png), "-composite", str(tile)], check=True)
        tiles.append(str(tile))
    subprocess.run(["magick", *tiles, "+append", "-resize", "50%", str(work / f"{name}.png")], check=True)


def run(src, dest, work):
    check = work / "check"
    check.mkdir(parents=True, exist_ok=True)
    for name, stored in PLACEMENT.items():
        rel = f"{NODPI}/app_icon_{name}_foreground.webp"
        original = read_image(src / rel)
        place, fit = placement(original, stored)
        if place != stored:
            print(f"{name}: upstream's glyph moved; refitted placement {tuple(round(v, 3) for v in place)}")
        old = mask(OLD, 512, *place)
        style = Style(original, old, echoes=ECHOES.get(name, 0))
        rebuilt = style.render(old)
        rms = np.sqrt(((premultiply(rebuilt) - premultiply(original)) ** 2).mean())
        print(f"{name}: placement iou {fit:.3f}, reconstruction rms {rms:.4f}; {style.describe()}", flush=True)
        result = style.render(mask(NEW, 512, *place))
        write_webp(result, dest / rel)
        background = src / f"{NODPI}/app_icon_{name}_background.webp"
        compare(check, name, (("upstream", original), ("rebuilt", rebuilt), ("finlist", result)), background)
