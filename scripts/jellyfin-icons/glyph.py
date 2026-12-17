"""The note glyph: Metrolist's, and Finlist's with a Jellyfin-style triangle head, plus raster helpers.

Coordinates are the launcher vector's 30x32 viewport; every other asset maps them with a scale and an offset.
"""

import math
import re
import subprocess
import tempfile
from pathlib import Path

import numpy as np

WIDTH = 5.0
TAIL = [("V", 4.468), ("C", 17, 3.578, 18.074, 3.132, 18.705, 3.759), ("L", 28, 13)]
OLD_D = (
    "M9.5,15.5L3.707,21.293C3.317,21.684 3.317,22.317 3.707,22.707L9.293,28.293C9.683,28.684 10.317,28.684 "
    "10.707,28.293L16.707,22.293C16.895,22.105 17,21.851 17,21.586V4.468C17,3.578 18.074,3.132 18.705,3.759L28,13"
)

# Triangle head: Jellyfin's triangle turned to point left, its right side running along the stem, like "<|". Equilateral,
# reaching as far left as Metrolist's diamond and down to the old head's bottom edge. Corners are filleted with the
# original head's centreline radius, so the outer corners keep the original's rounding.
SIDE, LOWEST = 16.0, 28.73
TOP, BOTTOM = (17.0, LOWEST - SIDE), (17.0, LOWEST)
TIP = (17.0 - SIDE * math.sqrt(3) / 2, LOWEST - SIDE / 2)
FILLET = 1.0


def _fillet(prev, vertex, nxt, radius):
    d1 = np.subtract(vertex, prev) / np.linalg.norm(np.subtract(vertex, prev))
    d2 = np.subtract(nxt, vertex) / np.linalg.norm(np.subtract(nxt, vertex))
    interior = math.acos(max(-1.0, min(1.0, float(np.dot(-d1, d2)))))
    t = radius / math.tan(interior / 2)
    sweep = 1 if d1[0] * d2[1] - d1[1] * d2[0] > 0 else 0
    return tuple(np.subtract(vertex, d1 * t)), tuple(np.add(vertex, d2 * t)), sweep


def new_segments():
    stem_top = (17.0, 4.468)
    points = [TOP, TIP, BOTTOM, stem_top]
    segs = [("M", *TOP)]
    for i in range(1, len(points) - 1):
        start, end, sweep = _fillet(points[i - 1], points[i], points[i + 1], FILLET)
        segs += [("L", *start), ("A", FILLET, FILLET, 0, 0, sweep, *end)]
    return segs + TAIL


def parse(d):
    out = []
    for cmd, args in re.findall(r"([MLVHCAZ])([^MLVHCAZ]*)", d):
        nums = [float(n) for n in re.findall(r"-?\d*\.?\d+(?:e-?\d+)?", args)]
        out.append((cmd, *nums))
    return out


def fmt(segs, scale=1.0, ox=0.0, oy=0.0, digits=3):
    """SVG path data for segments mapped by scale and offset."""

    def n(v):
        s = f"{v:.{digits}f}".rstrip("0").rstrip(".")
        return "0" if s == "-0" else s

    def x(v):
        return n(v * scale + ox)

    def y(v):
        return n(v * scale + oy)

    parts = []
    for cmd, *a in segs:
        if cmd in "ML":
            parts.append(f"{cmd}{x(a[0])},{y(a[1])}")
        elif cmd == "V":
            parts.append(f"V{y(a[0])}")
        elif cmd == "H":
            parts.append(f"H{x(a[0])}")
        elif cmd == "C":
            parts.append(f"C{x(a[0])},{y(a[1])} {x(a[2])},{y(a[3])} {x(a[4])},{y(a[5])}")
        elif cmd == "A":
            parts.append(f"A{n(a[0] * scale)},{n(a[1] * scale)} {n(a[2])} {int(a[3])},{int(a[4])} {x(a[5])},{y(a[6])}")
        elif cmd == "Z":
            parts.append("Z")
    return "".join(parts)


OLD = parse(OLD_D)
NEW = new_segments()

# The glyphs as corner polylines, so other fillet radii can be drawn (Metromallow's puffy tube).
OLD_CORNERS = [(9.5, 15.5), (3, 22), (10, 29), (17, 22), (17, 17 - 14.946), (28, 13)]
NEW_CORNERS = [TOP, TIP, BOTTOM, (17, 17 - 14.946), (28, 13)]


def filleted(points, radius):
    segs = [("M", *points[0])]
    for i in range(1, len(points) - 1):
        start, end, sweep = _fillet(points[i - 1], points[i], points[i + 1], radius)
        segs += [("L", *start), ("A", radius, radius, 0, 0, sweep, *end)]
    return segs + [("L", *points[-1])]


def trimmed(corners, start, end):
    """Move the first and last points along their segments by the given lengths (positive shortens)."""
    pts = [np.array(p, float) for p in corners]
    for i, j, amount in ((0, 1, start), (-1, -2, end)):
        d = pts[j] - pts[i]
        pts[i] = pts[i] + d / np.linalg.norm(d) * amount
    return [tuple(p) for p in pts]


def sample(segs, per=24):
    """Polyline through the path's centreline, in path coordinates."""
    pts = []
    cur = None
    for cmd, *a in segs:
        if cmd == "M":
            cur = np.array(a[:2], float)
            pts.append(cur)
        elif cmd in "LV":
            end = np.array([cur[0], a[0]] if cmd == "V" else a[:2], float)
            pts += [cur + (end - cur) * t for t in np.linspace(0, 1, per)[1:]]
            cur = end
        elif cmd == "C":
            p1, p2, p3 = (np.array(a[i : i + 2], float) for i in (0, 2, 4))
            for t in np.linspace(0, 1, per)[1:]:
                pts.append((1 - t) ** 3 * cur + 3 * (1 - t) ** 2 * t * p1 + 3 * (1 - t) * t**2 * p2 + t**3 * p3)
            cur = p3
        elif cmd == "A":
            r, _, _, large, sweep, x2, y2 = a
            end = np.array([x2, y2], float)
            h = (cur - end) / 2
            rad = max(0.0, (r * r - h @ h) / (h @ h))
            coef = (-1 if large == sweep else 1) * math.sqrt(rad)
            centre = coef * np.array([h[1], -h[0]]) + (cur + end) / 2
            t1 = math.atan2(*(cur - centre)[::-1])
            dt = math.atan2(*(end - centre)[::-1]) - t1
            if sweep and dt < 0:
                dt += 2 * math.pi
            if not sweep and dt > 0:
                dt -= 2 * math.pi
            pts += [
                centre + r * np.array([math.cos(t1 + dt * t), math.sin(t1 + dt * t)])
                for t in np.linspace(0, 1, per)[1:]
            ]
            cur = end
    return np.array(pts)


def offset_field(segs, scale, ox, oy, size=512, start_cap=True):
    """For every pixel, the vector from the nearest centreline point to the pixel centre, in pixels. Without
    start_cap, pixels behind the path's first point are not attributed to it (the start lies inside a joint)."""
    line = sample(segs) * scale + np.array([ox, oy])
    yy, xx = np.mgrid[0:size, 0:size] + 0.5
    px = np.stack([xx, yy], -1)
    best = np.full((size, size), np.inf)
    vec = np.zeros((size, size, 2))
    for i, (a, b) in enumerate(zip(line[:-1], line[1:])):
        ab = b - a
        raw = ((px - a) @ ab) / max(ab @ ab, 1e-12)
        t = np.clip(raw, 0, 1)
        d = px - (a + t[..., None] * ab)
        dist = (d**2).sum(-1)
        if i == 0 and not start_cap:
            dist = np.where(raw < 0, np.inf, dist)
        closer = dist < best
        best[closer] = dist[closer]
        vec[closer] = d[closer]
    return vec


def raster(svg: str, size: int) -> np.ndarray:
    """Render SVG to an RGBA float array in 0..1."""
    with tempfile.TemporaryDirectory() as tmp:
        src = Path(tmp) / "in.svg"
        src.write_text(svg)
        png = subprocess.run(
            ["rsvg-convert", "-w", str(size), "-h", str(size), str(src)], check=True, capture_output=True
        ).stdout
        raw = subprocess.run(
            ["magick", "png:-", "-depth", "8", "rgba:-"], input=png, check=True, capture_output=True
        ).stdout
    return np.frombuffer(raw, np.uint8).reshape(size, size, 4).astype(np.float64) / 255


def read_image(path) -> np.ndarray:
    out = subprocess.run(["magick", str(path), "-depth", "8", "rgba:-"], check=True, capture_output=True)
    size = int(
        subprocess.run(
            ["magick", "identify", "-format", "%w", str(path)], check=True, capture_output=True, text=True
        ).stdout
    )
    return np.frombuffer(out.stdout, np.uint8).reshape(-1, size, 4).astype(np.float64) / 255


def write_image(rgba: np.ndarray, path, *extra):
    h, w = rgba.shape[:2]
    data = (np.clip(rgba, 0, 1) * 255 + 0.5).astype(np.uint8).tobytes()
    subprocess.run(["magick", "-size", f"{w}x{h}", "-depth", "8", "rgba:-", *extra, str(path)], input=data, check=True)


def write_webp(rgba: np.ndarray, path):
    """Lossless WebP, like upstream's drawable-nodpi icons."""
    write_image(rgba, path, "-define", "webp:lossless=true", "-quality", "100")


def mask(segs, view, scale, ox, oy, size=512):
    """Coverage of the glyph stroked at its usual width, rendered at size px for a view-unit square."""
    svg = (
        f'<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 {view} {view}">'
        f'<path d="{fmt(segs, scale, ox, oy)}" fill="none" stroke="#fff" stroke-width="{WIDTH * scale}" '
        f'stroke-linejoin="round"/></svg>'
    )
    return raster(svg, size)[..., 3]


def iou(a, b):
    return (a & b).sum() / (a | b).sum()
