"""Gradient and Train: their source SVGs, their WebPs (rendered like upstream's) and Train's monochrome vector."""

import re
import subprocess

from glyph import BOTTOM, NEW, TIP, TOP, WIDTH, fmt
from vectors import G1024, replace_once

NODPI = "androidApp/src/main/res/drawable-nodpi"


# Train: the metro-map drawing of the glyph. The flag, its ring and the stem keep their places; the diamond becomes a
# loop through the triangle's three stations, and the top-left trail runs into the left tip instead of the diamond's
# open end. Vertices follow the glyph's triangle at scale 22 and offset 182,151, the original drawing's
# placement.
def _train(point):
    return round(point[0] * 22 + 182), round(point[1] * 22 + 151)


TRAIN_TOP, TRAIN_TIP, TRAIN_BOTTOM = _train(TOP), _train(TIP), _train(BOTTOM)
LINE = f"M759 411L556 208V{TRAIN_BOTTOM[1]}L{TRAIN_TIP[0]} {TRAIN_TIP[1]}L{TRAIN_TOP[0]} {TRAIN_TOP[1]}"
STATIONS = [(556, 208), TRAIN_TOP, TRAIN_TIP, TRAIN_BOTTOM]
# The old trail stopped 35.869 short of its station along the diagonal; keep that.
TRAIL_END = (TRAIN_TIP[0] - 35.869, TRAIN_TIP[1] - 35.869)
TRAIL_START_Y = TRAIN_TIP[1] - TRAIN_TIP[0]
DX, DY = TRAIL_END[0] - 360.131, TRAIL_END[1] - 459.131


def n(v):
    return f"{v:.3f}".rstrip("0").rstrip(".")


def render_webp(svg, dest):
    png = subprocess.run(["rsvg-convert", "-w", "512", "-h", "512", str(svg)], check=True, capture_output=True).stdout
    webp = ["magick", "png:-", "-define", "webp:lossless=true", "-quality", "100", str(dest)]
    subprocess.run(webp, input=png, check=True)


def run(src, dest, work):
    # Gradient: the outline fill becomes a stroke of the same paint. The filter region keeps the original's margins
    # around the glyph (15 left, 25 right, 35 below for the drop shadow) on the new bounding box
    # 227.5,185 - 829.25,816.75.
    path = fmt(NEW, **G1024, digits=2)
    for theme in ("dark", "light"):
        for layer in ("foreground", "full"):
            rel = f"assets/app-icons/gradient/{theme}/{layer}.svg"
            text = replace_once(
                r'<path d="M502\.577[^"]*" fill="(url\(#paint0_linear_\w+\))"/>',
                rf'<path d="{path}" stroke="\1" stroke-width="{WIDTH * G1024["scale"]:g}"/>',
                (src / rel).read_text(),
            )
            text = replace_once(
                r'(<filter id="filter0_di_\w+") x="[^"]*" y="[^"]*" width="[^"]*" height="[^"]*"',
                r'\1 x="212.5" y="179.415" width="641.75" height="672.335"',
                text,
            )
            (dest / rel).write_text(text)
            suffix = "" if theme == "dark" else "_light"
            render_webp(dest / rel, dest / NODPI / f"app_icon_gradient{suffix}_{layer}.webp")

    for colour in ("black", "white"):
        for layer in ("foreground", "full"):
            rel = f"assets/app-icons/train/{colour}/{layer}.svg"
            text = (src / rel).read_text()
            text = replace_once(r'<path d="M759 411L556 208V635L407 784L257 634L396 495"', f'<path d="{LINE}"', text)
            text = replace_once(
                r'<path d="M[-\d.e]+ 99L360\.131 459\.131"',
                f'<path d="M0 {TRAIL_START_Y}L{n(TRAIL_END[0])} {n(TRAIL_END[1])}"',
                text,
            )
            text = replace_once(
                r'(<linearGradient id="paint1_linear_\w+") x1="[^"]*" y1="[^"]*" x2="[^"]*" y2="[^"]*"',
                rf'\1 x1="{n(359.777 + DX)}" y1="{n(459.484 + DY)}" x2="{n(-0.353553 + DX)}" y2="{n(99.3536 + DY)}"',
                text,
            )
            fill = re.search(r'<circle [^>]*fill="(\w+)"/>', text).group(1)
            circles = "\n".join(f'<circle cx="{x}" cy="{y}" r="53" fill="{fill}"/>' for x, y in STATIONS)
            text = replace_once(r"(<circle [^>]*/>\n?)+", circles + "\n", text)
            (dest / rel).write_text(text)
            render_webp(dest / rel, dest / NODPI / f"app_icon_train_{colour}_{layer}.webp")

    rel = "androidApp/src/main/res/drawable/app_icon_train_monochrome.xml"
    text = replace_once(
        r'android:pathData="M759 411L556 208V635L407 784L257 634L396 495"',
        f'android:pathData="{LINE}"',
        (src / rel).read_text(),
    )
    station = (
        '        <path android:fillColor="#FF000000" '
        'android:pathData="M{0},{1} a53,53 0,1 0,106,0 a53,53 0,1 0,-106,0" />\n'
    )
    text = replace_once(
        r'(        <path android:fillColor="#FF000000" android:pathData="M\d+,\d+ a53[^"]*" />\n)+',
        "".join(station.format(x - 53, y) for x, y in STATIONS),
        text,
    )
    (dest / rel).write_text(text)
    print("sources: Gradient and Train SVGs, WebPs and Train monochrome")
