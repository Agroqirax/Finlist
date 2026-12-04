"""Metromallow: a soft 3D marshmallow tube. Upstream's is a 3D render, so the tube is rendered again around the new
centreline: a pillow cross-section gives the surface normals, and a light direction, albedo, ambient, diffuse and
specular terms are fitted on upstream's front face. Any shadow is fitted like the other variants'."""

import itertools

import numpy as np

from glyph import NEW_CORNERS, OLD_CORNERS, filleted, fmt, iou, offset_field, raster, read_image, trimmed, write_webp
from restyle import Style, blur, premultiply
from variants import compare

REL = "androidApp/src/main/res/drawable-nodpi/app_icon_metromallow_foreground.webp"
BACKGROUND = "androidApp/src/main/res/drawable-nodpi/app_icon_metromallow_background.webp"
# Upstream's tube, fitted to its silhouette: scale, offset x and y (px), width and corner radius (glyph units), and how
# much shorter its two ends are than the flat glyph's (glyph units).
TUBE = (12.903, 53.65, 51.35, 5.81, 1.17, 1.65, 1.38)
# The new glyph rounds its triangle more, like upstream's soft hook.
NEW_CORNER = 1.7


def silhouette_mask(corners, scale, ox, oy, width, corner, trim_start, trim_end):
    segs = filleted(trimmed(corners, trim_start, trim_end), corner)
    svg = (
        '<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 512 512">'
        f'<path d="{fmt(segs, scale, ox, oy)}" fill="none" stroke="#fff" stroke-width="{width * scale}" '
        'stroke-linecap="round" stroke-linejoin="round"/></svg>'
    )
    return raster(svg, 512)[..., 3] > 0.5


def fit_tube(silhouette, start):
    """The stored tube, or a refit if upstream's silhouette no longer matches it."""

    def score(p):
        return iou(silhouette_mask(OLD_CORNERS, *p), silhouette)

    params, best = list(start), score(start)
    if best >= 0.88:
        return tuple(params), best
    steps = (0.02, 1, 1, 0.08, 0.1, 0.1, 0.1)
    for step in (4.0, 2.0, 1.0, 0.5, 0.25):
        improved = True
        while improved:
            improved = False
            for i, sign in itertools.product(range(len(params)), (-1, 1)):
                trial = list(params)
                trial[i] += sign * step * steps[i]
                if trial[4] < 0.2:
                    continue
                s = score(trial)
                if s > best + 1e-5:
                    params, best, improved = trial, s, True
    return tuple(params), best


class Tube:
    def __init__(self, corners, tube, corner, trim_start, trim_end, start_cap):
        scale, ox, oy, width = tube[:4]
        self.radius = width * scale / 2
        segs = filleted(trimmed(corners, trim_start, trim_end), corner)
        self.field = offset_field(segs, scale, ox, oy, start_cap=start_cap)
        self.d = np.hypot(self.field[..., 0], self.field[..., 1])
        self.alpha = np.clip(self.radius - self.d + 0.5, 0, 1)

    def normals(self, power, smooth=5.0):
        # Pillow cross-section h = (1 - (d/r)^power)^(1/power): flat front, round sides. Blurring the height field
        # blends tubes where they meet, as a moulded marshmallow would, instead of leaving a crease.
        u = np.clip(self.d / self.radius, 0, 1)
        h = blur(self.radius * (1 - u**power) ** (1 / power), smooth)
        gy, gx = np.gradient(h)
        n = np.stack([-gx, -gy, np.ones(h.shape)], -1)
        return n / np.linalg.norm(n, axis=-1, keepdims=True)


def terms(n, light, shininess):
    lam = np.clip(n @ light, 0, None)
    half = light + np.array([0, 0, 1.0])
    spec = np.clip(n @ (half / np.linalg.norm(half)), 0, None) ** shininess
    return np.stack([np.ones(lam.shape), lam, spec], -1)


def fit_shading(tube, original):
    p = premultiply(original)
    front = (tube.d < 0.92 * tube.radius) & (original[..., 3] > 0.99)
    best = None
    for power in (2.0, 2.5, 3.0, 4.0):
        nf = tube.normals(power)[front]
        for az, el, shininess in itertools.product(range(0, 360, 15), (15, 30, 45, 60, 75), (4, 12, 30)):
            a, e = np.radians(az), np.radians(el)
            light = np.array([np.cos(a) * np.cos(e), np.sin(a) * np.cos(e), np.sin(e)])
            x = terms(nf, light, shininess)
            coef, *_ = np.linalg.lstsq(x, p[..., :3][front], rcond=None)
            err = ((x @ coef - p[..., :3][front]) ** 2).sum()
            if best is None or err < best[0]:
                best = (err, power, az, el, shininess, light, coef)
    err, power, az, el, shininess, light, coef = best
    print(
        f"metromallow: pillow power {power}, light azimuth {az} elevation {el}, shininess {shininess}, "
        f"front rms {np.sqrt(err / front.sum() / 3):.4f}",
        flush=True,
    )

    def shade(t):
        rgb = np.clip(terms(t.normals(power), light, shininess) @ coef, 0, 1)
        return np.concatenate([rgb, np.ones(rgb.shape[:2] + (1,))], -1)

    return shade


class TubeStyle(Style):
    def __init__(self, image, tube, shade):
        self.tube, self.shade = tube, shade
        super().__init__(image, tube.alpha, exclude=image[..., 3] > 0.9)

    def _fit_fill(self):
        self.angle, self.fill_residual = 0, 0.0

    def fill(self, mask):
        return self.shade(self.tube)


def run(src, dest, work):
    original = read_image(src / REL)
    tube, fit = fit_tube(original[..., 3] > 0.5, TUBE)
    if tube != TUBE:
        print(f"metromallow: upstream's silhouette changed; refitted tube {tuple(round(v, 3) for v in tube)}")
    print(f"metromallow: tube iou {fit:.3f}", flush=True)
    corner, trim_start, trim_end = tube[4:]
    old = Tube(OLD_CORNERS, tube, corner, trim_start, trim_end, start_cap=True)
    style = TubeStyle(original, old, fit_shading(old, original))
    rebuilt = style.render(old.alpha)
    rms = np.sqrt(((premultiply(rebuilt) - premultiply(original)) ** 2).mean())
    print(f"metromallow: reconstruction rms {rms:.4f} (a re-render, so expect more than the flat variants)", flush=True)
    new = Tube(NEW_CORNERS, tube, NEW_CORNER, 0.0, trim_end, start_cap=False)
    style.tube = new
    result = style.render(new.alpha)
    write_webp(result, dest / REL)
    check = work / "check"
    check.mkdir(parents=True, exist_ok=True)
    images = (("upstream", original), ("rebuilt", rebuilt), ("finlist", result))
    compare(check, "metromallow", images, src / BACKGROUND)
